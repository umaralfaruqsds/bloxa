package com.bloxa;

import com.bloxa.features.avatar.AvatarRenderSpec;
import com.bloxa.models.Auth;
import com.bloxa.models.Avatars;
import com.bloxa.models.Games;
import com.bloxa.models.Market;
import com.bloxa.models.Profiles;
import com.bloxa.models.Social;
import com.bloxa.serialization.Json;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.JavaType;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

import java.io.InputStream;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Parses every shared fixture (shared/contracts/fixtures/index.json) into the typed Java models,
 * re-serializes, parses again, and requires model equality — proving the Java models carry every
 * contract field with the exact snake_case names. The C++ test suite runs the same fixtures.
 */
class ContractFixturesTest {
    static final Map<String, Class<?>> SCHEMA_TO_MODEL = Map.of(
            "profiles/profile.schema.json", Profiles.Profile.class,
            "profiles/my-account.schema.json", Profiles.MyAccount.class,
            "games/game.schema.json", Games.Game.class,
            "social/friend-entry.schema.json", Social.FriendEntry.class,
            "notifications/notification.schema.json", Social.Notification.class,
            "avatars/equipment-entry.schema.json", Avatars.EquipmentEntry.class,
            "marketplace/marketplace-item.schema.json", Market.MarketplaceItem.class,
            "marketplace/purchase-result.schema.json", Market.CreditResult.class,
            "auth/session.schema.json", Auth.Session.class,
            "games/game-package-manifest.schema.json", Games.PackageManifest.class);

    static JsonNode resource(String path) throws Exception {
        try (InputStream in = ContractFixturesTest.class.getResourceAsStream("/contracts/" + path)) {
            assertNotNull(in, "missing resource " + path);
            return Json.mapper().readTree(in);
        }
    }

    @TestFactory
    Stream<DynamicTest> everyFixtureRoundTrips() throws Exception {
        JsonNode index = resource("fixtures/index.json");
        return Stream.of(index.get("models")).flatMap(n -> {
            List<JsonNode> l = new java.util.ArrayList<>();
            n.forEach(l::add);
            return l.stream();
        }).map(m -> DynamicTest.dynamicTest(m.get("file").asText(), () -> {
            Class<?> model = SCHEMA_TO_MODEL.get(m.get("schema").asText());
            assertNotNull(model, "no Java model mapped for " + m.get("schema").asText());
            JsonNode data = resource("fixtures/" + m.get("file").asText());
            JavaType type = m.get("array").asBoolean()
                    ? Json.mapper().getTypeFactory().constructCollectionType(List.class, model)
                    : Json.mapper().getTypeFactory().constructType(model);
            Object parsed = Json.mapper().convertValue(data, type);
            String reserialized = Json.mapper().writeValueAsString(parsed);
            Object reparsed = Json.mapper().readValue(reserialized, type);
            assertEquals(parsed, reparsed, "model round-trip must be lossless");
            // every field name present in the fixture must survive serialization
            assertFieldsPreserved(data, Json.mapper().readTree(reserialized), m.get("file").asText());
        }));
    }

    private static void assertFieldsPreserved(JsonNode expected, JsonNode actual, String where) {
        if (expected.isArray()) {
            for (int i = 0; i < expected.size(); i++) assertFieldsPreserved(expected.get(i), actual.get(i), where + "[" + i + "]");
        } else if (expected.isObject()) {
            expected.fieldNames().forEachRemaining(f -> {
                if ("payload".equals(f) || "role".equals(f)) return; // free-form / not in Java model by design
                assertTrue(actual.has(f), where + ": field '" + f + "' lost in Java model");
                assertFieldsPreserved(expected.get(f), actual.get(f), where + "." + f);
            });
        }
    }

    @Test
    void typedValuesMatchFixtureSemantics() throws Exception {
        List<Games.Game> games = Json.mapper().convertValue(resource("fixtures/models/games_list.json"),
                Json.mapper().getTypeFactory().constructCollectionType(List.class, Games.Game.class));
        assertEquals(Games.GameStatus.PUBLISHED, games.get(0).status());
        assertEquals(new BigDecimal("4.52"), games.get(0).ratingAvg());
        assertNull(games.get(1).ratingAvg());
        assertNull(games.get(1).developer());

        Profiles.MyAccount acc = Json.mapper().convertValue(resource("fixtures/models/my_account.json"), Profiles.MyAccount.class);
        assertEquals(Profiles.Theme.DARK, acc.settings().theme());
        assertEquals(90, acc.wallet().balance());
        assertFalse(acc.status().isRestricted());

        Market.CreditResult r = Json.mapper().convertValue(resource("fixtures/models/purchase_result.json"), Market.CreditResult.class);
        assertEquals(-35, r.transaction().amount());
        assertEquals(Market.TransactionKind.PURCHASE, r.transaction().kind());

        List<Market.MarketplaceItem> items = Json.mapper().convertValue(resource("fixtures/models/marketplace_items.json"),
                Json.mapper().getTypeFactory().constructCollectionType(List.class, Market.MarketplaceItem.class));
        assertTrue(items.get(0).isListed());
        assertEquals(Avatars.Slot.ACCESSORY, items.get(0).item().slot());
        assertEquals(UUID.fromString("5e4d3c2b-1a09-4f8e-8d7c-6b5a49382716"), items.get(0).item().id());
    }

    @Test
    void avatarRenderGoldenTest() throws Exception {
        JsonNode golden = resource("avatars/avatar-render-spec.json").get("golden_test");
        List<Avatars.EquipmentEntry> eq = Json.mapper().convertValue(resource(golden.get("fixture").asText()),
                Json.mapper().getTypeFactory().constructCollectionType(List.class, Avatars.EquipmentEntry.class));
        List<AvatarRenderSpec.DrawCommand> cmds = AvatarRenderSpec.shared().commands(eq);
        assertEquals(golden.get("expected_command_count").asInt(), cmds.size());
        assertCommand(golden.get("expected_first"), cmds.get(0));
        assertCommand(golden.get("expected_last"), cmds.get(cmds.size() - 1));
    }

    private static void assertCommand(JsonNode exp, AvatarRenderSpec.DrawCommand c) {
        assertEquals(exp.get("type").asText(), c.type().name().toLowerCase());
        assertEquals(exp.get("fill").asText(), c.fill());
        assertEquals(exp.get("x").asDouble(), c.x());
        assertEquals(exp.get("y").asDouble(), c.y());
        assertEquals(exp.get("w").asDouble(), c.w());
        assertEquals(exp.get("h").asDouble(), c.h());
    }
}
