package com.bloxa.ui.screens;

import com.bloxa.app.AppServices;
import com.bloxa.models.Games;
import com.bloxa.models.Social;
import com.bloxa.ui.Fx;
import com.bloxa.ui.Icons;
import com.bloxa.ui.Navigator;
import com.bloxa.ui.StatePane;
import javafx.scene.control.Button;
import javafx.scene.control.ChoiceDialog;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.UUID;

/** Game details: metadata, favorite, reviews (write/update), report. */
public final class GameDetailScreen extends Screen {
    private final UUID gameId;
    private final StatePane state = new StatePane();
    private final VBox reviews = new VBox(10);
    private boolean favorite;

    public GameDetailScreen(AppServices app, Navigator nav, UUID gameId) {
        super(app, nav, "Game");
        this.gameId = gameId;
        body.getChildren().add(state);
        state.setRetry(this::load);
        load();
    }

    private void load() {
        Fx.then(app.games.game(gameId).thenCombine(app.games.favoriteIds(), (g, favs) -> {
            favorite = favs.contains(gameId);
            return g;
        }), this::render, state::showError);
    }

    private void render(Games.Game g) {
        Label title = Fx.label(g.title(), "h1");
        Label by = Fx.label(g.developer() != null ? "by " + g.developer().displayName() + " (@" + g.developer().username() + ")" : "", "muted");

        Button play = Fx.button("Play", Icons.PLAY, "primary");
        play.setDisable(true);
        Label playNote = Fx.label("The sandboxed game runtime arrives in V2.1 — favorite this game to play it first.", "muted", "small");
        playNote.setTooltip(new Tooltip("See docs/ARCHITECTURE.md#game-packages"));

        Button fav = Fx.button(favorite ? "Favorited" : "Favorite", Icons.HEART);
        fav.setOnAction(e -> Fx.then(Fx.busy(fav, app.games.setFavorite(gameId, !favorite)), v -> {
            favorite = !favorite;
            fav.setText(favorite ? "Favorited" : "Favorite");
            Fx.toast(favorite ? "Added to your library" : "Removed from your library", false);
        }));
        Button report = Fx.button("Report", Icons.FLAG, "ghost");
        report.setOnAction(e -> reportGame());

        HBox stats = Fx.hbox(20,
                stat(Icons.PLAY, compact(g.playCount()) + " plays"),
                stat(Icons.HEART, compact(g.favoriteCount()) + " favorites"),
                stat(Icons.STAR, g.ratingAvg() == null ? "No ratings yet" : g.ratingAvg().toPlainString() + " (" + g.ratingCount() + ")"));
        Label desc = new Label(g.description().isBlank() ? "No description yet." : g.description());
        desc.setWrapText(true);

        VBox info = new VBox(12, title, by, stats, Fx.hbox(10, play, fav, report), playNote,
                Fx.label(g.publishedAt() != null ? "Published " + g.publishedAt().format(DateTimeFormatter.ofPattern("d MMM yyyy")) : "", "muted", "small"));
        HBox top = new HBox(24, thumbnail(g, 420, 236), info);

        VBox content = new VBox(24, top, section("About", desc), section("Reviews", new VBox(12, reviewForm(), reviews)));
        state.showContent(content);
        loadReviews();
    }

    private HBox stat(String icon, String text) { return Fx.hbox(6, Icons.icon(icon, 14), Fx.label(text, "muted")); }

    private VBox reviewForm() {
        HBox stars = new HBox(4);
        int[] rating = {5};
        Runnable paint = () -> {
            for (int i = 0; i < 5; i++) stars.getChildren().get(i).setOpacity(i < rating[0] ? 1 : 0.3);
        };
        for (int i = 1; i <= 5; i++) {
            int value = i;
            var s = Icons.icon(Icons.STAR, 22);
            s.setStyle("-fx-cursor: hand;");
            s.setOnMouseClicked(e -> { rating[0] = value; paint.run(); });
            stars.getChildren().add(s);
        }
        paint.run();
        TextArea text = new TextArea();
        text.setPromptText("Share what you liked (be kind, no personal info)");
        text.setPrefRowCount(2);
        text.setWrapText(true);
        Button submit = Fx.button("Post review", null, "primary");
        submit.setOnAction(e -> Fx.then(Fx.busy(submit, app.games.review(gameId, rating[0], text.getText())), v -> {
            text.clear();
            Fx.toast("Review saved", false);
            loadReviews();
        }));
        VBox v = new VBox(8, stars, text, submit);
        v.getStyleClass().add("card");
        return v;
    }

    private void loadReviews() {
        Fx.then(app.games.reviews(gameId), list -> {
            reviews.getChildren().clear();
            if (list.isEmpty()) reviews.getChildren().add(Fx.label("No reviews yet — be the first!", "muted"));
            for (Games.Review r : list) {
                Label who = Fx.label(r.author() != null ? r.author().displayName() : "Player", "h3");
                Label stars = Fx.label("★".repeat(r.rating()) + "☆".repeat(5 - r.rating()), "credits");
                Label b = new Label(r.body());
                b.setWrapText(true);
                VBox card = new VBox(4, Fx.hbox(10, who, stars), b);
                card.getStyleClass().add("card");
                reviews.getChildren().add(card);
            }
        }, e -> reviews.getChildren().setAll(Fx.label(e.getMessage(), "error-text")));
    }

    private void reportGame() {
        ChoiceDialog<Social.ReportReason> d = new ChoiceDialog<>(Social.ReportReason.INAPPROPRIATE_CONTENT, Arrays.asList(Social.ReportReason.values()));
        d.setHeaderText("Report this game to BLOXA moderators");
        d.setContentText("Reason:");
        d.showAndWait().ifPresent(reason -> Fx.then(app.social.reportGame(gameId, reason, ""),
                id -> Fx.toast("Thanks — our moderators will review it.", false)));
    }
}
