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
            String term = q.search().strip().replaceAll("[%*,()]", " ");
            r = r.query("title", "ilike.*" + term + "*");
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
}
