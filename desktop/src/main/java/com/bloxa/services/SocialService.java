package com.bloxa.services;

import com.bloxa.models.Social;
import com.bloxa.networking.Endpoints;
import com.fasterxml.jackson.core.type.TypeReference;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Friends, blocking, reporting and notifications (no private messaging in V2 by design). */
public final class SocialService {
    private static final TypeReference<List<Social.FriendEntry>> FRIENDS = new TypeReference<>() {};
    private static final TypeReference<List<Social.Notification>> NOTIFICATIONS = new TypeReference<>() {};
    private static final TypeReference<List<Social.BlockedUser>> BLOCKED = new TypeReference<>() {};
    private final ServiceContext ctx;

    public SocialService(ServiceContext ctx) { this.ctx = ctx; }

    public CompletableFuture<Loaded<List<Social.FriendEntry>>> friends() {
        return ctx.cached("friends", FRIENDS, () -> ctx.client().call(Endpoints.Route.of(Endpoints.LIST_FRIENDS), Map.of(), FRIENDS));
    }

    public CompletableFuture<Social.FriendEntry> sendRequest(String username) {
        return ctx.async(() -> {
            var r = ctx.client().call(Endpoints.Route.of(Endpoints.SEND_FRIEND_REQUEST), Map.of("p_username", username.strip()), Social.FriendEntry.class);
            ctx.cache().invalidate("friends");
            return r;
        });
    }

    public CompletableFuture<Void> respond(UUID friendshipId, boolean accept) {
        return ctx.run(() -> {
            ctx.client().callVoid(Endpoints.Route.of(Endpoints.RESPOND_FRIEND_REQUEST), Map.of("p_friendship_id", friendshipId, "p_accept", accept));
            ctx.cache().invalidate("friends");
        });
    }

    public CompletableFuture<Void> removeFriend(UUID userId) {
        return ctx.run(() -> {
            ctx.client().callVoid(Endpoints.Route.of(Endpoints.REMOVE_FRIEND), Map.of("p_user_id", userId));
            ctx.cache().invalidate("friends");
        });
    }

    public CompletableFuture<Void> block(UUID userId) {
        return ctx.run(() -> {
            ctx.client().callVoid(Endpoints.Route.of(Endpoints.BLOCK_USER), Map.of("p_user_id", userId));
            ctx.cache().invalidate("friends");
        });
    }

    public CompletableFuture<Void> unblock(UUID userId) {
        return ctx.run(() -> ctx.client().callVoid(Endpoints.Route.of(Endpoints.UNBLOCK_USER), Map.of("p_user_id", userId)));
    }

    public CompletableFuture<List<Social.BlockedUser>> blocked() {
        return ctx.async(() -> ctx.client().call(Endpoints.Route.of(Endpoints.BLOCKED_USERS), null, BLOCKED));
    }

    public CompletableFuture<UUID> reportUser(UUID userId, Social.ReportReason reason, String details) {
        return ctx.async(() -> ctx.client().call(Endpoints.Route.of(Endpoints.REPORT_USER),
                Map.of("p_user_id", userId, "p_reason", reason, "p_details", details == null ? "" : details), UUID.class));
    }

    public CompletableFuture<UUID> reportGame(UUID gameId, Social.ReportReason reason, String details) {
        return ctx.async(() -> ctx.client().call(Endpoints.Route.of(Endpoints.REPORT_GAME),
                Map.of("p_game_id", gameId, "p_reason", reason, "p_details", details == null ? "" : details), UUID.class));
    }

    public CompletableFuture<Loaded<List<Social.Notification>>> notifications() {
        return ctx.cached("notifications", NOTIFICATIONS,
                () -> ctx.client().call(Endpoints.Route.of(Endpoints.NOTIFICATIONS).query("limit", "50"), null, NOTIFICATIONS));
    }

    public CompletableFuture<Integer> markAllRead() {
        return ctx.async(() -> ctx.client().call(Endpoints.Route.of(Endpoints.MARK_NOTIFICATIONS_READ), Map.of(), Integer.class));
    }
}
