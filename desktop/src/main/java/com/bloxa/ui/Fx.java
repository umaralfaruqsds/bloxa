package com.bloxa.ui;

import com.bloxa.core.BloxaException;
import javafx.animation.FadeTransition;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.util.Duration;

import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/** Small JavaFX helpers: thread hopping, toasts, layout shorthands. */
public final class Fx {
    private Fx() {}

    private static StackPane toastHost;

    public static void setToastHost(StackPane host) { toastHost = host; }

    /** Runs {@code onOk}/{@code onError} on the FX thread when the future completes. */
    public static <T> void then(CompletableFuture<T> f, Consumer<T> onOk, Consumer<BloxaException> onError) {
        f.whenComplete((v, t) -> Platform.runLater(() -> {
            if (t == null) onOk.accept(v);
            else onError.accept(BloxaException.from(t));
        }));
    }

    /** Same as {@link #then} but errors become an error toast. */
    public static <T> void then(CompletableFuture<T> f, Consumer<T> onOk) {
        then(f, onOk, e -> toast(e.getMessage(), true));
    }

    public static void toast(String message, boolean error) {
        if (toastHost == null) return;
        Label l = new Label(message);
        l.setWrapText(true);
        l.setMaxWidth(420);
        HBox box = new HBox(10, Icons.icon(error ? Icons.CLOSE : Icons.CHECK, 16), l);
        box.setAlignment(Pos.CENTER_LEFT);
        box.getStyleClass().add("toast");
        if (error) box.getStyleClass().add("error");
        box.setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
        StackPane.setAlignment(box, Pos.BOTTOM_CENTER);
        StackPane.setMargin(box, new javafx.geometry.Insets(0, 0, 28, 0));
        toastHost.getChildren().add(box);
        FadeTransition in = new FadeTransition(Duration.millis(160), box);
        in.setFromValue(0);
        in.setToValue(1);
        in.play();
        PauseTransition wait = new PauseTransition(Duration.seconds(error ? 5 : 3));
        wait.setOnFinished(e -> {
            FadeTransition out = new FadeTransition(Duration.millis(200), box);
            out.setToValue(0);
            out.setOnFinished(x -> toastHost.getChildren().remove(box));
            out.play();
        });
        wait.play();
    }

    public static Label label(String text, String... styles) {
        Label l = new Label(text);
        l.getStyleClass().addAll(styles);
        return l;
    }

    public static Button button(String text, String iconPath, String... styles) {
        Button b = new Button(text);
        if (iconPath != null) {
            b.setGraphic(Icons.icon(iconPath, 16));
            b.setGraphicTextGap(8);
        }
        b.getStyleClass().addAll(styles);
        return b;
    }

    public static Region spacer() {
        Region r = new Region();
        HBox.setHgrow(r, Priority.ALWAYS);
        VBox.setVgrow(r, Priority.ALWAYS);
        return r;
    }

    public static VBox vbox(double spacing, Node... children) {
        return new VBox(spacing, children);
    }

    public static HBox hbox(double spacing, Node... children) {
        HBox h = new HBox(spacing, children);
        h.setAlignment(Pos.CENTER_LEFT);
        return h;
    }

    /** Disables {@code b} until {@code f} completes. */
    public static <T> CompletableFuture<T> busy(Button b, CompletableFuture<T> f) {
        b.setDisable(true);
        f.whenComplete((v, t) -> Platform.runLater(() -> b.setDisable(false)));
        return f;
    }
}
