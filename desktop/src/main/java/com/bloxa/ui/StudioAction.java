package com.bloxa.ui;

import com.bloxa.app.AppServices;
import com.bloxa.core.BloxaException;
import com.bloxa.features.play.GamePlayer;
import com.bloxa.models.Games;
import com.bloxa.services.DeveloperService;
import javafx.scene.control.Button;

import java.io.IOException;
import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

/** Opens BLOXA Studio (in its own window) and lets it upload through the signed-in Desktop account. */
public final class StudioAction {
    private StudioAction() {}

    private static volatile boolean installed;

    public static boolean available() { return GamePlayer.isStudioBundled(); }

    static void install(AppServices app) {
        if (installed) return;
        installed = true;
        GamePlayer.get().setStudioBackend(new GamePlayer.StudioBackend() {
            @Override public boolean signedIn() { return app.auth.session().isPresent(); }

            @Override public Map<String, Object> upload(byte[] zip, String title, String description, UUID gameId) {
                DeveloperService.readAndValidateManifest(zip);
                UUID id = gameId;
                try {
                    if (id == null) {
                        String t = title == null || title.strip().length() < 3 ? "Game BLOXA Studio" : title.strip();
                        id = app.developer.createGame(new Games.GameCreate(t, description == null ? "" : description, null)).join().id();
                    }
                    List<Games.GameVersion> versions = app.developer.versions(id).join();
                    String label = DeveloperService.nextFreeVersion(versions);
                    app.developer.publishVersion(id, label, "Dibuat dengan BLOXA Studio", zip).join();
                    return Map.of("gameId", id.toString(), "version", label);
                } catch (CompletionException e) {
                    throw BloxaException.from(e);
                }
            }

            @Override public Map<String, Object> ai(String prompt) {
                // signed-in user's token goes along automatically; the AI key stays in the Edge Function secret
                return app.ctx.client().call(com.bloxa.networking.Endpoints.Route.of("POST /functions/v1/studio-ai"),
                        Map.of("prompt", prompt), new com.fasterxml.jackson.core.type.TypeReference<Map<String, Object>>() {});
            }
        });
    }

    /** Studio with the welcome screen (new game / sample / open file). */
    public static void openNew(AppServices app, Button busy) {
        install(app);
        launch(busy, CompletableFuture.supplyAsync(() -> uri(null, null, null)));
    }

    /** Studio editing one of the developer's games: its newest package, or a blank world for it. */
    public static void openGame(AppServices app, Games.Game g, Button busy) {
        install(app);
        launch(busy, app.developer.latestPackage(g.id()).thenApply(pkg -> uri(g.id(), g.title(), pkg.orElse(null))));
    }

    private static URI uri(UUID id, String title, byte[] pkg) {
        try {
            return GamePlayer.get().studio(id, title, pkg);
        } catch (IOException e) {
            throw new BloxaException("SERVER_ERROR", "Could not start BLOXA Studio: " + e.getMessage(), e);
        }
    }

    private static void launch(Button busy, CompletableFuture<URI> f) {
        CompletableFuture<URI> opened = f.thenApplyAsync(u -> {
            try {
                GamePlayer.openGameWindow(u);
                return u;
            } catch (IOException e) {
                throw new BloxaException("SERVER_ERROR", "Could not open BLOXA Studio: " + e.getMessage(), e);
            }
        });
        Fx.then(busy == null ? opened : Fx.busy(busy, opened), u -> Fx.toast("BLOXA Studio opened in its own window", false));
    }
}
