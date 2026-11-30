#pragma once
// Typed Supabase client — behaviourally identical to desktop com.bloxa.networking.SupabaseClient:
//   * always sends the publishable key; bearer token only when signed in (never to /auth/v1/token|signup|recover)
//   * SESSION_EXPIRED/UNAUTHORIZED -> ask TokenProvider to refresh once, then retry
//   * GET retried once on NETWORK_ERROR / SERVER_ERROR; writes never retried automatically
//   * every failure is a normalized BloxaError
#include <map>
#include <memory>
#include <optional>
#include <string>

#include <nlohmann/json.hpp>

#include "core/networking/endpoints.hpp"
#include "core/networking/http.hpp"

namespace bloxa {

struct Config {
    std::string supabase_url;     // https://<ref>.supabase.co (no trailing slash)
    std::string publishable_key;  // sb_publishable_... or legacy anon JWT — NEVER a secret/service key

    /** Throws std::invalid_argument for non-https URLs or secret/service-role keys. */
    void validate() const;
};

class TokenProvider {
public:
    virtual ~TokenProvider() = default;
    virtual std::optional<std::string> access_token() = 0;
    virtual bool refresh_after_rejection(const std::string& rejected_token) = 0;
};

class SupabaseClient {
public:
    SupabaseClient(Config config, std::shared_ptr<HttpTransport> transport);

    void set_token_provider(TokenProvider* provider) { tokens_ = provider; }
    const Config& config() const { return config_; }

    /** Executes and returns the parsed JSON body (null for empty bodies). */
    nlohmann::json call(const api::Route& route, const std::optional<nlohmann::json>& body = std::nullopt,
                        const std::map<std::string, std::string>& extra_headers = {});

    /** Paged GET (limit/offset + Prefer: count=exact). total = Content-Range total or items.size(). */
    struct Page { nlohmann::json items; int total = 0; };
    Page page(const api::Route& route, int limit, int offset);

    HttpResponse execute(const api::Route& route, const std::optional<std::string>& body,
                         const std::map<std::string, std::string>& extra_headers, bool allow_refresh);

    static int parse_total(const std::optional<std::string>& content_range, int fallback);

private:
    HttpRequest build(const api::Route& route, const std::optional<std::string>& body,
                      const std::map<std::string, std::string>& extra, const std::optional<std::string>& token) const;

    Config config_;
    std::shared_ptr<HttpTransport> transport_;
    TokenProvider* tokens_ = nullptr;
};

}  // namespace bloxa
