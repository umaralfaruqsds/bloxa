#include "core/services/services.hpp"

#include <regex>

#include <algorithm>

#include "core/error_handling/error_mapper.hpp"

namespace bloxa {

using nlohmann::json;
using api::Route;

ServiceContext::ServiceContext(std::shared_ptr<SupabaseClient> client, std::shared_ptr<AuthService> auth,
                               std::shared_ptr<CacheStore> cache)
    : client_(std::move(client)), auth_(std::move(auth)), cache_(std::move(cache)) {
    auth_->add_listener([this](bool) { cache_->switch_user(auth_->user_id()); });
    cache_->switch_user(auth_->user_id());
}

std::string ServiceContext::require_user_id() const {
    auto id = auth_->user_id();
    if (!id) throw BloxaError("UNAUTHORIZED", ErrorMapper::shared().default_message("UNAUTHORIZED"));
    return *id;
}

namespace {
json first_or_not_found(const json& arr, const char* message) {
    if (!arr.is_array() || arr.empty()) throw BloxaError("NOT_FOUND", message);
    return arr[0];
}
json pick(const json& src, std::initializer_list<const char*> allowed) {
    json out = json::object();
    for (const char* k : allowed) {
        if (src.contains(k)) out[k] = src[k];
    }
    if (out.empty()) throw BloxaError("VALIDATION_FAILED", "Nothing to update.");
    return out;
}
}  // namespace

// ---------------------------------------------------------------- profiles
Loaded<models::MyAccount> ProfileService::my_account() {
    return ctx_.cached<models::MyAccount>("my_account", [&] { return ctx_.client().call(Route::named("my_account"), json::object()); });
}

models::Profile ProfileService::profile(const std::string& id) {
    return first_or_not_found(ctx_.client().call(Route::named("profile_by_id").with("id", id)), "We couldn't find that.").get<models::Profile>();
}

models::Profile ProfileService::update_profile(const json& changes) {
    const std::string me = ctx_.require_user_id();
    json body = pick(changes, {"username", "display_name", "avatar_url", "bio"});
    json r = ctx_.client().call(Route::named("update_profile").with("id", me), body, {{"Prefer", "return=representation"}});
    ctx_.cache().invalidate("my_account");
    return first_or_not_found(r, "We couldn't find that.").get<models::Profile>();
}

void ProfileService::update_settings(const json& changes) {
    const std::string me = ctx_.require_user_id();
    json body = pick(changes, {"theme", "language", "allow_friend_requests", "notify_friend_requests", "notify_game_updates"});
    ctx_.client().call(Route::named("update_settings").with("id", me), body, {{"Prefer", "return=minimal"}});
    ctx_.cache().invalidate("my_account");
}

// ---------------------------------------------------------------- games
Loaded<std::vector<models::Category>> GameService::categories() {
    return ctx_.cached<std::vector<models::Category>>("categories", [&] { return ctx_.client().call(Route::named("categories")); });
}

Route GameService::discover_route(const Query& q) {
    Route r = Route::named("games_list");
    // Match the search text literally: escape LIKE metacharacters ('\\', '_', '%'), drop the PostgREST
    // wildcard '*' and filter syntax (',', '(', ')') plus control characters. Mirrors Endpoints.likeLiteral (Desktop).
    const std::string raw = q.search.substr(0, 60);  // cap the raw text first so an escape is never split
    std::string term;
    term.reserve(raw.size() + 8);
    for (unsigned char c : raw) {
        if (c == '\\' || c == '_' || c == '%') { term += '\\'; term += static_cast<char>(c); }
        else if (c == '*' || c == ',' || c == '(' || c == ')' || c < 0x20 || c == 0x7f) term += ' ';
        else term += static_cast<char>(c);
    }
    const auto a = term.find_first_not_of(' ');
    if (a != std::string::npos) {
        term = term.substr(a, term.find_last_not_of(' ') - a + 1);
        r = r.query("title", "ilike.*" + term + "*");
    }
    if (q.category_id) r = r.query("category_id", "eq." + std::to_string(*q.category_id));
    const char* order = q.sort == Sort::Newest ? "published_at.desc"
                      : q.sort == Sort::TopRated ? "rating_avg.desc.nullslast,rating_count.desc"
                                                 : "play_count.desc,published_at.desc";
    return r.query("order", order);
}

Loaded<std::vector<models::Game>> GameService::home_feed() {
    return ctx_.cached<std::vector<models::Game>>("home_feed", [&] { return ctx_.client().page(discover_route({}), kPageSize, 0).items; });
}

std::pair<std::vector<models::Game>, int> GameService::discover(const Query& q) {
    auto p = ctx_.client().page(discover_route(q), kPageSize, q.offset);
    return {p.items.get<std::vector<models::Game>>(), p.total};
}

models::Game GameService::game(const std::string& id) {
    return first_or_not_found(ctx_.client().call(Route::named("game_detail").with("id", id)), "This game isn't available.").get<models::Game>();
}

std::vector<models::Review> GameService::reviews(const std::string& game_id) {
    return ctx_.client().call(Route::named("game_reviews").with("id", game_id).query("limit", "50")).get<std::vector<models::Review>>();
}

void GameService::review(const std::string& game_id, int rating, const std::string& body) {
    if (rating < 1 || rating > 5) throw BloxaError("VALIDATION_FAILED", "Ratings are 1 to 5 stars.");
    ctx_.client().call(Route::named("upsert_review"), json{{"game_id", game_id}, {"rating", rating}, {"body", body}},
                       {{"Prefer", "resolution=merge-duplicates,return=minimal"}});
}

std::vector<std::string> GameService::favorite_ids() {
    std::vector<std::string> ids;
    for (const auto& f : ctx_.client().call(Route::named("favorites"))) ids.push_back(f.at("game_id").get<std::string>());
    return ids;
}

Loaded<std::vector<models::Game>> GameService::library() {
    return ctx_.cached<std::vector<models::Game>>("library", [&]() -> json {
        auto ids = favorite_ids();
        if (ids.empty()) return json::array();
        std::string in = "in.(";
        for (size_t i = 0; i < ids.size(); ++i) in += (i ? "," : "") + ids[i];
        in += ")";
        return ctx_.client().call(Route::named("games_list").query("id", in));
    });
}

void GameService::set_favorite(const std::string& game_id, bool favorite) {
    if (favorite) {
        ctx_.client().call(Route::named("add_favorite"), json{{"game_id", game_id}},
                           {{"Prefer", "return=minimal,resolution=ignore-duplicates"}});
    } else {
        ctx_.client().call(Route::named("remove_favorite").with("id", game_id));
    }
    ctx_.cache().invalidate("library");
}

// ---------------------------------------------------------------- social
Loaded<std::vector<models::FriendEntry>> SocialService::friends() {
    return ctx_.cached<std::vector<models::FriendEntry>>("friends", [&] { return ctx_.client().call(Route::named("list_friends"), json::object()); });
}

models::FriendEntry SocialService::send_request(const std::string& username) {
    auto r = ctx_.client().call(Route::named("send_friend_request"), json{{"p_username", username}}).get<models::FriendEntry>();
    ctx_.cache().invalidate("friends");
    return r;
}

void SocialService::respond(const std::string& id, bool accept) {
    ctx_.client().call(Route::named("respond_friend_request"), json{{"p_friendship_id", id}, {"p_accept", accept}});
    ctx_.cache().invalidate("friends");
}

void SocialService::remove_friend(const std::string& user_id) {
    ctx_.client().call(Route::named("remove_friend"), json{{"p_user_id", user_id}});
    ctx_.cache().invalidate("friends");
}

void SocialService::block(const std::string& user_id) {
    ctx_.client().call(Route::named("block_user"), json{{"p_user_id", user_id}});
    ctx_.cache().invalidate("friends");
}

void SocialService::unblock(const std::string& user_id) {
    ctx_.client().call(Route::named("unblock_user"), json{{"p_user_id", user_id}});
}

std::string SocialService::report_user(const std::string& user_id, const std::string& reason, const std::string& details) {
    return ctx_.client().call(Route::named("report_user"), json{{"p_user_id", user_id}, {"p_reason", reason}, {"p_details", details}})
        .get<std::string>();
}

std::string SocialService::report_game(const std::string& game_id, const std::string& reason, const std::string& details) {
    return ctx_.client().call(Route::named("report_game"), json{{"p_game_id", game_id}, {"p_reason", reason}, {"p_details", details}})
        .get<std::string>();
}

Loaded<std::vector<models::Notification>> SocialService::notifications() {
    return ctx_.cached<std::vector<models::Notification>>("notifications",
        [&] { return ctx_.client().call(Route::named("notifications").query("limit", "50")); });
}

int SocialService::mark_all_read() {
    json r = ctx_.client().call(Route::named("mark_notifications_read"), json::object());
    return r.is_number() ? r.get<int>() : 0;
}

// ---------------------------------------------------------------- avatars & store
Loaded<std::vector<models::EquipmentEntry>> AvatarService::my_equipment() {
    const std::string me = ctx_.require_user_id();
    return ctx_.cached<std::vector<models::EquipmentEntry>>("equipment",
        [&] { return ctx_.client().call(Route::named("avatar_equipment").with("id", me)); });
}

std::vector<models::EquipmentEntry> AvatarService::equipment_of(const std::string& user_id) {
    return ctx_.client().call(Route::named("avatar_equipment").with("id", user_id)).get<std::vector<models::EquipmentEntry>>();
}

Loaded<std::vector<models::InventoryEntry>> AvatarService::inventory() {
    return ctx_.cached<std::vector<models::InventoryEntry>>("inventory", [&] { return ctx_.client().call(Route::named("avatar_inventory")); });
}

void AvatarService::equip(const std::string& item_id) {
    ctx_.client().call(Route::named("equip_item"), json{{"p_item_id", item_id}});
    ctx_.cache().invalidate("equipment");
}

void AvatarService::unequip(models::Slot slot) {
    ctx_.client().call(Route::named("unequip_slot"), json{{"p_slot", slot}});
    ctx_.cache().invalidate("equipment");
}

Loaded<std::vector<models::MarketplaceItem>> AvatarService::store_items() {
    return ctx_.cached<std::vector<models::MarketplaceItem>>("store", [&] { return ctx_.client().call(Route::named("marketplace_items")); });
}

models::CreditResult AvatarService::purchase(const std::string& item_id, const std::string& idempotency_key) {
    auto r = ctx_.client().call(Route::named("purchase_item"),
                                json{{"p_marketplace_item_id", item_id}, {"p_idempotency_key", "purchase:" + idempotency_key}})
                 .get<models::CreditResult>();
    ctx_.cache().invalidate("inventory");
    ctx_.cache().invalidate("my_account");
    return r;
}

models::CreditResult AvatarService::claim_daily_reward() {
    auto r = ctx_.client().call(Route::named("claim_daily_reward"), json::object()).get<models::CreditResult>();
    ctx_.cache().invalidate("my_account");
    return r;
}

std::vector<models::Transaction> AvatarService::transactions() {
    return ctx_.client().call(Route::named("transactions").query("limit", "50")).get<std::vector<models::Transaction>>();
}

// ---------------------------------------------------------------- developer
json DeveloperService::state() {
    const std::string me = ctx_.require_user_id();
    json p = ctx_.client().call(Route::named("developer_profile").with("id", me));
    json perms = ctx_.client().call(Route::named("developer_permissions").with("id", me));
    return json{{"profile", p.is_array() && !p.empty() ? p[0] : json(nullptr)},
                {"permissions", perms.is_array() && !perms.empty() ? perms[0] : json(nullptr)}};
}

void DeveloperService::apply(const std::string& studio, const std::string& about, const std::string& website) {
    ctx_.client().call(Route::named("apply_developer"),
                       json{{"p_studio_name", studio}, {"p_about", about}, {"p_website", website.empty() ? json(nullptr) : json(website)}});
}

std::vector<models::Game> DeveloperService::my_games() {
    return ctx_.client().call(Route::named("my_games").with("id", ctx_.require_user_id())).get<std::vector<models::Game>>();
}


nlohmann::json DeveloperService::versions(const std::string& game_id) {
    return ctx_.client().call(Route::named("game_versions").with("id", game_id));
}

nlohmann::json DeveloperService::stats(const std::string& game_id) {
    return ctx_.client().call(Route::named("game_stats").with("id", game_id));
}

// ---------------------------------------------------------------- additions (V2 UI)
json GameService::current_version(const models::Game& g) {
    json versions = ctx_.client().call(Route::named("game_versions").with("id", g.id));
    for (const auto& v : versions) {
        if (v.value("status", "") != "approved") continue;
        if (g.current_version_id && v.value("id", "") != *g.current_version_id) continue;
        return v;
    }
    return nullptr;
}

json GameService::package_url(const models::Game& g) {
    json v = current_version(g);
    if (!v.is_object() || !v.contains("package_path") || !v["package_path"].is_string()) {
        throw BloxaError("NOT_FOUND", "This game has no approved version to play yet.");
    }
    const std::string path = v["package_path"].get<std::string>();
    static const std::regex kPath("^[0-9a-f-]{36}/[A-Za-z0-9._-]{1,120}\.bloxa$");
    if (!std::regex_match(path, kPath)) throw BloxaError("INVALID_PACKAGE", "The package path is not valid.");
    json r = ctx_.client().call(Route::of("POST /storage/v1/object/sign/game-packages/" + path), json{{"expiresIn", 600}});
    std::string signed_path = r.is_object() ? r.value("signedURL", r.value("signedUrl", std::string())) : std::string();
    if (signed_path.empty() || signed_path.front() != '/') throw BloxaError("SERVER_ERROR", "Could not prepare the game download.");
    return json{{"url", ctx_.client().config().supabase_url + "/storage/v1" + signed_path},
                {"sha256", v.value("package_sha256", json(nullptr))},
                {"size", v.value("package_size", json(nullptr))},
                {"version", v.value("version_label", std::string())}};
}

void GameService::record_play(const std::string& game_id) {
    ctx_.client().call(Route::named("record_play"), json{{"p_game_id", game_id}});
}

std::vector<models::Game> GameService::recently_viewed() {
    auto hit = ctx_.cache().get("recent_games");
    if (!hit || !hit->data.is_array()) return {};
    try {
        return hit->data.get<std::vector<models::Game>>();
    } catch (const json::exception&) {
        return {};
    }
}

void GameService::mark_viewed(const models::Game& g) {
    std::vector<models::Game> list = recently_viewed();
    list.erase(std::remove_if(list.begin(), list.end(), [&](const models::Game& x) { return x.id == g.id; }), list.end());
    list.insert(list.begin(), g);
    if (list.size() > kRecentLimit) list.resize(kRecentLimit);
    ctx_.cache().put("recent_games", list);
}

json SocialService::blocked() {
    return ctx_.client().call(Route::named("blocked_users"));
}

}  // namespace bloxa
