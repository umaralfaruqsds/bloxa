#pragma once
// Supabase Auth integration — same behaviour as desktop com.bloxa.authentication.AuthService.
#include <functional>
#include <memory>
#include <mutex>
#include <optional>
#include <string>
#include <vector>

#include "core/models/models.hpp"
#include "core/networking/supabase_client.hpp"

namespace bloxa {

/** Persists the serialized session. Android implementation encrypts with an Android Keystore AES key. */
class SessionStore {
public:
    virtual ~SessionStore() = default;
    virtual std::optional<std::string> load() = 0;
    virtual void save(const std::string& session_json) = 0;
    virtual void clear() = 0;
};

class MemorySessionStore : public SessionStore {
public:
    std::optional<std::string> load() override { return value_; }
    void save(const std::string& s) override { value_ = s; }
    void clear() override { value_.reset(); }
private:
    std::optional<std::string> value_;
};

class AuthService : public TokenProvider {
public:
    enum class SignUpOutcome { SignedIn, ConfirmationRequired };
    static constexpr long long kRefreshSkewSeconds = 60;

    AuthService(std::shared_ptr<SupabaseClient> client, std::shared_ptr<SessionStore> store);

    /** Client-side password policy (mirrors backend/supabase/config.toml): empty string when acceptable. */
    static std::string password_problem(const std::string& password);
    static constexpr std::size_t kPasswordMin = 10;

    bool restore();
    SignUpOutcome sign_up(const std::string& email, const std::string& password, const std::string& username,
                          const std::string& display_name);
    void sign_in(const std::string& email, const std::string& password);
    void request_password_reset(const std::string& email);
    void sign_out();

    std::optional<models::Session> session() const;
    std::optional<std::string> user_id() const;
    void add_listener(std::function<void(bool signed_in)> listener);

    // TokenProvider
    std::optional<std::string> access_token() override;
    bool refresh_after_rejection(const std::string& rejected_token) override;

    static bool expires_within(const models::Session& s, long long skew_seconds);

private:
    void refresh(const std::string& used_refresh_token);
    void adopt(models::Session s);
    void clear_session();
    void notify();

    std::shared_ptr<SupabaseClient> client_;
    std::shared_ptr<SessionStore> store_;
    mutable std::recursive_mutex mutex_;
    std::optional<models::Session> session_;
    std::vector<std::function<void(bool)>> listeners_;
};

}  // namespace bloxa
