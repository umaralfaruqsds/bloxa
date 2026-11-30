package com.bloxa.features.avatar;

import com.bloxa.models.Avatars;
import com.bloxa.serialization.Json;
import com.fasterxml.jackson.databind.JsonNode;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Interprets shared/contracts/avatars/avatar-render-spec.json into resolved draw commands.
 * Pure logic (no JavaFX) so it is unit-tested against the same golden values as the C++ renderer.
 */
public final class AvatarRenderSpec {

    public enum Type { RECT, ELLIPSE, POLYGON }

    /** A resolved primitive in view-box coordinates. For POLYGON, {@code points} holds x,y pairs. */
    public record DrawCommand(Type type, int layer, String fill, double x, double y, double w, double h, double[] points) {}

    private static volatile AvatarRenderSpec shared;
    private final JsonNode spec;
    private final double[] viewBox = new double[4];

    AvatarRenderSpec(JsonNode spec) {
        this.spec = spec;
        for (int i = 0; i < 4; i++) viewBox[i] = spec.get("view_box").get(i).asDouble();
    }

    public static AvatarRenderSpec shared() {
        if (shared == null) {
            synchronized (AvatarRenderSpec.class) {
                if (shared == null) {
                    try (InputStream in = AvatarRenderSpec.class.getResourceAsStream("/contracts/avatars/avatar-render-spec.json")) {
                        if (in == null) throw new IllegalStateException("avatar-render-spec.json missing from classpath");
                        shared = new AvatarRenderSpec(Json.mapper().readTree(in));
                    } catch (IOException e) {
                        throw new UncheckedIOException(e);
                    }
                }
            }
        }
        return shared;
    }

    public double[] viewBox() { return viewBox.clone(); }

    /** Base body + every equipped item, sorted by layer (stable within a layer: base first, then equipment order). */
    public List<DrawCommand> commands(List<Avatars.EquipmentEntry> equipment) {
        List<DrawCommand> out = new ArrayList<>();
        JsonNode palette = spec.get("palette");
        for (JsonNode p : spec.get("base")) out.add(resolve(p, null, palette));
        for (Avatars.EquipmentEntry e : equipment) {
            Avatars.Appearance a = e.item().appearance();
            JsonNode prims = spec.get("shapes").get(a.shape());
            if (prims == null) prims = spec.get("fallback_by_slot").get(e.slot().wire());
            if (prims == null) continue;
            for (JsonNode p : prims) out.add(resolve(p, a, palette));
        }
        out.sort(Comparator.comparingInt(DrawCommand::layer)); // List.sort is stable
        return out;
    }

    private static DrawCommand resolve(JsonNode p, Avatars.Appearance a, JsonNode palette) {
        String fill = p.get("fill").asText();
        String color = switch (fill) {
            case "primary" -> a == null ? palette.get("base_cloth").asText() : a.primary();
            case "secondary" -> a == null ? palette.get("base_cloth").asText() : a.secondary();
            default -> palette.has(fill) ? palette.get(fill).asText() : fill;
        };
        color = color.toUpperCase(Locale.ROOT);
        int layer = p.get("layer").asInt();
        Type type = Type.valueOf(p.get("type").asText().toUpperCase(Locale.ROOT));
        if (type == Type.POLYGON) {
            JsonNode pts = p.get("points");
            double[] arr = new double[pts.size()];
            for (int i = 0; i < arr.length; i++) arr[i] = pts.get(i).asDouble();
            return new DrawCommand(type, layer, color, 0, 0, 0, 0, arr);
        }
        return new DrawCommand(type, layer, color, p.get("x").asDouble(), p.get("y").asDouble(),
                p.get("w").asDouble(), p.get("h").asDouble(), new double[0]);
    }
}
