#include "core/error_handling/error_mapper.hpp"

#include <bloxa/contracts_embedded.hpp>
#include <nlohmann/json.hpp>

namespace bloxa {
namespace {

using nlohmann::json;

std::optional<std::string> text(const json& node, const char* field) {
    auto it = node.find(field);
    if (it == node.end() || !it->is_string()) return std::nullopt;
    std::string s = it->get<std::string>();
    const auto first = s.find_first_not_of(" \t\r\n");
    if (first == std::string::npos) return std::nullopt;
    const auto last = s.find_last_not_of(" \t\r\n");
    return s.substr(first, last - first + 1);
}

void load_map(const json& obj, std::map<std::string, std::string>& into) {
    for (auto it = obj.begin(); it != obj.end(); ++it) into[it.key()] = it.value().get<std::string>();
}

}  // namespace

const ErrorMapper& ErrorMapper::shared() {
    static const ErrorMapper instance(contracts::kErrorCodesJson);
    return instance;
}

ErrorMapper::ErrorMapper(const std::string& table_json) {
    const json t = json::parse(table_json);
    load_map(t.at("postgrest_codes"), postgrest_);
    load_map(t.at("auth_codes"), auth_);
    load_map(t.at("http_status"), http_);
    load_map(t.at("default_messages"), defaults_);
}

std::string ErrorMapper::default_message(const std::string& code) const {
    auto it = defaults_.find(code);
    return it != defaults_.end() ? it->second : defaults_.at("UNKNOWN");
}

BloxaError ErrorMapper::transport_failure() const {
    return BloxaError("NETWORK_ERROR", default_message("NETWORK_ERROR"));
}

BloxaError ErrorMapper::from_response(int status, const std::optional<std::string>& body) const {
    json node;
    if (body && !body->empty()) {
        node = json::parse(*body, nullptr, /*allow_exceptions=*/false);
    }
    if (node.is_object()) {
        auto code_it = node.find("code");
        if (code_it != node.end() && code_it->is_string()) {
            const std::string pg = code_it->get<std::string>();
            if (pg == "P0001") {
                std::string code = text(node, "message").value_or("UNKNOWN");
                if (!is_known(code)) code = "UNKNOWN";
                return BloxaError(code, text(node, "details").value_or(default_message(code)));
            }
            auto mapped = postgrest_.find(pg);
            if (mapped != postgrest_.end()) return BloxaError(mapped->second, default_message(mapped->second));
        }
        if (auto ec = text(node, "error_code")) {
            auto m = auth_.find(*ec);
            const std::string code = m != auth_.end() ? m->second : "AUTH_ERROR";
            return BloxaError(code, text(node, "msg").value_or(default_message(code)));
        }
        if (auto oauth = text(node, "error")) {
            auto m = auth_.find(*oauth);
            const std::string code = m != auth_.end() ? m->second : "AUTH_ERROR";
            return BloxaError(code, text(node, "error_description").value_or(default_message(code)));
        }
    }
    std::string code;
    if (status >= 500) {
        code = "SERVER_ERROR";
    } else {
        auto m = http_.find(std::to_string(status));
        code = m != http_.end() ? m->second : "UNKNOWN";
    }
    return BloxaError(code, default_message(code));
}

}  // namespace bloxa
