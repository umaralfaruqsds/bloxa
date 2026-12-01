package com.bloxa.ui.screens;

import com.bloxa.app.AppServices;
import com.bloxa.models.Games;
import com.bloxa.ui.Covers;
import com.bloxa.ui.Fx;
import com.bloxa.ui.Icons;
import com.bloxa.ui.Motion;
import com.bloxa.ui.Navigator;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

import java.util.List;
import java.util.Locale;

/** Base for full-page screens: scrollable, width-capped column with a title row. */
abstract class Screen extends ScrollPane {
    protected final AppServices app;
    protected final Navigator nav;
    protected final VBox body = new VBox(24);
    protected final HBox header;
    private final Label subtitle = Fx.label("", "muted");

    Screen(AppServices app, Navigator nav, String title, Node... headerActions) {
        this.app = app;
        this.nav = nav;
        subtitle.setVisible(false);
        subtitle.setManaged(false);
        header = new HBox(12, new VBox(4, Fx.label(title, "h1"), subtitle), Fx.spacer());
        header.getChildren().addAll(headerActions);
        header.setAlignment(Pos.CENTER_LEFT);
        VBox column = new VBox(24, header, body);
        column.getStyleClass().add("content");
        column.setMaxWidth(1320);
        HBox center = new HBox(column);
        center.setAlignment(Pos.TOP_CENTER);
        HBox.setHgrow(column, javafx.scene.layout.Priority.ALWAYS);
        setContent(center);
        setFitToWidth(true);
        setHbarPolicy(ScrollBarPolicy.NEVER);
        // smoother wheel scrolling: larger, consistent steps
        center.setOnScroll(e -> {
            double h = center.getHeight() - getViewportBounds().getHeight();
            if (h > 0) setVvalue(getVvalue() - e.getDeltaY() * 1.6 / h);
            e.consume();
        });
    }

    protected void setSubtitle(String text) {
        subtitle.setText(text);
        subtitle.setVisible(text != null && !text.isBlank());
        subtitle.setManaged(subtitle.isVisible());
    }

    // ------------------------------------------------------------------ shared game components

    static String statusClass(Games.GameStatus s) { return "status-" + s.name().toLowerCase(Locale.ROOT); }

    static Label statusPill(Games.GameStatus s) {
        return Fx.label(Fx.cap(s.name()), "status-pill", statusClass(s));
    }

    static Node thumbnail(Games.Game g, double w, double h) { return Covers.of(g, w, h, 10, false); }

    static final double CARD_W = 232, CARD_THUMB_H = 130;

    /** Standard game card: artwork, title, developer, stats. Keyboard-activatable. */
    static Node gameCard(Games.Game g, Navigator nav) {
        Label title = Fx.label(g.title(), "h3");
        title.setMaxWidth(CARD_W - 24);
        Label dev = Fx.label(g.developer() != null ? g.developer().displayName() : "Independent", "small", "muted");
        HBox stats = Fx.hbox(12,
                stat(Icons.PLAY, Fx.compact(g.playCount())),
                stat(Icons.HEART, Fx.compact(g.favoriteCount())),
                stat(Icons.STAR, g.ratingAvg() == null ? "New" : g.ratingAvg().setScale(1, java.math.RoundingMode.HALF_UP).toPlainString()));
        VBox meta = new VBox(4, title, dev, stats);
        meta.getStyleClass().add("meta");
        VBox card = new VBox(Covers.of(g, CARD_W, CARD_THUMB_H, 14, true), meta);
        card.getStyleClass().add("game-card");
        card.setPrefWidth(CARD_W);
        card.setMaxWidth(CARD_W);
        activatable(card, () -> nav.openGame(g.id()), "Open " + g.title());
        Motion.hoverLift(card);
        return card;
    }

    static HBox stat(String icon, String text) {
        HBox h = Fx.hbox(4, Icons.icon(icon, 12), Fx.label(text, "small", "subtle"));
        h.getChildren().get(0).setStyle("-fx-opacity: 0.7;");
        return h;
    }

    /** Makes a node clickable and keyboard-activatable (Enter/Space) with an accessible name. */
    static void activatable(Node n, Runnable action, String accessibleName) {
        n.setFocusTraversable(true);
        n.setAccessibleText(accessibleName);
        n.setAccessibleRole(javafx.scene.AccessibleRole.BUTTON);
        n.setOnMouseClicked(e -> action.run());
        n.setOnKeyPressed(e -> { if (e.getCode() == KeyCode.ENTER || e.getCode() == KeyCode.SPACE) action.run(); });
    }

    /** Wrapping, responsive grid of cards. */
    static FlowPane grid(List<? extends Node> cards) {
        FlowPane grid = new FlowPane(18, 18);
        grid.getChildren().setAll(cards);
        return grid;
    }

    /** Horizontally scrolling rail of cards (scrollbar, drag-to-pan, Shift+wheel). */
    static Node rail(List<? extends Node> cards) {
        HBox row = new HBox(18);
        row.getChildren().setAll(cards);
        row.setPadding(new Insets(4, 2, 10, 2));
        ScrollPane sp = new ScrollPane(row);
        sp.setVbarPolicy(ScrollBarPolicy.NEVER);
        sp.setHbarPolicy(ScrollBarPolicy.AS_NEEDED);
        sp.setFitToHeight(true);
        sp.setPannable(true);
        return sp;
    }

    static VBox section(String title, Node content) {
        return new VBox(14, Fx.label(title, "h2"), content);
    }

    static String compact(long n) { return Fx.compact(n); }
}
