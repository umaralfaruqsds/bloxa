package com.bloxa.storage;

import com.bloxa.models.Auth;
import com.bloxa.serialization.Json;
import com.sun.jna.platform.win32.Crypt32Util;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

/**
 * Stores the session encrypted with Windows DPAPI (CryptProtectData, current-user scope).
 * Only the same Windows user on the same machine can decrypt it. The plaintext never touches disk.
 */
public final class DpapiSessionStore implements SessionStore {
    private static final byte[] ENTROPY = "bloxa-desktop-session-v1".getBytes(StandardCharsets.UTF_8);
    private final Path file;

    public DpapiSessionStore(Path file) {
        this.file = file;
        Crypt32Util.class.getName(); // fail fast (LinkageError) if JNA is missing
    }

    @Override
    public Optional<Auth.Session> load() {
        if (!Files.isRegularFile(file)) return Optional.empty();
        try {
            byte[] plain = Crypt32Util.cryptUnprotectData(Files.readAllBytes(file), ENTROPY, 0, null);
            return Optional.of(Json.read(new String(plain, StandardCharsets.UTF_8), Auth.Session.class));
        } catch (IOException | RuntimeException e) {
            clear(); // unreadable / tampered / different user: discard
            return Optional.empty();
        }
    }

    @Override
    public void save(Auth.Session session) {
        byte[] cipher = Crypt32Util.cryptProtectData(Json.write(session).getBytes(StandardCharsets.UTF_8), ENTROPY, 0, "BLOXA session", null);
        try {
            AtomicFiles.write(file, cipher);
        } catch (IOException e) {
            throw new IllegalStateException("Could not persist session", e);
        }
    }

    @Override
    public void clear() {
        try {
            Files.deleteIfExists(file);
        } catch (IOException ignored) {
            // best effort
        }
    }

    @Override public boolean isPersistent() { return true; }
}
