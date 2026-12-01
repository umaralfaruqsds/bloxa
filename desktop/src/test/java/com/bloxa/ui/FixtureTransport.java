package com.bloxa.ui;

import com.bloxa.networking.HttpTransport;
import com.bloxa.serialization.Json;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * TEST-ONLY transport: answers Supabase REST/RPC calls from the shared contract fixtures
 * (shared/contracts/fixtures, packaged into test resources as /contracts/fixtures). Never used by the app.
 * {@link #offline} simulates a network failure for every request.
 */
final class FixtureTransport implements HttpTransport {
    volatile boolean offline;
    /** Answer as a signed-in admin with sample review queues (Admin page screenshots). */
    volatile boolean staff;
    final List<String> requests = new CopyOnWriteArrayList<>();

    private static String fixture(String name) {
        try (InputStream in = FixtureTransport.class.getResourceAsStream("/contracts/fixtures/models/" + name)) {
            if (in == null) throw new IllegalStateException("missing fixture " + name);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    static String session() { return fixture("session.json"); }

    /** Inventory derived from the equipment + store fixtures (all equipment owned, plus the first store item). */
    private static String inventory() {
        try {
            ArrayNode out = Json.mapper().createArrayNode();
            for (JsonNode e : Json.mapper().readTree(fixture("avatar_equipment.json"))) {
                ObjectNode o = out.addObject();
                o.put("source", "default");
                o.put("acquired_at", "2026-11-30T09:16:00+00:00");
                o.set("item", e.get("item"));
            }
            JsonNode store = Json.mapper().readTree(fixture("marketplace_items.json"));
            if (store.size() > 0) {
                ObjectNode o = out.addObject();
                o.put("source", "purchase");
                o.put("acquired_at", "2026-11-30T10:05:00+00:00");
                o.set("item", store.get(0).get("item"));
            }
            return out.toString();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static final String CATEGORIES = "[{\"id\":1,\"slug\":\"adventure\",\"name\":\"Adventure\",\"sort_order\":10},"
            + "{\"id\":2,\"slug\":\"obby\",\"name\":\"Obstacle Course\",\"sort_order\":20},{\"id\":3,\"slug\":\"puzzle\",\"name\":\"Puzzle\",\"sort_order\":30},"
            + "{\"id\":4,\"slug\":\"racing\",\"name\":\"Racing\",\"sort_order\":40},{\"id\":8,\"slug\":\"arcade\",\"name\":\"Arcade\",\"sort_order\":80}]";

    private static final String TRANSACTIONS = "[{\"id\":2,\"kind\":\"purchase\",\"amount\":-150,\"balance_after\":100,"
            + "\"marketplace_item_id\":null,\"reward_id\":null,\"reason\":\"Bought Neon Cap\",\"created_at\":\"2026-11-30T10:05:00+00:00\"},"
            + "{\"id\":1,\"kind\":\"reward\",\"amount\":25,\"balance_after\":250,\"marketplace_item_id\":null,\"reward_id\":\"daily_login\","
            + "\"reason\":\"Daily login reward\",\"created_at\":\"2026-11-30T09:20:00+00:00\"}]";

    @Override
    public Response send(Request r) throws IOException {
        String path = r.uri().getPath();
        requests.add(r.method() + " " + path + (r.uri().getRawQuery() != null ? "?" + r.uri().getRawQuery() : ""));
        if (offline) throw new IOException("simulated offline");
        String body = staff ? staffRoute(r.method(), path) : null;
        if (body == null) body = route(r.method(), path);
        Map<String, List<String>> headers = Map.of("Content-Range", List.of("0-1/2"), "Content-Type", List.of("application/json"));
        return new Response(200, headers, body);
    }

    private static final String PERSON_A = "{\"username\":\"pixel_pia\",\"display_name\":\"Pia\"}";
    private static final String PERSON_B = "{\"username\":\"blocky_ben\",\"display_name\":\"Ben\"}";

    private static String staffRoute(String method, String path) {
        if (path.endsWith("/rpc/get_my_account")) {
            try {
                ObjectNode acc = (ObjectNode) Json.mapper().readTree(fixture("my_account.json"));
                ((ObjectNode) acc.get("status")).put("staff_role", "admin");
                return acc.toString();
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        }
        if (!"GET".equals(method)) return null;
        if (path.endsWith("/developer_profiles")) return "[{\"user_id\":\"6f1c2a4e-0000-4000-8000-000000000001\",\"studio_name\":\"Pixel Peak Studio\","
                + "\"about\":\"Obby and puzzle games for friends.\",\"website\":null,\"application_status\":\"pending\","
                + "\"created_at\":\"2026-11-30T08:10:00+00:00\",\"applicant\":" + PERSON_A + "}]";
        if (path.endsWith("/game_publications")) return "[{\"id\":\"6f1c2a4e-0000-4000-8000-000000000002\",\"game_id\":\"0b6e2f9a-3d4c-4a8b-9e1f-6c5d4b3a2f10\","
                + "\"version_id\":\"6f1c2a4e-0000-4000-8000-000000000003\",\"submitted_at\":\"2026-11-30T09:00:00+00:00\","
                + "\"game\":{\"title\":\"Sky Steps\",\"description\":\"Jump across floating blocks.\",\"status\":\"draft\"},"
                + "\"version\":{\"version_label\":\"1.0.0\",\"changelog\":\"First release\",\"package_size\":482133,"
                + "\"manifest\":{\"runtime\":\"bloxa-scene-v1\",\"entry_scene\":\"scenes/main.json\"}},\"submitter\":" + PERSON_B + "}]";
        if (path.endsWith("/user_reports")) return "[{\"id\":\"6f1c2a4e-0000-4000-8000-000000000004\",\"reported_user_id\":\"6f1c2a4e-0000-4000-8000-000000000005\","
                + "\"reason\":\"harassment\",\"details\":\"Rude review on my game.\",\"status\":\"open\","
                + "\"created_at\":\"2026-11-30T10:30:00+00:00\",\"reporter\":" + PERSON_A + ",\"reported\":" + PERSON_B + "}]";
        if (path.endsWith("/game_reports")) return "[]";
        return null;
    }

    private static String route(String method, String path) {
        if (path.endsWith("/rpc/get_my_account")) return fixture("my_account.json");
        if (path.endsWith("/rpc/list_friends")) return fixture("friends_list.json");
        if (path.endsWith("/rpc/claim_daily_reward")) return fixture("live_claim_reward.json");
        if (path.endsWith("/rpc/mark_notifications_read")) return "0";
        if (path.contains("/rpc/")) return "null";
        if (!"GET".equals(method)) return "[]";
        if (path.endsWith("/games")) return fixture("games_list.json");
        if (path.endsWith("/game_categories")) return CATEGORIES;
        if (path.endsWith("/notifications")) return fixture("notifications.json");
        if (path.endsWith("/avatar_equipment")) return fixture("avatar_equipment.json");
        if (path.endsWith("/avatar_inventory")) return inventory();
        if (path.endsWith("/marketplace_items")) return fixture("marketplace_items.json");
        if (path.endsWith("/marketplace_transactions")) return TRANSACTIONS;
        if (path.endsWith("/profiles")) return "[" + fixture("profile.json") + "]";
        return "[]"; // favorites, reviews, versions, stats, developer profile/permissions, blocked users
    }
}
