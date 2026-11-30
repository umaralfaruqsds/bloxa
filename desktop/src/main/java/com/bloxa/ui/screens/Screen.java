package com.bloxa.ui.screens;

import com.bloxa.app.AppServices;
import com.bloxa.models.Games;
import com.bloxa.ui.Fx;
import com.bloxa.ui.Icons;
import com.bloxa.ui.Navigator;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.paint.CycleMethod;
import javafx.scene.paint.LinearGradient;
import javafx.scene.paint.Stop;
import javafx.scene.shape.Rectangle;

/** Base for full-page screens: scrollable column with a title row. */
abstract class Screen extends ScrollPane {
    protected final AppServices app;
    protected final Navigator nav;
    protected final VBox body = new VBox(20);

    Screen(AppServices app, Navigator nav, String title, Node... headerActions) {
        this.app = app;
        this.nav = nav;
        HBox header = new HBox(12, Fx.label(title, "h1"), Fx.spacer());
        header.getChildren().addAll(headerActions);
        header.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        VBox column = new VBox(20, header, body);
        column.getStyleClass().add("content");
        column.setMaxWidth(1200);
        setContent(column);
        setFitToWidth(true);
        setHbarPolicy(ScrollBarPolicy.NEVER);
    }

    static String statusClass(Games.GameStatus s) { return "status-" + s.name().toLowerCase(java.util.Locale.ROOT); }

    static Label statusPill(Games.GameStatus s) {
        Label l = Fx.label(s.name().charAt(0) + s.name().substring(1).toLowerCase(java.util.Locale.ROOT), "status-pill", statusClass(s));
        return l;
    }

    /** Thumbnail image, or an original generated cover (gradient + initial) when none is set. */
    static Node thumbnail(Games.Game g, double w, double h) {
        if (g.thumbnailUrl() != null) {
            ImageView iv = new ImageView(new Image(g.thumbnailUrl(), w, h, false, true, true));
            iv.setFitWidth(w);
            iv.setFitHeight(h);
            Rectangle clip = new Rectangle(w, h);
            clip.setArcWidth(16);
            clip.setArcHeight(16);
            iv.setClip(clip);
            return iv;
        }
        int hash = Math.abs(g.id().hashCode());
        Color a = Color.hsb(hash % 360, 0.55, 0.55);
        Color b = Color.hsb((hash / 7) % 360, 0.65, 0.35);
        Rectangle r = new Rectangle(w, h, new LinearGradient(0, 0, 1, 1, true, CycleMethod.NO_CYCLE, new Stop(0, a), new Stop(1, b)));
        r.setArcWidth(16);
        r.setArcHeight(16);
        Label initial = new Label(g.title().substring(0, 1).toUpperCase(java.util.Locale.ROOT));
        initial.setStyle("-fx-font-size: " + (h * 0.4) + "px; -fx-font-weight: 800; -fx-text-fill: rgba(255,255,255,0.85);");
        return new StackPane(r, initial);
    }

    static Node gameCard(Games.Game g, Navigator nav) {
        Label title = Fx.label(g.title(), "h3");
        title.setMaxWidth(196);
        Label dev = Fx.label(g.developer() != null ? "by " + g.developer().displayName() : " ", "muted", "small");
        HBox stats = Fx.hbox(12,
                Fx.hbox(4, Icons.icon(Icons.PLAY, 12), Fx.label(compact(g.playCount()), "muted", "small")),
                Fx.hbox(4, Icons.icon(Icons.HEART, 12), Fx.label(compact(g.favoriteCount()), "muted", "small")),
                Fx.hbox(4, Icons.icon(Icons.STAR, 12), Fx.label(g.ratingAvg() == null ? "–" : g.ratingAvg().toPlainString(), "muted", "small")));
        VBox meta = new VBox(4, title, dev, stats);
        meta.getStyleClass().add("meta");
        VBox card = new VBox(thumbnail(g, 220, 124), meta);
        card.getStyleClass().addAll("card", "clickable", "game-card");
        card.setOnMouseClicked(e -> nav.openGame(g.id()));
        return card;
    }

    static String compact(long n) {
        if (n >= 1_000_000) return String.format("%.1fM", n / 1_000_000.0);
        if (n >= 1_000) return String.format("%.1fK", n / 1_000.0);
        return Long.toString(n);
    }

    static VBox section(String title, Node content) {
        VBox v = new VBox(12, Fx.label(title, "h2"), content);
        v.setPadding(new Insets(4, 0, 0, 0));
        return v;
    }
}
