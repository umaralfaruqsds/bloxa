package com.bloxa.ui.screens;

import com.bloxa.app.AppServices;
import com.bloxa.models.Avatars;
import com.bloxa.ui.AvatarCanvas;
import com.bloxa.ui.AvatarStage;
import com.bloxa.ui.Fx;
import com.bloxa.ui.Icons;
import com.bloxa.ui.Navigator;
import com.bloxa.ui.StatePane;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** Everything the player owns: category filter, item grid, detail panel (rarity, source, acquired, equip). */
public final class InventoryScreen extends Screen {
    private final StatePane state = new StatePane();
    private List<Avatars.InventoryEntry> inventory = List.of();
    private List<Avatars.EquipmentEntry> equipment = new ArrayList<>();
    private Avatars.Slot filter;
    private Avatars.InventoryEntry selected;

    public InventoryScreen(AppServices app, Navigator nav) {
        super(app, nav, "Inventory");
        setSubtitle("Items you own. Equip them here or in the Avatar editor.");
        Button shop = Fx.button("Marketplace", Icons.STORE, "secondary");
        shop.setOnAction(e -> nav.go(Navigator.Route.MARKETPLACE));
        header.getChildren().add(shop);
        body.getChildren().add(state);
        state.setRetry(this::load);
        load();
    }

    private void load() {
        Fx.then(app.avatars.inventory().thenCombine(app.avatars.myEquipment(), (inv, eq) -> {
            nav.setOffline(inv.fromCache() || eq.fromCache());
            inventory = inv.value().stream().sorted(Comparator.comparing((Avatars.InventoryEntry i) -> i.item().slot())
                    .thenComparing(i -> i.item().name())).toList();
            equipment = new ArrayList<>(eq.value());
            return true;
        }), ok -> render(), state::showError);
    }

    private boolean isWorn(Avatars.CatalogItem item) {
        return equipment.stream().anyMatch(e -> e.item().id().equals(item.id()));
    }

    private void render() {
        if (inventory.isEmpty()) {
            Button shop = Fx.button("Visit the Marketplace", Icons.STORE, "primary");
            shop.setOnAction(e -> nav.go(Navigator.Route.MARKETPLACE));
            state.showEmpty(Icons.INVENTORY, "Your inventory is empty", "Items you buy or earn appear here.", shop);
            return;
        }
        FlowPane chips = new FlowPane(8, 8);
        chips.getChildren().add(chip("All", null, inventory.size()));
        for (Avatars.Slot s : Avatars.Slot.values()) {
            long n = inventory.stream().filter(i -> i.item().slot() == s).count();
            if (n > 0) chips.getChildren().add(chip(Fx.cap(s.wire()), s, n));
        }
        List<Avatars.InventoryEntry> shown = inventory.stream().filter(i -> filter == null || i.item().slot() == filter).toList();
        if (selected == null || !shown.contains(selected)) selected = shown.isEmpty() ? null : shown.get(0);
        FlowPane grid = new FlowPane(12, 12);
        for (Avatars.InventoryEntry i : shown) grid.getChildren().add(tile(i));
        VBox left = new VBox(18, chips, grid);
        HBox.setHgrow(left, Priority.ALWAYS);
        state.showContent(new HBox(24, left, detail(selected)));
    }

    private Label chip(String text, Avatars.Slot s, long count) {
        Label l = Fx.label(text + "  " + count, "chip");
        if (s == filter) l.getStyleClass().add("selected");
        activatable(l, () -> { filter = s; render(); }, "Show " + text);
        return l;
    }

    private Node tile(Avatars.InventoryEntry i) {
        AvatarCanvas c = new AvatarCanvas(96);
        c.render(List.of(new Avatars.EquipmentEntry(i.item().slot(), i.item())));
        StackPane art = new StackPane(c);
        art.getStyleClass().add("item-art");
        art.setPrefSize(116, 108);
        String rarity = i.item().rarity().name().toLowerCase(Locale.ROOT);
        Label name = Fx.label(i.item().name(), "h3");
        name.setMaxWidth(116);
        VBox t = new VBox(6, art, name, Fx.label(Fx.cap(rarity), "small", "rarity-" + rarity));
        t.getStyleClass().add("item-tile");
        if (isWorn(i.item())) t.getStyleClass().add("equipped");
        if (i == selected) t.getStyleClass().add("selected");
        t.setPrefWidth(136);
        activatable(t, () -> { selected = i; render(); }, i.item().name());
        return t;
    }

    private Node detail(Avatars.InventoryEntry i) {
        if (i == null) return new VBox();
        AvatarStage preview = new AvatarStage(260, 300);
        List<Avatars.EquipmentEntry> trial = new ArrayList<>(equipment);
        trial.removeIf(x -> x.slot() == i.item().slot());
        trial.add(new Avatars.EquipmentEntry(i.item().slot(), i.item()));
        preview.render(trial);
        String rarity = i.item().rarity().name().toLowerCase(Locale.ROOT);
        GridPane facts = new GridPane();
        facts.setHgap(14);
        facts.setVgap(10);
        facts.addRow(0, Fx.label("Slot", "field-label"), Fx.label(Fx.cap(i.item().slot().wire())));
        facts.addRow(1, Fx.label("Rarity", "field-label"), Fx.label(Fx.cap(rarity), "rarity-" + rarity));
        facts.addRow(2, Fx.label("From", "field-label"), Fx.label(source(i.source())));
        facts.addRow(3, Fx.label("Acquired", "field-label"), Fx.label(i.acquiredAt() != null ? i.acquiredAt().format(DateTimeFormatter.ofPattern("d MMM yyyy")) : "—"));
        boolean worn = isWorn(i.item());
        Button action = Fx.button(worn ? "Take off" : "Equip", worn ? Icons.CLOSE : Icons.CHECK, worn ? "ghost" : "primary");
        action.setMaxWidth(Double.MAX_VALUE);
        action.setOnAction(e -> Fx.then(Fx.busy(action, worn ? app.avatars.unequip(i.item().slot()) : app.avatars.equip(i.item().id())), v -> {
            equipment.removeIf(x -> x.slot() == i.item().slot());
            if (!worn) equipment.add(new Avatars.EquipmentEntry(i.item().slot(), i.item()));
            Fx.toast(worn ? "Taken off" : "Equipped " + i.item().name(), false);
            render();
        }));
        VBox card = Fx.card(14, preview, Fx.label(i.item().name(), "h2"), worn ? Fx.tag("Currently wearing", "cyan") : Fx.tag("In inventory", null),
                facts, action);
        card.setPrefWidth(300);
        card.setMinWidth(300);
        return card;
    }

    static String source(Avatars.Source s) {
        return switch (s) {
            case DEFAULT -> "Starter item";
            case PURCHASE -> "Marketplace purchase";
            case REWARD -> "Reward";
            case GRANT -> "Gift from BLOXA";
        };
    }
}
