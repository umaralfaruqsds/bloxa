#include "core/authentication/auth_service.hpp"

#include <cctype>
#include <regex>

#include "core/error_handling/error_mapper.hpp"
#include "core/util/encoding.hpp"

namespace bloxa {

using nlohmann::json;

namespace {
const std::regex kUsername("^[A-Za-z0-9_]{3,20}$");
const std::regex kEmail("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

std::string trim(const std::string& s) {
    const auto a = s.find_first_not_of(" \t\r\n");
    if (a == std::string::npos) return "";
    const auto b = s.find_last_not_of(" \t\r\n");
    return s.substr(a, b - a + 1);
}

void validate_credentials(const std::string& email, const std::string& password) {
    if (!std::regex_match(trim(email), kEmail)) throw BloxaError("VALIDATION_FAILED", "Please enter a valid email address.");
    if (password.empty()) throw BloxaError("VALIDATION_FAILED", "Please enter your password.");
}
}  // namespace

AuthService::AuthService(std::shared_ptr<SupabaseClient> client, std::shared_ptr<SessionStore> store)
    : client_(std::move(client)), store_(std::move(store)) {
    client_->set_token_provider(this);
}

bool AuthService::expires_within(const models::Session& s, long long skew) {
    const long long exp = s.expires_at > 0 ? s.expires_at : util::now_epoch_seconds() + s.expires_in;
    return util::now_epoch_seconds() + skew >= exp;
}

std::optional<models::Session> AuthService::session() const {
    std::lock_guard<std::recursive_mutex> lock(mutex_);
    return session_;
}

std::optional<std::string> AuthService::user_id() const {
    std::lock_guard<std::recursive_mutex> lock(mutex_);
    if (!session_) return std::nullopt;
    return session_->user.id;
}

void AuthService::add_listener(std::function<void(bool)> l) {
    std::lock_guard<std::recursive_mutex> lock(mutex_);
    listeners_.push_back(std::move(l));
}

bool AuthService::restore() {
    auto stored = store_->load();
    if (!stored) return false;
    json j = json::parse(*stored, nullptr, false);
    if (j.is_discarded()) { store_->clear(); return false; }
    try {
        std::lock_guard<std::recursive_mutex> lock(mutex_);
        session_ = j.get<models::Session>();
    } catch (...) {
        store_->clear();
        return false;
    }
    auto s = session();
    if (expires_within(*s, kRefreshSkewSeconds)) {
        try {
            refresh(s->refresh_token);
        } catch (const BloxaError& e) {
            if (e.is_offline()) return true;
            return false;
        }
    }
    notify();
    return session().has_value();
}

AuthService::SignUpOutcome AuthService::sign_up(const std::string& email, const std::string& password,
                                                const std::string& username, const std::string& display_name) {
    validate_credentials(email, password);
    if (auto problem = password_problem(password); !problem.empty()) throw BloxaError("VALIDATION_FAILED", problem);
    if (!std::regex_match(username, kUsername)) {
        throw BloxaError("VALIDATION_FAILED", "Usernames are 3-20 letters, numbers or underscores.");
    }
    std::string dn = trim(display_name).empty() ? username : trim(display_name);
    if (dn.size() > 32) throw BloxaError("VALIDATION_FAILED", "Display names are at most 32 characters.");
    json available = client_->call(api::Route::named("username_available"), json{{"p_username", username}});
    if (!available.is_boolean() || !available.get<bool>()) {
        throw BloxaError("USERNAME_TAKEN", ErrorMapper::shared().default_message("USERNAME_TAKEN"));
    }
    json resp = client_->call(api::Route::named("sign_up"),
                              json{{"email", trim(email)}, {"password", password},
                                   {"data", {{"username", username}, {"display_name", dn}}}});
    if (resp.is_object() && resp.contains("access_token") && !resp["access_token"].is_null()) {
        adopt(resp.get<models::Session>());
        return SignUpOutcome::SignedIn;
    }
    return SignUpOutcome::ConfirmationRequired;
}

void AuthService::sign_in(const std::string& email, const std::string& password) {
    validate_credentials(email, password);
    json resp = client_->call(api::Route::named("sign_in"), json{{"email", trim(email)}, {"password", password}});
    adopt(resp.get<models::Session>());
}

void AuthService::request_password_reset(const std::string& email) {
    client_->call(api::Route::named("recover"), json{{"email", trim(email)}});
}

void AuthService::sign_out() {
    if (session()) {
        try {
            client_->call(api::Route::named("sign_out"));
        } catch (const BloxaError&) {
            // offline or token already invalid: local sign-out still proceeds
        }
    }
    clear_session();
}

std::optional<std::string> AuthService::access_token() {
    auto s = session();
    if (!s) return std::nullopt;
    if (expires_within(*s, kRefreshSkewSeconds)) {
        try {
            refresh(s->refresh_token);
        } catch (const BloxaError& e) {
            if (!e.is_offline()) return std::nullopt;
        }
        s = session();
    }
    if (!s) return std::nullopt;
    return s->access_token;
}

bool AuthService::refresh_after_rejection(const std::string& rejected) {
    auto s = session();
    if (!s) return false;
    if (s->access_token != rejected) return true;  // already refreshed by another caller
    try {
        refresh(s->refresh_token);
        return session().has_value();
    } catch (const BloxaError&) {
        return false;
    }
}

void AuthService::refresh(const std::string& used_refresh_token) {
    std::lock_guard<std::recursive_mutex> lock(mutex_);  // single-flight
    if (!session_) throw BloxaError("UNAUTHORIZED", ErrorMapper::shared().default_message("UNAUTHORIZED"));
    if (session_->refresh_token != used_refresh_token) return;  // rotated meanwhile
    try {
        json resp = client_->call(api::Route::named("refresh"), json{{"refresh_token", session_->refresh_token}});
        adopt(resp.get<models::Session>());
    } catch (const BloxaError& e) {
        if (!e.is_offline() && !e.is_retryable()) clear_session();
        throw;
    }
}

void AuthService::adopt(models::Session s) {
    if (s.access_token.empty() || s.refresh_token.empty() || s.user.id.empty()) {
        throw BloxaError("AUTH_ERROR", ErrorMapper::shared().default_message("AUTH_ERROR"));
    }
    if (s.expires_at <= 0) s.expires_at = util::now_epoch_seconds() + s.expires_in;
    {
        std::lock_guard<std::recursive_mutex> lock(mutex_);
        store_->save(json(s).dump());  // persist the rotated refresh token before publishing it
        session_ = std::move(s);
    }
    notify();
}

void AuthService::clear_session() {
    {
        std::lock_guard<std::recursive_mutex> lock(mutex_);
        session_.reset();
        store_->clear();
    }
    notify();
}

void AuthService::notify() {
    std::vector<std::function<void(bool)>> copy;
    bool signed_in;
    {
        std::lock_guard<std::recursive_mutex> lock(mutex_);
        copy = listeners_;
        signed_in = session_.has_value();
    }
    for (auto& l : copy) l(signed_in);
}

}  // namespace bloxa

namespace bloxa {

std::string AuthService::password_problem(const std::string& password) {
    if (password.size() < kPasswordMin) return "Passwords need at least 10 characters.";
    bool lower = false, upper = false, digit = false;
    for (unsigned char c : password) {
        lower |= std::islower(c) != 0;
        upper |= std::isupper(c) != 0;
        digit |= std::isdigit(c) != 0;
    }
    if (!lower || !upper || !digit) return "Use upper- and lower-case letters and at least one number.";
    return "";
}

}  // namespace bloxa
