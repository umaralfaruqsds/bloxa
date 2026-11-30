#pragma once
// Interprets shared/contracts/avatars/avatar-render-spec.json (embedded) into resolved draw commands.
// Android Canvas paints these; desktop JavaFX implements the same spec (golden-tested on both).
#include <string>
#include <vector>

#include "core/models/models.hpp"

namespace bloxa::avatar {

enum class PrimitiveType { Rect, Ellipse, Polygon };

struct DrawCommand {
    PrimitiveType type = PrimitiveType::Rect;
    int layer = 0;
    std::string fill;  // #RRGGBB upper-case
    double x = 0, y = 0, w = 0, h = 0;
    std::vector<double> points;  // polygons: x0,y0,x1,y1,...
};

struct RenderResult {
    double view_box[4] = {0, 0, 0, 0};
    std::vector<DrawCommand> commands;
};

RenderResult render(const std::vector<models::EquipmentEntry>& equipment);
nlohmann::json to_json(const RenderResult& r);

}  // namespace bloxa::avatar
