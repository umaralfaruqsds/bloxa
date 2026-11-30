#include "features/avatar/avatar_renderer.hpp"

#include <algorithm>
#include <cctype>

#include <bloxa/contracts_embedded.hpp>

namespace bloxa {
namespace models {
std::string slot_wire(Slot s) {
    nlohmann::json j = s;
    return j.is_string() ? j.get<std::string>() : "";
}
}  // namespace models

namespace avatar {
namespace {

using nlohmann::json;

const json& spec() {
    static const json s = json::parse(contracts::kAvatarSpecJson);
    return s;
}

std::string upper(std::string s) {
    for (char& c : s) c = static_cast<char>(std::toupper(static_cast<unsigned char>(c)));
    return s;
}

DrawCommand resolve(const json& p, const models::Appearance* a, const json& palette) {
    const std::string fill = p.at("fill").get<std::string>();
    std::string color;
    if (fill == "primary") color = a ? a->primary : palette.at("base_cloth").get<std::string>();
    else if (fill == "secondary") color = a ? a->secondary : palette.at("base_cloth").get<std::string>();
    else if (palette.contains(fill)) color = palette.at(fill).get<std::string>();
    else color = fill;

    DrawCommand c;
    c.layer = p.at("layer").get<int>();
    c.fill = upper(color);
    const std::string type = p.at("type").get<std::string>();
    if (type == "polygon") {
        c.type = PrimitiveType::Polygon;
        c.points = p.at("points").get<std::vector<double>>();
    } else {
        c.type = type == "ellipse" ? PrimitiveType::Ellipse : PrimitiveType::Rect;
        c.x = p.at("x").get<double>();
        c.y = p.at("y").get<double>();
        c.w = p.at("w").get<double>();
        c.h = p.at("h").get<double>();
    }
    return c;
}

}  // namespace

RenderResult render(const std::vector<models::EquipmentEntry>& equipment) {
    const json& s = spec();
    const json& palette = s.at("palette");
    RenderResult out;
    for (int i = 0; i < 4; ++i) out.view_box[i] = s.at("view_box")[i].get<double>();
    for (const auto& p : s.at("base")) out.commands.push_back(resolve(p, nullptr, palette));
    for (const auto& e : equipment) {
        const json* prims = nullptr;
        auto shape = s.at("shapes").find(e.item.appearance.shape);
        if (shape != s.at("shapes").end()) prims = &*shape;
        else {
            auto fb = s.at("fallback_by_slot").find(models::slot_wire(e.slot));
            if (fb != s.at("fallback_by_slot").end()) prims = &*fb;
        }
        if (!prims) continue;
        for (const auto& p : *prims) out.commands.push_back(resolve(p, &e.item.appearance, palette));
    }
    std::stable_sort(out.commands.begin(), out.commands.end(),
                     [](const DrawCommand& a, const DrawCommand& b) { return a.layer < b.layer; });
    return out;
}

json to_json(const RenderResult& r) {
    json cmds = json::array();
    for (const auto& c : r.commands) {
        json j{{"type", c.type == PrimitiveType::Rect ? "rect" : c.type == PrimitiveType::Ellipse ? "ellipse" : "polygon"},
               {"fill", c.fill}};
        if (c.type == PrimitiveType::Polygon) j["points"] = c.points;
        else { j["x"] = c.x; j["y"] = c.y; j["w"] = c.w; j["h"] = c.h; }
        cmds.push_back(std::move(j));
    }
    return json{{"view_box", {r.view_box[0], r.view_box[1], r.view_box[2], r.view_box[3]}}, {"commands", cmds}};
}

}  // namespace avatar
}  // namespace bloxa
