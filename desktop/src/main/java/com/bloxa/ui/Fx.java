package com.bloxa.ui;

import com.bloxa.core.BloxaException;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Circle;
import javafx.util.Duration;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/** JavaFX helpers: thread hopping, toasts, async images and the small BLOXA component vocabulary. */
public final class Fx {
    private Fx() {}

    private static StackPane overlayHost;

    /** The scene root that hosts toasts and modals. */
    public static void setToastHost(StackPane host) { overlayHost = host; }

    static StackPane overlayHost() { return overlayHost; }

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
        if (overlayHost == null) return;
        Label l = new Label(message);
        l.setWrapText(true);
        l.setMaxWidth(440);
        HBox box = new HBox(10, Icons.icon(error ? Icons.INFO : Icons.CHECK, 18), l);
        box.setAlignment(Pos.CENTER_LEFT);
        box.getStyleClass().add("toast");
        if (error) box.getStyleClass().add("error");
        box.setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
        box.setMouseTransparent(true);
        StackPane.setAlignment(box, Pos.BOTTOM_CENTER);
        StackPane.setMargin(box, new Insets(0, 0, 32, 0));
        overlayHost.getChildren().add(box);
        Motion.popIn(box);
        PauseTransition wait = new PauseTransition(Duration.seconds(error ? 5 : 3));
        wait.setOnFinished(e -> Motion.fadeOut(box, () -> overlayHost.getChildren().remove(box)));
        wait.play();
    }

    // ------------------------------------------------------------------ text & layout

    public static Label label(String text, String... styles) {
        Label l = new Label(text);
        l.getStyleClass().addAll(styles);
        return l;
    }

    public static Label wrap(String text, String... styles) {
        Label l = label(text, styles);
        l.setWrapText(true);
        return l;
    }

    public static Button button(String text, String iconPath, String... styles) {
        Button b = new Button(text);
        if (iconPath != null) {
            b.setGraphic(Icons.icon(iconPath, 16));
            b.setGraphicTextGap(8);
        }
        b.getStyleClass().addAll(styles);
        Motion.pressable(b);
        return b;
    }

    /** Round, icon-only button with an accessible name and tooltip. */
    public static Button iconButton(String iconPath, String accessibleName) {
        Button b = new Button();
        b.setGraphic(Icons.icon(iconPath, 20));
        b.getStyleClass().setAll("icon-button");
        b.setAccessibleText(accessibleName);
        b.setTooltip(new javafx.scene.control.Tooltip(accessibleName));
        return b;
    }

    public static Region spacer() {
        Region r = new Region();
        HBox.setHgrow(r, Priority.ALWAYS);
        VBox.setVgrow(r, Priority.ALWAYS);
        return r;
    }

    public static Region divider() {
        Region r = new Region();
        r.getStyleClass().add("divider");
        return r;
    }

    public static VBox vbox(double spacing, Node... children) { return new VBox(spacing, children); }

    public static HBox hbox(double spacing, Node... children) {
        HBox h = new HBox(spacing, children);
        h.setAlignment(Pos.CENTER_LEFT);
        return h;
    }

    public static VBox card(double spacing, Node... children) {
        VBox v = new VBox(spacing, children);
        v.getStyleClass().add("card");
        return v;
    }

    public static Label tag(String text, String variant) {
        Label l = label(text.toUpperCase(Locale.ROOT), "tag");
        if (variant != null) l.getStyleClass().add(variant);
        return l;
    }

    /** Circular icon badge (variant: null, accent, cyan, warning, success, danger). */
    public static StackPane iconCircle(String iconPath, double size, String variant) {
        StackPane p = new StackPane(Icons.icon(iconPath, size * 0.48));
        p.getStyleClass().add("icon-circle");
        if (variant != null) p.getStyleClass().add(variant);
        p.setMinSize(size, size);
        p.setPrefSize(size, size);
        p.setMaxSize(size, size);
        return p;
    }

    /** Section title with an optional "See all" action. */
    public static HBox sectionHeader(String title, String actionText, Runnable action) {
        HBox h = hbox(12, label(title, "h2"), spacer());
        if (actionText != null && action != null) {
            Label link = label(actionText, "section-link");
            link.setGraphic(Icons.icon(Icons.CHEVRON_RIGHT, 14));
            link.setContentDisplay(javafx.scene.control.ContentDisplay.RIGHT);
            link.setOnMouseClicked(e -> action.run());
            link.setFocusTraversable(true);
            link.setOnKeyPressed(e -> { if (e.getCode() == javafx.scene.input.KeyCode.ENTER) action.run(); });
            h.getChildren().add(link);
        }
        return h;
    }

    /** Labeled form field: label, control, hint/error line. */
    public static VBox field(String label, Node control, Label hintOrError) {
        VBox v = new VBox(6, label(label, "field-label"), control);
        if (hintOrError != null) v.getChildren().add(hintOrError);
        return v;
    }

    /**
     * Profile picture in a circle, or the player's initials on the brand gradient when no picture is set.
     * Images load in the background and are cached.
     */
    public static StackPane profileBubble(String imageUrl, String name, double size) {
        StackPane p = new StackPane();
        p.setMinSize(size, size);
        p.setPrefSize(size, size);
        p.setMaxSize(size, size);
        if (imageUrl != null && !imageUrl.isBlank()) {
            ImageView iv = new ImageView(image(imageUrl, size * 2, size * 2));
            iv.setFitWidth(size);
            iv.setFitHeight(size);
            iv.setClip(new Circle(size / 2, size / 2, size / 2));
            Circle ring = new Circle(size / 2);
            ring.setFill(null);
            ring.getStyleClass().add("profile-pic");
            p.getChildren().addAll(iv, ring);
        } else {
            p.getStyleClass().add("initials-bubble");
            Label l = new Label(initials(name));
            l.setStyle("-fx-font-size: " + Math.round(size * 0.38) + "px;");
            p.getChildren().add(l);
        }
        return p;
    }

    static String initials(String name) {
        if (name == null || name.isBlank()) return "?";
        String[] parts = name.strip().split("\\s+");
        String s = parts.length > 1 ? "" + parts[0].charAt(0) + parts[1].charAt(0) : parts[0].substring(0, Math.min(2, parts[0].length()));
        return s.toUpperCase(Locale.ROOT);
    }

    private static final Map<String, Image> IMAGES = new LinkedHashMap<>(64, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Image> e) { return size() > 120; }
    };

    /** Background-loaded, LRU-cached image (never blocks the FX thread). */
    public static Image image(String url, double w, double h) {
        String key = url + "@" + (int) w + "x" + (int) h;
        return IMAGES.computeIfAbsent(key, k -> new Image(url, w, h, true, true, true));
    }

    /** Disables {@code b} and shows a spinner in it until {@code f} completes. */
    public static <T> CompletableFuture<T> busy(Button b, CompletableFuture<T> f) {
        Node graphic = b.getGraphic();
        ProgressIndicator spin = new ProgressIndicator();
        spin.setPrefSize(14, 14);
        spin.setMaxSize(14, 14);
        b.setGraphic(spin);
        b.setDisable(true);
        f.whenComplete((v, t) -> Platform.runLater(() -> {
            b.setDisable(false);
            if (b.getGraphic() == spin) b.setGraphic(graphic);
        }));
        return f;
    }

    public static String compact(long n) {
        if (n >= 1_000_000) return String.format(Locale.ROOT, "%.1fM", n / 1_000_000.0);
        if (n >= 1_000) return String.format(Locale.ROOT, "%.1fK", n / 1_000.0);
        return Long.toString(n);
    }

    public static String cap(String s) {
        if (s == null || s.isEmpty()) return "";
        String t = s.replace('_', ' ');
        return Character.toUpperCase(t.charAt(0)) + t.substring(1).toLowerCase(Locale.ROOT);
    }
}
