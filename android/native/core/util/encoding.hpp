#pragma once
#include <string>
#include <string_view>

namespace bloxa::util {

/** application/x-www-form-urlencoded style (space -> '+'), matching java.net.URLEncoder. */
std::string url_encode(std::string_view s);

/** base64url (no padding required) decode; returns empty string on malformed input. */
std::string base64url_decode(std::string_view s);

/** Random RFC 4122 version-4 UUID (for idempotency keys). */
std::string uuid_v4();

/** Current Unix time in seconds. */
long long now_epoch_seconds();

/** Current time as ISO-8601 UTC ("2026-11-30T10:00:00Z"). */
std::string now_iso8601();

}  // namespace bloxa::util
