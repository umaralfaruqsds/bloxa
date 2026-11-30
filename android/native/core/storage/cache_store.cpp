#include "core/storage/cache_store.hpp"

#include <fstream>
#include <regex>
#include <sstream>
#include <stdexcept>

#include "core/util/encoding.hpp"

namespace bloxa {

namespace fs = std::filesystem;
using nlohmann::json;

namespace {
const std::regex kKey("^[a-z0-9_.-]{1,80}$");
const std::regex kUser("^[0-9a-fA-F-]{36}$");
}  // namespace

CacheStore::CacheStore(fs::path root) : root_(std::move(root)), user_dir_(root_ / "anonymous") {}

void CacheStore::switch_user(const std::optional<std::string>& user_id) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (user_id && std::regex_match(*user_id, kUser)) user_dir_ = root_ / *user_id;
    else user_dir_ = root_ / "anonymous";
}

fs::path CacheStore::file(const std::string& key) const {
    if (key.find("..") != std::string::npos || !std::regex_match(key, kKey)) throw std::invalid_argument("bad cache key: " + key);
    return user_dir_ / (key + ".json");
}

std::optional<CacheStore::Entry> CacheStore::get(const std::string& key) const {
    std::lock_guard<std::mutex> lock(mutex_);
    std::ifstream in(file(key), std::ios::binary);
    if (!in) return std::nullopt;
    std::stringstream ss;
    ss << in.rdbuf();
    json env = json::parse(ss.str(), nullptr, false);
    if (!env.is_object() || !env.contains("data") || !env.contains("saved_at") || !env["saved_at"].is_string()) return std::nullopt;
    return Entry{env["data"], env["saved_at"].get<std::string>()};
}

void CacheStore::put(const std::string& key, const json& value) {
    std::lock_guard<std::mutex> lock(mutex_);
    const fs::path target = file(key);
    std::error_code ec;
    fs::create_directories(target.parent_path(), ec);
    if (ec) return;
    const fs::path tmp = target.string() + "." + util::uuid_v4().substr(0, 8) + ".tmp";
    {
        std::ofstream out(tmp, std::ios::binary | std::ios::trunc);
        if (!out) return;
        out << json{{"saved_at", util::now_iso8601()}, {"data", value}}.dump();
        out.flush();
        if (!out) { out.close(); fs::remove(tmp, ec); return; }
    }
    fs::rename(tmp, target, ec);  // atomic replace; previous entry untouched on failure
    if (ec) fs::remove(tmp, ec);
}

void CacheStore::invalidate(const std::string& key) {
    std::lock_guard<std::mutex> lock(mutex_);
    std::error_code ec;
    fs::remove(file(key), ec);
}

void CacheStore::clear_user() {
    std::lock_guard<std::mutex> lock(mutex_);
    std::error_code ec;
    fs::remove_all(user_dir_, ec);
}

}  // namespace bloxa
