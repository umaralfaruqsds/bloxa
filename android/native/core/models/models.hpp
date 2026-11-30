#pragma once
// Typed models matching shared/contracts/*.schema.json field-for-field (snake_case JSON names).
// Timestamps are kept as their exact ISO-8601 strings; nullable fields are std::optional.
#include <cstdint>
#include <optional>
#include <string>
#include <vector>

#include <nlohmann/json.hpp>

namespace bloxa::models {

using nlohmann::json;

// ---- helpers ---------------------------------------------------------------------------------
template <class T>
void get_opt(const json& j, const char* key, std::optional<T>& out) {
    auto it = j.find(key);
    if (it == j.end() || it->is_null()) out.reset();
    else out = it->template get<T>();
}
template <class T>
void put_opt(json& j, const char* key, const std::optional<T>& v) {
    if (v) j[key] = *v;
    else j[key] = nullptr;
}

// ---- enums (Unknown first so unexpected server values never crash) -----------------------------
enum class Theme { Unknown, System, Light, Dark };
NLOHMANN_JSON_SERIALIZE_ENUM(Theme, {{Theme::Unknown, nullptr}, {Theme::System, "system"}, {Theme::Light, "light"}, {Theme::Dark, "dark"}})

enum class AccountState { Unknown, Active, Suspended, Banned };
NLOHMANN_JSON_SERIALIZE_ENUM(AccountState, {{AccountState::Unknown, nullptr}, {AccountState::Active, "active"},
                                            {AccountState::Suspended, "suspended"}, {AccountState::Banned, "banned"}})

enum class GameStatus { Unknown, Draft, Pending, Published, Rejected, Removed };
NLOHMANN_JSON_SERIALIZE_ENUM(GameStatus, {{GameStatus::Unknown, nullptr}, {GameStatus::Draft, "draft"}, {GameStatus::Pending, "pending"},
                                          {GameStatus::Published, "published"}, {GameStatus::Rejected, "rejected"},
                                          {GameStatus::Removed, "removed"}})

enum class FriendStatus { Unknown, Pending, Accepted };
NLOHMANN_JSON_SERIALIZE_ENUM(FriendStatus, {{FriendStatus::Unknown, nullptr}, {FriendStatus::Pending, "pending"}, {FriendStatus::Accepted, "accepted"}})

enum class Direction { Unknown, Incoming, Outgoing, Mutual };
NLOHMANN_JSON_SERIALIZE_ENUM(Direction, {{Direction::Unknown, nullptr}, {Direction::Incoming, "incoming"}, {Direction::Outgoing, "outgoing"},
                                         {Direction::Mutual, "mutual"}})

enum class Slot { Unknown, Hat, Hair, Face, Shirt, Pants, Shoes, Accessory, Back };
NLOHMANN_JSON_SERIALIZE_ENUM(Slot, {{Slot::Unknown, nullptr}, {Slot::Hat, "hat"}, {Slot::Hair, "hair"}, {Slot::Face, "face"},
                                    {Slot::Shirt, "shirt"}, {Slot::Pants, "pants"}, {Slot::Shoes, "shoes"},
                                    {Slot::Accessory, "accessory"}, {Slot::Back, "back"}})
std::string slot_wire(Slot s);

enum class Rarity { Unknown, Common, Uncommon, Rare, Epic, Legendary };
NLOHMANN_JSON_SERIALIZE_ENUM(Rarity, {{Rarity::Unknown, nullptr}, {Rarity::Common, "common"}, {Rarity::Uncommon, "uncommon"},
                                      {Rarity::Rare, "rare"}, {Rarity::Epic, "epic"}, {Rarity::Legendary, "legendary"}})

enum class TransactionKind { Unknown, Reward, Purchase, Refund, Adjustment };
NLOHMANN_JSON_SERIALIZE_ENUM(TransactionKind, {{TransactionKind::Unknown, nullptr}, {TransactionKind::Reward, "reward"},
                                               {TransactionKind::Purchase, "purchase"}, {TransactionKind::Refund, "refund"},
                                               {TransactionKind::Adjustment, "adjustment"}})

// ---- profiles ----------------------------------------------------------------------------------
struct ProfileSummary {
    std::string id, username, display_name;
    std::optional<std::string> avatar_url;
    std::string created_at;
};
inline void from_json(const json& j, ProfileSummary& p) {
    j.at("id").get_to(p.id); j.at("username").get_to(p.username); j.at("display_name").get_to(p.display_name);
    get_opt(j, "avatar_url", p.avatar_url); j.at("created_at").get_to(p.created_at);
}
inline void to_json(json& j, const ProfileSummary& p) {
    j = json{{"id", p.id}, {"username", p.username}, {"display_name", p.display_name}, {"created_at", p.created_at}};
    put_opt(j, "avatar_url", p.avatar_url);
}

struct Profile {
    std::string id, username, display_name;
    std::optional<std::string> avatar_url, bio;
    std::string created_at, updated_at;
};
inline void from_json(const json& j, Profile& p) {
    j.at("id").get_to(p.id); j.at("username").get_to(p.username); j.at("display_name").get_to(p.display_name);
    get_opt(j, "avatar_url", p.avatar_url); get_opt(j, "bio", p.bio);
    j.at("created_at").get_to(p.created_at); j.at("updated_at").get_to(p.updated_at);
}
inline void to_json(json& j, const Profile& p) {
    j = json{{"id", p.id}, {"username", p.username}, {"display_name", p.display_name},
             {"created_at", p.created_at}, {"updated_at", p.updated_at}};
    put_opt(j, "avatar_url", p.avatar_url); put_opt(j, "bio", p.bio);
}

struct Settings {
    Theme theme = Theme::System;
    std::string language;
    bool allow_friend_requests = true, notify_friend_requests = true, notify_game_updates = true;
    std::string updated_at;
};
NLOHMANN_DEFINE_TYPE_NON_INTRUSIVE(Settings, theme, language, allow_friend_requests, notify_friend_requests, notify_game_updates, updated_at)

struct AccountStatus {
    AccountState state = AccountState::Active;
    std::optional<std::string> staff_role, suspended_until, reason;
};
inline void from_json(const json& j, AccountStatus& s) {
    j.at("state").get_to(s.state); get_opt(j, "staff_role", s.staff_role);
    get_opt(j, "suspended_until", s.suspended_until); get_opt(j, "reason", s.reason);
}
inline void to_json(json& j, const AccountStatus& s) {
    j = json{{"state", s.state}};
    put_opt(j, "staff_role", s.staff_role); put_opt(j, "suspended_until", s.suspended_until); put_opt(j, "reason", s.reason);
}

struct Wallet { int balance = 0; int lifetime_earned = 0; };
NLOHMANN_DEFINE_TYPE_NON_INTRUSIVE(Wallet, balance, lifetime_earned)

struct MyAccount { Profile profile; Settings settings; AccountStatus status; Wallet wallet; };
NLOHMANN_DEFINE_TYPE_NON_INTRUSIVE(MyAccount, profile, settings, status, wallet)

// ---- games ---------------------------------------------------------------------------------------
struct DeveloperRef { std::string username, display_name; };
NLOHMANN_DEFINE_TYPE_NON_INTRUSIVE(DeveloperRef, username, display_name)

struct Game {
    std::string id, developer_id, title, slug, description;
    std::optional<std::string> thumbnail_url;
    std::optional<int> category_id;
    GameStatus status = GameStatus::Unknown;
    std::optional<std::string> current_version_id;
    std::int64_t play_count = 0;
    int favorite_count = 0, rating_count = 0;
    std::optional<double> rating_avg;
    std::optional<std::string> published_at;
    std::string created_at, updated_at;
    std::optional<DeveloperRef> developer;
};
inline void from_json(const json& j, Game& g) {
    j.at("id").get_to(g.id); j.at("developer_id").get_to(g.developer_id); j.at("title").get_to(g.title);
    j.at("slug").get_to(g.slug); j.at("description").get_to(g.description); get_opt(j, "thumbnail_url", g.thumbnail_url);
    get_opt(j, "category_id", g.category_id); j.at("status").get_to(g.status); get_opt(j, "current_version_id", g.current_version_id);
    j.at("play_count").get_to(g.play_count); j.at("favorite_count").get_to(g.favorite_count); j.at("rating_count").get_to(g.rating_count);
    get_opt(j, "rating_avg", g.rating_avg); get_opt(j, "published_at", g.published_at);
    j.at("created_at").get_to(g.created_at); j.at("updated_at").get_to(g.updated_at); get_opt(j, "developer", g.developer);
}
inline void to_json(json& j, const Game& g) {
    j = json{{"id", g.id}, {"developer_id", g.developer_id}, {"title", g.title}, {"slug", g.slug}, {"description", g.description},
             {"status", g.status}, {"play_count", g.play_count}, {"favorite_count", g.favorite_count},
             {"rating_count", g.rating_count}, {"created_at", g.created_at}, {"updated_at", g.updated_at}};
    put_opt(j, "thumbnail_url", g.thumbnail_url); put_opt(j, "category_id", g.category_id);
    put_opt(j, "current_version_id", g.current_version_id); put_opt(j, "rating_avg", g.rating_avg);
    put_opt(j, "published_at", g.published_at); put_opt(j, "developer", g.developer);
}

struct Category { int id = 0; std::string slug, name; int sort_order = 0; };
NLOHMANN_DEFINE_TYPE_NON_INTRUSIVE(Category, id, slug, name, sort_order)

struct Review {
    std::string id, game_id, user_id;
    int rating = 0;
    std::string body, created_at, updated_at;
    std::optional<DeveloperRef> author;
};
inline void from_json(const json& j, Review& r) {
    j.at("id").get_to(r.id); j.at("game_id").get_to(r.game_id); j.at("user_id").get_to(r.user_id); j.at("rating").get_to(r.rating);
    j.at("body").get_to(r.body); j.at("created_at").get_to(r.created_at); j.at("updated_at").get_to(r.updated_at);
    get_opt(j, "author", r.author);
}
inline void to_json(json& j, const Review& r) {
    j = json{{"id", r.id}, {"game_id", r.game_id}, {"user_id", r.user_id}, {"rating", r.rating}, {"body", r.body},
             {"created_at", r.created_at}, {"updated_at", r.updated_at}};
    put_opt(j, "author", r.author);
}

struct PackageManifest {
    std::string format, format_version, runtime, entry_scene, title;
    std::optional<int> max_players;
    std::optional<std::vector<std::string>> assets;
};
inline void from_json(const json& j, PackageManifest& m) {
    j.at("format").get_to(m.format); j.at("format_version").get_to(m.format_version); j.at("runtime").get_to(m.runtime);
    j.at("entry_scene").get_to(m.entry_scene); j.at("title").get_to(m.title);
    get_opt(j, "max_players", m.max_players); get_opt(j, "assets", m.assets);
}
inline void to_json(json& j, const PackageManifest& m) {
    j = json{{"format", m.format}, {"format_version", m.format_version}, {"runtime", m.runtime},
             {"entry_scene", m.entry_scene}, {"title", m.title}};
    if (m.max_players) j["max_players"] = *m.max_players;
    if (m.assets) j["assets"] = *m.assets;
}

// ---- social ------------------------------------------------------------------------------------
struct FriendEntry {
    std::string id;
    FriendStatus status = FriendStatus::Unknown;
    Direction direction = Direction::Unknown;
    ProfileSummary user;
    std::string created_at;
};
NLOHMANN_DEFINE_TYPE_NON_INTRUSIVE(FriendEntry, id, status, direction, user, created_at)

struct Notification {
    std::string id, user_id, kind;
    json payload = json::object();
    std::optional<std::string> read_at;
    std::string created_at;
};
inline void from_json(const json& j, Notification& n) {
    j.at("id").get_to(n.id); j.at("user_id").get_to(n.user_id); j.at("kind").get_to(n.kind);
    n.payload = j.value("payload", json::object()); get_opt(j, "read_at", n.read_at); j.at("created_at").get_to(n.created_at);
}
inline void to_json(json& j, const Notification& n) {
    j = json{{"id", n.id}, {"user_id", n.user_id}, {"kind", n.kind}, {"payload", n.payload}, {"created_at", n.created_at}};
    put_opt(j, "read_at", n.read_at);
}

// ---- avatars & marketplace -----------------------------------------------------------------------
struct Appearance { std::string shape, primary, secondary; };
NLOHMANN_DEFINE_TYPE_NON_INTRUSIVE(Appearance, shape, primary, secondary)

struct CatalogItem {
    std::string id, slug, name;
    Slot slot = Slot::Unknown;
    Rarity rarity = Rarity::Unknown;
    Appearance appearance;
    bool is_default = false;
};
NLOHMANN_DEFINE_TYPE_NON_INTRUSIVE(CatalogItem, id, slug, name, slot, rarity, appearance, is_default)

struct EquipmentEntry { Slot slot = Slot::Unknown; CatalogItem item; };
NLOHMANN_DEFINE_TYPE_NON_INTRUSIVE(EquipmentEntry, slot, item)

struct InventoryEntry { std::string source, acquired_at; CatalogItem item; };
NLOHMANN_DEFINE_TYPE_NON_INTRUSIVE(InventoryEntry, source, acquired_at, item)

struct MarketplaceItem {
    std::string id;
    int price_credits = 0;
    bool is_listed = false;
    std::optional<std::string> available_from, available_until;
    CatalogItem item;
};
inline void from_json(const json& j, MarketplaceItem& m) {
    j.at("id").get_to(m.id); j.at("price_credits").get_to(m.price_credits); j.at("is_listed").get_to(m.is_listed);
    get_opt(j, "available_from", m.available_from); get_opt(j, "available_until", m.available_until); j.at("item").get_to(m.item);
}
inline void to_json(json& j, const MarketplaceItem& m) {
    j = json{{"id", m.id}, {"price_credits", m.price_credits}, {"is_listed", m.is_listed}, {"item", m.item}};
    put_opt(j, "available_from", m.available_from); put_opt(j, "available_until", m.available_until);
}

struct Transaction {
    std::int64_t id = 0;
    TransactionKind kind = TransactionKind::Unknown;
    int amount = 0, balance_after = 0;
    std::optional<std::string> marketplace_item_id, reward_id;
    std::string reason, created_at;
};
inline void from_json(const json& j, Transaction& t) {
    j.at("id").get_to(t.id); j.at("kind").get_to(t.kind); j.at("amount").get_to(t.amount); j.at("balance_after").get_to(t.balance_after);
    get_opt(j, "marketplace_item_id", t.marketplace_item_id); get_opt(j, "reward_id", t.reward_id);
    j.at("reason").get_to(t.reason); j.at("created_at").get_to(t.created_at);
}
inline void to_json(json& j, const Transaction& t) {
    j = json{{"id", t.id}, {"kind", t.kind}, {"amount", t.amount}, {"balance_after", t.balance_after},
             {"reason", t.reason}, {"created_at", t.created_at}};
    put_opt(j, "marketplace_item_id", t.marketplace_item_id); put_opt(j, "reward_id", t.reward_id);
}

struct CreditResult { Transaction transaction; int balance = 0; };
NLOHMANN_DEFINE_TYPE_NON_INTRUSIVE(CreditResult, transaction, balance)

// ---- auth ----------------------------------------------------------------------------------------
struct SessionUser { std::string id, email; std::optional<std::string> email_confirmed_at; };
inline void from_json(const json& j, SessionUser& u) {
    j.at("id").get_to(u.id); u.email = j.value("email", ""); get_opt(j, "email_confirmed_at", u.email_confirmed_at);
}
inline void to_json(json& j, const SessionUser& u) {
    j = json{{"id", u.id}, {"email", u.email}};
    put_opt(j, "email_confirmed_at", u.email_confirmed_at);
}

struct Session {
    std::string access_token, token_type;
    long long expires_in = 0, expires_at = 0;
    std::string refresh_token;
    SessionUser user;
};
inline void from_json(const json& j, Session& s) {
    j.at("access_token").get_to(s.access_token); s.token_type = j.value("token_type", "bearer");
    s.expires_in = j.value("expires_in", 0LL); s.expires_at = j.value("expires_at", 0LL);
    j.at("refresh_token").get_to(s.refresh_token); j.at("user").get_to(s.user);
}
inline void to_json(json& j, const Session& s) {
    j = json{{"access_token", s.access_token}, {"token_type", s.token_type}, {"expires_in", s.expires_in},
             {"expires_at", s.expires_at}, {"refresh_token", s.refresh_token}, {"user", s.user}};
}

}  // namespace bloxa::models
