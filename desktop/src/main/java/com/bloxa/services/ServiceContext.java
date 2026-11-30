package com.bloxa.services;

import com.bloxa.authentication.AuthService;
import com.bloxa.core.BloxaException;
import com.bloxa.core.ErrorMapper;
import com.bloxa.networking.SupabaseClient;
import com.bloxa.storage.CacheStore;
import com.fasterxml.jackson.core.type.TypeReference;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;

/** Shared plumbing for services: background executor, client, auth and offline cache. */
public final class ServiceContext implements AutoCloseable {
    private final SupabaseClient client;
    private final AuthService auth;
    private final CacheStore cache;
    private final ExecutorService io = Executors.newFixedThreadPool(4, r -> {
        Thread t = new Thread(r, "bloxa-io");
        t.setDaemon(true);
        return t;
    });

    public ServiceContext(SupabaseClient client, AuthService auth, CacheStore cache) {
        this.client = client;
        this.auth = auth;
        this.cache = cache;
        auth.addListener(s -> cache.switchUser(s.map(x -> x.user().id()).orElse(null)));
        cache.switchUser(auth.userId().orElse(null));
    }

    public SupabaseClient client() { return client; }
    public AuthService auth() { return auth; }
    public CacheStore cache() { return cache; }

    public UUID requireUserId() {
        return auth.userId().orElseThrow(() -> new BloxaException("UNAUTHORIZED", ErrorMapper.shared().defaultMessage("UNAUTHORIZED")));
    }

    public <T> CompletableFuture<T> async(Supplier<T> work) {
        return CompletableFuture.supplyAsync(work, io);
    }

    public CompletableFuture<Void> run(Runnable work) {
        return CompletableFuture.runAsync(work, io);
    }

    /**
     * Network-first read with offline fallback: on success the cache is refreshed; on NETWORK_ERROR the
     * last cached copy (if any) is returned flagged as stale. Other errors propagate unchanged.
     */
    public <T> CompletableFuture<Loaded<T>> cached(String key, TypeReference<T> type, Supplier<T> fetch) {
        return async(() -> {
            try {
                T value = fetch.get();
                cache.put(key, value);
                return Loaded.fresh(value);
            } catch (BloxaException e) {
                if (e.isOffline()) {
                    var hit = cache.get(key, type);
                    if (hit.isPresent()) return new Loaded<>(hit.get().data(), true, hit.get().savedAt());
                }
                throw e;
            }
        });
    }

    @Override
    public void close() { io.shutdownNow(); }
}
