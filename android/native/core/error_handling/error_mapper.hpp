#pragma once
// Normalizes raw Supabase responses into BloxaError using shared/contracts/common/error-codes.json
// (embedded at build time). Identical algorithm to desktop com.bloxa.core.ErrorMapper.
#include <map>
#include <optional>
#include <string>

#include "core/error_handling/error.hpp"

namespace bloxa {

class ErrorMapper {
public:
    static const ErrorMapper& shared();
    explicit ErrorMapper(const std::string& table_json);

    BloxaError from_response(int http_status, const std::optional<std::string>& body) const;
    BloxaError transport_failure() const;
    std::string default_message(const std::string& code) const;
    bool is_known(const std::string& code) const { return defaults_.count(code) > 0; }

private:
    std::map<std::string, std::string> postgrest_, auth_, http_, defaults_;
};

}  // namespace bloxa
