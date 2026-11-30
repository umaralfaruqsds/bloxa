package com.bloxa.ui.screens;

import com.bloxa.app.AppServices;
import com.bloxa.ui.Fx;
import com.bloxa.ui.Icons;
import com.bloxa.ui.Navigator;
import com.bloxa.ui.StatePane;
import javafx.scene.layout.FlowPane;

/** The player's library: favorited games (available offline from cache). */
public final class LibraryScreen extends Screen {
    private final StatePane state = new StatePane();

    public LibraryScreen(AppServices app, Navigator nav) {
        super(app, nav, "Library");
        body.getChildren().add(state);
        state.setRetry(this::load);
        load();
    }

    private void load() {
        Fx.then(app.games.library(), loaded -> {
            nav.setOffline(loaded.fromCache());
            if (loaded.value().isEmpty()) {
                state.showEmpty(Icons.HEART, "Your library is empty", "Favorite games to keep them here.", null);
                return;
            }
            FlowPane grid = new FlowPane(16, 16);
            loaded.value().forEach(g -> grid.getChildren().add(gameCard(g, nav)));
            state.showContent(grid);
        }, state::showError);
    }
}
