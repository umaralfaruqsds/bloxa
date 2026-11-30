package com.bloxa.models;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.JsonNode;

import java.time.OffsetDateTime;
import java.util.UUID;

/** Social & notification contracts: shared/contracts/social, shared/contracts/notifications */
public final class Social {
    private Social() {}

    public enum FriendStatus { @JsonProperty("pending") PENDING, @JsonProperty("accepted") ACCEPTED }

    public enum Direction { @JsonProperty("incoming") INCOMING, @JsonProperty("outgoing") OUTGOING, @JsonProperty("mutual") MUTUAL }

    public record FriendEntry(UUID id, FriendStatus status, Direction direction, Profiles.ProfileSummary user,
                              OffsetDateTime createdAt) {}

    public enum NotificationKind {
        @JsonProperty("friend_request") FRIEND_REQUEST, @JsonProperty("friend_accepted") FRIEND_ACCEPTED,
        @JsonProperty("game_approved") GAME_APPROVED, @JsonProperty("game_rejected") GAME_REJECTED,
        @JsonProperty("developer_approved") DEVELOPER_APPROVED, @JsonProperty("developer_rejected") DEVELOPER_REJECTED,
        @JsonProperty("moderation_notice") MODERATION_NOTICE, @JsonProperty("reward_granted") REWARD_GRANTED,
        @JsonProperty("system") SYSTEM
    }

    public record Notification(UUID id, UUID userId, NotificationKind kind, JsonNode payload, OffsetDateTime readAt,
                               OffsetDateTime createdAt) {
        public boolean isUnread() { return readAt == null; }
    }

    public record BlockedUser(UUID blockedId, OffsetDateTime createdAt) {}

    public enum ReportReason {
        @JsonProperty("harassment") HARASSMENT, @JsonProperty("inappropriate_content") INAPPROPRIATE_CONTENT,
        @JsonProperty("cheating") CHEATING, @JsonProperty("scam") SCAM, @JsonProperty("impersonation") IMPERSONATION,
        @JsonProperty("personal_information") PERSONAL_INFORMATION, @JsonProperty("other") OTHER
    }
}
