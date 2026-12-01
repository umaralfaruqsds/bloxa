package com.bloxa.services;

import com.bloxa.core.BloxaException;
import com.bloxa.models.Games;
import com.bloxa.networking.Endpoints;
import com.bloxa.networking.SupabaseClient;
import com.fasterxml.jackson.core.type.TypeReference;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;

/** Discovery, details, library (favorites), reviews and play tracking. */
public final class GameService {
    public static final int PAGE_SIZE = 24;
    private static final TypeReference<List<Games.Game>> GAMES = new TypeReference<>() {};
    private static final TypeReference<List<Games.Category>> CATEGORIES = new TypeReference<>() {};
    private static final TypeReference<List<Games.Review>> REVIEWS = new TypeReference<>() {};
    private static final TypeReference<List<Games.Favorite>> FAVORITES = new TypeReference<>() {};
    private static final TypeReference<List<Games.GameVersion>> VERSIONS = new TypeReference<>() {};

    public enum Sort { POPULAR, NEWEST, TOP_RATED }

    public record Query(String search, Integer categoryId, Sort sort, int offset) {
        public static Query home() { return new Query(null, null, Sort.POPULAR, 0); }
    }

    private final ServiceContext ctx;

    public GameService(ServiceContext ctx) { this.ctx = ctx; }

    public CompletableFuture<Loaded<List<Games.Category>>> categories() {
        return ctx.cached("categories", CATEGORIES, () -> ctx.client().call(Endpoints.Route.of(Endpoints.CATEGORIES), null, CATEGORIES));
    }

    public CompletableFuture<SupabaseClient.Page<Games.Game>> discover(Query q) {
        return ctx.async(() -> ctx.client().page(route(q), PAGE_SIZE, q.offset(), GAMES));
    }

    /** First page of the default feed, cached for offline use. */
    public CompletableFuture<Loaded<List<Games.Game>>> homeFeed() {
        return ctx.cached("home_feed", GAMES, () -> ctx.client().page(route(Query.home()), PAGE_SIZE, 0, GAMES).items());
    }

    static Endpoints.Route route(Query q) {
        Endpoints.Route r = Endpoints.Route.of(Endpoints.GAMES_LIST);
        if (q.search() != null && !q.search().isBlank()) {
            String raw = q.search().strip();
            if (raw.length() > 60) raw = raw.substring(0, 60); // cap before escaping so an escape is never split
            String term = Endpoints.likeLiteral(raw).strip();
            if (!term.isEmpty()) r = r.query("title", "ilike.*" + term + "*");
        }
        if (q.categoryId() != null) r = r.query("category_id", "eq." + q.categoryId());
        String order = switch (q.sort() == null ? Sort.POPULAR : q.sort()) {
            case POPULAR -> "play_count.desc,published_at.desc";
            case NEWEST -> "published_at.desc";
            case TOP_RATED -> "rating_avg.desc.nullslast,rating_count.desc";
        };
        return r.query("order", order);
    }

    public CompletableFuture<Games.Game> game(UUID id) {
        return ctx.async(() -> ctx.client().call(Endpoints.Route.of(Endpoints.GAME_DETAIL).with("id", id), null, GAMES)
                .stream().findFirst().orElseThrow(() -> new BloxaException("NOT_FOUND", "This game isn't available.")));
    }

    public CompletableFuture<List<Games.Review>> reviews(UUID gameId) {
        return ctx.async(() -> ctx.client().call(Endpoints.Route.of(Endpoints.GAME_REVIEWS).with("id", gameId).query("limit", "50"), null, REVIEWS));
    }

    public CompletableFuture<Void> review(UUID gameId, int rating, String body) {
        if (rating < 1 || rating > 5) throw new BloxaException("VALIDATION_FAILED", "Ratings are 1 to 5 stars.");
        return ctx.run(() -> ctx.client().upsert(Endpoints.Route.of(Endpoints.UPSERT_REVIEW),
                new Games.ReviewUpsert(gameId, rating, body == null ? "" : body.strip())));
    }

    public CompletableFuture<Set<UUID>> favoriteIds() {
        return ctx.async(() -> ctx.client().call(Endpoints.Route.of(Endpoints.FAVORITES), null, FAVORITES)
                .stream().map(Games.Favorite::gameId).collect(Collectors.toSet()));
    }

    /** Library = favorited published games, cached for offline use. */
    public CompletableFuture<Loaded<List<Games.Game>>> library() {
        return ctx.cached("library", GAMES, () -> {
            List<UUID> ids = ctx.client().call(Endpoints.Route.of(Endpoints.FAVORITES), null, FAVORITES)
                    .stream().map(Games.Favorite::gameId).toList();
            if (ids.isEmpty()) return List.of();
            String in = ids.stream().map(UUID::toString).collect(Collectors.joining(",", "in.(", ")"));
            return ctx.client().call(Endpoints.Route.of(Endpoints.GAMES_LIST).query("id", in), null, GAMES);
        });
    }

    public CompletableFuture<Void> setFavorite(UUID gameId, boolean favorite) {
        return ctx.run(() -> {
            if (favorite) {
                ctx.client().execute(Endpoints.Route.of(Endpoints.ADD_FAVORITE), Map.of("game_id", gameId),
                        Map.of("Prefer", "return=minimal,resolution=ignore-duplicates"), true);
            } else {
                ctx.client().callVoid(Endpoints.Route.of(Endpoints.REMOVE_FAVORITE).with("id", gameId), null);
            }
            ctx.cache().invalidate("library");
        });
    }

    public CompletableFuture<Void> recordPlay(UUID gameId) {
        return ctx.run(() -> ctx.client().callVoid(Endpoints.Route.of(Endpoints.RECORD_PLAY), Map.of("p_game_id", gameId)));
    }

    // ------------------------------------------------------------------ recently viewed (device-local, per user)

    public static final int RECENT_LIMIT = 12;
    private static final TypeReference<List<Games.Game>> RECENT = GAMES;

    /**
     * Games this user opened on this device, newest first. Kept in the per-user offline cache (wiped on sign-out);
     * nothing is sent to the server. There is no play history yet because the game runtime ships in V2.1.
     */
    public List<Games.Game> recentlyViewed() {
        return ctx.cache().<List<Games.Game>>get("recent_games", RECENT).map(e -> e.data()).orElse(List.of());
    }

    public void markViewed(Games.Game g) {
        java.util.ArrayList<Games.Game> list = new java.util.ArrayList<>(recentlyViewed());
        list.removeIf(x -> x.id().equals(g.id()));
        list.add(0, g);
        while (list.size() > RECENT_LIMIT) list.remove(list.size() - 1);
        ctx.cache().put("recent_games", list);
    }

    /**
     * Downloads the approved package of a published game and validates it with the platform rules
     * (data only, no scripts). The bytes are handed to the BLOXA player; nothing in them is executed.
     */
    public CompletableFuture<byte[]> downloadPackage(Games.Game g) {
        return currentVersion(g).thenApplyAsync(v -> {
            Games.GameVersion version = v.filter(x -> x.packagePath() != null)
                    .orElseThrow(() -> new BloxaException("NOT_FOUND", "This game has no approved version to play yet."));
            byte[] bytes = ctx.client().download("game-packages", version.packagePath(), 50 * 1024 * 1024);
            if (version.packageSha256() != null && !version.packageSha256().equals(DeveloperService.sha256(bytes))) {
                throw new BloxaException("INVALID_PACKAGE", "The downloaded package does not match the approved version.");
            }
            DeveloperService.readAndValidateManifest(bytes);
            return bytes;
        });
    }

    /** The approved version players get (RLS exposes only approved versions of public games to players). */
    public CompletableFuture<java.util.Optional<Games.GameVersion>> currentVersion(Games.Game g) {
        return ctx.async(() -> ctx.client().call(Endpoints.Route.of(Endpoints.GAME_VERSIONS).with("id", g.id()), null, VERSIONS)
                .stream()
                .filter(v -> v.status() == Games.VersionStatus.APPROVED)
                .filter(v -> g.currentVersionId() == null || v.id().equals(g.currentVersionId()))
                .findFirst());
    }
}
