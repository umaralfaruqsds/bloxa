package com.bloxa.ui.screens;

import com.bloxa.app.AppServices;
import com.bloxa.models.Avatars;
import com.bloxa.models.Market;
import com.bloxa.ui.AvatarCanvas;
import com.bloxa.ui.Fx;
import com.bloxa.ui.Icons;
import com.bloxa.ui.Navigator;
import com.bloxa.ui.StatePane;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.VBox;

import java.time.format.DateTimeFormatter;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Official store for cosmetic items paid with virtual credits. Credits are earned only through approved
 * rewards — there are no real-money purchases or withdrawals in V2. Balances are server-authoritative.
 */
public final class MarketplaceScreen extends Screen {
    private final StatePane state = new StatePane();
    private final VBox history = new VBox(6);
    private Set<UUID> owned = new HashSet<>();
    private List<Avatars.EquipmentEntry> myEquipment = List.of();

    public MarketplaceScreen(AppServices app, Navigator nav) {
        super(app, nav, "Marketplace", dailyButton(app, nav));
        body.getChildren().addAll(Fx.label("Spend credits you earn by playing. No real money, ever.", "muted"), state,
                section("Recent activity", history));
        state.setRetry(this::load);
        load();
    }

    private static Button dailyButton(AppServices app, Navigator nav) {
        Button b = Fx.button("Claim daily reward", Icons.GIFT, "primary");
        b.setOnAction(e -> Fx.then(Fx.busy(b, app.avatars.claimDailyReward()), r -> {
            Fx.toast("+" + r.transaction().amount() + " credits! Balance: " + r.balance(), false);
            nav.refreshAccount();
        }));
        return b;
    }

    private void load() {
        Fx.then(app.avatars.storeItems().thenCombine(app.avatars.inventory(), (items, inv) -> {
            owned = new HashSet<>();
            inv.value().forEach(i -> owned.add(i.item().id()));
            return items;
        }).thenCombine(app.avatars.myEquipment(), (items, eq) -> {
            myEquipment = eq.value();
            return items;
        }), loaded -> {
            nav.setOffline(loaded.fromCache());
            FlowPane grid = new FlowPane(14, 14);
            for (Market.MarketplaceItem m : loaded.value()) grid.getChildren().add(card(m));
            if (grid.getChildren().isEmpty()) state.showEmpty(Icons.STORE, "The store is restocking", "Check back soon.", null);
            else state.showContent(grid);
        }, state::showError);
        loadHistory();
    }

    private VBox card(Market.MarketplaceItem m) {
        AvatarCanvas preview = new AvatarCanvas(140);
        var trial = new java.util.ArrayList<>(myEquipment);
        trial.removeIf(x -> x.slot() == m.item().slot());
        trial.add(new Avatars.EquipmentEntry(m.item().slot(), m.item()));
        preview.render(trial);
        boolean have = owned.contains(m.item().id());
        Button buy = Fx.button(have ? "Owned" : String.format("%,d", m.priceCredits()), have ? Icons.CHECK : Icons.COIN, have ? "ghost" : "primary");
        buy.setDisable(have);
        UUID intent = UUID.randomUUID(); // one idempotency key per item card; reused if the user retries
        buy.setOnAction(e -> {
            Alert confirm = new Alert(Alert.AlertType.CONFIRMATION,
                    "Buy " + m.item().name() + " for " + m.priceCredits() + " credits?", ButtonType.OK, ButtonType.CANCEL);
            confirm.setHeaderText(null);
            if (confirm.showAndWait().orElse(ButtonType.CANCEL) != ButtonType.OK) return;
            Fx.then(Fx.busy(buy, app.avatars.purchase(m.id(), intent)), r -> {
                Fx.toast("Purchased " + m.item().name() + "! Balance: " + r.balance(), false);
                nav.refreshAccount();
                load();
            });
        });
        VBox v = new VBox(6, preview, Fx.label(m.item().name(), "h3"),
                Fx.label(AvatarScreen.cap(m.item().rarity().name().toLowerCase()) + " · " + m.item().slot().wire(), "small",
                        "rarity-" + m.item().rarity().name().toLowerCase()), buy);
        v.getStyleClass().add("card");
        v.setPrefWidth(170);
        return v;
    }

    private void loadHistory() {
        Fx.then(app.avatars.transactions(), list -> {
            history.getChildren().clear();
            if (list.isEmpty()) history.getChildren().add(Fx.label("No transactions yet.", "muted"));
            for (Market.Transaction t : list.stream().limit(15).toList()) {
                history.getChildren().add(Fx.hbox(12,
                        Fx.label(t.createdAt().format(DateTimeFormatter.ofPattern("d MMM HH:mm")), "muted", "small"),
                        Fx.label(t.reason()), Fx.spacer(),
                        Fx.label((t.amount() > 0 ? "+" : "") + t.amount(), t.amount() > 0 ? "success-text" : "muted")));
            }
        }, e -> history.getChildren().setAll(Fx.label(e.getMessage(), "muted")));
    }
}
