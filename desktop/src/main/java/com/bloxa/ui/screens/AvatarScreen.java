package com.bloxa.ui.screens;

import com.bloxa.app.AppServices;
import com.bloxa.models.Avatars;
import com.bloxa.ui.AvatarCanvas;
import com.bloxa.ui.AvatarStage;
import com.bloxa.ui.Fx;
import com.bloxa.ui.Icons;
import com.bloxa.ui.Navigator;
import com.bloxa.ui.StatePane;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Avatar editor: lit preview stage, slot picker, owned items per slot with try-on previews.
 * Clicking an item previews it; "Wear" saves it server-side (equip_item RPC) so Android shows the same avatar.
 */
public final class AvatarScreen extends Screen {
    private final StatePane state = new StatePane();
    private final AvatarStage stage = new AvatarStage(380, 470);
    private final Label stageCaption = Fx.label("", "small", "subtle");
    private List<Avatars.EquipmentEntry> equipment = new ArrayList<>();
    private List<Avatars.InventoryEntry> inventory = new ArrayList<>();
    private Avatars.Slot slot = Avatars.Slot.SHIRT;
    private Avatars.CatalogItem trying;

    public AvatarScreen(AppServices app, Navigator nav) {
        super(app, nav, "Avatar");
        setSubtitle("Your look is saved to your account and shown on every device.");
        Button shop = Fx.button("Get more items", Icons.STORE, "secondary");
        shop.setOnAction(e -> nav.go(Navigator.Route.MARKETPLACE));
        Button inv = Fx.button("Inventory", Icons.INVENTORY, "ghost");
        inv.setOnAction(e -> nav.go(Navigator.Route.INVENTORY));
        header.getChildren().addAll(inv, shop);
        body.getChildren().add(state);
        state.setRetry(this::load);
        load();
    }

    private void load() {
        Fx.then(app.avatars.myEquipment().thenCombine(app.avatars.inventory(), (eq, inv) -> {
            nav.setOffline(eq.fromCache() || inv.fromCache());
            equipment = new ArrayList<>(eq.value());
            inventory = inv.value();
            return true;
        }), ok -> render(), state::showError);
    }

    static String slotIcon(Avatars.Slot s) {
        return switch (s) {
            case HAT -> Icons.SLOT_HAT;
            case HAIR -> Icons.SLOT_HAIR;
            case FACE -> Icons.SLOT_FACE;
            case SHIRT -> Icons.SLOT_SHIRT;
            case PANTS -> Icons.SLOT_PANTS;
            case SHOES -> Icons.SLOT_SHOES;
            case ACCESSORY -> Icons.SPARKLE;
            case BACK -> Icons.SLOT_BACK;
        };
    }

    private Avatars.EquipmentEntry worn(Avatars.Slot s) {
        return equipment.stream().filter(e -> e.slot() == s).findFirst().orElse(null);
    }

    private List<Avatars.EquipmentEntry> previewEquipment() {
        if (trying == null) return equipment;
        List<Avatars.EquipmentEntry> t = new ArrayList<>(equipment);
        t.removeIf(x -> x.slot() == trying.slot());
        t.add(new Avatars.EquipmentEntry(trying.slot(), trying));
        return t;
    }

    private void render() {
        stage.render(previewEquipment());
        stageCaption.setText(trying != null ? "Previewing " + trying.name() + " — not saved yet" : stage.renderer().description());
        Button reset = Fx.button("Reset preview", Icons.ROTATE, "ghost", "small");
        reset.setDisable(trying == null);
        reset.setOnAction(e -> { trying = null; render(); });
        VBox left = new VBox(12, stage, Fx.hbox(8, stageCaption, Fx.spacer(), reset));
        left.setMaxWidth(380);

        // slot picker (2 x 4)
        GridPane slots = new GridPane();
        slots.setHgap(10);
        slots.setVgap(10);
        Avatars.Slot[] all = Avatars.Slot.values();
        for (int i = 0; i < all.length; i++) slots.add(slotButton(all[i]), i % 4, i / 4);

        // items for slot
        List<Avatars.InventoryEntry> owned = inventory.stream().filter(i -> i.item().slot() == slot).toList();
        FlowPane items = new FlowPane(12, 12);
        for (Avatars.InventoryEntry inv : owned) items.getChildren().add(itemTile(inv.item()));
        Node itemsArea;
        if (owned.isEmpty()) {
            Button shop = Fx.button("Browse the Marketplace", Icons.STORE, "secondary");
            shop.setOnAction(e -> nav.go(Navigator.Route.MARKETPLACE));
            itemsArea = Fx.card(10, Fx.label("No " + slot.wire() + " items yet", "h3"),
                    Fx.label("Buy items with credits you earn — no real money, ever.", "muted"), shop);
        } else {
            itemsArea = items;
        }

        Avatars.EquipmentEntry current = worn(slot);
        Button remove = Fx.button("Take off " + slot.wire(), Icons.CLOSE, "ghost");
        remove.setDisable(current == null);
        remove.setOnAction(e -> Fx.then(Fx.busy(remove, app.avatars.unequip(slot)), v -> {
            equipment.removeIf(x -> x.slot() == slot);
            trying = null;
            render();
        }));

        Button wear = Fx.button(trying != null ? "Wear " + trying.name() : "Wear", Icons.CHECK, "primary");
        wear.setDisable(trying == null);
        wear.setOnAction(e -> {
            Avatars.CatalogItem item = trying;
            Fx.then(Fx.busy(wear, app.avatars.equip(item.id())), v -> {
                equipment.removeIf(x -> x.slot() == item.slot());
                equipment.add(new Avatars.EquipmentEntry(item.slot(), item));
                trying = null;
                Fx.toast("Saved — your avatar updates on Android too.", false);
                render();
            });
        });

        VBox right = new VBox(18, Fx.label("Slots", "overline"), slots,
                Fx.hbox(10, Fx.label(Fx.cap(slot.wire()), "h2"), Fx.label(owned.size() + " owned", "count-pill"), Fx.spacer(), remove, wear),
                itemsArea);
        HBox.setHgrow(right, Priority.ALWAYS);
        state.showContent(new HBox(32, left, right));
    }

    private Node slotButton(Avatars.Slot s) {
        Avatars.EquipmentEntry w = worn(s);
        VBox v = new VBox(6, Icons.icon(slotIcon(s), 22), Fx.label(Fx.cap(s.wire()), "h3"),
                Fx.label(w != null ? w.item().name() : "Empty", "small", w != null ? "muted" : "subtle"));
        v.getStyleClass().add("slot-button");
        v.setPrefWidth(140);
        v.setAlignment(Pos.CENTER_LEFT);
        if (s == slot) v.getStyleClass().add("selected");
        activatable(v, () -> { slot = s; trying = null; render(); }, "Slot " + s.wire());
        return v;
    }

    private Node itemTile(Avatars.CatalogItem item) {
        AvatarCanvas mini = new AvatarCanvas(118);
        List<Avatars.EquipmentEntry> trial = new ArrayList<>(equipment);
        trial.removeIf(x -> x.slot() == item.slot());
        trial.add(new Avatars.EquipmentEntry(item.slot(), item));
        mini.render(trial);
        StackPane art = new StackPane(mini);
        art.getStyleClass().add("item-art");
        art.setPrefSize(136, 128);
        Avatars.EquipmentEntry w = worn(item.slot());
        boolean wearing = w != null && w.item().id().equals(item.id());
        String rarity = item.rarity().name().toLowerCase(Locale.ROOT);
        VBox tile = new VBox(6, art, Fx.label(item.name(), "h3"),
                Fx.hbox(6, Fx.label(Fx.cap(rarity), "small", "rarity-" + rarity), Fx.spacer(), wearing ? Fx.tag("Wearing", "cyan") : new Label()));
        tile.getStyleClass().add("item-tile");
        if (wearing) tile.getStyleClass().add("equipped");
        if (trying != null && trying.id().equals(item.id())) tile.getStyleClass().add("selected");
        tile.setPrefWidth(156);
        activatable(tile, () -> { trying = wearing ? null : item; render(); }, "Try on " + item.name());
        return tile;
    }
}
