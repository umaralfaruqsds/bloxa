package com.bloxa.services;

import com.bloxa.models.Avatars;
import com.bloxa.models.Market;
import com.bloxa.networking.Endpoints;
import com.fasterxml.jackson.core.type.TypeReference;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Avatar inventory/equipment and the official store. All balance changes are server-authoritative RPCs. */
public final class AvatarService {
    private static final TypeReference<List<Avatars.EquipmentEntry>> EQUIPMENT = new TypeReference<>() {};
    private static final TypeReference<List<Avatars.InventoryEntry>> INVENTORY = new TypeReference<>() {};
    private static final TypeReference<List<Market.MarketplaceItem>> ITEMS = new TypeReference<>() {};
    private static final TypeReference<List<Market.Transaction>> TRANSACTIONS = new TypeReference<>() {};
    private final ServiceContext ctx;

    public AvatarService(ServiceContext ctx) { this.ctx = ctx; }

    public CompletableFuture<Loaded<List<Avatars.EquipmentEntry>>> myEquipment() {
        return ctx.cached("equipment", EQUIPMENT, () -> fetchEquipment(ctx.requireUserId()));
    }

    public CompletableFuture<List<Avatars.EquipmentEntry>> equipmentOf(UUID userId) {
        return ctx.async(() -> fetchEquipment(userId));
    }

    private List<Avatars.EquipmentEntry> fetchEquipment(UUID userId) {
        return ctx.client().call(Endpoints.Route.of(Endpoints.AVATAR_EQUIPMENT).with("id", userId), null, EQUIPMENT);
    }

    public CompletableFuture<Loaded<List<Avatars.InventoryEntry>>> inventory() {
        return ctx.cached("inventory", INVENTORY, () -> ctx.client().call(Endpoints.Route.of(Endpoints.AVATAR_INVENTORY), null, INVENTORY));
    }

    public CompletableFuture<Void> equip(UUID catalogItemId) {
        return ctx.run(() -> {
            ctx.client().callVoid(Endpoints.Route.of(Endpoints.EQUIP_ITEM), Map.of("p_item_id", catalogItemId));
            ctx.cache().invalidate("equipment");
        });
    }

    public CompletableFuture<Void> unequip(Avatars.Slot slot) {
        return ctx.run(() -> {
            ctx.client().callVoid(Endpoints.Route.of(Endpoints.UNEQUIP_SLOT), Map.of("p_slot", slot));
            ctx.cache().invalidate("equipment");
        });
    }

    public CompletableFuture<Loaded<List<Market.MarketplaceItem>>> storeItems() {
        return ctx.cached("store", ITEMS, () -> ctx.client().call(Endpoints.Route.of(Endpoints.MARKETPLACE_ITEMS), null, ITEMS));
    }

    /**
     * Purchases an item. The caller supplies ONE idempotency key per purchase intent (e.g. per click) and
     * reuses it when retrying, so a lost response can never double-charge.
     */
    public CompletableFuture<Market.CreditResult> purchase(UUID marketplaceItemId, UUID idempotencyKey) {
        return ctx.async(() -> {
            Market.CreditResult r = ctx.client().call(Endpoints.Route.of(Endpoints.PURCHASE_ITEM),
                    Map.of("p_marketplace_item_id", marketplaceItemId, "p_idempotency_key", "purchase:" + idempotencyKey), Market.CreditResult.class);
            ctx.cache().invalidate("inventory");
            ctx.cache().invalidate("my_account");
            return r;
        });
    }

    public CompletableFuture<Market.CreditResult> claimDailyReward() {
        return ctx.async(() -> {
            Market.CreditResult r = ctx.client().call(Endpoints.Route.of(Endpoints.CLAIM_DAILY_REWARD), Map.of(), Market.CreditResult.class);
            ctx.cache().invalidate("my_account");
            return r;
        });
    }

    public CompletableFuture<List<Market.Transaction>> transactions() {
        return ctx.async(() -> ctx.client().call(Endpoints.Route.of(Endpoints.TRANSACTIONS).query("limit", "50"), null, TRANSACTIONS));
    }
}
