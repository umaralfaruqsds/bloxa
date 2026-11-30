#pragma once
// Canonical endpoints — byte-for-byte equal to shared/contracts/common/queries.json ("auth" + "rest").
// native_tests.cpp fails if these drift from the contract (Desktop has the same check).
#include <map>
#include <string>
#include <string_view>

namespace bloxa::api {

const std::map<std::string, std::string>& all_endpoints();
const std::string& endpoint(const std::string& key);  // throws std::out_of_range for unknown keys

struct Route {
    std::string method;
    std::string path_and_query;

    static Route of(std::string_view spec);
    static Route named(const std::string& key) { return of(endpoint(key)); }
    Route with(std::string_view name, std::string_view value) const;  // replaces {name}, URL-encoded
    Route query(std::string_view key, std::string_view value) const;  // appends &key=value (value encoded)
    void ensure_filled() const;
};

}  // namespace bloxa::api
