#pragma once
// Pluggable HTTP transport. Android: JniHttpTransport (jni/bloxa_jni.cpp) delegates the socket/TLS work to the
// platform; C++ owns everything above it (auth headers, retries, refresh, parsing, error mapping).
#include <map>
#include <optional>
#include <string>

namespace bloxa {

struct HttpRequest {
    std::string method;
    std::string url;
    std::map<std::string, std::string> headers;
    std::optional<std::string> body;
};

struct HttpResponse {
    int status = 0;                       // 0 when no HTTP response was received
    bool transport_error = false;         // DNS / TLS / timeout / offline
    std::map<std::string, std::string> headers;  // lower-case names
    std::optional<std::string> body;

    std::optional<std::string> header(const std::string& lower_name) const {
        auto it = headers.find(lower_name);
        if (it == headers.end()) return std::nullopt;
        return it->second;
    }
};

class HttpTransport {
public:
    virtual ~HttpTransport() = default;
    virtual HttpResponse send(const HttpRequest& request) = 0;
};

}  // namespace bloxa
