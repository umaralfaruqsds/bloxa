#include "features/app/app_facade.hpp"
#include "core/util/encoding.hpp"

#include <algorithm>

#include "core/error_handling/error_mapper.hpp"
#include "features/avatar/avatar_renderer.hpp"

namespace bloxa::app {

using nlohmann::json;

namespace {

template <class T>
json loaded(const Loaded<T>& l) {
    return json{{"value", l.value}, {"from_cache", l.from_cache}, {"saved_at", l.saved_at}};
}

std::string str(const json& args, const char* key) {
    auto it = args.find(key);
    if (it == args.end() || !it->is_string()) throw BloxaError("VALIDATION_FAILED", std::string("Missing field: ") + key);
    return it->get<std::string>();
}

std::string opt_str(const json& args, const char* key) {
    auto it = args.find(key);
    return it != args.end() && it->is_string() ? it->get<std::string>() : "";
}

}  // namespace

App::App(Config config, std::shared_ptr<HttpTransport> transport, std::shared_ptr<SessionStore> session_store,
         const std::string& data_dir)
    : client_(std::make_shared<SupabaseClient>(std::move(config), std::move(transport))),
      auth_(std::make_shared<AuthService>(client_, std::move(session_store))),
      cache_(std::make_shared<CacheStore>(std::filesystem::path(data_dir) / "cache")) {
    ctx_ = std::make_unique<ServiceContext>(client_, auth_, cache_);
    profiles_ = std::make_unique<ProfileService>(*ctx_);
    games_ = std::make_unique<GameService>(*ctx_);
    social_ = std::make_unique<SocialService>(*ctx_);
    avatars_ = std::make_unique<AvatarService>(*ctx_);
    developer_ = std::make_unique<DeveloperService>(*ctx_);
}

std::string App::dispatch(const std::string& op, const std::string& args_json) {
    try {
        json args = args_json.empty() ? json::object() : json::parse(args_json, nullptr, false);
        if (args.is_discarded() || !args.is_object()) throw BloxaError("VALIDATION_FAILED", "Arguments must be a JSON object.");
        return json{{"ok", true}, {"data", handle(op, args)}}.dump();
    } catch (const BloxaError& e) {
        return json{{"ok", false}, {"error", {{"code", e.code()}, {"message", e.message()}}}}.dump();
    } catch (const json::exception&) {
        const auto& m = ErrorMapper::shared();
        return json{{"ok", false}, {"error", {{"code", "UNKNOWN"}, {"message", m.default_message("UNKNOWN")}}}}.dump();
    } catch (const std::exception&) {
        const auto& m = ErrorMapper::shared();
        return json{{"ok", false}, {"error", {{"code", "UNKNOWN"}, {"message", m.default_message("UNKNOWN")}}}}.dump();
    }
}

json App::handle(const std::string& op, const json& a) {
    // ---- auth
    if (op == "auth.restore") return auth_->restore();
    if (op == "auth.state") {
        auto s = auth_->session();
        return s ? json{{"signed_in", true}, {"user_id", s->user.id}, {"email", s->user.email}} : json{{"signed_in", false}};
    }
    if (op == "auth.sign_in") { auth_->sign_in(str(a, "email"), str(a, "password")); return true; }
    if (op == "auth.sign_up") {
        auto r = auth_->sign_up(str(a, "email"), str(a, "password"), str(a, "username"), opt_str(a, "display_name"));
        return r == AuthService::SignUpOutcome::SignedIn ? "signed_in" : "confirmation_required";
    }
    if (op == "auth.check_password") {
        const std::string problem = AuthService::password_problem(opt_str(a, "password"));
        return json{{"ok", problem.empty()}, {"message", problem}};
    }
    if (op == "auth.reset_password") { auth_->request_password_reset(str(a, "email")); return true; }
    if (op == "auth.sign_out") { cache_->clear_user(); auth_->sign_out(); return true; }

    // ---- account & profiles
    if (op == "account.get") return loaded(profiles_->my_account());
    if (op == "profile.get") return profiles_->profile(str(a, "id"));
    if (op == "profile.update") return profiles_->update_profile(a);
    if (op == "settings.update") { profiles_->update_settings(a); return true; }

    // ---- games
    if (op == "games.categories") return loaded(games_->categories());
    if (op == "games.home") return loaded(games_->home_feed());
    if (op == "games.discover") {
        GameService::Query q;
        q.search = opt_str(a, "search");
        if (a.contains("category_id") && a["category_id"].is_number_integer()) q.category_id = a["category_id"].get<int>();
        const std::string sort = opt_str(a, "sort");
        q.sort = sort == "newest" ? GameService::Sort::Newest : sort == "top_rated" ? GameService::Sort::TopRated : GameService::Sort::Popular;
        q.offset = a.value("offset", 0);
        auto [items, total] = games_->discover(q);
        return json{{"items", items}, {"total", total}};
    }
    if (op == "games.get") {
        const std::string id = str(a, "id");
        auto favs = games_->favorite_ids();
        bool fav = std::find(favs.begin(), favs.end(), id) != favs.end();
        models::Game g = games_->game(id);
        games_->mark_viewed(g);
        return json{{"game", g}, {"favorite", fav}};
    }
    if (op == "games.reviews") return games_->reviews(str(a, "game_id"));
    if (op == "games.review") { games_->review(str(a, "game_id"), a.value("rating", 0), opt_str(a, "body")); return true; }
    if (op == "games.favorite") { games_->set_favorite(str(a, "game_id"), a.value("favorite", true)); return true; }
    if (op == "games.library") return loaded(games_->library());
    if (op == "games.recent") return games_->recently_viewed();
    if (op == "games.version") return games_->current_version(games_->game(str(a, "game_id")));
    if (op == "games.package_url") return games_->package_url(games_->game(str(a, "game_id")));
    if (op == "games.play") { games_->record_play(str(a, "game_id")); return true; }

    // ---- social
    if (op == "friends.list") return loaded(social_->friends());
    if (op == "friends.request") return social_->send_request(str(a, "username"));
    if (op == "friends.respond") { social_->respond(str(a, "id"), a.value("accept", false)); return true; }
    if (op == "friends.remove") { social_->remove_friend(str(a, "user_id")); return true; }
    if (op == "users.block") { social_->block(str(a, "user_id")); return true; }
    if (op == "users.unblock") { social_->unblock(str(a, "user_id")); return true; }
    if (op == "users.blocked") {
        // Enrich with public profiles; a hidden/removed profile still lists so it can be unblocked.
        json out = json::array();
        for (const auto& b : social_->blocked()) {
            json row{{"blocked_id", b.value("blocked_id", "")}, {"created_at", b.value("created_at", "")}, {"profile", nullptr}};
            try { row["profile"] = profiles_->profile(row["blocked_id"].get<std::string>()); } catch (const BloxaError&) {}
            out.push_back(row);
        }
        return out;
    }
    if (op == "report.user") return social_->report_user(str(a, "user_id"), str(a, "reason"), opt_str(a, "details"));
    if (op == "report.game") return social_->report_game(str(a, "game_id"), str(a, "reason"), opt_str(a, "details"));
    if (op == "notifications.list") return loaded(social_->notifications());
    if (op == "notifications.read_all") return social_->mark_all_read();

    // ---- avatar & store
    if (op == "avatar.equipment") return loaded(avatars_->my_equipment());
    if (op == "avatar.inventory") return loaded(avatars_->inventory());
    if (op == "avatar.render_user") return avatar::to_json(avatar::render(avatars_->equipment_of(str(a, "user_id"))));
    if (op == "avatar.equip") { avatars_->equip(str(a, "item_id")); return true; }
    if (op == "avatar.unequip") { avatars_->unequip(json(str(a, "slot")).get<models::Slot>()); return true; }
    if (op == "avatar.render") {
        // Renders the given equipment (array of EquipmentEntry) or, if omitted, the player's current avatar.
        std::vector<models::EquipmentEntry> eq = a.contains("equipment") ? a["equipment"].get<std::vector<models::EquipmentEntry>>()
                                                                          : avatars_->my_equipment().value;
        return avatar::to_json(avatar::render(eq));
    }
    if (op == "store.items") return loaded(avatars_->store_items());
    if (op == "store.purchase") return avatars_->purchase(str(a, "marketplace_item_id"), str(a, "idempotency_key"));
    if (op == "store.daily_reward") return avatars_->claim_daily_reward();
    if (op == "store.transactions") return avatars_->transactions();

    // ---- developer
    if (op == "dev.state") return developer_->state();
    if (op == "dev.apply") { developer_->apply(str(a, "studio_name"), opt_str(a, "about"), opt_str(a, "website")); return true; }
    if (op == "dev.games") return developer_->my_games();
    if (op == "dev.versions") return developer_->versions(str(a, "game_id"));
    if (op == "dev.stats") return developer_->stats(str(a, "game_id"));
    if (op == "dev.publish_package") {
        return developer_->publish_package(opt_str(a, "game_id"), opt_str(a, "title"), opt_str(a, "description"),
                                           util::base64url_decode(str(a, "package_b64")), str(a, "sha256"),
                                           a.contains("manifest") ? a["manifest"] : json(nullptr));
    }
    if (op == "dev.latest_package_url") return developer_->latest_package_url(str(a, "game_id"));
    if (op == "dev.delete_game") {
        // Edge Function delete-game: owner/admin checks + typed-title confirmation on the server, then file cleanup.
        return client_->call(api::Route::of("POST /functions/v1/delete-game"),
                             json{{"game_id", str(a, "game_id")}, {"confirm_title", str(a, "confirm_title")}});
    }
    if (op == "auth.realtime") {
        // Multiplayer rooms (Supabase Realtime private channels) need the signed-in user's JWT in the player page.
        auto token = auth_->access_token();   // refreshes when close to expiry
        auto s = auth_->session();
        if (!token || !s) throw BloxaError("UNAUTHORIZED", "Masuk ke akun BLOXA dulu.");
        std::string username = "Pemain";
        try { username = profiles_->my_account().value.profile.username; } catch (const std::exception&) { /* keep default */ }
        return json{{"supabaseUrl", client_->config().supabase_url}, {"publishableKey", client_->config().publishable_key},
                    {"accessToken", *token}, {"userId", s->user.id}, {"username", username}};
    }
    if (op == "studio.ai") {
        // BLOXA Studio AI helper: the signed-in user's token is sent; the AI key lives only in the Edge Function secret
        const std::string prompt = str(a, "prompt");
        if (prompt.size() < 3 || prompt.size() > 1200) throw BloxaError("VALIDATION_FAILED", "Tulis permintaan 3–300 huruf.");
        return client_->call(api::Route::of("POST /functions/v1/studio-ai"), json{{"prompt", prompt}});
    }

    // ---- application
    if (op == "app.clear_cache") { cache_->clear_user(); return true; }

    throw BloxaError("VALIDATION_FAILED", "Unknown operation: " + op);
}

}  // namespace bloxa::app
