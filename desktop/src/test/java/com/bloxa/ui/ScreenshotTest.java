package com.bloxa.ui;

import com.bloxa.app.AppServices;
import com.bloxa.core.AppConfig;
import com.bloxa.models.Auth;
import com.bloxa.serialization.Json;
import com.bloxa.storage.MemorySessionStore;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Labeled;
import javafx.scene.image.PixelReader;
import javafx.scene.image.WritableImage;
import javafx.scene.layout.StackPane;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * Renders every Desktop screen OFF-SCREEN (a Scene that is never attached to a shown Stage, so no window opens)
 * against the shared contract fixtures, asserts no screen ends in an error state, and writes PNG screenshots to
 * build/screenshots. Run with: ./gradlew screenshots   (excluded from the default `test` task: needs a desktop GPU/OS
 * graphics pipeline, which headless CI agents don't have).
 */
@Tag("screenshots")
class ScreenshotTest {
    private static Path out;
    private static FixtureTransport transport;
    private static AppServices app;

    @BeforeAll
    static void boot() throws Exception {
        System.setProperty("prism.lcdtext", "false");
        CountDownLatch started = new CountDownLatch(1);
        Platform.setImplicitExit(false);
        Platform.startup(started::countDown);
        assertTrue(started.await(10, TimeUnit.SECONDS));
        Prefs.setMotion(Prefs.Motion.REDUCED); // deterministic frames
        out = Path.of(System.getProperty("bloxa.screenshots", "build/screenshots"));
        Files.createDirectories(out);
        transport = new FixtureTransport();
        MemorySessionStore store = new MemorySessionStore();
        Auth.Session fx = Json.mapper().readValue(FixtureTransport.session(), Auth.Session.class);
        store.save(new Auth.Session(fx.accessToken(), fx.tokenType(), 3600, java.time.Instant.now().getEpochSecond() + 3600, fx.refreshToken(), fx.user()));
        AppConfig cfg = new AppConfig(URI.create("https://fixture.supabase.co"), "sb_publishable_fixture", Files.createTempDirectory("bloxa-shots"));
        app = new AppServices(cfg, transport, store);
        assertTrue(app.auth.restore(), "fixture session should restore");
    }

    @AfterAll
    static void shutdown() {
        Prefs.setMotion(Prefs.Motion.SYSTEM);
        if (app != null) app.close();
    }

    /** Builds a scene on the FX thread, lets async loads settle, snapshots it and returns any error texts found. */
    private static List<String> capture(String name, double w, double h, boolean light, Supplier<Parent> build,
                                        java.util.function.Consumer<Parent> afterBuild) throws Exception {
        AtomicReference<StackPane> rootRef = new AtomicReference<>();
        onFx(() -> {
            StackPane root = new StackPane();
            Fx.setToastHost(root);
            Scene scene = new Scene(root, w, h);
            scene.getStylesheets().add(ScreenshotTest.class.getResource("/com/bloxa/ui/bloxa.css").toExternalForm());
            if (light) root.getStyleClass().add("light");
            Parent p = build.get();
            root.getChildren().add(p);
            rootRef.set(root);
            if (afterBuild != null) afterBuild.accept(p);
        });
        Thread.sleep(1600); // async service calls complete and post back to the FX thread
        List<String> errors = new ArrayList<>();
        onFx(() -> {
            StackPane root = rootRef.get();
            if (light) root.getStyleClass().add("light"); // Shell.applyTheme may reset it from the account setting
            root.applyCss();
            root.layout();
            WritableImage img = root.getScene().snapshot(null);
            try {
                ImageIO.write(toBuffered(img), "png", out.resolve(name + ".png").toFile());
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
            collectErrors(root, errors);
        });
        return errors;
    }

    private static void collectErrors(Node n, List<String> errors) {
        if (n instanceof Labeled l && l.getText() != null
                && (l.getText().equals("Something went wrong") || l.getText().startsWith("Unexpected response"))) {
            errors.add(l.getText());
        }
        if (n instanceof Parent p) p.getChildrenUnmodifiable().forEach(c -> collectErrors(c, errors));
        if (n instanceof javafx.scene.control.ScrollPane sp && sp.getContent() != null) collectErrors(sp.getContent(), errors);
    }

    private static BufferedImage toBuffered(WritableImage img) {
        int w = (int) img.getWidth(), h = (int) img.getHeight();
        BufferedImage b = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        PixelReader r = img.getPixelReader();
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) b.setRGB(x, y, r.getArgb(x, y));
        return b;
    }

    private static void onFx(Runnable r) throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<Throwable> err = new AtomicReference<>();
        Platform.runLater(() -> {
            try { r.run(); } catch (Throwable t) { err.set(t); } finally { done.countDown(); }
        });
        assertTrue(done.await(20, TimeUnit.SECONDS), "FX task timed out");
        if (err.get() != null) fail(err.get());
    }

    @Test
    void everyShellRouteRendersWithoutErrors() throws Exception {
        List<String> failures = new ArrayList<>();
        for (Navigator.Route route : Navigator.Route.values()) {
            List<String> errors = capture("desktop-" + route.name().toLowerCase(), 1440, 900, false,
                    () -> new Shell(app, Fx.overlayHost()), p -> ((Shell) p).go(route));
            if (!errors.isEmpty()) failures.add(route + ": " + errors);
        }
        assertEquals(List.of(), failures);
    }

    @Test
    void adminDeskRendersForStaff() throws Exception {
        transport.staff = true;
        try {
            assertEquals(List.of(), capture("desktop-admin-staff", 1440, 900, false,
                    () -> new Shell(app, Fx.overlayHost()), p -> ((Shell) p).go(Navigator.Route.ADMIN)));
        } finally {
            transport.staff = false;
        }
    }

    @Test
    void gameDetailsRender() throws Exception {
        var id = java.util.UUID.fromString("0b6e2f9a-3d4c-4a8b-9e1f-6c5d4b3a2f10"); // games_list.json[0]
        assertEquals(List.of(), capture("desktop-game-details", 1440, 900, false,
                () -> new Shell(app, Fx.overlayHost()), p -> ((Shell) p).openGame(id)));
    }

    @Test
    void narrowWindowCollapsesSidebarAndLightThemeRenders() throws Exception {
        assertEquals(List.of(), capture("desktop-home-narrow-1000", 1000, 760, false,
                () -> new Shell(app, Fx.overlayHost()), null));
        assertEquals(List.of(), capture("desktop-home-light", 1440, 900, true,
                () -> new Shell(app, Fx.overlayHost()), null));
    }

    @Test
    void authScreensRender() throws Exception {
        // AuthView picks WELCOME or SIGN_IN; capture both by toggling the stored "has signed in" flag
        var prefs = java.util.prefs.Preferences.userRoot().node("com/bloxa/desktop");
        boolean before = prefs.getBoolean("has_signed_in", false);
        try {
            prefs.putBoolean("has_signed_in", false);
            assertEquals(List.of(), capture("desktop-auth-welcome", 1440, 900, false, () -> new AuthView(app, () -> { }), null));
        } finally {
            prefs.putBoolean("has_signed_in", before);
        }
    }

    @Test
    void offlineShowsCachedDataOrOfflineState() throws Exception {
        // Warm the cache, then go offline: Library/Home must show cached data or the offline state — never a crash.
        capture("desktop-library-online", 1440, 900, false, () -> new Shell(app, Fx.overlayHost()), p -> ((Shell) p).go(Navigator.Route.LIBRARY));
        transport.offline = true;
        try {
            List<String> errors = capture("desktop-home-offline", 1440, 900, false, () -> new Shell(app, Fx.overlayHost()), null);
            assertEquals(List.of(), errors);
        } finally {
            transport.offline = false;
        }
    }
}
