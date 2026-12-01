package com.bloxa.services;

import com.bloxa.core.BloxaException;
import com.bloxa.models.Games;
import com.bloxa.networking.Endpoints;
import com.bloxa.serialization.Json;
import com.fasterxml.jackson.core.type.TypeReference;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Developer program and publishing workflow (see docs/ARCHITECTURE.md#publishing). */
public final class DeveloperService {
    private static final TypeReference<List<Games.DeveloperProfile>> DEV_PROFILE = new TypeReference<>() {};
    private static final TypeReference<List<Games.DeveloperPermissions>> DEV_PERMS = new TypeReference<>() {};
    private static final TypeReference<List<Games.Game>> GAMES = new TypeReference<>() {};
    private static final TypeReference<List<Games.GameVersion>> VERSIONS = new TypeReference<>() {};
    private static final TypeReference<List<Games.DailyStat>> STATS = new TypeReference<>() {};
    public static final long MAX_PACKAGE_BYTES = 50L * 1024 * 1024;

    public record DeveloperState(Optional<Games.DeveloperProfile> profile, Optional<Games.DeveloperPermissions> permissions) {
        public boolean canPublish() { return permissions.map(Games.DeveloperPermissions::canPublish).orElse(false); }
    }

    private final ServiceContext ctx;

    public DeveloperService(ServiceContext ctx) { this.ctx = ctx; }

    public CompletableFuture<DeveloperState> state() {
        return ctx.async(() -> {
            UUID me = ctx.requireUserId();
            var p = ctx.client().call(Endpoints.Route.of(Endpoints.DEVELOPER_PROFILE).with("id", me), null, DEV_PROFILE);
            var perms = ctx.client().call(Endpoints.Route.of(Endpoints.DEVELOPER_PERMISSIONS).with("id", me), null, DEV_PERMS);
            return new DeveloperState(p.stream().findFirst(), perms.stream().findFirst());
        });
    }

    public CompletableFuture<Void> apply(String studioName, String about, String website) {
        Map<String, Object> args = new HashMap<>();
        args.put("p_studio_name", studioName);
        args.put("p_about", about == null ? "" : about);
        args.put("p_website", website == null || website.isBlank() ? null : website.strip());
        return ctx.run(() -> ctx.client().callVoid(Endpoints.Route.of(Endpoints.APPLY_DEVELOPER), args));
    }

    public CompletableFuture<List<Games.Game>> myGames() {
        return ctx.async(() -> ctx.client().call(Endpoints.Route.of(Endpoints.MY_GAMES).with("id", ctx.requireUserId()), null, GAMES));
    }

    public CompletableFuture<Games.Game> createGame(Games.GameCreate create) {
        return ctx.async(() -> ctx.client().write(Endpoints.Route.of(Endpoints.CREATE_GAME), create, Games.Game.class));
    }

    public CompletableFuture<Games.Game> updateGame(UUID gameId, Games.GameUpdate update) {
        return ctx.async(() -> ctx.client().write(Endpoints.Route.of(Endpoints.UPDATE_GAME).with("id", gameId), update, Games.Game.class));
    }

    /** Uploads a thumbnail to game-media/{game_id}/thumb-{n}.png and sets thumbnail_url. */
    public CompletableFuture<Games.Game> uploadThumbnail(UUID gameId, byte[] png) {
        return ctx.async(() -> {
            if (png.length > 5 * 1024 * 1024) throw new BloxaException("VALIDATION_FAILED", "Thumbnails must be 5 MB or smaller.");
            String path = gameId + "/thumb-" + System.currentTimeMillis() + ".png";
            ctx.client().upload("game-media", path, png, "image/png");
            return ctx.client().write(Endpoints.Route.of(Endpoints.UPDATE_GAME).with("id", gameId),
                    new Games.GameUpdate(null, null, null, ctx.client().publicObjectUrl("game-media", path)), Games.Game.class);
        });
    }

    public CompletableFuture<List<Games.GameVersion>> versions(UUID gameId) {
        return ctx.async(() -> ctx.client().call(Endpoints.Route.of(Endpoints.GAME_VERSIONS).with("id", gameId), null, VERSIONS));
    }

    public CompletableFuture<List<Games.DailyStat>> stats(UUID gameId) {
        return ctx.async(() -> ctx.client().call(Endpoints.Route.of(Endpoints.GAME_STATS).with("id", gameId), null, STATS));
    }

    /**
     * Full publish flow for one package: validate locally (same rules as the server), create the version,
     * upload to game-packages/{game_id}/v{label}.bloxa, then submit for moderation review.
     */
    public CompletableFuture<Void> publishVersion(UUID gameId, String versionLabel, String changelog, byte[] packageZip) {
        return ctx.run(() -> {
            Games.PackageManifest manifest = readAndValidateManifest(packageZip);
            Games.GameVersion v = ctx.client().write(Endpoints.Route.of(Endpoints.CREATE_VERSION),
                    new Games.VersionCreate(gameId, versionLabel, changelog == null ? "" : changelog), Games.GameVersion.class);
            String path = gameId + "/v" + versionLabel + ".bloxa";
            ctx.client().upload("game-packages", path, packageZip, "application/zip");
            Map<String, Object> args = new HashMap<>();
            args.put("p_version_id", v.id());
            args.put("p_package_path", path);
            args.put("p_package_sha256", sha256(packageZip));
            args.put("p_manifest", manifest);
            ctx.client().callVoid(Endpoints.Route.of(Endpoints.SUBMIT_VERSION), args);
        });
    }

    /** The newest uploaded package of one of the developer's own games (any status), for editing in BLOXA Studio. */
    public CompletableFuture<java.util.Optional<byte[]>> latestPackage(UUID gameId) {
        return ctx.async(() -> {
            List<Games.GameVersion> list = ctx.client().call(Endpoints.Route.of(Endpoints.GAME_VERSIONS).with("id", gameId), null, VERSIONS);
            for (Games.GameVersion v : list) {
                if (v.packagePath() == null) continue;
                return java.util.Optional.of(ctx.client().download("game-packages", v.packagePath(), (int) MAX_PACKAGE_BYTES));
            }
            return java.util.Optional.<byte[]>empty();
        });
    }

    /** Next free version label after the developer's existing versions (1.0.0 when there are none). */
    public static String nextFreeVersion(List<Games.GameVersion> existing) {
        int[] best = null;
        for (Games.GameVersion v : existing) {
            String n = normalizeVersion(v.versionLabel());
            if (n == null) continue;
            int[] p = java.util.Arrays.stream(n.split("\\.")).mapToInt(Integer::parseInt).toArray();
            if (best == null || java.util.Arrays.compare(p, best) > 0) best = p;
        }
        return best == null ? "1.0.0" : nextVersion(best[0] + "." + best[1] + "." + best[2]);
    }

    /** Deletes one of my games (any status) and its files; the exact title must be typed to confirm. */
    public CompletableFuture<Void> deleteGame(UUID gameId, String confirmTitle) {
        return ctx.run(() -> ctx.client().call(Endpoints.Route.of("POST /functions/v1/delete-game"),
                Map.of("game_id", gameId.toString(), "confirm_title", confirmTitle == null ? "" : confirmTitle),
                new com.fasterxml.jackson.core.type.TypeReference<Map<String, Object>>() {}));
    }

    public CompletableFuture<Void> withdraw(UUID gameId) {
        return ctx.run(() -> ctx.client().callVoid(Endpoints.Route.of(Endpoints.WITHDRAW_PUBLICATION), Map.of("p_game_id", gameId)));
    }

    /** Mirrors private.validate_manifest + the package schema. Never executes anything from the package. */
    public static Games.PackageManifest readAndValidateManifest(byte[] zip) {
        if (zip.length == 0 || zip.length > MAX_PACKAGE_BYTES) {
            throw new BloxaException("INVALID_PACKAGE", "Packages must be between 1 byte and 50 MB.");
        }
        byte[] manifestBytes = null;
        boolean entrySceneFound = false;
        String entryScene = null;
        int entries = 0;
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zip))) {
            ZipEntry e;
            Map<String, Boolean> names = new HashMap<>();
            while ((e = in.getNextEntry()) != null) {
                if (++entries > 2000) throw new BloxaException("INVALID_PACKAGE", "Too many files in package.");
                String name = e.getName();
                if (name.startsWith("/") || name.contains("..") || name.contains("\\")) {
                    throw new BloxaException("INVALID_PACKAGE", "Package contains an unsafe path: " + name);
                }
                String lower = name.toLowerCase(java.util.Locale.ROOT);
                if (lower.matches(".*\\.(exe|dll|so|dylib|jar|class|js|lua|py|sh|bat|cmd|ps1|wasm|apk|dex)$")) {
                    throw new BloxaException("INVALID_PACKAGE", "Executable files are not allowed in V2 packages: " + name);
                }
                names.put(name, true);
                if ("manifest.json".equals(name)) manifestBytes = in.readNBytes(64 * 1024);
            }
            if (manifestBytes == null) throw new BloxaException("INVALID_PACKAGE", "manifest.json is missing.");
            var node = Json.mapper().readTree(manifestBytes);
            if (node.has("scripts")) throw new BloxaException("INVALID_PACKAGE", "Scripts are not allowed in V2 packages.");
            Games.PackageManifest m = Json.mapper().treeToValue(node, Games.PackageManifest.class);
            if (!"bloxa-package".equals(m.format()) || !"1".equals(m.formatVersion()) || !"bloxa-scene-v1".equals(m.runtime())
                    || m.entryScene() == null || !m.entryScene().matches("^scenes/[A-Za-z0-9_-]{1,64}\\.json$")
                    || m.title() == null || m.title().length() < 3 || m.title().length() > 60) {
                throw new BloxaException("INVALID_PACKAGE", "manifest.json does not match the BLOXA package format v1.");
            }
            entryScene = m.entryScene();
            entrySceneFound = names.containsKey(entryScene);
            if (!entrySceneFound) throw new BloxaException("INVALID_PACKAGE", "Entry scene " + entryScene + " is missing.");
            return m;
        } catch (IOException ex) {
            throw new BloxaException("INVALID_PACKAGE", "The file is not a valid .bloxa (ZIP) package.", ex);
        }
    }

    static String sha256(byte[] data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** "" -> 1.0.0, "1" -> 1.0.0, "1.2" -> 1.2.0, "v1.2.3" -> 1.2.3; null if it is not a version number. */
    public static String normalizeVersion(String raw) {
        String t = raw == null ? "" : raw.strip();
        if (t.startsWith("v") || t.startsWith("V")) t = t.substring(1);
        if (t.isEmpty()) return "1.0.0";
        if (!t.matches("\\d{1,4}(\\.\\d{1,4}){0,2}")) return null;
        String[] p = t.split("\\.");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 3; i++) {
            if (i > 0) sb.append('.');
            sb.append(i < p.length ? Integer.parseInt(p[i]) : 0);
        }
        return sb.toString();
    }

    /** Suggested label for the next submission (1.0.0 -> 1.0.1). */
    public static String nextVersion(String v) {
        String[] p = v.split("\\.");
        return p[0] + "." + p[1] + "." + Math.min(9999, Integer.parseInt(p[2]) + 1);
    }
}
