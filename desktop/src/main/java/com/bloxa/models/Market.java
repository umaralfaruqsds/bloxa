package com.bloxa.models;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.OffsetDateTime;
import java.util.UUID;

/** Marketplace contracts: shared/contracts/marketplace/*.schema.json (virtual credits only). */
public final class Market {
    private Market() {}

    public record Wallet(int balance, int lifetimeEarned) {}

    public record MarketplaceItem(UUID id, int priceCredits, @JsonProperty("is_listed") boolean isListed, OffsetDateTime availableFrom,
                                  OffsetDateTime availableUntil, Avatars.CatalogItem item) {}

    public enum TransactionKind {
        @JsonProperty("reward") REWARD, @JsonProperty("purchase") PURCHASE,
        @JsonProperty("refund") REFUND, @JsonProperty("adjustment") ADJUSTMENT
    }

    public record Transaction(long id, TransactionKind kind, int amount, int balanceAfter, UUID marketplaceItemId,
                              String rewardId, String reason, OffsetDateTime createdAt) {}

    /** Result of rpc/purchase_item and rpc/claim_daily_reward. */
    public record CreditResult(Transaction transaction, int balance) {}
}
