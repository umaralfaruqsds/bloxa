package com.bloxa.authentication;

import com.bloxa.core.BloxaException;
import com.bloxa.core.ErrorMapper;
import com.bloxa.models.Auth;
import com.bloxa.networking.Endpoints;
import com.bloxa.networking.SupabaseClient;
import com.bloxa.serialization.Json;
import com.bloxa.storage.SessionStore;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/**
 * Supabase Auth integration shared in behaviour with android/native/core/authentication.
 * Tokens are refreshed 60 s before expiry; refresh tokens rotate and are persisted atomically through the
 * {@link SessionStore}. A rejected refresh signs the user out everywhere in the app.
 */
public final class AuthService implements SupabaseClient.TokenProvider {
    public static final Pattern USERNAME = Pattern.compile("^[A-Za-z0-9_]{3,20}$");
    private static final long REFRESH_SKEW_SECONDS = 60;

    public static final int PASSWORD_MIN = 10;

    public enum SignUpOutcome { SIGNED_IN, CONFIRMATION_REQUIRED }

    /**
     * Client-side password policy (mirrors backend/supabase/config.toml and the C++ core). Empty when acceptable.
     * The server remains the authority; this only gives instant feedback.
     */
    public static Optional<String> passwordProblem(String password) {
        if (password == null || password.length() < PASSWORD_MIN) return Optional.of("Passwords need at least 10 characters.");
        boolean lower = password.chars().anyMatch(Character::isLowerCase);
        boolean upper = password.chars().anyMatch(Character::isUpperCase);
        boolean digit = password.chars().anyMatch(Character::isDigit);
        if (!lower || !upper || !digit) return Optional.of("Use upper- and lower-case letters and at least one number.");
        return Optional.empty();
    }

    private final SupabaseClient client;
    private final SessionStore store;
    private final List<Consumer<Optional<Auth.Session>>> listeners = new CopyOnWriteArrayList<>();
    private final Object refreshLock = new Object();
    private volatile Auth.Session session;

    public AuthService(SupabaseClient client, SessionStore store) {
        this.client = client;
        this.store = store;
        client.setTokenProvider(this);
    }

    public void addListener(Consumer<Optional<Auth.Session>> l) { listeners.add(l); }

    public Optional<Auth.Session> session() { return Optional.ofNullable(session); }

    public Optional<UUID> userId() { return session().map(s -> s.user().id()); }

    public boolean isPersistent() { return store.isPersistent(); }

    /** Restores a stored session at startup, refreshing it if needed. Returns true when signed in. */
    public boolean restore() {
        Optional<Auth.Session> stored = store.load();
        if (stored.isEmpty()) return false;
        session = stored.get();
        if (session.expiresWithin(REFRESH_SKEW_SECONDS)) {
            try {
                refresh(session.refreshToken());
            } catch (BloxaException e) {
                if (e.isOffline()) return true; // keep the session; offline cache is usable, refresh later
                return false;                    // refresh() already signed out
            }
        }
        notifyListeners();
        return session != null;
    }

    public SignUpOutcome signUp(String email, String password, String username, String displayName) {
        validateCredentials(email, password);
        passwordProblem(password).ifPresent(p -> { throw new BloxaException("VALIDATION_FAILED", p); });
        if (!USERNAME.matcher(username).matches()) {
            throw new BloxaException("VALIDATION_FAILED", "Usernames are 3-20 letters, numbers or underscores.");
        }
        String dn = displayName == null || displayName.isBlank() ? username : displayName.strip();
        if (dn.length() > 32) throw new BloxaException("VALIDATION_FAILED", "Display names are at most 32 characters.");
        Boolean available = client.call(Endpoints.Route.of(Endpoints.USERNAME_AVAILABLE), Map.of("p_username", username), Boolean.class);
        if (!Boolean.TRUE.equals(available)) {
            throw new BloxaException("USERNAME_TAKEN", ErrorMapper.shared().defaultMessage("USERNAME_TAKEN"));
        }
        JsonNode resp = client.call(Endpoints.Route.of(Endpoints.SIGN_UP),
                new Auth.SignUpRequest(email.strip(), password, new Auth.SignUpData(username, dn)), JsonNode.class);
        if (resp != null && resp.hasNonNull("access_token")) {
            adopt(Json.mapper().convertValue(resp, Auth.Session.class));
            return SignUpOutcome.SIGNED_IN;
        }
        return SignUpOutcome.CONFIRMATION_REQUIRED;
    }

    public void signIn(String email, String password) {
        validateCredentials(email, password);
        Auth.Session s = client.call(Endpoints.Route.of(Endpoints.SIGN_IN), new Auth.SignInRequest(email.strip(), password), Auth.Session.class);
        adopt(s);
    }

    public void requestPasswordReset(String email) {
        client.callVoid(Endpoints.Route.of(Endpoints.RECOVER), Map.of("email", email.strip()));
    }

    public void signOut() {
        Auth.Session s = session;
        if (s != null) {
            try {
                client.callVoid(Endpoints.Route.of(Endpoints.SIGN_OUT), null);
            } catch (BloxaException ignored) {
                // local sign-out still proceeds when offline / token already invalid
            }
        }
        clearSession();
    }

    // ------------------------------------------------------------------ TokenProvider

    @Override
    public Optional<String> accessToken() {
        Auth.Session s = session;
        if (s == null) return Optional.empty();
        if (s.expiresWithin(REFRESH_SKEW_SECONDS)) {
            try {
                refresh(s.refreshToken());
            } catch (BloxaException e) {
                if (!e.isOffline()) return Optional.empty();
            }
            s = session;
        }
        return s == null ? Optional.empty() : Optional.of(s.accessToken());
    }

    @Override
    public boolean refreshAfterRejection(String rejectedToken) {
        Auth.Session s = session;
        if (s == null) return false;
        try {
            if (!s.accessToken().equals(rejectedToken)) return true; // another thread already refreshed
            refresh(s.refreshToken());
            return session != null;
        } catch (BloxaException e) {
            return false;
        }
    }

    // ------------------------------------------------------------------ internals

    /** Single-flight refresh: concurrent callers wait and reuse the result. */
    void refresh(String usedRefreshToken) {
        synchronized (refreshLock) {
            Auth.Session current = session;
            if (current == null) throw new BloxaException("UNAUTHORIZED", ErrorMapper.shared().defaultMessage("UNAUTHORIZED"));
            if (!current.refreshToken().equals(usedRefreshToken)) return; // already rotated by another caller
            try {
                Auth.Session next = client.call(Endpoints.Route.of(Endpoints.REFRESH),
                        new Auth.RefreshRequest(current.refreshToken()), Auth.Session.class);
                adopt(next);
            } catch (BloxaException e) {
                if (!e.isOffline() && !e.isRetryable()) clearSession();
                throw e;
            }
        }
    }

    private void adopt(Auth.Session s) {
        if (s == null || s.accessToken() == null || s.refreshToken() == null || s.user() == null) {
            throw new BloxaException("AUTH_ERROR", ErrorMapper.shared().defaultMessage("AUTH_ERROR"));
        }
        if (s.expiresAt() <= 0) {
            s = new Auth.Session(s.accessToken(), s.tokenType(), s.expiresIn(), s.effectiveExpiresAt(), s.refreshToken(), s.user());
        }
        store.save(s);   // persist BEFORE publishing so a crash can't lose the rotated refresh token
        session = s;
        notifyListeners();
    }

    private void clearSession() {
        session = null;
        store.clear();
        notifyListeners();
    }

    private void notifyListeners() {
        Optional<Auth.Session> s = session();
        listeners.forEach(l -> l.accept(s));
    }

    private static void validateCredentials(String email, String password) {
        if (email == null || !email.strip().matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) {
            throw new BloxaException("VALIDATION_FAILED", "Please enter a valid email address.");
        }
        if (password == null || password.isEmpty()) {
            throw new BloxaException("VALIDATION_FAILED", "Please enter your password.");
        }
    }
}
