package com.bloxa.services;

import java.time.Instant;

/** A value plus where it came from: fresh from the network, or a stale offline-cache copy. */
public record Loaded<T>(T value, boolean fromCache, Instant savedAt) {
    public static <T> Loaded<T> fresh(T value) { return new Loaded<>(value, false, Instant.now()); }
}
