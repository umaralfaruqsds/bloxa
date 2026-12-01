// BLOXA native core tests — run on desktop (CTest). They load the SAME shared contract files as the
// desktop Java tests: fixtures, error cases, endpoint list and the avatar golden test.
#include <cstdio>
#include <deque>
#include <filesystem>
#include <fstream>
#include <functional>
#include <iostream>
#include <sstream>
#include <string>
#include <vector>

#include "core/error_handling/error_mapper.hpp"
#include "core/models/models.hpp"
#include "core/networking/endpoints.hpp"
#include "core/networking/supabase_client.hpp"
#include "core/authentication/auth_service.hpp"
#include "core/storage/cache_store.hpp"
#include "core/util/encoding.hpp"
#include "features/app/app_facade.hpp"
#include "features/avatar/avatar_renderer.hpp"

using nlohmann::json;
namespace fs = std::filesystem;

// ------------------------------------------------------------------ tiny test harness
static int g_failures = 0, g_checks = 0;
static std::string g_current;
#define CHECK(cond)                                                                                         \
    do {                                                                                                    \
        ++g_checks;                                                                                         \
        if (!(cond)) {                                                                                      \
            ++g_failures;                                                                                   \
            std::cerr << "  FAIL [" << g_current << "] " << __FILE__ << ":" << __LINE__ << ": " #cond "\n"; \
        }                                                                                                   \
    } while (0)
#define CHECK_EQ(a, b)                                                                                          \
    do {                                                                                                        \
        ++g_checks;                                                                                             \
        auto _va = (a); auto _vb = (b);                                                                         \
        if (!(_va == _vb)) {                                                                                    \
            ++g_failures;                                                                                       \
            std::cerr << "  FAIL [" << g_current << "] " << __FILE__ << ":" << __LINE__ << ": " #a " == " #b    \
                      << "\n     got: " << _va << "\n    want: " << _vb << "\n";                                \
        }                                                                                                       \
    } while (0)

struct TestCase { const char* name; std::function<void()> fn; };
static std::vector<TestCase>& registry() { static std::vector<TestCase> r; return r; }
struct Reg { Reg(const char* n, std::function<void()> f) { registry().push_back({n, std::move(f)}); } };
#define TEST(name) static void name(); static Reg reg_##name(#name, name); static void name()

static json load(const std::string& rel) {
    std::ifstream in(fs::path(BLOXA_CONTRACTS_DIR) / rel, std::ios::binary);
    if (!in) throw std::runtime_error("missing contract file " + rel);
    std::stringstream ss;
    ss << in.rdbuf();
    return json::parse(ss.str());
}

template <class Fn>
static std::string error_code_of(Fn fn) {
    try { fn(); } catch (const bloxa::BloxaError& e) { return e.code(); }
    return "<no error>";
}

// ------------------------------------------------------------------ fake transport
struct FakeTransport : bloxa::HttpTransport {
    std::deque<bloxa::HttpResponse> script;
    std::vector<bloxa::HttpRequest> requests;
    FakeTransport& reply(int status, std::string body, std::map<std::string, std::string> headers = {}) {
        bloxa::HttpResponse r; r.status = status; r.body = std::move(body); r.headers = std::move(headers);
        script.push_back(r); return *this;
    }
    FakeTransport& fail() { bloxa::HttpResponse r; r.transport_error = true; script.push_back(r); return *this; }
    bloxa::HttpResponse send(const bloxa::HttpRequest& req) override {
        requests.push_back(req);
        if (script.empty()) throw std::runtime_error("unexpected request " + req.method + " " + req.url);
        auto r = script.front(); script.pop_front(); return r;
    }
};

static const bloxa::Config kConfig{"https://example.supabase.co", "sb_publishable_test_key"};

static std::string session_json(const std::string& access, const std::string& refresh, long long expires_at) {
    return json{{"access_token", access}, {"token_type", "bearer"}, {"expires_in", 3600}, {"expires_at", expires_at},
                {"refresh_token", refresh}, {"user", {{"id", "7d3f6a52-1c8e-4b1a-9a57-2f0f3c9b8e11"}, {"email", "a@b.co"}}}}.dump();
}

static std::string header(const bloxa::HttpRequest& r, const std::string& k) {
    auto it = r.headers.find(k);
    return it == r.headers.end() ? "" : it->second;
}

// ------------------------------------------------------------------ contract fixtures
template <class T>
static json round_trip(const json& data, bool array) {
    if (array) return json(data.get<std::vector<T>>());
    return json(data.get<T>());
}

static void assert_fields_preserved(const json& expected, const json& actual, const std::string& where) {
    if (expected.is_array()) {
        for (size_t i = 0; i < expected.size(); ++i) assert_fields_preserved(expected[i], actual[i], where + "[" + std::to_string(i) + "]");
    } else if (expected.is_object()) {
        for (auto it = expected.begin(); it != expected.end(); ++it) {
            if (it.key() == "role") continue;  // not part of the session contract
            if (!actual.contains(it.key())) {
                ++g_failures;
                std::cerr << "  FAIL field '" << it.key() << "' lost at " << where << "\n";
                continue;
            }
            ++g_checks;
            assert_fields_preserved(it.value(), actual[it.key()], where + "." + it.key());
        }
    } else {
        ++g_checks;
        bool equal = expected == actual || (expected.is_number() && actual.is_number() &&
                                            expected.get<double>() == actual.get<double>());
        if (!equal) {
            ++g_failures;
            std::cerr << "  FAIL value changed at " << where << ": " << expected << " -> " << actual << "\n";
        }
    }
}

TEST(every_fixture_round_trips_through_cpp_models) {
    using namespace bloxa::models;
    const json index = load("fixtures/index.json");
    for (const auto& m : index["models"]) {
        const std::string schema = m["schema"], file = m["file"];
        const bool array = m["array"];
        const json data = load("fixtures/" + file);
        json out;
        if (schema == "profiles/profile.schema.json") out = round_trip<Profile>(data, array);
        else if (schema == "profiles/my-account.schema.json") out = round_trip<MyAccount>(data, array);
        else if (schema == "games/game.schema.json") out = round_trip<Game>(data, array);
        else if (schema == "social/friend-entry.schema.json") out = round_trip<FriendEntry>(data, array);
        else if (schema == "notifications/notification.schema.json") out = round_trip<Notification>(data, array);
        else if (schema == "avatars/equipment-entry.schema.json") out = round_trip<EquipmentEntry>(data, array);
        else if (schema == "marketplace/marketplace-item.schema.json") out = round_trip<MarketplaceItem>(data, array);
        else if (schema == "marketplace/purchase-result.schema.json") out = round_trip<CreditResult>(data, array);
        else if (schema == "auth/session.schema.json") out = round_trip<Session>(data, array);
        else if (schema == "games/game-package-manifest.schema.json") out = round_trip<PackageManifest>(data, array);
        else { ++g_failures; std::cerr << "  FAIL no C++ model for " << schema << "\n"; continue; }
        assert_fields_preserved(data, out, file);
    }
    auto games = load("fixtures/models/games_list.json").get<std::vector<Game>>();
    CHECK(games[0].status == GameStatus::Published);
    CHECK(games[0].rating_avg && *games[0].rating_avg == 4.52);
    CHECK(!games[1].rating_avg && !games[1].developer);
    auto acc = load("fixtures/models/my_account.json").get<MyAccount>();
    CHECK(acc.settings.theme == Theme::Dark);
    CHECK_EQ(acc.wallet.balance, 90);
}

TEST(shared_error_cases) {
    const auto& m = bloxa::ErrorMapper::shared();
    for (const auto& c : load("fixtures/errors/error_cases.json")["cases"]) {
        g_current = c["name"].get<std::string>();
        bloxa::BloxaError e = c.value("transport_error", false)
            ? m.transport_failure()
            : m.from_response(c["http_status"].get<int>(),
                              c["body"].is_null() ? std::nullopt
                              : c["body"].is_string() ? std::optional<std::string>(c["body"].get<std::string>())
                                                      : std::optional<std::string>(c["body"].dump()));
        CHECK_EQ(e.code(), c["expected"]["error"]["code"].get<std::string>());
        CHECK_EQ(e.message(), c["expected"]["error"]["message"].get<std::string>());
    }
}

TEST(endpoints_match_shared_contract) {
    const json q = load("common/queries.json");
    size_t count = 0;
    for (const char* section : {"auth", "rest"}) {
        for (auto it = q[section].begin(); it != q[section].end(); ++it, ++count) {
            g_current = it.key();
            CHECK_EQ(bloxa::api::endpoint(it.key()), it.value().get<std::string>());
        }
    }
    CHECK_EQ(bloxa::api::all_endpoints().size(), count);
    auto r = bloxa::api::Route::named("profile_by_username").with("username", "a b&c");
    const std::string want = "username=ilike.a+b%26c";  // same expectation as the desktop contract test
    CHECK(r.path_and_query.size() >= want.size() && r.path_and_query.compare(r.path_and_query.size() - want.size(), want.size(), want) == 0);
}

TEST(avatar_render_golden) {
    const json golden = load("avatars/avatar-render-spec.json")["golden_test"];
    auto eq = load(golden["fixture"].get<std::string>()).get<std::vector<bloxa::models::EquipmentEntry>>();
    auto r = bloxa::avatar::render(eq);
    CHECK_EQ(r.commands.size(), golden["expected_command_count"].get<size_t>());
    for (auto [cmd, exp] : {std::pair{r.commands.front(), golden["expected_first"]}, std::pair{r.commands.back(), golden["expected_last"]}}) {
        CHECK_EQ(cmd.fill, exp["fill"].get<std::string>());
        CHECK_EQ(cmd.x, exp["x"].get<double>());
        CHECK_EQ(cmd.y, exp["y"].get<double>());
        CHECK_EQ(cmd.w, exp["w"].get<double>());
        CHECK_EQ(cmd.h, exp["h"].get<double>());
    }
}

// ------------------------------------------------------------------ networking & auth
TEST(publishable_key_always_and_bearer_only_when_signed_in) {
    auto t = std::make_shared<FakeTransport>();
    long long future = bloxa::util::now_epoch_seconds() + 3600;
    t->reply(200, "[]").reply(200, session_json("tok1", "ref1", future)).reply(200, "[]");
    auto client = std::make_shared<bloxa::SupabaseClient>(kConfig, t);
    bloxa::AuthService auth(client, std::make_shared<bloxa::MemorySessionStore>());
    client->call(bloxa::api::Route::named("categories"));
    CHECK_EQ(header(t->requests[0], "apikey"), std::string("sb_publishable_test_key"));
    CHECK_EQ(header(t->requests[0], "Authorization"), std::string(""));
    auth.sign_in("a@b.co", "pw-123456789");
    CHECK_EQ(header(t->requests[1], "Authorization"), std::string(""));
    client->call(bloxa::api::Route::named("categories"));
    CHECK_EQ(header(t->requests[2], "Authorization"), std::string("Bearer tok1"));
}

TEST(expired_token_refreshed_once_and_retried) {
    auto t = std::make_shared<FakeTransport>();
    long long future = bloxa::util::now_epoch_seconds() + 3600;
    t->reply(200, session_json("old", "ref-old", future))
        .reply(401, R"({"code":"PGRST301","message":"JWT expired"})")
        .reply(200, session_json("new", "ref-new", future))
        .reply(200, R"({"ok":true})");
    auto store = std::make_shared<bloxa::MemorySessionStore>();
    auto client = std::make_shared<bloxa::SupabaseClient>(kConfig, t);
    bloxa::AuthService auth(client, store);
    auth.sign_in("a@b.co", "pw-123456789");
    client->call(bloxa::api::Route::named("my_account"), json::object());
    CHECK_EQ(header(t->requests[1], "Authorization"), std::string("Bearer old"));
    CHECK(t->requests[2].url.find("grant_type=refresh_token") != std::string::npos);
    CHECK_EQ(header(t->requests[3], "Authorization"), std::string("Bearer new"));
    CHECK_EQ(json::parse(*store->load())["refresh_token"].get<std::string>(), std::string("ref-new"));
}

TEST(rejected_refresh_signs_out_and_offline_refresh_keeps_session) {
    long long soon = bloxa::util::now_epoch_seconds() + 10;
    {
        auto t = std::make_shared<FakeTransport>();
        t->reply(200, session_json("a", "r", soon)).reply(400, R"({"code":400,"error_code":"refresh_token_already_used","msg":""})");
        auto store = std::make_shared<bloxa::MemorySessionStore>();
        auto client = std::make_shared<bloxa::SupabaseClient>(kConfig, t);
        bloxa::AuthService auth(client, store);
        std::vector<bool> events;
        auth.add_listener([&](bool s) { events.push_back(s); });
        auth.sign_in("a@b.co", "pw-123456789");
        CHECK(!auth.access_token());
        CHECK(!store->load());
        CHECK(events == std::vector<bool>({true, false}));
    }
    {
        auto t = std::make_shared<FakeTransport>();
        t->reply(200, session_json("a", "r", soon)).fail();
        auto client = std::make_shared<bloxa::SupabaseClient>(kConfig, t);
        bloxa::AuthService auth(client, std::make_shared<bloxa::MemorySessionStore>());
        auth.sign_in("a@b.co", "pw-123456789");
        CHECK_EQ(auth.access_token().value_or(""), std::string("a"));
    }
}

TEST(get_retried_once_on_server_error_post_not) {
    auto t = std::make_shared<FakeTransport>();
    t->reply(503, "").reply(200, "[]").reply(503, "");
    bloxa::SupabaseClient client(kConfig, t);
    client.call(bloxa::api::Route::named("categories"));
    CHECK_EQ(t->requests.size(), size_t(2));
    CHECK_EQ(error_code_of([&] { client.call(bloxa::api::Route::named("purchase_item"), json::object()); }), std::string("SERVER_ERROR"));
    CHECK_EQ(t->requests.size(), size_t(3));
    auto t2 = std::make_shared<FakeTransport>();
    t2->fail().fail();
    bloxa::SupabaseClient c2(kConfig, t2);
    CHECK_EQ(error_code_of([&] { c2.call(bloxa::api::Route::named("categories")); }), std::string("NETWORK_ERROR"));
}

TEST(sign_up_checks_username_and_sends_contract_body) {
    auto t = std::make_shared<FakeTransport>();
    t->reply(200, "false");
    auto client = std::make_shared<bloxa::SupabaseClient>(kConfig, t);
    bloxa::AuthService auth(client, std::make_shared<bloxa::MemorySessionStore>());
    CHECK_EQ(error_code_of([&] { auth.sign_up("a@b.co", "Long-password-1", "Taken_Name", "X"); }), std::string("USERNAME_TAKEN"));
    t->reply(200, "true").reply(200, R"({"id":"x","email":"a@b.co"})");
    CHECK(auth.sign_up("a@b.co", "Long-password-1", "Fresh_Name", "Fresh") == bloxa::AuthService::SignUpOutcome::ConfirmationRequired);
    CHECK_EQ(json::parse(*t->requests[2].body),
             json::parse(R"({"email":"a@b.co","password":"Long-password-1","data":{"username":"Fresh_Name","display_name":"Fresh"}})"));
}

TEST(secret_keys_rejected) {
    auto bad = [](bloxa::Config c) { try { c.validate(); return false; } catch (const std::invalid_argument&) { return true; } };
    CHECK(bad({"https://x.supabase.co", "sb_secret_abc"}));
    CHECK(bad({"http://x.supabase.co", "sb_publishable_x"}));
    // {"role":"service_role"} base64url
    CHECK(bad({"https://x.supabase.co", "eyJhbGciOiJIUzI1NiJ9.eyJyb2xlIjoic2VydmljZV9yb2xlIn0.sig"}));
    CHECK(!bad(kConfig));
}

TEST(cache_is_per_user_atomic_and_survives_corruption) {
    fs::path root = fs::temp_directory_path() / ("bloxa-cache-test-" + bloxa::util::uuid_v4());
    bloxa::CacheStore cache(root);
    const std::string alice = "7d3f6a52-1c8e-4b1a-9a57-2f0f3c9b8e11", bob = "c2b8e4f0-5a6d-4e3b-8f21-9d7c6b5a4e32";
    cache.switch_user(alice);
    cache.put("friends", json::array({"x", "y"}));
    CHECK(cache.get("friends") && cache.get("friends")->data == json::array({"x", "y"}));
    cache.put("friends", json::array({"z"}));
    CHECK(cache.get("friends")->data == json::array({"z"}));
    cache.switch_user(bob);
    CHECK(!cache.get("friends"));
    cache.switch_user(alice);
    { std::ofstream(root / alice / "friends.json") << "{not json"; }
    CHECK(!cache.get("friends"));
    bool threw = false;
    try { cache.put("../escape", 1); } catch (const std::invalid_argument&) { threw = true; }
    CHECK(threw);
    cache.clear_user();
    CHECK(!fs::exists(root / alice));
    fs::remove_all(root);
}

// ------------------------------------------------------------------ app facade (what JNI calls)
TEST(app_dispatch_envelopes_and_offline_fallback) {
    auto t = std::make_shared<FakeTransport>();
    fs::path dir = fs::temp_directory_path() / ("bloxa-app-test-" + bloxa::util::uuid_v4());
    long long future = bloxa::util::now_epoch_seconds() + 3600;
    bloxa::app::App app(kConfig, t, std::make_shared<bloxa::MemorySessionStore>(), dir.string());

    json r = json::parse(app.dispatch("nope.op", "{}"));
    CHECK(!r["ok"].get<bool>());
    CHECK_EQ(r["error"]["code"].get<std::string>(), std::string("VALIDATION_FAILED"));

    t->reply(400, R"({"code":400,"error_code":"invalid_credentials","msg":"Invalid login credentials"})");
    r = json::parse(app.dispatch("auth.sign_in", R"({"email":"a@b.co","password":"wrong"})"));
    CHECK_EQ(r["error"]["code"].get<std::string>(), std::string("INVALID_CREDENTIALS"));

    t->reply(200, session_json("tok", "ref", future));
    r = json::parse(app.dispatch("auth.sign_in", R"({"email":"a@b.co","password":"right-password"})"));
    CHECK(r["ok"].get<bool>());

    // Online: store items come back fresh and get cached ...
    const json items = load("fixtures/models/marketplace_items.json");
    t->reply(200, items.dump());
    r = json::parse(app.dispatch("store.items", "{}"));
    CHECK(r["ok"].get<bool>() && !r["data"]["from_cache"].get<bool>());
    CHECK_EQ(r["data"]["value"].size(), items.size());
    // ... offline: the cached copy is served and flagged.
    t->fail().fail();
    r = json::parse(app.dispatch("store.items", "{}"));
    CHECK(r["ok"].get<bool>() && r["data"]["from_cache"].get<bool>());

    // Purchase sends the contract body with the caller's idempotency key.
    t->reply(200, load("fixtures/models/purchase_result.json").dump());
    r = json::parse(app.dispatch("store.purchase", R"({"marketplace_item_id":"2c3d4e5f-6071-4829-93a4-b5c6d7e8f901","idempotency_key":"k-1"})"));
    CHECK_EQ(r["data"]["balance"].get<int>(), 90);
    CHECK_EQ(json::parse(*t->requests.back().body)["p_idempotency_key"].get<std::string>(), std::string("purchase:k-1"));

    // Avatar render through the facade (explicit equipment, no network).
    r = json::parse(app.dispatch("avatar.render", json{{"equipment", load("fixtures/models/avatar_equipment.json")}}.dump()));
    CHECK_EQ(r["data"]["commands"].size(), size_t(13));
    fs::remove_all(dir);
}

TEST(password_policy_matches_desktop_and_server_config) {
    using bloxa::AuthService;
    CHECK(!AuthService::password_problem("Short1").empty());
    CHECK(!AuthService::password_problem("alllowercase123").empty());
    CHECK(!AuthService::password_problem("NoDigitsHereAtAll").empty());
    CHECK(AuthService::password_problem("Long-password-1").empty());
    auto r = json::parse(bloxa::app::App(kConfig, std::make_shared<FakeTransport>(), std::make_shared<bloxa::MemorySessionStore>(),
                                         (fs::temp_directory_path() / "bloxa_pw_test").string())
                             .dispatch("auth.check_password", R"({"password":"weak"})"));
    CHECK(r["ok"].get<bool>());
    CHECK(!r["data"]["ok"].get<bool>());
}

TEST(viewing_a_game_records_it_in_recently_viewed_newest_first) {
    auto t = std::make_shared<FakeTransport>();
    fs::path dir = fs::temp_directory_path() / ("bloxa-recent-test-" + bloxa::util::uuid_v4());
    bloxa::app::App app(kConfig, t, std::make_shared<bloxa::MemorySessionStore>(), dir.string());
    auto game = [](const char* id, const char* title) {
        return std::string(R"([{"id":")") + id + R"(","developer_id":"d","title":")" + title +
               R"(","slug":"s","description":"","status":"published","play_count":0,"favorite_count":0,"rating_count":0,"created_at":"x","updated_at":"x"}])";
    };
    t->reply(200, "[]").reply(200, game("g1", "First"));
    CHECK(json::parse(app.dispatch("games.get", R"({"id":"g1"})"))["ok"].get<bool>());
    t->reply(200, "[]").reply(200, game("g2", "Second"));
    CHECK(json::parse(app.dispatch("games.get", R"({"id":"g2"})"))["ok"].get<bool>());
    t->reply(200, "[]").reply(200, game("g1", "First"));
    CHECK(json::parse(app.dispatch("games.get", R"({"id":"g1"})"))["ok"].get<bool>());
    json r = json::parse(app.dispatch("games.recent", "{}"));
    CHECK(r["ok"].get<bool>());
    CHECK_EQ(r["data"].size(), std::size_t(2));
    CHECK_EQ(r["data"][0]["id"].get<std::string>(), std::string("g1"));
    CHECK_EQ(r["data"][1]["id"].get<std::string>(), std::string("g2"));
    fs::remove_all(dir);
}

TEST(studio_upload_creates_game_uploads_binary_and_submits) {
    auto t = std::make_shared<FakeTransport>();
    fs::path dir = fs::temp_directory_path() / ("bloxa-studio-test-" + bloxa::util::uuid_v4());
    bloxa::app::App app(kConfig, t, std::make_shared<bloxa::MemorySessionStore>(), dir.string());
    long long future = bloxa::util::now_epoch_seconds() + 3600;
    t->reply(200, session_json("tok1", "ref1", future));
    CHECK(json::parse(app.dispatch("auth.sign_in", R"({"email":"a@b.co","password":"pw-123456789"})"))["ok"].get<bool>());
    const std::string gid = "11111111-2222-3333-4444-555555555555";
    t->reply(201, json::array({{{"id", gid}}}).dump())          // create game
        .reply(200, "[]")                                         // versions
        .reply(201, R"([{"id":"aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee"}])")  // create version
        .reply(200, R"({"Key":"game-packages/x"})")              // storage upload
        .reply(200, R"({"id":"p1","status":"pending"})");         // submit
    const size_t before = t->requests.size();
    json args{{"title", "Tes Studio"}, {"description", "Halo"}, {"package_b64", "UEsDBAD_"},
              {"sha256", std::string(64, 'a')}, {"manifest", {{"format", "bloxa-package"}, {"title", "Tes Studio"}}}};
    json r = json::parse(app.dispatch("dev.publish_package", args.dump()));
    CHECK(r["ok"].get<bool>());
    CHECK_EQ(r["data"]["gameId"].get<std::string>(), gid);
    CHECK_EQ(r["data"]["version"].get<std::string>(), std::string("1.0.0"));
    const auto& reqs = t->requests;
    CHECK_EQ(reqs.size() - before, std::size_t(5));
    CHECK_EQ(reqs[before].method + " " + reqs[before].url.substr(reqs[before].url.find("/rest")), std::string("POST /rest/v1/games"));
    const auto& up = reqs[before + 3];
    CHECK_EQ(up.url, std::string("https://example.supabase.co/storage/v1/object/game-packages/") + gid + "/v1.0.0.bloxa");
    CHECK_EQ(header(up, "Content-Type"), std::string("application/zip"));
    CHECK_EQ(header(up, "Authorization"), std::string("Bearer tok1"));
    CHECK(up.body && *up.body == std::string("PK\x03\x04\x00\xff", 6)); // binary-safe, NUL byte included
    json submit = json::parse(*reqs[before + 4].body);
    CHECK_EQ(submit["p_package_path"].get<std::string>(), gid + "/v1.0.0.bloxa");
    // scripts in the manifest are refused before anything is sent
    json bad = args; bad["manifest"]["scripts"] = json::array({"x.lua"});
    CHECK_EQ(json::parse(app.dispatch("dev.publish_package", bad.dump()))["error"]["code"].get<std::string>(), std::string("INVALID_PACKAGE"));
    CHECK_EQ(bloxa::DeveloperService::next_free_version(json::array({{{"version_label", "1.0.0"}}, {{"version_label", "1.2.3"}}, {{"version_label", "x"}}})),
             std::string("1.2.4"));
    fs::remove_all(dir);
}

int main() {
    for (auto& t : registry()) {
        g_current = t.name;
        const int before = g_failures;
        try {
            t.fn();
        } catch (const std::exception& e) {
            ++g_failures;
            std::cerr << "  FAIL [" << t.name << "] threw: " << e.what() << "\n";
        }
        std::cout << (g_failures == before ? "PASS  " : "FAIL  ") << t.name << "\n";
    }
    std::cout << "\n" << registry().size() << " tests, " << g_checks << " checks, " << g_failures << " failures\n";
    return g_failures == 0 ? 0 : 1;
}
