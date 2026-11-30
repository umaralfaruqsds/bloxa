package com.bloxa.core;

import com.bloxa.serialization.Json;
import com.fasterxml.jackson.databind.JsonNode;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.HashMap;
import java.util.Map;

/**
 * Normalizes raw Supabase responses into {@link BloxaException} using the shared table
 * {@code shared/contracts/common/error-codes.json} (packaged at /contracts/common/error-codes.json).
 * The algorithm is specified in that file and implemented identically in
 * android/native/core/error_handling/error_mapper.cpp.
 */
public final class ErrorMapper {
    private static volatile ErrorMapper shared;

    private final Map<String, String> postgrest = new HashMap<>();
    private final Map<String, String> auth = new HashMap<>();
    private final Map<String, String> httpStatus = new HashMap<>();
    private final Map<String, String> defaults = new HashMap<>();

    ErrorMapper(JsonNode table) {
        table.get("postgrest_codes").fields().forEachRemaining(e -> postgrest.put(e.getKey(), e.getValue().asText()));
        table.get("auth_codes").fields().forEachRemaining(e -> auth.put(e.getKey(), e.getValue().asText()));
        table.get("http_status").fields().forEachRemaining(e -> httpStatus.put(e.getKey(), e.getValue().asText()));
        table.get("default_messages").fields().forEachRemaining(e -> defaults.put(e.getKey(), e.getValue().asText()));
    }

    public static ErrorMapper shared() {
        ErrorMapper m = shared;
        if (m == null) {
            synchronized (ErrorMapper.class) {
                if (shared == null) {
                    try (InputStream in = ErrorMapper.class.getResourceAsStream("/contracts/common/error-codes.json")) {
                        if (in == null) throw new IllegalStateException("contracts/common/error-codes.json missing from classpath");
                        shared = new ErrorMapper(Json.mapper().readTree(in));
                    } catch (IOException e) {
                        throw new UncheckedIOException(e);
                    }
                }
                m = shared;
            }
        }
        return m;
    }

    public String defaultMessage(String code) {
        return defaults.getOrDefault(code, defaults.get("UNKNOWN"));
    }

    public BloxaException transportFailure(Throwable cause) {
        return new BloxaException("NETWORK_ERROR", defaultMessage("NETWORK_ERROR"), cause);
    }

    /** Maps an HTTP error response (status >= 400) to the normalized error. */
    public BloxaException fromResponse(int status, String body) {
        JsonNode node = parseObject(body);
        if (node != null) {
            JsonNode codeNode = node.get("code");
            if (codeNode != null && codeNode.isTextual()) {
                String pgCode = codeNode.asText();
                if ("P0001".equals(pgCode)) {
                    String code = text(node, "message");
                    if (code == null || !defaults.containsKey(code)) code = "UNKNOWN";
                    String msg = text(node, "details");
                    return new BloxaException(code, msg != null ? msg : defaultMessage(code));
                }
                String mapped = postgrest.get(pgCode);
                if (mapped != null) return new BloxaException(mapped, defaultMessage(mapped));
            }
            String errorCode = text(node, "error_code");
            if (errorCode != null) {
                String mapped = auth.getOrDefault(errorCode, "AUTH_ERROR");
                String msg = text(node, "msg");
                return new BloxaException(mapped, msg != null ? msg : defaultMessage(mapped));
            }
            String oauthError = text(node, "error");
            if (oauthError != null) {
                String mapped = auth.getOrDefault(oauthError, "AUTH_ERROR");
                String msg = text(node, "error_description");
                return new BloxaException(mapped, msg != null ? msg : defaultMessage(mapped));
            }
        }
        String mapped = status >= 500 ? "SERVER_ERROR" : httpStatus.getOrDefault(Integer.toString(status), "UNKNOWN");
        return new BloxaException(mapped, defaultMessage(mapped));
    }

    private static JsonNode parseObject(String body) {
        if (body == null || body.isBlank()) return null;
        try {
            JsonNode n = Json.mapper().readTree(body);
            return n != null && n.isObject() ? n : null;
        } catch (IOException e) {
            return null;
        }
    }

    private static String text(JsonNode node, String field) {
        JsonNode v = node.get(field);
        if (v == null || !v.isTextual()) return null;
        String s = v.asText().trim();
        return s.isEmpty() ? null : s;
    }
}
