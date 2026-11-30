package com.bloxa.storage;

import com.bloxa.serialization.Json;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Comparator;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Offline cache of NON-SECRET API data (games, profile, catalog...). One directory per user id so
 * accounts never see each other's data. Writes are atomic; unreadable entries are treated as misses.
 * Envelope: {"saved_at": ISO-8601, "data": <payload>}.
 */
public final class CacheStore {
    private static final Pattern KEY = Pattern.compile("^[a-z0-9_.-]{1,80}$");
    private final Path root;
    private volatile Path userDir;

    public record Entry<T>(T data, Instant savedAt) {}

    public CacheStore(Path root) {
        this.root = root;
        this.userDir = root.resolve("anonymous");
    }

    public void switchUser(UUID userId) {
        this.userDir = root.resolve(userId == null ? "anonymous" : userId.toString());
    }

    public <T> Optional<Entry<T>> get(String key, TypeReference<T> type) {
        Path f = file(key);
        if (!Files.isRegularFile(f)) return Optional.empty();
        try {
            JsonNode env = Json.mapper().readTree(Files.readString(f, StandardCharsets.UTF_8));
            T data = Json.mapper().convertValue(env.get("data"), type);
            return Optional.of(new Entry<>(data, Instant.parse(env.get("saved_at").asText())));
        } catch (IOException | RuntimeException e) {
            return Optional.empty();
        }
    }

    public void put(String key, Object value) {
        ObjectNode env = Json.mapper().createObjectNode();
        env.put("saved_at", Instant.now().toString());
        env.set("data", Json.mapper().valueToTree(value));
        try {
            AtomicFiles.write(file(key), Json.mapper().writeValueAsBytes(env));
        } catch (IOException e) {
            // A failed cache write must never break the app or corrupt the previous entry.
        }
    }

    public void invalidate(String key) {
        try {
            Files.deleteIfExists(file(key));
        } catch (IOException ignored) {
            // best effort
        }
    }

    /** Removes every cached entry for the current user (sign-out). */
    public void clearUser() {
        Path dir = userDir;
        if (!Files.isDirectory(dir)) return;
        try (Stream<Path> s = Files.walk(dir)) {
            s.sorted(Comparator.reverseOrder()).forEach(p -> {
                try { Files.deleteIfExists(p); } catch (IOException ignored) { /* best effort */ }
            });
        } catch (IOException ignored) {
            // best effort
        }
    }

    private Path file(String key) {
        if (!KEY.matcher(key).matches()) throw new IllegalArgumentException("Bad cache key: " + key);
        return userDir.resolve(key + ".json");
    }
}
