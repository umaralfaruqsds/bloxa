package com.bloxa.models;

import com.fasterxml.jackson.databind.JsonNode;

import java.time.OffsetDateTime;
import java.util.UUID;

/** Staff (moderator/admin) review queues. Rows are only readable by staff (RLS: private.is_staff()). */
public final class Staff {
    private Staff() {}

    public record Person(String username, String displayName) {
        public String label() {
            if (username == null) return "Unknown player";
            return (displayName != null && !displayName.isBlank() ? displayName + " " : "") + "@" + username;
        }
    }

    public record DeveloperApplication(UUID userId, String studioName, String about, String website,
                                       Games.ApplicationStatus applicationStatus, OffsetDateTime createdAt, Person applicant) {}

    public record PendingGame(String title, String description, Games.GameStatus status) {}

    public record PendingVersion(String versionLabel, String changelog, Long packageSize, JsonNode manifest) {}

    public record Publication(UUID id, UUID gameId, UUID versionId, OffsetDateTime submittedAt,
                              PendingGame game, PendingVersion version, Person submitter) {}

    public record ReportedGame(String title, Games.GameStatus status) {}

    public record UserReport(UUID id, UUID reportedUserId, Social.ReportReason reason, String details, String status,
                             OffsetDateTime createdAt, Person reporter, Person reported) {}

    public record GameReport(UUID id, UUID gameId, Social.ReportReason reason, String details, String status,
                             OffsetDateTime createdAt, Person reporter, ReportedGame game) {}
}
