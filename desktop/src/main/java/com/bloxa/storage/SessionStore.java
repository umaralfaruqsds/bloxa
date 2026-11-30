package com.bloxa.storage;

import com.bloxa.models.Auth;

import java.nio.file.Path;
import java.util.Locale;
import java.util.Optional;

/** Persists the auth session. Implementations MUST use OS-level protection; never plain-text files. */
public interface SessionStore {
    Optional<Auth.Session> load();
    void save(Auth.Session session);
    void clear();

    /** True if sessions survive app restarts on this platform. */
    boolean isPersistent();

    /** Windows: DPAPI-encrypted file. Other OSes: memory only (user signs in each launch) until a keychain backend exists. */
    static SessionStore forPlatform(Path dataDir) {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (os.contains("win")) {
            try {
                return new DpapiSessionStore(dataDir.resolve("session.dpapi"));
            } catch (LinkageError e) {
                // JNA unavailable: fall through to the safe in-memory store.
            }
        }
        return new MemorySessionStore();
    }
}
