#pragma once
// Offline cache of NON-SECRET API data, one directory per user, atomic writes (tmp + rename).
// Envelope {"saved_at": ISO-8601, "data": ...} — identical format to desktop CacheStore.
#include <filesystem>
#include <mutex>
#include <optional>
#include <string>

#include <nlohmann/json.hpp>

namespace bloxa {

class CacheStore {
public:
    struct Entry { nlohmann::json data; std::string saved_at; };

    explicit CacheStore(std::filesystem::path root);

    void switch_user(const std::optional<std::string>& user_id);
    std::optional<Entry> get(const std::string& key) const;
    void put(const std::string& key, const nlohmann::json& value);  // never throws on I/O failure
    void invalidate(const std::string& key);
    void clear_user();

private:
    std::filesystem::path file(const std::string& key) const;

    std::filesystem::path root_;
    std::filesystem::path user_dir_;
    mutable std::mutex mutex_;
};

}  // namespace bloxa
