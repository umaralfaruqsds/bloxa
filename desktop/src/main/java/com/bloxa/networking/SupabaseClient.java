package com.bloxa.networking;

import com.bloxa.core.AppConfig;
import com.bloxa.core.BloxaException;
import com.bloxa.core.ErrorMapper;
import com.bloxa.serialization.Json;
import com.fasterxml.jackson.core.type.TypeReference;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Thin, typed client over the Supabase REST/Auth/Storage APIs.
 * <ul>
 *   <li>Always sends the publishable key; adds the user's bearer token when signed in.</li>
 *   <li>On SESSION_EXPIRED/UNAUTHORIZED it asks the {@link TokenProvider} to refresh once and retries.</li>
 *   <li>Idempotent GETs are retried once on NETWORK_ERROR/SERVER_ERROR.</li>
 *   <li>Every failure surfaces as a normalized {@link BloxaException}.</li>
 * </ul>
 * Blocking by design: services call it from background executors, never the FX thread.
 */
public final class SupabaseClient {

    /** Supplies and refreshes the access token (implemented by AuthService). */
    public interface TokenProvider {
        Optional<String> accessToken();
        /** @return true if a new token is now available. */
        boolean refreshAfterRejection(String rejectedToken);
    }

    public record Page<T>(List<T> items, int total) {}

    private final AppConfig config;
    private final HttpTransport transport;
    private final ErrorMapper errors = ErrorMapper.shared();
    private volatile TokenProvider tokens = new TokenProvider() {
        public Optional<String> accessToken() { return Optional.empty(); }
        public boolean refreshAfterRejection(String t) { return false; }
    };

    public SupabaseClient(AppConfig config, HttpTransport transport) {
        this.config = config;
        this.transport = transport;
    }

    public void setTokenProvider(TokenProvider provider) { this.tokens = provider; }

    public AppConfig config() { return config; }

    // ------------------------------------------------------------------ typed helpers

    public <T> T call(Endpoints.Route route, Object body, TypeReference<T> type) {
        String json = execute(route, body, Map.of(), true).body();
        return json == null || json.isBlank() ? null : Json.read(json, type);
    }

    public <T> T call(Endpoints.Route route, Object body, Class<T> type) {
        String json = execute(route, body, Map.of(), true).body();
        return json == null || json.isBlank() ? null : Json.read(json, type);
    }

    public void callVoid(Endpoints.Route route, Object body) {
        execute(route, body, Map.of(), true);
    }

    /** GET returning a list; with Prefer: count=exact so the total is known for pagination. */
    public <T> Page<T> page(Endpoints.Route route, int limit, int offset, TypeReference<List<T>> type) {
        Endpoints.Route r = route.query("limit", Integer.toString(limit)).query("offset", Integer.toString(offset));
        HttpTransport.Response resp = execute(r, null, Map.of("Prefer", "count=exact"), true);
        List<T> items = Json.read(resp.body(), type);
        return new Page<>(items, parseTotal(resp.header("Content-Range"), items.size()));
    }

    /** POST/PATCH returning the written row(s). PostgREST returns arrays; we take the first. */
    public <T> T write(Endpoints.Route route, Object body, Class<T> type) {
        HttpTransport.Response resp = execute(route, body, Map.of("Prefer", "return=representation"), true);
        var node = Json.read(resp.body(), com.fasterxml.jackson.databind.JsonNode.class);
        var first = node.isArray() ? (node.isEmpty() ? null : node.get(0)) : node;
        if (first == null) throw new BloxaException("NOT_FOUND", errors.defaultMessage("NOT_FOUND"));
        return Json.mapper().convertValue(first, type);
    }

    /** Upserts with merge-duplicates resolution. */
    public void upsert(Endpoints.Route route, Object body) {
        execute(route, body, Map.of("Prefer", "resolution=merge-duplicates,return=minimal"), true);
    }

    /** Uploads raw bytes to Storage at bucket/path (upsert). */
    public void upload(String bucket, String path, byte[] bytes, String contentType) {
        Endpoints.Route r = new Endpoints.Route("POST", "/storage/v1/object/" + bucket + "/" + path);
        Map<String, String> h = Map.of("Content-Type", contentType, "x-upsert", "true");
        executeRaw(r, bytes, h, true);
    }

    public String publicObjectUrl(String bucket, String path) {
        return config.supabaseUrl() + "/storage/v1/object/public/" + bucket + "/" + path;
    }

    // ------------------------------------------------------------------ core

    public HttpTransport.Response execute(Endpoints.Route route, Object body, Map<String, String> extraHeaders, boolean allowRefresh) {
        byte[] bytes = body == null ? null : Json.write(body).getBytes(StandardCharsets.UTF_8);
        Map<String, String> h = new LinkedHashMap<>(extraHeaders);
        if (bytes != null) h.putIfAbsent("Content-Type", "application/json");
        return executeRaw(route, bytes, h, allowRefresh);
    }

    private HttpTransport.Response executeRaw(Endpoints.Route route, byte[] body, Map<String, String> extraHeaders, boolean allowRefresh) {
        boolean idempotent = "GET".equals(route.method());
        int attempts = idempotent ? 2 : 1;
        BloxaException last = null;
        for (int attempt = 0; attempt < attempts; attempt++) {
            Optional<String> token = isAuthRoute(route) ? Optional.empty() : tokens.accessToken();
            try {
                HttpTransport.Response resp = transport.send(buildRequest(route, body, extraHeaders, token));
                if (resp.status() < 400) return resp;
                BloxaException err = errors.fromResponse(resp.status(), resp.body());
                if (err.isAuthFailure() && allowRefresh && token.isPresent() && tokens.refreshAfterRejection(token.get())) {
                    return executeRaw(route, body, extraHeaders, false);
                }
                if (!(idempotent && "SERVER_ERROR".equals(err.code()))) throw err;
                last = err;
            } catch (IOException e) {
                last = errors.transportFailure(e);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw errors.transportFailure(e);
            }
        }
        throw last;
    }

    private HttpTransport.Request buildRequest(Endpoints.Route route, byte[] body, Map<String, String> extra, Optional<String> token) {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("apikey", config.publishableKey());
        headers.put("Accept", "application/json");
        headers.put("X-Client-Info", "bloxa-desktop/2.0.0");
        token.ifPresent(t -> headers.put("Authorization", "Bearer " + t));
        headers.putAll(extra);
        return new HttpTransport.Request(route.method(), URI.create(config.supabaseUrl() + route.pathAndQuery()), headers, body);
    }

    private static boolean isAuthRoute(Endpoints.Route route) {
        return route.pathAndQuery().startsWith("/auth/v1/token") || route.pathAndQuery().startsWith("/auth/v1/signup")
                || route.pathAndQuery().startsWith("/auth/v1/recover");
    }

    static int parseTotal(String contentRange, int fallback) {
        if (contentRange == null) return fallback;
        int slash = contentRange.indexOf('/');
        if (slash < 0) return fallback;
        String t = contentRange.substring(slash + 1);
        try {
            return "*".equals(t) ? fallback : Integer.parseInt(t);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
