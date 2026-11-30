package com.bloxa.models;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** Game & developer contracts: shared/contracts/games/*.schema.json */
public final class Games {
    private Games() {}

    public enum GameStatus {
        @JsonProperty("draft") DRAFT, @JsonProperty("pending") PENDING, @JsonProperty("published") PUBLISHED,
        @JsonProperty("rejected") REJECTED, @JsonProperty("removed") REMOVED
    }

    public enum VersionStatus {
        @JsonProperty("draft") DRAFT, @JsonProperty("submitted") SUBMITTED,
        @JsonProperty("approved") APPROVED, @JsonProperty("rejected") REJECTED
    }

    public enum ApplicationStatus {
        @JsonProperty("pending") PENDING, @JsonProperty("approved") APPROVED,
        @JsonProperty("rejected") REJECTED, @JsonProperty("revoked") REVOKED
    }

    public record DeveloperRef(String username, String displayName) {}

    public record Game(UUID id, UUID developerId, String title, String slug, String description, String thumbnailUrl,
                       Integer categoryId, GameStatus status, UUID currentVersionId, long playCount, int favoriteCount,
                       int ratingCount, BigDecimal ratingAvg, OffsetDateTime publishedAt, OffsetDateTime createdAt,
                       OffsetDateTime updatedAt, DeveloperRef developer) {}

    public record Category(int id, String slug, String name, int sortOrder) {}

    public record GameVersion(UUID id, UUID gameId, String versionLabel, String changelog, String packagePath,
                              String packageSha256, Long packageSize, VersionStatus status, OffsetDateTime createdAt) {}

    public record Review(UUID id, UUID gameId, UUID userId, int rating, String body, OffsetDateTime createdAt,
                         OffsetDateTime updatedAt, DeveloperRef author) {}

    public record Favorite(UUID gameId, OffsetDateTime createdAt) {}

    public record DailyStat(LocalDate day, int plays, int favorites) {}

    public record DeveloperProfile(UUID userId, String studioName, String about, String website,
                                   ApplicationStatus applicationStatus, String reviewNote, OffsetDateTime createdAt) {}

    public record DeveloperPermissions(boolean canPublish, boolean canUploadAssets, int maxGames) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record GameCreate(String title, String description, Integer categoryId) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record GameUpdate(String title, String description, Integer categoryId, String thumbnailUrl) {}

    public record VersionCreate(UUID gameId, String versionLabel, String changelog) {}

    public record ReviewUpsert(UUID gameId, int rating, String body) {}

    /** manifest.json inside a .bloxa package (games/game-package-manifest.schema.json). */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record PackageManifest(String format, String formatVersion, String runtime, String entryScene, String title,
                                  Integer maxPlayers, List<String> assets) {
        public static PackageManifest v1(String title, String entryScene, List<String> assets) {
            return new PackageManifest("bloxa-package", "1", "bloxa-scene-v1", entryScene, title, 1, assets);
        }
    }

    public record Publication(UUID id, UUID gameId, UUID versionId, String status, OffsetDateTime submittedAt) {}
}
