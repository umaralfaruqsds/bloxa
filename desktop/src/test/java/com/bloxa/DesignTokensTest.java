package com.bloxa;

import com.bloxa.serialization.Json;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * One design system, two platforms: shared/design/tokens.json must match the Desktop stylesheet (.root block)
 * and the Android colors/UI kit. Fails on any drift so the apps can't silently diverge.
 */
class DesignTokensTest {
    private static final Path REPO = Path.of("..").toAbsolutePath().normalize();

    private static JsonNode tokens() throws Exception {
        return Json.mapper().readTree(Files.readString(REPO.resolve("shared/design/tokens.json")));
    }

    @Test
    void desktopCssRootMatchesTokens() throws Exception {
        String css = Files.readString(REPO.resolve("desktop/resources/com/bloxa/ui/bloxa.css"));
        String root = css.substring(css.indexOf(".root {"), css.indexOf("}", css.indexOf(".root {")));
        String light = css.substring(css.indexOf(".root.light {"), css.indexOf("}", css.indexOf(".root.light {")));
        List<String> problems = new ArrayList<>();
        compare(tokens().get("color"), root, problems, "dark");
        compare(tokens().get("color-light"), light, problems, "light");
        assertEquals(List.of(), problems);
    }

    private static void compare(JsonNode colors, String block, List<String> problems, String theme) {
        for (Iterator<Map.Entry<String, JsonNode>> it = colors.fields(); it.hasNext(); ) {
            var e = it.next();
            if (e.getKey().startsWith("rarity-")) continue; // rarity colors are literal classes, checked below
            Matcher m = Pattern.compile("-bx-" + Pattern.quote(e.getKey()) + ":\\s*(#[0-9A-Fa-f]{6})").matcher(block);
            if (!m.find()) problems.add(theme + ": missing -bx-" + e.getKey());
            else if (!m.group(1).equalsIgnoreCase(e.getValue().asText())) problems.add(theme + ": -bx-" + e.getKey() + " " + m.group(1) + " != " + e.getValue().asText());
        }
    }

    @Test
    void desktopRarityClassesMatchTokens() throws Exception {
        String css = Files.readString(REPO.resolve("desktop/resources/com/bloxa/ui/bloxa.css"));
        for (String r : List.of("common", "uncommon", "rare", "epic", "legendary")) {
            String expected = tokens().get("color").get("rarity-" + r).asText();
            assertTrue(css.contains(".rarity-" + r + " { -fx-text-fill: " + expected + "; }"), "rarity " + r);
        }
    }

    @Test
    void androidColorsMatchTokens() throws Exception {
        String xml = Files.readString(REPO.resolve("android/app/src/main/res/values/colors.xml"));
        List<String> problems = new ArrayList<>();
        for (Iterator<Map.Entry<String, JsonNode>> it = tokens().get("color").fields(); it.hasNext(); ) {
            var e = it.next();
            String name = "bx_" + e.getKey().replace('-', '_');
            Matcher m = Pattern.compile("<color name=\"" + name + "\">(#[0-9A-Fa-f]{6})</color>").matcher(xml);
            if (!m.find()) problems.add("missing " + name);
            else if (!m.group(1).equalsIgnoreCase(e.getValue().asText())) problems.add(name + " " + m.group(1) + " != " + e.getValue().asText());
        }
        assertEquals(List.of(), problems);
    }

    @Test
    void androidUiKitUsesOnlyTokenColors() throws Exception {
        String ui = Files.readString(REPO.resolve("android/app/src/main/java/com/bloxa/android/ui/Ui.java"));
        Set<String> allowed = new HashSet<>();
        tokens().get("color").forEach(n -> allowed.add(n.asText().toUpperCase(Locale.ROOT)));
        tokens().get("color-light").forEach(n -> allowed.add(n.asText().toUpperCase(Locale.ROOT)));
        Matcher m = Pattern.compile("parseColor\\(\"(#[0-9A-Fa-f]{6})\"\\)").matcher(ui);
        int found = 0;
        while (m.find()) {
            found++;
            assertTrue(allowed.contains(m.group(1).toUpperCase(Locale.ROOT)), "Android Ui.java uses non-token color " + m.group(1));
        }
        assertTrue(found >= 10, "expected the Android UI kit to declare its token colors");
    }
}
