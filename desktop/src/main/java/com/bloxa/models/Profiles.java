package com.bloxa.models;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.OffsetDateTime;
import java.util.UUID;

/** Profile contracts: shared/contracts/profiles/*.schema.json */
public final class Profiles {
    private Profiles() {}

    public record ProfileSummary(UUID id, String username, String displayName, String avatarUrl, OffsetDateTime createdAt) {}

    public record Profile(UUID id, String username, String displayName, String avatarUrl, String bio,
                          OffsetDateTime createdAt, OffsetDateTime updatedAt) {
        public ProfileSummary summary() { return new ProfileSummary(id, username, displayName, avatarUrl, createdAt); }
    }

    public enum Theme {
        @JsonProperty("system") SYSTEM, @JsonProperty("light") LIGHT, @JsonProperty("dark") DARK
    }

    public enum AccountState {
        @JsonProperty("active") ACTIVE, @JsonProperty("suspended") SUSPENDED, @JsonProperty("banned") BANNED
    }

    public enum StaffRole {
        @JsonProperty("moderator") MODERATOR, @JsonProperty("admin") ADMIN
    }

    public record Settings(Theme theme, String language, boolean allowFriendRequests, boolean notifyFriendRequests,
                           boolean notifyGameUpdates, OffsetDateTime updatedAt) {}

    public record AccountStatus(AccountState state, StaffRole staffRole, OffsetDateTime suspendedUntil, String reason) {
        public boolean isRestricted() {
            return state == AccountState.BANNED
                    || (state == AccountState.SUSPENDED && suspendedUntil != null && suspendedUntil.isAfter(OffsetDateTime.now()));
        }
        public boolean isStaff() { return staffRole != null && state == AccountState.ACTIVE; }
    }

    public record MyAccount(Profile profile, Settings settings, AccountStatus status, Market.Wallet wallet) {}

    /** PATCH body for profiles; null fields are omitted (only changed fields are sent). */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ProfileUpdate(String username, String displayName, String avatarUrl, String bio) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record SettingsUpdate(Theme theme, String language, Boolean allowFriendRequests,
                                 Boolean notifyFriendRequests, Boolean notifyGameUpdates) {}
}
