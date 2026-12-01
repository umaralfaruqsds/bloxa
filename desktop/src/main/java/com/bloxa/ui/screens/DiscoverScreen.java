package com.bloxa.ui.screens;

import com.bloxa.app.AppServices;
import com.bloxa.models.Games;
import com.bloxa.services.GameService;
import com.bloxa.ui.Fx;
import com.bloxa.ui.Icons;
import com.bloxa.ui.Navigator;
import com.bloxa.ui.StatePane;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.util.Duration;

import java.util.List;
import java.util.Objects;

/** Game discovery: search, category filters, sort, paged responsive grid. First default page is cached offline. */
public final class DiscoverScreen extends Screen {
    private final FlowPane grid = new FlowPane(18, 18);
    private final StatePane state = new StatePane();
    private final FlowPane chips = new FlowPane(8, 8);
    private final TextField search = new TextField();
    private final ComboBox<GameService.Sort> sort = new ComboBox<>();
    private final Button more = Fx.button("Load more", Icons.CHEVRON_DOWN);
    private final Label count = Fx.label("", "small", "subtle");
    private Integer category;
    private int offset;
    private int total;
    private int generation;

    public DiscoverScreen(AppServices app, Navigator nav, String query, Integer categoryId) {
        super(app, nav, "Discover");
        setSubtitle("Every game here was reviewed by BLOXA moderators.");
        this.category = categoryId;
        search.setPromptText("Search by title");
        search.setText(query == null ? "" : query);
        search.setAccessibleText("Search games");
        sort.getItems().setAll(GameService.Sort.values());
        sort.setValue(GameService.Sort.POPULAR);
        sort.setConverter(new javafx.util.StringConverter<>() {
            public String toString(GameService.Sort s) {
                return s == null ? "" : switch (s) { case POPULAR -> "Most played"; case NEWEST -> "Newest"; case TOP_RATED -> "Top rated"; };
            }
            public GameService.Sort fromString(String s) { return null; }
        });
        sort.setAccessibleText("Sort games");
        PauseTransition debounce = new PauseTransition(Duration.millis(350));
        debounce.setOnFinished(e -> reload());
        search.textProperty().addListener((o, a, b) -> debounce.playFromStart());
        sort.setOnAction(e -> reload());
        more.setOnAction(e -> load(false));

        HBox searchBox = Fx.hbox(8, Icons.icon(Icons.SEARCH, 16), search);
        searchBox.getStyleClass().add("search-box");
        searchBox.setPrefWidth(380);
        HBox.setHgrow(search, javafx.scene.layout.Priority.ALWAYS);
        HBox more2 = Fx.hbox(0, Fx.spacer(), more, Fx.spacer());
        body.getChildren().addAll(Fx.hbox(12, searchBox, Fx.spacer(), Fx.label("Sort", "field-label"), sort), chips, count, state, more2);
        count.managedProperty().bind(count.textProperty().isNotEmpty());
        count.visibleProperty().bind(count.managedProperty());
        state.setRetry(this::reload);
        loadCategories();
        reload();
        if (query != null && !query.isBlank()) Platform.runLater(search::requestFocus);
    }

    private void loadCategories() {
        Fx.then(app.games.categories(), loaded -> {
            chips.getChildren().setAll(chip("All games", null, null));
            for (Games.Category c : loaded.value()) chips.getChildren().add(chip(c.name(), c.id(), HomeScreen.categoryIcon(c.slug())));
        }, e -> { });
    }

    private Label chip(String text, Integer id, String icon) {
        Label l = Fx.label(text, "chip");
        if (icon != null) {
            l.setGraphic(Icons.icon(icon, 14));
            l.setGraphicTextGap(6);
        }
        if (Objects.equals(id, category)) l.getStyleClass().add("selected");
        activatable(l, () -> {
            category = id;
            chips.getChildren().forEach(n -> n.getStyleClass().remove("selected"));
            l.getStyleClass().add("selected");
            reload();
        }, "Filter: " + text);
        return l;
    }

    private void reload() {
        offset = 0;
        generation++;
        grid.getChildren().clear();
        state.showLoading();
        load(true);
    }

    private void load(boolean first) {
        int gen = generation;
        boolean defaultFeed = first && search.getText().isBlank() && category == null && sort.getValue() == GameService.Sort.POPULAR;
        if (defaultFeed) {
            Fx.then(app.games.homeFeed(), loaded -> {
                if (gen != generation) return;
                nav.setOffline(loaded.fromCache());
                show(loaded.value(), loaded.fromCache() ? loaded.value().size() : Integer.MAX_VALUE);
            }, state::showError);
            return;
        }
        var request = Fx.busy(more, app.games.discover(new GameService.Query(search.getText(), category, sort.getValue(), offset)));
        Fx.then(request, page -> { if (gen == generation) show(page.items(), page.total()); }, state::showError);
    }

    private void show(List<Games.Game> games, int totalCount) {
        games.forEach(g -> grid.getChildren().add(gameCard(g, nav)));
        offset += games.size();
        total = totalCount == Integer.MAX_VALUE ? (games.size() == GameService.PAGE_SIZE ? offset + 1 : offset) : totalCount;
        more.setVisible(offset < total);
        more.setManaged(offset < total);
        count.setText(totalCount == Integer.MAX_VALUE ? "" : String.format("%,d game%s", total, total == 1 ? "" : "s"));
        if (grid.getChildren().isEmpty()) {
            Button clear = Fx.button("Clear filters", Icons.CLOSE, "secondary");
            clear.setOnAction(e -> { search.clear(); category = null; loadCategories(); reload(); });
            boolean filtered = !search.getText().isBlank() || category != null;
            state.showEmpty(Icons.DISCOVER, "No games found",
                    filtered ? "Try a different search or category." : "Published games will appear here.", filtered ? clear : null);
        } else if (state.getChildren().isEmpty() || state.getChildren().get(0) != grid) {
            state.showContent(grid);
        }
    }
}
