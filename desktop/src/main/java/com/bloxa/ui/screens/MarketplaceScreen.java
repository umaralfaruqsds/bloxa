package com.bloxa.ui.screens;

import com.bloxa.app.AppServices;
import com.bloxa.models.Avatars;
import com.bloxa.models.Market;
import com.bloxa.ui.AvatarCanvas;
import com.bloxa.ui.AvatarStage;
import com.bloxa.ui.Fx;
import com.bloxa.ui.Icons;
import com.bloxa.ui.Modal;
import com.bloxa.ui.Motion;
import com.bloxa.ui.Navigator;
import com.bloxa.ui.StatePane;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Official store for cosmetic items paid with virtual credits. Credits are earned only through approved
 * rewards — there are no real-money purchases or withdrawals in V2. Balances are server-authoritative and every
 * purchase carries an idempotency key that is reused on retry, so a lost response can never double-charge.
 */
public final class MarketplaceScreen extends Screen {
    private enum Sort { FEATURED, PRICE_LOW, PRICE_HIGH, RARITY }

    private final StatePane state = new StatePane();
    private final HBox tabs = new HBox(24);
    private final Label balance = Fx.label("—", "credits");
    private final Map<UUID, UUID> intents = new HashMap<>();
    private List<Market.MarketplaceItem> items = List.of();
    private Set<UUID> owned = new HashSet<>();
    private List<Avatars.EquipmentEntry> myEquipment = List.of();
    private Avatars.Slot filter;
    private Sort sort = Sort.FEATURED;
    private boolean shopTab = true;

    public MarketplaceScreen(AppServices app, Navigator nav) {
        super(app, nav, "Marketplace");
        setSubtitle("Spend credits you earn by playing. No real money, ever.");
        HBox wallet = Fx.hbox(8, Icons.icon(Icons.COIN, 16), balance, Fx.label("credits", "small", "muted"));
        wallet.getStyleClass().add("credit-chip");
        Button daily = Fx.button("Daily reward", Icons.GIFT, "primary");
        daily.setOnAction(e -> Fx.then(Fx.busy(daily, app.avatars.claimDailyReward()), r -> {
            Fx.toast("+" + r.transaction().amount() + " credits! Balance: " + String.format("%,d", r.balance()), false);
            balance.setText(String.format("%,d", r.balance()));
            nav.refreshAccount();
            if (!shopTab) render();
        }));
        header.getChildren().addAll(wallet, daily);
        tabs.getStyleClass().add("tab-bar");
        body.getChildren().addAll(tabs, state);
        state.setRetry(this::load);
        renderTabs();
        load();
    }

    private void renderTabs() {
        tabs.getChildren().setAll(tab("Shop", true), tab("Transactions", false));
    }

    private Label tab(String text, boolean shop) {
        Label l = Fx.label(text, "tab");
        if (shop == shopTab) l.getStyleClass().add("selected");
        activatable(l, () -> { shopTab = shop; renderTabs(); render(); }, text);
        return l;
    }

    private void load() {
        Fx.then(app.avatars.storeItems().thenCombine(app.avatars.inventory(), (store, inv) -> {
            owned = new HashSet<>();
            inv.value().forEach(i -> owned.add(i.item().id()));
            return store;
        }).thenCombine(app.avatars.myEquipment(), (store, eq) -> {
            myEquipment = eq.value();
            return store;
        }), loaded -> {
            nav.setOffline(loaded.fromCache());
            items = loaded.value();
            render();
        }, state::showError);
        Fx.then(app.profiles.myAccount(), acc -> balance.setText(String.format("%,d", acc.value().wallet().balance())), e -> { });
    }

    private void render() {
        if (shopTab) renderShop(); else renderHistory();
    }

    // ------------------------------------------------------------------ shop

    private void renderShop() {
        if (items.isEmpty()) {
            state.showEmpty(Icons.STORE, "The store is restocking", "New items arrive regularly. Check back soon.", null);
            return;
        }
        FlowPane chips = new FlowPane(8, 8);
        chips.getChildren().add(chip("All", null));
        for (Avatars.Slot s : Avatars.Slot.values()) {
            if (items.stream().anyMatch(m -> m.item().slot() == s)) chips.getChildren().add(chip(Fx.cap(s.wire()), s));
        }
        ComboBox<Sort> sortBox = new ComboBox<>();
        sortBox.getItems().setAll(Sort.values());
        sortBox.setValue(sort);
        sortBox.setAccessibleText("Sort items");
        sortBox.setConverter(new javafx.util.StringConverter<>() {
            public String toString(Sort s) {
                return s == null ? "" : switch (s) { case FEATURED -> "Featured"; case PRICE_LOW -> "Price: low to high";
                    case PRICE_HIGH -> "Price: high to low"; case RARITY -> "Rarity"; };
            }
            public Sort fromString(String s) { return null; }
        });
        sortBox.setOnAction(e -> { sort = sortBox.getValue(); renderShop(); });

        Comparator<Market.MarketplaceItem> cmp = switch (sort) {
            case FEATURED -> (a, b) -> 0;
            case PRICE_LOW -> Comparator.comparingInt(Market.MarketplaceItem::priceCredits);
            case PRICE_HIGH -> Comparator.comparingInt(Market.MarketplaceItem::priceCredits).reversed();
            case RARITY -> Comparator.comparing((Market.MarketplaceItem m) -> m.item().rarity()).reversed();
        };
        FlowPane grid = new FlowPane(16, 16);
        items.stream().filter(m -> filter == null || m.item().slot() == filter).sorted(cmp).forEach(m -> grid.getChildren().add(card(m)));
        state.showContent(new VBox(18, Fx.hbox(12, chips, Fx.spacer(), Fx.label("Sort", "field-label"), sortBox), grid));
    }

    private Label chip(String text, Avatars.Slot s) {
        Label l = Fx.label(text, "chip");
        if (s == filter) l.getStyleClass().add("selected");
        activatable(l, () -> { filter = s; renderShop(); }, "Show " + text);
        return l;
    }

    private List<Avatars.EquipmentEntry> tryOn(Avatars.CatalogItem item) {
        List<Avatars.EquipmentEntry> t = new ArrayList<>(myEquipment);
        t.removeIf(x -> x.slot() == item.slot());
        t.add(new Avatars.EquipmentEntry(item.slot(), item));
        return t;
    }

    private Node card(Market.MarketplaceItem m) {
        AvatarCanvas preview = new AvatarCanvas(150);
        preview.render(tryOn(m.item()));
        StackPane art = new StackPane(preview);
        art.getStyleClass().add("item-art");
        art.setPrefSize(176, 168);
        boolean have = owned.contains(m.item().id());
        String rarity = m.item().rarity().name().toLowerCase(Locale.ROOT);
        Label name = Fx.label(m.item().name(), "h3");
        name.setMaxWidth(176);
        Node price = have ? Fx.tag("Owned", "success")
                : Fx.hbox(6, Icons.icon(Icons.COIN, 14), Fx.label(String.format("%,d", m.priceCredits()), "credits"));
        VBox v = new VBox(8, art, name, Fx.hbox(6, Fx.label(Fx.cap(rarity), "small", "rarity-" + rarity),
                Fx.label("· " + Fx.cap(m.item().slot().wire()), "small", "subtle")), price);
        v.getStyleClass().add("item-tile");
        v.setPrefWidth(196);
        activatable(v, () -> detail(m), "View " + m.item().name());
        Motion.hoverLift(v);
        return v;
    }

    private void detail(Market.MarketplaceItem m) {
        boolean have = owned.contains(m.item().id());
        AvatarStage stage = new AvatarStage(260, 320);
        stage.render(tryOn(m.item()));
        String rarity = m.item().rarity().name().toLowerCase(Locale.ROOT);
        VBox info = new VBox(12,
                Fx.hbox(8, Fx.tag(Fx.cap(rarity), null), Fx.tag(Fx.cap(m.item().slot().wire()), "accent")),
                Fx.wrap("Preview shows the item on your current avatar.", "small", "subtle"),
                Fx.hbox(8, Icons.icon(Icons.COIN, 20), Fx.label(String.format("%,d", m.priceCredits()), "h1", "cyan-text"), Fx.label("credits", "muted")),
                m.availableUntil() != null ? Fx.label("Available until " + m.availableUntil().format(DateTimeFormatter.ofPattern("d MMM yyyy")), "small", "warning-text") : new Label());
        Button close = Fx.button("Close", null, "ghost");
        Button buy = Fx.button(have ? "Already owned" : "Buy for " + String.format("%,d", m.priceCredits()), have ? Icons.CHECK : Icons.COIN, "primary");
        buy.setDisable(have);
        VBox right = new VBox(16, info, Fx.spacer(), Modal.actions(close, buy));
        right.setPrefWidth(280);
        HBox content = new HBox(24, stage, right);
        Modal modal = Modal.show(m.item().name(), content, 640);
        close.setOnAction(e -> modal.close());
        buy.setOnAction(e -> confirmPurchase(m, modal));
    }

    private void confirmPurchase(Market.MarketplaceItem m, Modal detail) {
        detail.close();
        Modal.confirm("Confirm purchase", "Buy " + m.item().name() + " for " + String.format("%,d", m.priceCredits())
                + " credits? Credits are virtual and purchases are final.", "Buy now", false, () -> {
            UUID intent = intents.computeIfAbsent(m.id(), k -> UUID.randomUUID()); // reused if this purchase is retried
            Fx.then(app.avatars.purchase(m.id(), intent), r -> {
                intents.remove(m.id());
                Fx.toast("Purchased " + m.item().name() + "! Balance: " + String.format("%,d", r.balance()), false);
                balance.setText(String.format("%,d", r.balance()));
                nav.refreshAccount();
                load();
            });
        });
    }

    // ------------------------------------------------------------------ history

    private void renderHistory() {
        state.showLoading();
        Fx.then(app.avatars.transactions(), list -> {
            if (list.isEmpty()) {
                state.showEmpty(Icons.HISTORY, "No transactions yet", "Rewards and purchases appear here.", null);
                return;
            }
            VBox table = new VBox();
            HBox head = Fx.hbox(12, w(Fx.label("Date", "field-label"), 150), w(Fx.label("Type", "field-label"), 120), Fx.label("Details", "field-label"),
                    Fx.spacer(), w(Fx.label("Amount", "field-label"), 90), w(Fx.label("Balance", "field-label"), 90));
            head.getStyleClass().add("table-row");
            table.getChildren().add(head);
            for (Market.Transaction t : list) {
                boolean in = t.amount() > 0;
                Label amount = Fx.label((in ? "+" : "") + String.format("%,d", t.amount()), in ? "success-text" : "body");
                HBox row = Fx.hbox(12, w(Fx.label(t.createdAt().format(DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm")), "muted"), 150),
                        w(Fx.tag(Fx.cap(t.kind().name()), in ? "success" : "cyan"), 120), Fx.label(t.reason()), Fx.spacer(),
                        w(amount, 90), w(Fx.label(String.format("%,d", t.balanceAfter()), "muted"), 90));
                row.getStyleClass().add("table-row");
                table.getChildren().add(row);
            }
            VBox card = Fx.card(0, table);
            state.showContent(card);
        }, state::showError);
    }

    private static Node w(Node n, double width) {
        HBox box = new HBox(n);
        box.setAlignment(Pos.CENTER_LEFT);
        box.setMinWidth(width);
        box.setPrefWidth(width);
        return box;
    }
}
