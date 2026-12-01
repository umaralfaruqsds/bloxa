package com.bloxa.ui.screens;

import com.bloxa.app.AppServices;
import com.bloxa.models.Games;
import com.bloxa.ui.Covers;
import com.bloxa.ui.Fx;
import com.bloxa.ui.Icons;
import com.bloxa.ui.Navigator;
import com.bloxa.ui.PlayAction;
import com.bloxa.ui.StatePane;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.util.List;

/**
 * The player's library. "Saved" = favorited games (server-side, synced with Android, cached offline);
 * "Recently viewed" = games opened on this device. BLOXA has no installer yet: packages run in the V2.1
 * sandboxed runtime, so launch controls are shown disabled with that status instead of pretending to install.
 */
public final class LibraryScreen extends Screen {
    private final StatePane state = new StatePane();
    private final HBox tabs = new HBox(24);
    private boolean savedTab = true;

    public LibraryScreen(AppServices app, Navigator nav) {
        super(app, nav, "Library");
        setSubtitle("Games you've saved sync across BLOXA Desktop and Android.");
        tabs.getStyleClass().add("tab-bar");
        body.getChildren().addAll(tabs, state);
        state.setRetry(this::load);
        renderTabs();
        load();
    }

    private void renderTabs() {
        tabs.getChildren().setAll(tab("Saved", true), tab("Recently viewed", false));
    }

    private Label tab(String text, boolean saved) {
        Label l = Fx.label(text, "tab");
        if (saved == savedTab) l.getStyleClass().add("selected");
        activatable(l, () -> { savedTab = saved; renderTabs(); state.showLoading(); load(); }, text);
        return l;
    }

    private void load() {
        if (savedTab) {
            Fx.then(app.games.library(), loaded -> {
                nav.setOffline(loaded.fromCache());
                show(loaded.value(), true);
            }, state::showError);
        } else {
            Fx.then(app.ctx.async(app.games::recentlyViewed), list -> show(list, false), state::showError);
        }
    }

    private void show(List<Games.Game> games, boolean saved) {
        if (games.isEmpty()) {
            Button browse = Fx.button("Discover games", Icons.DISCOVER, "primary");
            browse.setOnAction(e -> nav.go(Navigator.Route.DISCOVER));
            state.showEmpty(saved ? Icons.HEART : Icons.HISTORY, saved ? "Your library is empty" : "Nothing viewed yet",
                    saved ? "Add games to your library from their page." : "Games you open on this PC appear here.", browse);
            return;
        }
        VBox list = new VBox(10);
        list.getChildren().add(Fx.label(games.size() + (games.size() == 1 ? " game" : " games"), "small", "subtle"));
        for (Games.Game g : games) list.getChildren().add(row(g, saved));
        state.showContent(list);
    }

    private Node row(Games.Game g, boolean saved) {
        VBox meta = new VBox(4, Fx.label(g.title(), "h3"),
                Fx.label((g.developer() != null ? g.developer().displayName() + " · " : "") + Fx.compact(g.playCount()) + " plays", "small", "muted"),
                Fx.hbox(8, g.status() == Games.GameStatus.PUBLISHED ? Fx.tag("Available", "success") : statusPill(g.status()),
                        Fx.tag("BLOXA player", null)));
        HBox.setHgrow(meta, Priority.ALWAYS);
        Button play = Fx.button("Play", Icons.PLAY, "primary");
        PlayAction.bind(play, app, g);
        Button open = Fx.button("Details", Icons.CHEVRON_RIGHT, "ghost");
        open.setOnAction(e -> nav.openGame(g.id()));
        HBox actions = Fx.hbox(8, play, open);
        if (saved) {
            Button remove = Fx.iconButton(Icons.CLOSE, "Remove " + g.title() + " from library");
            remove.setOnAction(e -> Fx.then(app.games.setFavorite(g.id(), false), v -> { Fx.toast("Removed from your library", false); load(); }));
            actions.getChildren().add(remove);
        }
        HBox row = Fx.hbox(16, Covers.of(g, 128, 72, 10, false), meta, actions);
        row.getStyleClass().add("list-row");
        return row;
    }
}
