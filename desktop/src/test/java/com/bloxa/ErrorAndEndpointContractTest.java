package com.bloxa;

import com.bloxa.core.BloxaException;
import com.bloxa.core.ErrorMapper;
import com.bloxa.networking.Endpoints;
import com.bloxa.serialization.Json;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/** Runs the shared error-normalization cases and checks endpoint constants against queries.json. */
class ErrorAndEndpointContractTest {

    @TestFactory
    Stream<DynamicTest> sharedErrorCases() throws Exception {
        JsonNode cases = ContractFixturesTest.resource("fixtures/errors/error_cases.json").get("cases");
        List<DynamicTest> tests = new ArrayList<>();
        for (JsonNode c : cases) {
            tests.add(DynamicTest.dynamicTest(c.get("name").asText(), () -> {
                BloxaException e;
                if (c.path("transport_error").asBoolean(false)) {
                    e = ErrorMapper.shared().transportFailure(new IOException("simulated"));
                } else {
                    JsonNode body = c.get("body");
                    String raw = body == null || body.isNull() ? null : body.isTextual() ? body.asText() : Json.write(body);
                    e = ErrorMapper.shared().fromResponse(c.get("http_status").asInt(), raw);
                }
                JsonNode exp = c.get("expected").get("error");
                assertEquals(exp.get("code").asText(), e.code());
                assertEquals(exp.get("message").asText(), e.getMessage());
            }));
        }
        return tests.stream();
    }

    @Test
    void endpointsMatchSharedContractExactly() throws Exception {
        JsonNode q = ContractFixturesTest.resource("common/queries.json");
        Set<String> contractKeys = new HashSet<>();
        for (String section : List.of("auth", "rest")) {
            q.get(section).fields().forEachRemaining(e -> {
                contractKeys.add(e.getKey());
                assertEquals(e.getValue().asText(), Endpoints.ALL.get(e.getKey()), "endpoint '" + e.getKey() + "' drifted from contract");
            });
        }
        assertEquals(contractKeys, Endpoints.ALL.keySet(), "Java endpoints and contract must list the same keys");
    }

    @Test
    void routePlaceholdersAreEncoded() {
        var r = Endpoints.Route.of(Endpoints.PROFILE_BY_USERNAME).with("username", "a b&c");
        assertTrue(r.pathAndQuery().endsWith("username=ilike.a+b%26c"));
        assertThrows(IllegalArgumentException.class, () -> Endpoints.Route.of(Endpoints.PROFILE_BY_ID).with("nope", "x"));
    }

    @Test
    void staffEndpointsMatchSharedContractExactly() throws Exception {
        JsonNode staff = ContractFixturesTest.resource("common/queries.json").get("staff");
        assertNotNull(staff, "queries.json must have a staff section");
        Set<String> keys = new HashSet<>();
        staff.fields().forEachRemaining(e -> {
            keys.add(e.getKey());
            assertEquals(e.getValue().asText(), Endpoints.STAFF.get(e.getKey()), "staff endpoint '" + e.getKey() + "' drifted from contract");
        });
        assertEquals(keys, Endpoints.STAFF.keySet());
    }

    @Test
    void likeLiteralNeutralisesWildcardsAndFilterSyntax() {
        assertEquals("U\\_dev", Endpoints.likeLiteral("U_dev"));
        assertEquals("100\\%", Endpoints.likeLiteral("100%"));
        assertEquals("a\\\\b", Endpoints.likeLiteral("a\\b"));
        assertEquals(" ", Endpoints.likeLiteral("*"));
        assertEquals("x  y ", Endpoints.likeLiteral("x,(y)"));
        assertEquals("ab", Endpoints.likeLiteral("a\nb"));
        assertEquals("", Endpoints.likeLiteral(null));
        // encoded into the URL, an injected filter like "x&role=eq.admin" stays inside the one value
        var r = Endpoints.Route.of(Endpoints.PROFILE_BY_USERNAME).with("username", Endpoints.likeLiteral("x&role=eq.admin"));
        assertTrue(r.pathAndQuery().endsWith("username=ilike.x%26role%3Deq.admin"));
    }
}
