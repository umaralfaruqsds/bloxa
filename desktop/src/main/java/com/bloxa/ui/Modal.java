package com.bloxa.ui;

import com.bloxa.models.Social;
import javafx.application.Platform;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

import java.util.function.BiConsumer;

/**
 * In-app modal dialogs (scrim + raised panel) rendered in the scene's overlay host, so they share the BLOXA
 * look, animate consistently and never spawn native OS windows. Esc or clicking the scrim cancels.
 */
public final class Modal {
    private final StackPane layer = new StackPane();
    private final VBox panel = new VBox(16);
    private Runnable onClose = () -> {};

    private Modal(String title, Node content, double width) {
        Button close = Fx.iconButton(Icons.CLOSE, "Close");
        close.getStyleClass().add("modal-close");
        close.setOnAction(e -> close());
        HBox head = Fx.hbox(12, Fx.label(title, "h2"), Fx.spacer(), close);
        panel.getChildren().addAll(head, content);
        panel.getStyleClass().addAll("panel-raised", "modal");
        panel.setMaxWidth(width);
        panel.setPrefWidth(width);
        panel.setMaxHeight(Region.USE_PREF_SIZE);
        panel.setOnMouseClicked(e -> e.consume());

        Region scrim = new Region();
        scrim.getStyleClass().add("scrim");
        scrim.setOnMouseClicked(e -> close());
        layer.getChildren().addAll(scrim, panel);
        layer.setAlignment(Pos.CENTER);
        layer.addEventFilter(KeyEvent.KEY_PRESSED, e -> { if (e.getCode() == KeyCode.ESCAPE) { close(); e.consume(); } });
    }

    public static Modal show(String title, Node content, double width) {
        Modal m = new Modal(title, content, width);
        StackPane host = Fx.overlayHost();
        if (host != null) {
            host.getChildren().add(m.layer);
            Motion.fadeIn(m.layer.getChildren().get(0));
            Motion.popIn(m.panel);
            Platform.runLater(() -> m.panel.lookupAll(".button").stream().reduce((a, b) -> b).ifPresent(Node::requestFocus));
        }
        return m;
    }

    public Modal onClose(Runnable r) { this.onClose = r; return this; }

    public void close() {
        StackPane host = Fx.overlayHost();
        if (host == null || !host.getChildren().contains(layer)) return;
        Motion.fadeOut(layer, () -> host.getChildren().remove(layer));
        onClose.run();
    }

    public static HBox actions(Node... buttons) {
        HBox h = new HBox(10, buttons);
        h.setAlignment(Pos.CENTER_RIGHT);
        return h;
    }

    /** Confirmation dialog. {@code onConfirm} runs only when the user confirms. */
    public static Modal confirm(String title, String message, String confirmLabel, boolean danger, Runnable onConfirm) {
        Button cancel = Fx.button("Cancel", null, "ghost");
        Button ok = Fx.button(confirmLabel, null, danger ? "danger" : "primary");
        ok.setDefaultButton(true);
        VBox body = new VBox(20, Fx.wrap(message, "muted"), actions(cancel, ok));
        Modal m = show(title, body, 440);
        cancel.setOnAction(e -> m.close());
        ok.setOnAction(e -> { m.close(); onConfirm.run(); });
        return m;
    }

    /** Report dialog: reason chips + optional details. {@code onSubmit(reason, details)}. */
    public static Modal report(String title, Social.ReportReason defaultReason, BiConsumer<Social.ReportReason, String> onSubmit) {
        Social.ReportReason[] chosen = {defaultReason};
        FlowPane reasons = new FlowPane(8, 8);
        for (Social.ReportReason r : Social.ReportReason.values()) {
            Label chip = Fx.label(Fx.cap(r.name()), "chip");
            if (r == defaultReason) chip.getStyleClass().add("selected");
            chip.setOnMouseClicked(e -> {
                chosen[0] = r;
                reasons.getChildren().forEach(n -> n.getStyleClass().remove("selected"));
                chip.getStyleClass().add("selected");
            });
            reasons.getChildren().add(chip);
        }
        TextArea details = new TextArea();
        details.setPromptText("Anything else moderators should know? (optional — never include personal information)");
        details.setPrefRowCount(3);
        details.setWrapText(true);
        Button cancel = Fx.button("Cancel", null, "ghost");
        Button send = Fx.button("Send report", Icons.FLAG, "danger");
        VBox body = new VBox(14, Fx.label("Reason", "field-label"), reasons, Fx.field("Details", details, null),
                Fx.wrap("Reports are private. BLOXA moderators review every one.", "small", "subtle"), actions(cancel, send));
        Modal m = show(title, body, 520);
        cancel.setOnAction(e -> m.close());
        send.setOnAction(e -> { m.close(); onSubmit.accept(chosen[0], details.getText().strip()); });
        return m;
    }
}
