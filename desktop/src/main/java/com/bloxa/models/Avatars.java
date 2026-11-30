package com.bloxa.models;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.OffsetDateTime;
import java.util.UUID;

/** Avatar contracts: shared/contracts/avatars/*.schema.json */
public final class Avatars {
    private Avatars() {}

    public enum Slot {
        @JsonProperty("hat") HAT, @JsonProperty("hair") HAIR, @JsonProperty("face") FACE, @JsonProperty("shirt") SHIRT,
        @JsonProperty("pants") PANTS, @JsonProperty("shoes") SHOES, @JsonProperty("accessory") ACCESSORY,
        @JsonProperty("back") BACK;

        public String wire() { return name().toLowerCase(java.util.Locale.ROOT); }
    }

    public enum Rarity {
        @JsonProperty("common") COMMON, @JsonProperty("uncommon") UNCOMMON, @JsonProperty("rare") RARE,
        @JsonProperty("epic") EPIC, @JsonProperty("legendary") LEGENDARY
    }

    public enum Source {
        @JsonProperty("default") DEFAULT, @JsonProperty("purchase") PURCHASE,
        @JsonProperty("reward") REWARD, @JsonProperty("grant") GRANT
    }

    public record Appearance(String shape, String primary, String secondary) {}

    public record CatalogItem(UUID id, String slug, String name, Slot slot, Rarity rarity, Appearance appearance,
                              @JsonProperty("is_default") boolean isDefault) {}

    public record EquipmentEntry(Slot slot, CatalogItem item) {}

    public record InventoryEntry(Source source, OffsetDateTime acquiredAt, CatalogItem item) {}
}
