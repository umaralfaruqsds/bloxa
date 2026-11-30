#pragma once
// The whole Android application logic behind ONE entry point used by the JNI bridge:
//   std::string App::dispatch(op, args_json)  ->  {"ok":true,"data":...} | {"ok":false,"error":{"code","message"}}
// Keeping the JNI surface to a single string-in/string-out call means the Java/Kotlin layer is pure UI.
// The dispatcher is unit-tested on desktop with a fake transport (android/tests/native_tests.cpp).
#include <memory>
#include <string>

#include "core/authentication/auth_service.hpp"
#include "core/networking/supabase_client.hpp"
#include "core/services/services.hpp"
#include "core/storage/cache_store.hpp"

namespace bloxa::app {

class App {
public:
    App(Config config, std::shared_ptr<HttpTransport> transport, std::shared_ptr<SessionStore> session_store,
        const std::string& data_dir);

    /** Thread-safe for concurrent calls from a background executor. Never throws. */
    std::string dispatch(const std::string& op, const std::string& args_json);

    AuthService& auth() { return *auth_; }

private:
    nlohmann::json handle(const std::string& op, const nlohmann::json& args);

    std::shared_ptr<SupabaseClient> client_;
    std::shared_ptr<AuthService> auth_;
    std::shared_ptr<CacheStore> cache_;
    std::unique_ptr<ServiceContext> ctx_;
    std::unique_ptr<ProfileService> profiles_;
    std::unique_ptr<GameService> games_;
    std::unique_ptr<SocialService> social_;
    std::unique_ptr<AvatarService> avatars_;
    std::unique_ptr<DeveloperService> developer_;
};

}  // namespace bloxa::app
