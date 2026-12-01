package com.bloxa.features.play;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;

/**
 * Runs BLOXA games (runtime bloxa-scene-v1) in the user's browser.
 *
 * JavaFX WebView has no WebGL, so the Desktop app serves the bundled BLOXA player (web/play, packaged as
 * classpath resources under /com/bloxa/play) plus the downloaded package from a loopback-only HTTP server
 * and opens it in the default browser. Only GET on known paths is answered; packages are data only and the
 * player validates them again before loading.
 */
public final class GamePlayer {
    private static final String RES_ROOT = "/com/bloxa/play/";
    private static final Map<String, String> TYPES = Map.of(
            "html", "text/html; charset=utf-8", "js", "text/javascript; charset=utf-8", "css", "text/css; charset=utf-8",
            "json", "application/json", "txt", "text/plain; charset=utf-8", "png", "image/png", "bloxa", "application/octet-stream");

    private static final GamePlayer INSTANCE = new GamePlayer();
    public static GamePlayer get() { return INSTANCE; }

    private final Map<String, byte[]> packages = new ConcurrentHashMap<>();
    private final String secret = UUID.randomUUID().toString().replace("-", "");
    private HttpServer server;

    private GamePlayer() {}

    public static boolean isBundled() { return GamePlayer.class.getResource(RES_ROOT + "index.html") != null; }

    /** Registers the package and returns the URL that plays it. */
    public synchronized URI serve(UUID gameId, byte[] packageBytes) throws IOException {
        if (!isBundled()) throw new IOException("The BLOXA player is missing from this build.");
        if (server == null) {
            server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
            server.createContext("/", this::handle);
            server.setExecutor(Executors.newCachedThreadPool(r -> {
                Thread t = new Thread(r, "bloxa-player-http");
                t.setDaemon(true);
                return t;
            }));
            server.start();
        }
        String name = gameId + ".bloxa";
        packages.put(name, packageBytes);
        int port = server.getAddress().getPort();
        // the per-run secret path segment keeps other local pages from guessing the player URL
        return URI.create("http://127.0.0.1:" + port + "/" + secret + "/play/?pkg=games/" + name);
    }

    /**
     * Opens the game in its own app window: Edge/Chrome in "app mode" (no tabs, no address bar, separate BLOXA
     * profile) — JavaFX WebView has no WebGL. Falls back to the default browser if neither is installed.
     * Blocking call; run off the FX thread.
     */
    public static void openGameWindow(URI uri) throws IOException {
        java.nio.file.Path engine = findChromium();
        if (engine != null) {
            String local = System.getenv().getOrDefault("LOCALAPPDATA", System.getProperty("user.home"));
            java.nio.file.Path profile = java.nio.file.Path.of(local, "BLOXA", "player-profile");
            java.nio.file.Files.createDirectories(profile);
            new ProcessBuilder(engine.toString(),
                    "--app=" + uri,
                    "--user-data-dir=" + profile,
                    "--window-size=1280,760",
                    "--no-first-run", "--no-default-browser-check", "--disable-extensions",
                    "--disable-sync", "--disable-features=Translate,TranslateUI",
                    "--autoplay-policy=no-user-gesture-required")
                    .redirectErrorStream(true)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .start();
            return;
        }
        openInBrowser(uri);
    }

    static java.nio.file.Path findChromium() {
        String pf = System.getenv().getOrDefault("ProgramFiles", "C:\\Program Files");
        String pf86 = System.getenv().getOrDefault("ProgramFiles(x86)", "C:\\Program Files (x86)");
        String local = System.getenv().getOrDefault("LOCALAPPDATA", "");
        for (String p : new String[] {
                pf86 + "\\Microsoft\\Edge\\Application\\msedge.exe",
                pf + "\\Microsoft\\Edge\\Application\\msedge.exe",
                pf + "\\Google\\Chrome\\Application\\chrome.exe",
                pf86 + "\\Google\\Chrome\\Application\\chrome.exe",
                local + "\\Google\\Chrome\\Application\\chrome.exe",
                local + "\\Microsoft\\Edge\\Application\\msedge.exe"}) {
            java.nio.file.Path path = java.nio.file.Path.of(p);
            if (java.nio.file.Files.isRegularFile(path)) return path;
        }
        return null;
    }

    /** Opens the URL in the system browser (blocking call; run off the FX thread). */
    public static void openInBrowser(URI uri) throws IOException {
        if (java.awt.Desktop.isDesktopSupported() && java.awt.Desktop.getDesktop().isSupported(java.awt.Desktop.Action.BROWSE)) {
            java.awt.Desktop.getDesktop().browse(uri);
        } else {
            new ProcessBuilder("rundll32", "url.dll,FileProtocolHandler", uri.toString()).start();
        }
    }

    private void handle(HttpExchange ex) throws IOException {
        try (ex) {
            if (!"GET".equals(ex.getRequestMethod())) { send(ex, 405, "text/plain", new byte[0]); return; }
            String path = ex.getRequestURI().getPath();
            String prefix = "/" + secret + "/play/";
            if (!path.startsWith(prefix) || path.contains("..") || path.contains("\\")) { send(ex, 404, "text/plain", new byte[0]); return; }
            String rel = path.substring(prefix.length());
            if (rel.isEmpty()) rel = "index.html";
            if (!rel.matches("[A-Za-z0-9_./-]{1,200}")) { send(ex, 404, "text/plain", new byte[0]); return; }
            String ext = rel.substring(rel.lastIndexOf('.') + 1);
            if (rel.startsWith("games/")) {
                byte[] pkg = packages.get(rel.substring("games/".length()));
                if (pkg == null) { send(ex, 404, "text/plain", new byte[0]); return; }
                send(ex, 200, TYPES.get("bloxa"), pkg);
                return;
            }
            try (InputStream in = GamePlayer.class.getResourceAsStream(RES_ROOT + rel)) {
                if (in == null) { send(ex, 404, "text/plain", new byte[0]); return; }
                send(ex, 200, TYPES.getOrDefault(ext, "application/octet-stream"), in.readAllBytes());
            }
        }
    }

    private static void send(HttpExchange ex, int status, String type, byte[] body) throws IOException {
        ex.getResponseHeaders().set("Content-Type", type);
        ex.getResponseHeaders().set("Cache-Control", "no-store");
        ex.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        ex.sendResponseHeaders(status, body.length == 0 ? -1 : body.length);
        if (body.length > 0) {
            try (OutputStream os = ex.getResponseBody()) { os.write(body); }
        }
    }
}
