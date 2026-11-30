#include "core/networking/supabase_client.hpp"

#include <stdexcept>

#include "core/error_handling/error_mapper.hpp"
#include "core/util/encoding.hpp"

namespace bloxa {

using nlohmann::json;

void Config::validate() const {
    if (supabase_url.rfind("https://", 0) != 0) throw std::invalid_argument("BLOXA_SUPABASE_URL must be https://");
    if (publishable_key.empty()) throw std::invalid_argument("publishable key is empty");
    if (publishable_key.rfind("sb_secret_", 0) == 0) {
        throw std::invalid_argument("Refusing to start: a Supabase SECRET key was configured. Use the publishable key.");
    }
    if (publishable_key.rfind("eyJ", 0) == 0) {
        const auto d1 = publishable_key.find('.');
        const auto d2 = publishable_key.find('.', d1 + 1);
        if (d1 != std::string::npos && d2 != std::string::npos) {
            std::string payload = util::base64url_decode(publishable_key.substr(d1 + 1, d2 - d1 - 1));
            const json p = json::parse(payload, nullptr, false);
            if (p.is_object() && p.value("role", "") == "service_role") {
                throw std::invalid_argument("Refusing to start: a service_role key was configured.");
            }
        }
    }
}

SupabaseClient::SupabaseClient(Config config, std::shared_ptr<HttpTransport> transport)
    : config_(std::move(config)), transport_(std::move(transport)) {
    config_.validate();
    while (!config_.supabase_url.empty() && config_.supabase_url.back() == '/') config_.supabase_url.pop_back();
}

namespace {
bool is_token_route(const api::Route& r) {
    const auto& p = r.path_and_query;
    return p.rfind("/auth/v1/token", 0) == 0 || p.rfind("/auth/v1/signup", 0) == 0 || p.rfind("/auth/v1/recover", 0) == 0;
}
}  // namespace

HttpRequest SupabaseClient::build(const api::Route& route, const std::optional<std::string>& body,
                                  const std::map<std::string, std::string>& extra,
                                  const std::optional<std::string>& token) const {
    route.ensure_filled();
    HttpRequest req;
    req.method = route.method;
    req.url = config_.supabase_url + route.path_and_query;
    req.headers["apikey"] = config_.publishable_key;
    req.headers["Accept"] = "application/json";
    req.headers["X-Client-Info"] = "bloxa-android/2.0.0";
    if (token) req.headers["Authorization"] = "Bearer " + *token;
    if (body) req.headers["Content-Type"] = "application/json";
    for (const auto& [k, v] : extra) req.headers[k] = v;
    req.body = body;
    return req;
}

HttpResponse SupabaseClient::execute(const api::Route& route, const std::optional<std::string>& body,
                                     const std::map<std::string, std::string>& extra, bool allow_refresh) {
    const auto& errors = ErrorMapper::shared();
    const bool idempotent = route.method == "GET";
    const int attempts = idempotent ? 2 : 1;
    std::optional<BloxaError> last;
    for (int attempt = 0; attempt < attempts; ++attempt) {
        std::optional<std::string> token;
        if (!is_token_route(route) && tokens_) token = tokens_->access_token();
        HttpResponse resp = transport_->send(build(route, body, extra, token));
        if (resp.transport_error) {
            last = errors.transport_failure();
            continue;
        }
        if (resp.status < 400) return resp;
        BloxaError err = errors.from_response(resp.status, resp.body);
        if (err.is_auth_failure() && allow_refresh && token && tokens_ && tokens_->refresh_after_rejection(*token)) {
            return execute(route, body, extra, false);
        }
        if (!(idempotent && err.code() == "SERVER_ERROR")) throw err;
        last = err;
    }
    throw *last;
}

json SupabaseClient::call(const api::Route& route, const std::optional<json>& body,
                          const std::map<std::string, std::string>& extra) {
    std::optional<std::string> raw;
    if (body) raw = body->dump();
    HttpResponse resp = execute(route, raw, extra, true);
    if (!resp.body || resp.body->empty()) return nullptr;
    json j = json::parse(*resp.body, nullptr, false);
    if (j.is_discarded()) throw BloxaError("UNKNOWN", ErrorMapper::shared().default_message("UNKNOWN"));
    return j;
}

SupabaseClient::Page SupabaseClient::page(const api::Route& route, int limit, int offset) {
    api::Route r = route.query("limit", std::to_string(limit)).query("offset", std::to_string(offset));
    HttpResponse resp = execute(r, std::nullopt, {{"Prefer", "count=exact"}}, true);
    json items = resp.body ? json::parse(*resp.body, nullptr, false) : json::array();
    if (!items.is_array()) items = json::array();
    return Page{items, parse_total(resp.header("content-range"), static_cast<int>(items.size()))};
}

int SupabaseClient::parse_total(const std::optional<std::string>& cr, int fallback) {
    if (!cr) return fallback;
    const auto slash = cr->find('/');
    if (slash == std::string::npos) return fallback;
    const std::string t = cr->substr(slash + 1);
    if (t == "*" || t.empty()) return fallback;
    try {
        return std::stoi(t);
    } catch (...) {
        return fallback;
    }
}

}  // namespace bloxa
