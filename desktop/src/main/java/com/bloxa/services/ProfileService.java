package com.bloxa.services;

import com.bloxa.core.BloxaException;
import com.bloxa.models.Profiles;
import com.bloxa.networking.Endpoints;
import com.fasterxml.jackson.core.type.TypeReference;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Account & profile operations. Cache key "my_account" is invalidated on every successful write. */
public final class ProfileService {
    private static final TypeReference<Profiles.MyAccount> ACCOUNT = new TypeReference<>() {};
    private static final TypeReference<List<Profiles.Profile>> PROFILES = new TypeReference<>() {};
    private final ServiceContext ctx;

    public ProfileService(ServiceContext ctx) { this.ctx = ctx; }

    public CompletableFuture<Loaded<Profiles.MyAccount>> myAccount() {
        return ctx.cached("my_account", ACCOUNT,
                () -> ctx.client().call(Endpoints.Route.of(Endpoints.MY_ACCOUNT), Map.of(), ACCOUNT));
    }

    public CompletableFuture<Profiles.Profile> profile(UUID id) {
        return ctx.async(() -> first(ctx.client().call(Endpoints.Route.of(Endpoints.PROFILE_BY_ID).with("id", id), null, PROFILES)));
    }

    private static final java.util.regex.Pattern USERNAME = java.util.regex.Pattern.compile("^[A-Za-z0-9_]{3,20}$");

    public CompletableFuture<Profiles.Profile> profileByUsername(String rawUsername) {
        String username = rawUsername == null ? "" : rawUsername.strip();
        // Same rule as the database; anything else can never match, and wildcards ('*', '%') must never reach ilike.
        if (!USERNAME.matcher(username).matches()) {
            return CompletableFuture.failedFuture(new BloxaException("NOT_FOUND", "No player with that username."));
        }
        // '_' is a single-character wildcard in ILIKE: escape it so "U_dev" cannot match "UXdev".
        return ctx.async(() -> ctx.client().call(Endpoints.Route.of(Endpoints.PROFILE_BY_USERNAME).with("username", Endpoints.likeLiteral(username)), null, PROFILES)
                .stream().filter(p -> p.username().equalsIgnoreCase(username)).findFirst()
                .orElseThrow(() -> new BloxaException("NOT_FOUND", "No player with that username.")));
    }

    public CompletableFuture<Profiles.Profile> updateProfile(Profiles.ProfileUpdate update) {
        return ctx.async(() -> {
            UUID me = ctx.requireUserId();
            Profiles.Profile p = ctx.client().write(Endpoints.Route.of(Endpoints.UPDATE_PROFILE).with("id", me), update, Profiles.Profile.class);
            ctx.cache().invalidate("my_account");
            return p;
        });
    }

    public CompletableFuture<Void> updateSettings(Profiles.SettingsUpdate update) {
        return ctx.run(() -> {
            UUID me = ctx.requireUserId();
            ctx.client().execute(Endpoints.Route.of(Endpoints.UPDATE_SETTINGS).with("id", me), update, Map.of("Prefer", "return=minimal"), true);
            ctx.cache().invalidate("my_account");
        });
    }

    /** Uploads a profile picture to profile-assets/{uid}/avatar-{n}.png and points avatar_url at it. */
    public CompletableFuture<Profiles.Profile> uploadAvatar(byte[] png) {
        return ctx.async(() -> {
            if (png.length > 2 * 1024 * 1024) throw new BloxaException("VALIDATION_FAILED", "Images must be 2 MB or smaller.");
            UUID me = ctx.requireUserId();
            String path = me + "/avatar-" + System.currentTimeMillis() + ".png";
            ctx.client().upload("profile-assets", path, png, "image/png");
            String url = ctx.client().publicObjectUrl("profile-assets", path);
            Profiles.Profile p = ctx.client().write(Endpoints.Route.of(Endpoints.UPDATE_PROFILE).with("id", me),
                    new Profiles.ProfileUpdate(null, null, url, null), Profiles.Profile.class);
            ctx.cache().invalidate("my_account");
            return p;
        });
    }

    private static <T> T first(List<T> list) {
        if (list == null || list.isEmpty()) throw new BloxaException("NOT_FOUND", "We couldn't find that.");
        return list.get(0);
    }
}
