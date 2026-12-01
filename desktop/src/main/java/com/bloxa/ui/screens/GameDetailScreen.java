package com.bloxa.ui.screens;

import com.bloxa.app.AppServices;
import com.bloxa.models.Games;
import com.bloxa.models.Social;
import com.bloxa.ui.Covers;
import com.bloxa.ui.Fx;
import com.bloxa.ui.Icons;
import com.bloxa.ui.Modal;
import com.bloxa.ui.Navigator;
import com.bloxa.ui.PlayAction;
import com.bloxa.ui.StatePane;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.math.RoundingMode;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;

/** Game details: artwork, developer, version & compatibility, favorite, play status, reviews, report. */
public final class GameDetailScreen extends Screen {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMM yyyy");
    private final UUID gameId;
    private final StatePane state = new StatePane();
    private final VBox reviews = new VBox(10);
    private final GridPane details = new GridPane();
    private List<Games.Category> categories = List.of();
    private boolean favorite;

    public GameDetailScreen(AppServices app, Navigator nav, UUID gameId) {
        super(app, nav, "");
        this.gameId = gameId;
        Button back = Fx.button("Back", Icons.ARROW_LEFT, "ghost");
        back.setOnAction(e -> nav.back());
        header.getChildren().setAll(back);
        body.getChildren().add(state);
        state.setRetry(this::load);
        load();
    }

    private void load() {
        Fx.then(app.games.game(gameId).thenCombine(app.games.favoriteIds(), (g, favs) -> {
            favorite = favs.contains(gameId);
            return g;
        }).thenCombine(app.games.categories(), (g, cats) -> {
            categories = cats.value();
            return g;
        }), g -> {
            app.ctx.run(() -> app.games.markViewed(g));
            render(g);
        }, state::showError);
    }

    private void render(Games.Game g) {
        // ---- hero
        VBox info = new VBox(14);
        HBox tags = Fx.hbox(8);
        categories.stream().filter(c -> g.categoryId() != null && c.id() == g.categoryId()).findFirst()
                .ifPresent(c -> tags.getChildren().add(Fx.tag(c.name(), "accent")));
        tags.getChildren().add(Fx.tag("Moderator reviewed", "success"));
        Label title = Fx.wrap(g.title(), "display");

        Node devRow;
        if (g.developer() != null) {
            HBox d = Fx.hbox(10, Fx.profileBubble(null, g.developer().displayName(), 32),
                    new VBox(0, Fx.label(g.developer().displayName(), "h3"), Fx.label("@" + g.developer().username(), "small", "muted")));
            if (g.developerId() != null) activatable(d, () -> nav.openProfile(g.developerId()), "View developer profile");
            d.setStyle("-fx-cursor: hand;");
            devRow = d;
        } else {
            devRow = Fx.label("Independent developer", "muted");
        }

        HBox stats = Fx.hbox(22,
                bigStat(Icons.PLAY, Fx.compact(g.playCount()), "plays"),
                bigStat(Icons.HEART, Fx.compact(g.favoriteCount()), "favorites"),
                bigStat(Icons.STAR, g.ratingAvg() == null ? "–" : g.ratingAvg().setScale(1, RoundingMode.HALF_UP).toPlainString(),
                        g.ratingCount() + " ratings"));

        Button play = Fx.button("Play", Icons.PLAY, "primary", "large");
        PlayAction.bind(play, app, g);
        Button fav = Fx.button(favorite ? "In your library" : "Add to library", favorite ? Icons.CHECK : Icons.HEART, "secondary", "large");
        fav.setOnAction(e -> Fx.then(Fx.busy(fav, app.games.setFavorite(gameId, !favorite)), v -> {
            favorite = !favorite;
            fav.setText(favorite ? "In your library" : "Add to library");
            fav.setGraphic(Icons.icon(favorite ? Icons.CHECK : Icons.HEART, 16));
            Fx.toast(favorite ? "Added to your library" : "Removed from your library", false);
        }));
        Button report = Fx.iconButton(Icons.FLAG, "Report this game");
        report.setOnAction(e -> Modal.report("Report \"" + g.title() + "\"", Social.ReportReason.INAPPROPRIATE_CONTENT,
                (reason, details) -> Fx.then(app.social.reportGame(gameId, reason, details), id -> Fx.toast("Thanks — moderators will review it.", false))));

        HBox runtimeNote = Fx.hbox(10, Icons.icon(Icons.INFO, 16),
                Fx.wrap("Play opens the game in its own BLOXA window. Click inside the game to aim with the mouse; Esc pauses.", "small", "muted"));
        info.getChildren().addAll(tags, title, devRow, stats, Fx.hbox(10, play, fav, report), runtimeNote);
        HBox.setHgrow(info, Priority.ALWAYS);
        HBox hero = new HBox(32, Covers.of(g, 560, 315, 20, false), info);
        hero.setAlignment(Pos.TOP_LEFT);

        // ---- about + details
        Label desc = Fx.wrap(g.description() == null || g.description().isBlank() ? "The developer hasn't written a description yet." : g.description(), "body");
        VBox about = Fx.card(12, Fx.label("About this game", "h2"), desc);
        VBox left = new VBox(24, about, new VBox(14, Fx.label("Reviews", "h2"), reviewForm(), reviews));
        HBox.setHgrow(left, Priority.ALWAYS);

        details.setHgap(16);
        details.setVgap(12);
        row(0, "Version", Fx.label("Loading…", "muted"));
        row(1, "Published", Fx.label(g.publishedAt() != null ? g.publishedAt().format(DATE) : "—"));
        row(2, "Updated", Fx.label(g.updatedAt() != null ? g.updatedAt().format(DATE) : "—"));
        row(3, "Runtime", Fx.label("bloxa-scene-v1"));
        VBox compat = new VBox(8,
                Fx.hbox(8, Icons.icon(Icons.MONITOR, 16), Fx.label("BLOXA Desktop · Windows 10/11")),
                Fx.hbox(8, Icons.icon(Icons.PHONE, 16), Fx.label("BLOXA Android · 8.0+")),
                Fx.wrap("Data-only package: no scripts or executables. Reviewed before release.", "small", "subtle"));
        VBox side = Fx.card(16, Fx.label("Details", "h3"), details, Fx.divider(), Fx.label("Compatibility", "h3"), compat);
        side.setPrefWidth(320);
        side.setMinWidth(280);

        HBox lower = new HBox(24, left, side);
        state.showContent(new VBox(32, hero, lower));
        loadVersion(g);
        loadReviews();
    }

    private void row(int r, String key, Node value) {
        details.getChildren().removeIf(n -> GridPane.getRowIndex(n) != null && GridPane.getRowIndex(n) == r);
        details.addRow(r, Fx.label(key, "field-label"), value);
    }

    private void loadVersion(Games.Game g) {
        Fx.then(app.games.currentVersion(g), v -> row(0, "Version", v
                .<Node>map(x -> new VBox(2, Fx.label("v" + x.versionLabel(), "h3"),
                        Fx.label(x.packageSize() != null ? String.format("%.1f MB", x.packageSize() / 1_048_576.0) : "", "small", "subtle")))
                .orElse(Fx.label("Not released yet", "muted"))), e -> row(0, "Version", Fx.label("Unavailable", "muted")));
    }

    private static Node bigStat(String icon, String value, String caption) {
        return new VBox(2, Fx.hbox(6, Icons.icon(icon, 16), Fx.label(value, "h2")), Fx.label(caption, "small", "subtle"));
    }

    private VBox reviewForm() {
        HBox stars = new HBox(4);
        int[] rating = {5};
        Runnable paint = () -> {
            for (int i = 0; i < 5; i++) stars.getChildren().get(i).setOpacity(i < rating[0] ? 1 : 0.25);
        };
        for (int i = 1; i <= 5; i++) {
            int value = i;
            Button s = Fx.iconButton(Icons.STAR, value + " star" + (value > 1 ? "s" : ""));
            s.setStyle("-fx-padding: 2;");
            s.getStyleClass().add("star");
            s.setOnAction(e -> { rating[0] = value; paint.run(); });
            stars.getChildren().add(s);
        }
        paint.run();
        TextArea text = new TextArea();
        text.setPromptText("What did you like? Be kind and never share personal info.");
        text.setPrefRowCount(2);
        text.setWrapText(true);
        Button submit = Fx.button("Post review", Icons.CHECK, "primary");
        submit.setOnAction(e -> Fx.then(Fx.busy(submit, app.games.review(gameId, rating[0], text.getText())), v -> {
            text.clear();
            Fx.toast("Review saved", false);
            loadReviews();
        }));
        return Fx.card(10, Fx.hbox(12, Fx.label("Your rating", "field-label"), stars), text, Fx.hbox(0, Fx.spacer(), submit));
    }

    private void loadReviews() {
        Fx.then(app.games.reviews(gameId), list -> {
            reviews.getChildren().clear();
            if (list.isEmpty()) reviews.getChildren().add(Fx.label("No reviews yet — be the first!", "muted"));
            for (Games.Review r : list) {
                String who = r.author() != null ? r.author().displayName() : "Player";
                HBox starRow = new HBox(2);
                for (int i = 0; i < 5; i++) {
                    Node s = Icons.icon(Icons.STAR, 13);
                    s.getStyleClass().add("star");
                    s.setStyle(i < r.rating() ? "-fx-opacity: 1;" : "-fx-opacity: 0.2;");
                    starRow.getChildren().add(s);
                }
                VBox card = Fx.card(8, Fx.hbox(10, Fx.profileBubble(null, who, 30), new VBox(2, Fx.label(who, "h3"), starRow), Fx.spacer(),
                        Fx.label(r.updatedAt() != null ? r.updatedAt().format(DATE) : "", "small", "subtle")));
                if (r.body() != null && !r.body().isBlank()) card.getChildren().add(Fx.wrap(r.body(), "body"));
                reviews.getChildren().add(card);
            }
        }, e -> reviews.getChildren().setAll(Fx.label(e.getMessage(), "error-text")));
    }
}
