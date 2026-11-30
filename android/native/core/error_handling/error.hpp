#pragma once
// BloxaError — the single error type (shared/contracts/common/error.schema.json).
#include <stdexcept>
#include <string>

namespace bloxa {

class BloxaError : public std::runtime_error {
public:
    BloxaError(std::string code, std::string message)
        : std::runtime_error(message), code_(std::move(code)) {}

    const std::string& code() const noexcept { return code_; }
    std::string message() const { return what(); }

    bool is_offline() const noexcept { return code_ == "NETWORK_ERROR"; }
    bool is_retryable() const noexcept {
        return code_ == "NETWORK_ERROR" || code_ == "SERVER_ERROR" || code_ == "RATE_LIMITED";
    }
    bool is_auth_failure() const noexcept { return code_ == "SESSION_EXPIRED" || code_ == "UNAUTHORIZED"; }

private:
    std::string code_;
};

}  // namespace bloxa
