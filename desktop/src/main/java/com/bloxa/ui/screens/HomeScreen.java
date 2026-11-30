package com.bloxa.ui.screens;

import com.bloxa.app.AppServices;
import com.bloxa.models.Games;
import com.bloxa.services.GameService;
import com.bloxa.ui.Fx;
import com.bloxa.ui.Icons;
import com.bloxa.ui.Navigator;
import com.bloxa.ui.StatePane;
import javafx.animation.PauseTransition;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.util.Duration;

import java.util.List;

/** Home & discovery: search, category chips, sort, paged game grid. First page is cached for offline use. */
public final class HomeScreen extends Screen {
    private final FlowPane grid = new FlowPane(16, 16);
    private final StatePane state = new StatePane();
    private final HBox chips = new HBox(8);
    private final TextField search = new TextField();
    private final ComboBox<GameService.Sort> sort = new ComboBox<>();
    private final Button more = Fx.button("Load more", null);
    private Integer category;
    private int offset;
    private int total;

    public HomeScreen(AppServices app, Navigator nav) {
        super(app, nav, "Discover");
        search.setPromptText("Search games");
        search.setPrefWidth(320);
        sort.getItems().setAll(GameService.Sort.values());
        sort.setValue(GameService.Sort.POPULAR);
        sort.setConverter(new javafx.util.StringConverter<>() {
            public String toString(GameService.Sort s) {
                return s == null ? "" : switch (s) { case POPULAR -> "Popular"; case NEWEST -> "Newest"; case TOP_RATED -> "Top rated"; };
            }
            public GameService.Sort fromString(String s) { return null; }
        });
        PauseTransition debounce = new PauseTransition(Duration.millis(350));
        debounce.setOnFinished(e -> reload());
        search.textProperty().addListener((o, a, b) -> debounce.playFromStart());
        sort.setOnAction(e -> reload());
        more.setOnAction(e -> load(false));

        body.getChildren().addAll(Fx.hbox(12, Icons.icon(Icons.SEARCH, 18), search, Fx.spacer(), Fx.label("Sort", "muted"), sort),
                chips, state, more);
        state.setRetry(this::reload);
        loadCategories();
        reload();
    }

    private void loadCategories() {
        Fx.then(app.games.categories(), loaded -> {
            chips.getChildren().clear();
            chips.getChildren().add(chip("All", null));
            for (Games.Category c : loaded.value()) chips.getChildren().add(chip(c.name(), c.id()));
        }, e -> { });
    }

    private Label chip(String text, Integer id) {
        Label l = Fx.label(text, "chip");
        if (java.util.Objects.equals(id, category)) l.getStyleClass().add("selected");
        l.setOnMouseClicked(e -> {
            category = id;
            chips.getChildren().forEach(n -> n.getStyleClass().remove("selected"));
            l.getStyleClass().add("selected");
            reload();
        });
        return l;
    }

    private void reload() {
        offset = 0;
        grid.getChildren().clear();
        state.showLoading();
        load(true);
    }

    private void load(boolean first) {
        boolean defaultFeed = first && search.getText().isBlank() && category == null && sort.getValue() == GameService.Sort.POPULAR;
        if (defaultFeed) {
            Fx.then(app.games.homeFeed(), loaded -> {
                nav.setOffline(loaded.fromCache());
                show(loaded.value(), loaded.fromCache() ? loaded.value().size() : Integer.MAX_VALUE);
            }, state::showError);
            return;
        }
        var request = Fx.busy(more, app.games.discover(new GameService.Query(search.getText(), category, sort.getValue(), offset)));
        Fx.then(request, page -> show(page.items(), page.total()), state::showError);
    }

    private void show(List<Games.Game> games, int totalCount) {
        games.forEach(g -> grid.getChildren().add(gameCard(g, nav)));
        offset += games.size();
        total = totalCount == Integer.MAX_VALUE ? (games.size() == GameService.PAGE_SIZE ? offset + 1 : offset) : totalCount;
        more.setVisible(offset < total);
        more.setManaged(offset < total);
        if (grid.getChildren().isEmpty()) {
            state.showEmpty(Icons.DISCOVER, "No games found",
                    search.getText().isBlank() ? "Published games will appear here." : "Try a different search.", null);
        } else {
            state.showContent(grid);
        }
    }
}
