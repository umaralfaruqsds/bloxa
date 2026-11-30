package com.bloxa.ui.screens;

import com.bloxa.app.AppServices;
import com.bloxa.models.Avatars;
import com.bloxa.ui.AvatarCanvas;
import com.bloxa.ui.Fx;
import com.bloxa.ui.Icons;
import com.bloxa.ui.Navigator;
import com.bloxa.ui.StatePane;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** Avatar editor: live preview + owned items grouped by slot; equip/unequip via server RPCs. */
public final class AvatarScreen extends Screen {
    private final StatePane state = new StatePane();
    private final AvatarCanvas preview = new AvatarCanvas(360);
    private List<Avatars.EquipmentEntry> equipment = new ArrayList<>();
    private List<Avatars.InventoryEntry> inventory = new ArrayList<>();
    private Avatars.Slot slot = Avatars.Slot.SHIRT;

    public AvatarScreen(AppServices app, Navigator nav) {
        super(app, nav, "Avatar");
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

    private void render() {
        preview.render(equipment);
        HBox slots = new HBox(8);
        for (Avatars.Slot s : Avatars.Slot.values()) {
            Label chip = Fx.label(cap(s.wire()), "chip");
            if (s == slot) chip.getStyleClass().add("selected");
            chip.setOnMouseClicked(e -> { slot = s; render(); });
            slots.getChildren().add(chip);
        }
        Map<Avatars.Slot, List<Avatars.InventoryEntry>> bySlot = inventory.stream().collect(Collectors.groupingBy(i -> i.item().slot()));
        FlowPane items = new FlowPane(12, 12);
        Avatars.EquipmentEntry worn = equipment.stream().filter(e -> e.slot() == slot).findFirst().orElse(null);
        for (Avatars.InventoryEntry inv : bySlot.getOrDefault(slot, List.of())) items.getChildren().add(itemCard(inv.item(), worn));
        if (items.getChildren().isEmpty()) items.getChildren().add(Fx.label("You don't own any " + slot.wire() + " items yet. Visit the Marketplace!", "muted"));

        Button remove = Fx.button("Remove " + slot.wire(), Icons.CLOSE, "ghost");
        remove.setDisable(worn == null);
        remove.setOnAction(e -> Fx.then(Fx.busy(remove, app.avatars.unequip(slot)), v -> {
            equipment.removeIf(x -> x.slot() == slot);
            render();
        }));

        VBox right = new VBox(16, slots, items, remove);
        VBox left = new VBox(12, preview, Fx.label("Your avatar looks the same on Android and Desktop.", "muted", "small"));
        left.getStyleClass().add("card");
        state.showContent(new HBox(32, left, right));
    }

    private VBox itemCard(Avatars.CatalogItem item, Avatars.EquipmentEntry worn) {
        AvatarCanvas mini = new AvatarCanvas(120);
        List<Avatars.EquipmentEntry> trial = new ArrayList<>(equipment);
        trial.removeIf(x -> x.slot() == item.slot());
        trial.add(new Avatars.EquipmentEntry(item.slot(), item));
        mini.render(trial);
        boolean wearing = worn != null && worn.item().id().equals(item.id());
        Button equip = Fx.button(wearing ? "Wearing" : "Wear", wearing ? Icons.CHECK : null, wearing ? "ghost" : "primary");
        equip.setDisable(wearing);
        equip.setOnAction(e -> Fx.then(Fx.busy(equip, app.avatars.equip(item.id())), v -> {
            equipment.removeIf(x -> x.slot() == item.slot());
            equipment.add(new Avatars.EquipmentEntry(item.slot(), item));
            render();
        }));
        VBox card = new VBox(6, mini, Fx.label(item.name(), "h3"), Fx.label(cap(item.rarity().name().toLowerCase()), "small",
                "rarity-" + item.rarity().name().toLowerCase()), equip);
        card.getStyleClass().add("card");
        card.setPrefWidth(150);
        return card;
    }

    static String cap(String s) { return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1); }
}
