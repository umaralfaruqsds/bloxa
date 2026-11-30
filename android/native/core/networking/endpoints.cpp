#include "core/networking/endpoints.hpp"

#include <stdexcept>

#include "core/util/encoding.hpp"

namespace bloxa::api {
namespace {

const std::string kGameCols =
    "id,developer_id,title,slug,description,thumbnail_url,category_id,status,current_version_id,play_count,"
    "favorite_count,rating_count,rating_avg,published_at,created_at,updated_at";
const std::string kDevEmbed = ",developer:profiles!games_developer_id_fkey(username,display_name)";
const std::string kProfileCols = "id,username,display_name,avatar_url,bio,created_at,updated_at";
const std::string kCatalogCols = "id,slug,name,slot,rarity,appearance,is_default";

std::map<std::string, std::string> build() {
    return {
        {"sign_up", "POST /auth/v1/signup"},
        {"sign_in", "POST /auth/v1/token?grant_type=password"},
        {"refresh", "POST /auth/v1/token?grant_type=refresh_token"},
        {"sign_out", "POST /auth/v1/logout?scope=local"},
        {"recover", "POST /auth/v1/recover"},

        {"my_account", "POST /rest/v1/rpc/get_my_account"},
        {"username_available", "POST /rest/v1/rpc/username_available"},
        {"profile_by_id", "GET /rest/v1/profiles?select=" + kProfileCols + "&id=eq.{id}"},
        {"profile_by_username", "GET /rest/v1/profiles?select=" + kProfileCols + "&username=ilike.{username}"},
        {"update_profile", "PATCH /rest/v1/profiles?id=eq.{id}"},
        {"update_settings", "PATCH /rest/v1/user_settings?user_id=eq.{id}"},

        {"categories", "GET /rest/v1/game_categories?select=id,slug,name,sort_order&order=sort_order.asc"},
        {"games_list", "GET /rest/v1/games?select=" + kGameCols + kDevEmbed + "&status=eq.published"},
        {"game_detail", "GET /rest/v1/games?select=" + kGameCols + kDevEmbed + "&id=eq.{id}"},
        {"my_games", "GET /rest/v1/games?select=" + kGameCols + "&developer_id=eq.{id}&order=updated_at.desc"},
        {"create_game", "POST /rest/v1/games"},
        {"update_game", "PATCH /rest/v1/games?id=eq.{id}"},
        {"game_reviews", "GET /rest/v1/game_reviews?select=id,game_id,user_id,rating,body,created_at,updated_at,"
                         "author:profiles!game_reviews_user_id_fkey(username,display_name)&game_id=eq.{id}&order=created_at.desc"},
        {"upsert_review", "POST /rest/v1/game_reviews?on_conflict=game_id,user_id"},
        {"favorites", "GET /rest/v1/game_favorites?select=game_id,created_at&order=created_at.desc"},
        {"add_favorite", "POST /rest/v1/game_favorites"},
        {"remove_favorite", "DELETE /rest/v1/game_favorites?game_id=eq.{id}"},
        {"record_play", "POST /rest/v1/rpc/record_play"},
        {"game_versions", "GET /rest/v1/game_versions?select=id,game_id,version_label,changelog,package_path,package_sha256,"
                          "package_size,status,created_at&game_id=eq.{id}&order=created_at.desc"},
        {"create_version", "POST /rest/v1/game_versions"},
        {"submit_version", "POST /rest/v1/rpc/submit_game_version"},
        {"withdraw_publication", "POST /rest/v1/rpc/withdraw_publication"},
        {"game_stats", "GET /rest/v1/game_daily_stats?select=day,plays,favorites&game_id=eq.{id}&order=day.desc&limit=30"},
        {"apply_developer", "POST /rest/v1/rpc/apply_for_developer"},
        {"developer_profile", "GET /rest/v1/developer_profiles?select=user_id,studio_name,about,website,application_status,"
                              "review_note,created_at&user_id=eq.{id}"},
        {"developer_permissions", "GET /rest/v1/developer_permissions?select=can_publish,can_upload_assets,max_games&user_id=eq.{id}"},

        {"list_friends", "POST /rest/v1/rpc/list_friends"},
        {"send_friend_request", "POST /rest/v1/rpc/send_friend_request"},
        {"respond_friend_request", "POST /rest/v1/rpc/respond_friend_request"},
        {"remove_friend", "POST /rest/v1/rpc/remove_friend"},
        {"block_user", "POST /rest/v1/rpc/block_user"},
        {"unblock_user", "POST /rest/v1/rpc/unblock_user"},
        {"blocked_users", "GET /rest/v1/blocked_users?select=blocked_id,created_at"},
        {"notifications", "GET /rest/v1/notifications?select=id,user_id,kind,payload,read_at,created_at&order=created_at.desc"},
        {"mark_notifications_read", "POST /rest/v1/rpc/mark_notifications_read"},
        {"report_user", "POST /rest/v1/rpc/report_user"},
        {"report_game", "POST /rest/v1/rpc/report_game"},

        {"avatar_catalog", "GET /rest/v1/avatar_catalog?select=" + kCatalogCols + "&order=slot.asc,name.asc"},
        {"avatar_equipment", "GET /rest/v1/avatar_equipment?select=slot,item:avatar_catalog(" + kCatalogCols + ")&user_id=eq.{id}"},
        {"avatar_inventory", "GET /rest/v1/avatar_inventory?select=source,acquired_at,item:avatar_catalog(" + kCatalogCols +
                             ")&order=acquired_at.desc"},
        {"equip_item", "POST /rest/v1/rpc/equip_item"},
        {"unequip_slot", "POST /rest/v1/rpc/unequip_slot"},
        {"marketplace_items", "GET /rest/v1/marketplace_items?select=id,price_credits,is_listed,available_from,available_until,"
                              "item:avatar_catalog(" + kCatalogCols + ")&is_listed=eq.true&order=price_credits.asc"},
        {"purchase_item", "POST /rest/v1/rpc/purchase_item"},
        {"claim_daily_reward", "POST /rest/v1/rpc/claim_daily_reward"},
        {"transactions", "GET /rest/v1/marketplace_transactions?select=id,kind,amount,balance_after,marketplace_item_id,"
                         "reward_id,reason,created_at&order=created_at.desc"},
    };
}

}  // namespace

const std::map<std::string, std::string>& all_endpoints() {
    static const std::map<std::string, std::string> m = build();
    return m;
}

const std::string& endpoint(const std::string& key) { return all_endpoints().at(key); }

Route Route::of(std::string_view spec) {
    const auto sp = spec.find(' ');
    if (sp == std::string_view::npos) throw std::invalid_argument("bad endpoint spec");
    return Route{std::string(spec.substr(0, sp)), std::string(spec.substr(sp + 1))};
}

Route Route::with(std::string_view name, std::string_view value) const {
    const std::string token = "{" + std::string(name) + "}";
    Route r = *this;
    const std::string enc = util::url_encode(value);
    for (auto pos = r.path_and_query.find(token); pos != std::string::npos; pos = r.path_and_query.find(token, pos + enc.size())) {
        r.path_and_query.replace(pos, token.size(), enc);
    }
    return r;
}

Route Route::query(std::string_view key, std::string_view value) const {
    Route r = *this;
    r.path_and_query += (r.path_and_query.find('?') == std::string::npos ? "?" : "&");
    r.path_and_query += std::string(key) + "=" + util::url_encode(value);
    return r;
}

void Route::ensure_filled() const {
    if (path_and_query.find('{') != std::string::npos) throw std::invalid_argument("unfilled placeholder in " + path_and_query);
}

}  // namespace bloxa::api
