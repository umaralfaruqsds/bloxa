package com.bloxa.storage;

import com.bloxa.models.Auth;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

/** Non-persistent store used where no OS credential protection is available (and in tests). */
public final class MemorySessionStore implements SessionStore {
    private final AtomicReference<Auth.Session> session = new AtomicReference<>();

    @Override public Optional<Auth.Session> load() { return Optional.ofNullable(session.get()); }
    @Override public void save(Auth.Session s) { session.set(s); }
    @Override public void clear() { session.set(null); }
    @Override public boolean isPersistent() { return false; }
}
