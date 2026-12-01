package com.bloxa.ui;

import com.bloxa.app.AppServices;
import com.bloxa.core.BloxaException;
import com.bloxa.features.play.GamePlayer;
import com.bloxa.models.Games;
import javafx.scene.control.Button;
import javafx.scene.control.Tooltip;

import java.io.IOException;
import java.net.URI;

/** The one "Play" behaviour: download the approved package, validate it, open it in the BLOXA player. */
public final class PlayAction {
    private PlayAction() {}

    public static boolean playable(Games.Game g) {
        return g.status() == Games.GameStatus.PUBLISHED && g.currentVersionId() != null && GamePlayer.isBundled();
    }

    private static volatile boolean sessionInstalled;

    /** Lets multiplayer games (max_players > 1) join rooms with the signed-in account. */
    static void installSession(AppServices app) {
        if (sessionInstalled) return;
        sessionInstalled = true;
        GamePlayer.get().setSessionProvider(gameId -> {
            var token = app.auth.accessToken();   // refreshes when close to expiry
            var user = app.auth.userId();
            if (token.isEmpty() || user.isEmpty()) return null;
            String username = "Pemain";
            try { username = app.profiles.myAccount().join().value().profile().username(); } catch (RuntimeException ignored) { /* keep default */ }
            return java.util.Map.of("supabaseUrl", app.config.supabaseUrl().toString().replaceAll("/+$", ""), "publishableKey", app.config.publishableKey(),
                    "accessToken", token.get(), "userId", user.get().toString(), "username", username, "gameId", gameId.toString());
        });
    }

    /** Configures a Play button for this game (enabled only when there is an approved version). */
    public static void bind(Button play, AppServices app, Games.Game g) {
        installSession(app);
        boolean ok = playable(g);
        play.setDisable(!ok);
        Tooltip.install(play, new Tooltip(ok ? "Opens the game in its own BLOXA window" : "This game has no approved version yet"));
        play.setOnAction(e -> Fx.then(Fx.busy(play, app.games.downloadPackage(g).thenApplyAsync(bytes -> {
            try {
                URI uri = GamePlayer.get().serve(g.id(), bytes);
                GamePlayer.openGameWindow(uri);
                return uri;
            } catch (IOException ex) {
                throw new BloxaException("SERVER_ERROR", "Could not start the BLOXA player: " + ex.getMessage(), ex);
            }
        })), uri -> {
            Fx.toast("Game window opened", false);
            app.games.recordPlay(g.id());
        }));
    }
}
