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
 * Runs BLOXA games (runtime bloxa-scene-v1) and BLOXA Studio in their own app window.
 *
 * JavaFX WebView has no WebGL, so the Desktop app serves the bundled BLOXA player (web/play, packaged as
 * classpath resources under /com/bloxa/play) plus the downloaded package from a loopback-only HTTP server
 * and opens it in the default browser. Only GET on known paths is answered; packages are data only and the
 * player validates them again before loading.
 */
public final class GamePlayer {
    private static final String RES_ROOT = "/com/bloxa/play/";
    private static final String STUDIO_ROOT = "/com/bloxa/studio/";
    private static final int MAX_UPLOAD = 50 * 1024 * 1024;

    /** What BLOXA Studio may ask the signed-in Desktop app to do. */
    public interface StudioBackend {
        boolean signedIn();
        /** Creates the game if gameId is null, then submits the package as a new version. Returns {gameId, version}. */
        Map<String, Object> upload(byte[] zip, String title, String description, UUID gameId) throws Exception;
        /** BLOXA Studio AI helper: prompt -> {message, objects, remaining} (via the studio-ai Edge Function). */
        Map<String, Object> ai(String prompt) throws Exception;
    }
    private static final Map<String, String> TYPES = Map.of(
            "html", "text/html; charset=utf-8", "js", "text/javascript; charset=utf-8", "css", "text/css; charset=utf-8",
            "json", "application/json", "txt", "text/plain; charset=utf-8", "png", "image/png", "bloxa", "application/octet-stream");

    private static final GamePlayer INSTANCE = new GamePlayer();
    public static GamePlayer get() { return INSTANCE; }

    private final Map<String, byte[]> packages = new ConcurrentHashMap<>();
    private final String secret = UUID.randomUUID().toString().replace("-", "");
    private HttpServer server;
    private volatile StudioBackend backend;
    private volatile java.util.function.Function<UUID, Map<String, Object>> sessionProvider;

    /** Multiplayer: gives the player page {supabaseUrl, publishableKey, accessToken, userId, username, gameId}. */
    public void setSessionProvider(java.util.function.Function<UUID, Map<String, Object>> provider) { this.sessionProvider = provider; }

    private GamePlayer() {}

    public static boolean isBundled() { return GamePlayer.class.getResource(RES_ROOT + "index.html") != null; }
    public static boolean isStudioBundled() { return GamePlayer.class.getResource(STUDIO_ROOT + "index.html") != null; }

    public void setStudioBackend(StudioBackend b) { this.backend = b; }

    /**
     * URL of BLOXA Studio. With a package it opens that game for editing (and uploads update gameId);
     * with only a gameId/title it starts a blank world for that game; with nothing it shows the welcome screen.
     */
    public synchronized URI studio(UUID gameId, String title, byte[] packageBytes) throws IOException {
        if (!isStudioBundled() || !isBundled()) throw new IOException("BLOXA Studio is missing from this build.");
        start();
        String base = "http://127.0.0.1:" + server.getAddress().getPort() + "/" + secret + "/studio/";
        if (gameId == null) return URI.create(base);
        if (packageBytes != null) {
            packages.put(gameId + ".bloxa", packageBytes);
            return URI.create(base + "?pkg=games/" + gameId + ".bloxa&game=" + gameId);
        }
        String t = java.net.URLEncoder.encode(title == null ? "" : title, java.nio.charset.StandardCharsets.UTF_8);
        return URI.create(base + "?new=1&game=" + gameId + "&name=" + t);
    }

    private void start() throws IOException {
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
    }

    /** Registers the package and returns the URL that plays it. */
    public synchronized URI serve(UUID gameId, byte[] packageBytes) throws IOException {
        if (!isBundled()) throw new IOException("The BLOXA player is missing from this build.");
        start();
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
            String path = ex.getRequestURI().getPath();
            String prefix = "/" + secret + "/";
            if (!path.startsWith(prefix) || path.contains("..") || path.contains("\\")) { send(ex, 404, "text/plain", new byte[0]); return; }
            String rest = path.substring(prefix.length());
            if (rest.startsWith("api/")) { api(ex, rest.substring(4)); return; }
            if (!"GET".equals(ex.getRequestMethod())) { send(ex, 405, "text/plain", new byte[0]); return; }
            String root;
            if (rest.startsWith("play/")) { root = RES_ROOT; rest = rest.substring(5); }
            else if (rest.startsWith("studio/")) { root = STUDIO_ROOT; rest = rest.substring(7); }
            else { send(ex, 404, "text/plain", new byte[0]); return; }
            String rel = rest.isEmpty() ? "index.html" : rest;
            if (!rel.matches("[A-Za-z0-9_./-]{1,200}")) { send(ex, 404, "text/plain", new byte[0]); return; }
            String ext = rel.substring(rel.lastIndexOf('.') + 1);
            if (rel.startsWith("games/")) {
                byte[] pkg = packages.get(rel.substring("games/".length()));
                if (pkg == null) { send(ex, 404, "text/plain", new byte[0]); return; }
                send(ex, 200, TYPES.get("bloxa"), pkg);
                return;
            }
            try (InputStream in = GamePlayer.class.getResourceAsStream(root + rel)) {
                if (in == null) { send(ex, 404, "text/plain", new byte[0]); return; }
                send(ex, 200, TYPES.getOrDefault(ext, "application/octet-stream"), in.readAllBytes());
            }
        }
    }

    /** api/info (GET) and api/upload (POST, same-origin only) for BLOXA Studio. */
    private void api(HttpExchange ex, String name) throws IOException {
        StudioBackend b = backend;
        if ("session".equals(name) && "GET".equals(ex.getRequestMethod())) {
            // only for a game this app is currently serving, and only to its own pages (secret path; no CORS headers,
            // so other sites cannot read it; browsers mark cross-site requests with Sec-Fetch-Site)
            String site = ex.getRequestHeaders().getFirst("Sec-Fetch-Site");
            if (site != null && !"same-origin".equals(site)) { json(ex, 403, Map.of("message", "Forbidden")); return; }
            String q = ex.getRequestURI().getQuery();
            UUID game = null;
            if (q != null && q.startsWith("game=")) {
                try { game = UUID.fromString(q.substring(5)); } catch (IllegalArgumentException ignored) { /* invalid */ }
            }
            var provider = sessionProvider;
            if (game == null || provider == null || !packages.containsKey(game + ".bloxa")) { json(ex, 404, Map.of("message", "Not found")); return; }
            Map<String, Object> session;
            try { session = provider.apply(game); } catch (RuntimeException e) { session = null; }
            if (session == null) { json(ex, 401, Map.of("message", "Masuk ke akun BLOXA dulu.")); return; }
            json(ex, 200, session);
            return;
        }
        if ("info".equals(name) && "GET".equals(ex.getRequestMethod())) {
            json(ex, 200, Map.of("desktop", true, "signedIn", b != null && b.signedIn()));
            return;
        }
        if (!("upload".equals(name) || "ai".equals(name)) || !"POST".equals(ex.getRequestMethod())) { send(ex, 404, "text/plain", new byte[0]); return; }
        String origin = ex.getRequestHeaders().getFirst("Origin");
        if (origin == null || !origin.equals("http://127.0.0.1:" + server.getAddress().getPort())) {
            json(ex, 403, Map.of("message", "Forbidden"));
            return;
        }
        if (b == null || !b.signedIn()) { json(ex, 401, Map.of("message", "Masuk ke akun BLOXA di aplikasi Desktop dulu.")); return; }
        if ("ai".equals(name)) {
            byte[] raw;
            try (InputStream in = ex.getRequestBody()) { raw = in.readNBytes(4097); }
            if (raw.length > 4096) { json(ex, 413, Map.of("message", "Permintaan terlalu panjang.")); return; }
            String prompt;
            try {
                prompt = com.bloxa.serialization.Json.mapper().readTree(raw).path("prompt").asText("").strip();
            } catch (IOException e) { json(ex, 400, Map.of("message", "Permintaan tidak valid.")); return; }
            if (prompt.length() < 3 || prompt.length() > 300) { json(ex, 400, Map.of("message", "Tulis permintaan 3–300 huruf.")); return; }
            try {
                json(ex, 200, b.ai(prompt));
            } catch (Exception e) {
                Throwable t = e instanceof java.util.concurrent.CompletionException && e.getCause() != null ? e.getCause() : e;
                json(ex, 400, Map.of("message", t.getMessage() == null ? "AI gagal." : t.getMessage()));
            }
            return;
        }
        byte[] body;
        try (InputStream in = ex.getRequestBody()) { body = in.readNBytes(MAX_UPLOAD + 1); }
        if (body.length == 0 || body.length > MAX_UPLOAD) { json(ex, 413, Map.of("message", "Paket harus 1 byte sampai 50 MB.")); return; }
        String title = header(ex, "X-Bloxa-Title", 60);
        String desc = header(ex, "X-Bloxa-Description", 900);
        UUID gameId = null;
        String g = ex.getRequestHeaders().getFirst("X-Bloxa-Game");
        if (g != null && !g.isBlank()) {
            try { gameId = UUID.fromString(g.strip()); } catch (IllegalArgumentException e) { json(ex, 400, Map.of("message", "Game tidak valid.")); return; }
        }
        try {
            json(ex, 200, b.upload(body, title, desc, gameId));
        } catch (Exception e) {
            Throwable t = e instanceof java.util.concurrent.CompletionException && e.getCause() != null ? e.getCause() : e;
            json(ex, 400, Map.of("message", t.getMessage() == null ? "Unggah gagal." : t.getMessage()));
        }
    }

    private static String header(HttpExchange ex, String name, int max) {
        String v = ex.getRequestHeaders().getFirst(name);
        if (v == null) return "";
        String d = java.net.URLDecoder.decode(v, java.nio.charset.StandardCharsets.UTF_8).strip();
        return d.length() > max ? d.substring(0, max) : d;
    }

    private static void json(HttpExchange ex, int status, Map<String, ?> body) throws IOException {
        send(ex, status, "application/json", com.bloxa.serialization.Json.mapper().writeValueAsBytes(body));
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
