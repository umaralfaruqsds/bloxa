package com.bloxa;

import com.bloxa.authentication.AuthService;
import com.bloxa.core.AppConfig;
import com.bloxa.core.BloxaException;
import com.bloxa.models.Auth;
import com.bloxa.networking.Endpoints;
import com.bloxa.networking.HttpTransport;
import com.bloxa.networking.SupabaseClient;
import com.bloxa.storage.MemorySessionStore;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class NetworkingAndAuthTest {
    static final String KEY = "sb_publishable_test_key";
    static final AppConfig CONFIG = new AppConfig(URI.create("https://example.supabase.co"), KEY, Path.of("build", "tmp-test"));

    /** Scripted fake transport recording every request. */
    static final class FakeTransport implements HttpTransport {
        final Deque<Object> script = new ArrayDeque<>();
        final List<Request> requests = new ArrayList<>();

        FakeTransport reply(int status, String body) { script.add(new Response(status, Map.of(), body)); return this; }
        FakeTransport fail() { script.add(new IOException("offline")); return this; }

        @Override
        public Response send(Request r) throws IOException {
            requests.add(r);
            Object next = script.poll();
            if (next == null) throw new AssertionError("unexpected request " + r.method() + " " + r.uri());
            if (next instanceof IOException e) throw e;
            return (Response) next;
        }
    }

    static String sessionJson(String access, String refresh, long expiresAt) {
        return "{\"access_token\":\"" + access + "\",\"token_type\":\"bearer\",\"expires_in\":3600,\"expires_at\":" + expiresAt
                + ",\"refresh_token\":\"" + refresh + "\",\"user\":{\"id\":\"7d3f6a52-1c8e-4b1a-9a57-2f0f3c9b8e11\",\"email\":\"a@b.co\"}}";
    }

    @Test
    void publishableKeyAlwaysSentAndBearerOnlyWhenSignedIn() {
        FakeTransport t = new FakeTransport().reply(200, "[]").reply(200, sessionJson("tok1", "ref1", Instant.now().getEpochSecond() + 3600)).reply(200, "[]");
        SupabaseClient client = new SupabaseClient(CONFIG, t);
        AuthService auth = new AuthService(client, new MemorySessionStore());

        client.callVoid(Endpoints.Route.of(Endpoints.CATEGORIES), null);
        assertEquals(KEY, t.requests.get(0).headers().get("apikey"));
        assertNull(t.requests.get(0).headers().get("Authorization"));

        auth.signIn("a@b.co", "pw-123456789");
        assertNull(t.requests.get(1).headers().get("Authorization"), "token endpoint must not get a bearer token");
        assertTrue(t.requests.get(1).uri().toString().endsWith("/auth/v1/token?grant_type=password"));

        client.callVoid(Endpoints.Route.of(Endpoints.CATEGORIES), null);
        assertEquals("Bearer tok1", t.requests.get(2).headers().get("Authorization"));
    }

    @Test
    void expiredTokenIsRefreshedOnceAndRequestRetried() {
        long future = Instant.now().getEpochSecond() + 3600;
        FakeTransport t = new FakeTransport()
                .reply(200, sessionJson("old", "ref-old", future))
                .reply(401, "{\"code\":\"PGRST301\",\"message\":\"JWT expired\"}")
                .reply(200, sessionJson("new", "ref-new", future))
                .reply(200, "{\"ok\":true}");
        MemorySessionStore store = new MemorySessionStore();
        SupabaseClient client = new SupabaseClient(CONFIG, t);
        AuthService auth = new AuthService(client, store);
        auth.signIn("a@b.co", "pw-123456789");

        client.callVoid(Endpoints.Route.of(Endpoints.MY_ACCOUNT), Map.of());
        assertEquals("Bearer old", t.requests.get(1).headers().get("Authorization"));
        assertTrue(t.requests.get(2).uri().toString().contains("grant_type=refresh_token"));
        assertEquals("Bearer new", t.requests.get(3).headers().get("Authorization"));
        assertEquals("ref-new", store.load().orElseThrow().refreshToken(), "rotated refresh token must be persisted");
    }

    @Test
    void rejectedRefreshSignsOut() {
        long soon = Instant.now().getEpochSecond() + 10; // inside the 60 s refresh window
        FakeTransport t = new FakeTransport()
                .reply(200, sessionJson("a", "r", soon))
                .reply(400, "{\"code\":400,\"error_code\":\"refresh_token_already_used\",\"msg\":\"\"}");
        MemorySessionStore store = new MemorySessionStore();
        SupabaseClient client = new SupabaseClient(CONFIG, t);
        AuthService auth = new AuthService(client, store);
        List<Boolean> signedIn = new ArrayList<>();
        auth.addListener(s -> signedIn.add(s.isPresent()));
        auth.signIn("a@b.co", "pw-123456789");
        assertTrue(auth.accessToken().isEmpty());
        assertTrue(store.load().isEmpty());
        assertEquals(List.of(true, false), signedIn);
    }

    @Test
    void offlineRefreshKeepsSession() {
        long soon = Instant.now().getEpochSecond() + 10;
        FakeTransport t = new FakeTransport().reply(200, sessionJson("a", "r", soon)).fail();
        SupabaseClient client = new SupabaseClient(CONFIG, t);
        AuthService auth = new AuthService(client, new MemorySessionStore());
        auth.signIn("a@b.co", "pw-123456789");
        assertEquals("a", auth.accessToken().orElseThrow(), "offline: keep using the current token");
        assertTrue(auth.session().isPresent());
    }

    @Test
    void getRetriesOnceOnServerErrorButPostDoesNot() {
        FakeTransport t = new FakeTransport().reply(503, null).reply(200, "[]").reply(503, null);
        SupabaseClient client = new SupabaseClient(CONFIG, t);
        client.callVoid(Endpoints.Route.of(Endpoints.CATEGORIES), null);
        assertEquals(2, t.requests.size());
        BloxaException e = assertThrows(BloxaException.class, () -> client.callVoid(Endpoints.Route.of(Endpoints.PURCHASE_ITEM), Map.of()));
        assertEquals("SERVER_ERROR", e.code());
        assertEquals(3, t.requests.size());
    }

    @Test
    void transportFailureBecomesNetworkError() {
        FakeTransport t = new FakeTransport().fail().fail();
        SupabaseClient client = new SupabaseClient(CONFIG, t);
        BloxaException e = assertThrows(BloxaException.class, () -> client.callVoid(Endpoints.Route.of(Endpoints.CATEGORIES), null));
        assertEquals("NETWORK_ERROR", e.code());
        assertTrue(e.isRetryable());
    }

    @Test
    void signUpChecksUsernameFirstAndSendsContractBody() {
        FakeTransport t = new FakeTransport().reply(200, "false");
        SupabaseClient client = new SupabaseClient(CONFIG, t);
        AuthService auth = new AuthService(client, new MemorySessionStore());
        BloxaException e = assertThrows(BloxaException.class, () -> auth.signUp("a@b.co", "Long-password-1", "Taken_Name", "X"));
        assertEquals("USERNAME_TAKEN", e.code());

        t.reply(200, "true").reply(200, "{\"id\":\"" + UUID.randomUUID() + "\",\"email\":\"a@b.co\"}");
        assertEquals(AuthService.SignUpOutcome.CONFIRMATION_REQUIRED, auth.signUp("a@b.co", "Long-password-1", "Fresh_Name", "Fresh"));
        String body = new String(t.requests.get(2).body());
        assertEquals("{\"email\":\"a@b.co\",\"password\":\"Long-password-1\",\"data\":{\"username\":\"Fresh_Name\",\"display_name\":\"Fresh\"}}", body);
    }

    @Test
    void secretKeysAreRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> new AppConfig(URI.create("https://x.supabase.co"), "sb_secret_abc", Path.of(".")));
        String serviceJwt = "eyJhbGciOiJIUzI1NiJ9." + java.util.Base64.getUrlEncoder().withoutPadding()
                .encodeToString("{\"role\":\"service_role\"}".getBytes()) + ".sig";
        assertThrows(IllegalArgumentException.class, () -> new AppConfig(URI.create("https://x.supabase.co"), serviceJwt, Path.of(".")));
        assertThrows(IllegalArgumentException.class, () -> new AppConfig(URI.create("http://x.supabase.co"), KEY, Path.of(".")));
    }

    @Test
    void sessionExpiryMath() {
        long now = Instant.now().getEpochSecond();
        Auth.Session s = new Auth.Session("a", "bearer", 3600, now + 30, "r", null);
        assertTrue(s.expiresWithin(60));
        assertFalse(s.expiresWithin(10));
    }

    @Test
    void passwordPolicyMatchesServerConfigAndCppCore() {
        assertTrue(AuthService.passwordProblem("Short1").isPresent());
        assertTrue(AuthService.passwordProblem("alllowercase123").isPresent());
        assertTrue(AuthService.passwordProblem("NoDigitsHereAtAll").isPresent());
        assertTrue(AuthService.passwordProblem("Long-password-1").isEmpty());
        AuthService auth = new AuthService(new SupabaseClient(CONFIG, new FakeTransport()), new MemorySessionStore());
        BloxaException e = assertThrows(BloxaException.class, () -> auth.signUp("a@b.co", "weakpassword", "Fresh_Name", "X"));
        assertEquals("VALIDATION_FAILED", e.code());
    }
}
