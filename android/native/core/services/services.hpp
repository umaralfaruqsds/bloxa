#pragma once
// Domain services — same operations, endpoints and cache keys as the desktop services (com.bloxa.services.*).
#include <memory>
#include <optional>
#include <string>
#include <vector>

#include "core/authentication/auth_service.hpp"
#include "core/error_handling/error.hpp"
#include "core/models/models.hpp"
#include "core/networking/supabase_client.hpp"
#include "core/storage/cache_store.hpp"

namespace bloxa {

template <class T>
struct Loaded {
    T value;
    bool from_cache = false;
    std::string saved_at;
};

class ServiceContext {
public:
    ServiceContext(std::shared_ptr<SupabaseClient> client, std::shared_ptr<AuthService> auth, std::shared_ptr<CacheStore> cache);

    SupabaseClient& client() { return *client_; }
    AuthService& auth() { return *auth_; }
    CacheStore& cache() { return *cache_; }
    std::string require_user_id() const;

    /** Network-first; on NETWORK_ERROR falls back to the cached copy (flagged stale). */
    template <class T, class Fetch>
    Loaded<T> cached(const std::string& key, Fetch fetch) {
        try {
            nlohmann::json j = fetch();
            cache_->put(key, j);
            return Loaded<T>{j.template get<T>(), false, ""};
        } catch (const BloxaError& e) {
            if (e.is_offline()) {
                if (auto hit = cache_->get(key)) return Loaded<T>{hit->data.template get<T>(), true, hit->saved_at};
            }
            throw;
        }
    }

private:
    std::shared_ptr<SupabaseClient> client_;
    std::shared_ptr<AuthService> auth_;
    std::shared_ptr<CacheStore> cache_;
};

class ProfileService {
public:
    explicit ProfileService(ServiceContext& ctx) : ctx_(ctx) {}
    Loaded<models::MyAccount> my_account();
    models::Profile profile(const std::string& id);
    models::Profile update_profile(const nlohmann::json& changes);  // only contract fields are forwarded
    void update_settings(const nlohmann::json& changes);
private:
    ServiceContext& ctx_;
};

class GameService {
public:
    static constexpr int kPageSize = 24;
    enum class Sort { Popular, Newest, TopRated };
    struct Query { std::string search; std::optional<int> category_id; Sort sort = Sort::Popular; int offset = 0; };

    explicit GameService(ServiceContext& ctx) : ctx_(ctx) {}
    Loaded<std::vector<models::Category>> categories();
    Loaded<std::vector<models::Game>> home_feed();
    std::pair<std::vector<models::Game>, int> discover(const Query& q);
    models::Game game(const std::string& id);
    std::vector<models::Review> reviews(const std::string& game_id);
    void review(const std::string& game_id, int rating, const std::string& body);
    std::vector<std::string> favorite_ids();
    Loaded<std::vector<models::Game>> library();
    void set_favorite(const std::string& game_id, bool favorite);
    static api::Route discover_route(const Query& q);
    /** Approved version players get, or null (RLS exposes only approved versions of public games). */
    nlohmann::json current_version(const models::Game& g);
    /**
     * Short-lived signed download URL for the approved package of a published game (RLS decides access).
     * Returns {url, sha256, size, version}; the platform downloads and hands the bytes to the BLOXA player.
     */
    nlohmann::json package_url(const models::Game& g);
    void record_play(const std::string& game_id);
    /** Device-local "recently viewed" list, newest first (cache key "recent_games", same format as Desktop). */
    std::vector<models::Game> recently_viewed();
    void mark_viewed(const models::Game& g);
    static constexpr std::size_t kRecentLimit = 12;
private:
    ServiceContext& ctx_;
};

class SocialService {
public:
    explicit SocialService(ServiceContext& ctx) : ctx_(ctx) {}
    Loaded<std::vector<models::FriendEntry>> friends();
    models::FriendEntry send_request(const std::string& username);
    void respond(const std::string& friendship_id, bool accept);
    void remove_friend(const std::string& user_id);
    void block(const std::string& user_id);
    void unblock(const std::string& user_id);
    std::string report_user(const std::string& user_id, const std::string& reason, const std::string& details);
    std::string report_game(const std::string& game_id, const std::string& reason, const std::string& details);
    Loaded<std::vector<models::Notification>> notifications();
    int mark_all_read();
    nlohmann::json blocked();  // [{"blocked_id","created_at"}]
private:
    ServiceContext& ctx_;
};

class AvatarService {
public:
    explicit AvatarService(ServiceContext& ctx) : ctx_(ctx) {}
    Loaded<std::vector<models::EquipmentEntry>> my_equipment();
    std::vector<models::EquipmentEntry> equipment_of(const std::string& user_id);
    Loaded<std::vector<models::InventoryEntry>> inventory();
    void equip(const std::string& catalog_item_id);
    void unequip(models::Slot slot);
    Loaded<std::vector<models::MarketplaceItem>> store_items();
    /** idempotency_key must be stable for one purchase intent (reuse it when retrying). */
    models::CreditResult purchase(const std::string& marketplace_item_id, const std::string& idempotency_key);
    models::CreditResult claim_daily_reward();
    std::vector<models::Transaction> transactions();
private:
    ServiceContext& ctx_;
};

class DeveloperService {
public:
    explicit DeveloperService(ServiceContext& ctx) : ctx_(ctx) {}
    nlohmann::json state();  // {"profile": {...}|null, "permissions": {...}|null}
    void apply(const std::string& studio, const std::string& about, const std::string& website);
    std::vector<models::Game> my_games();
    nlohmann::json versions(const std::string& game_id);
    nlohmann::json stats(const std::string& game_id);  // last 30 days, newest first
    /**
     * BLOXA Studio upload: creates the game when game_id is empty, then uploads the .bloxa as the next free version
     * and submits it for moderator review. Returns {gameId, version}.
     */
    nlohmann::json publish_package(const std::string& game_id, const std::string& title, const std::string& description,
                                   const std::string& zip, const std::string& sha256, const nlohmann::json& manifest);
    /** Signed URL of the newest package of one of my games (any status), for editing in BLOXA Studio. */
    nlohmann::json latest_package_url(const std::string& game_id);
    static std::string next_free_version(const nlohmann::json& versions);
private:
    ServiceContext& ctx_;
};

}  // namespace bloxa
