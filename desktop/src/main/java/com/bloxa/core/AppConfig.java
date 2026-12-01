package com.bloxa.core;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Client configuration. Only the Supabase URL and the PUBLISHABLE (anon) key are ever accepted:
 * a service-role / secret key is rejected at startup so it can never ship in the desktop app.
 *
 * Resolution order: environment variables, then a {@code .env} file in the working directory or
 * any parent, then {@code ~/.bloxa/bloxa.env}, then the {@code /bloxa-client.env} resource bundled into packaged
 * builds (URL + publishable key only; the build refuses to bundle a secret key).
 */
public record AppConfig(URI supabaseUrl, String publishableKey, Path dataDir) {

    public static final String URL_VAR = "BLOXA_SUPABASE_URL";
    public static final String KEY_VAR = "BLOXA_SUPABASE_PUBLISHABLE_KEY";

    public AppConfig {
        if (supabaseUrl == null || !"https".equals(supabaseUrl.getScheme())) {
            throw new IllegalArgumentException(URL_VAR + " must be an https:// URL");
        }
        validateClientKey(publishableKey);
    }

    public static AppConfig load() {
        Map<String, String> values = new HashMap<>();
        Path home = Path.of(System.getProperty("user.home"));
        readEnvFile(home.resolve(".bloxa").resolve("bloxa.env"), values);
        for (Path dir = Path.of("").toAbsolutePath(); dir != null; dir = dir.getParent()) {
            if (readEnvFile(dir.resolve(".env"), values)) break;
        }
        readBundled(values);
        String url = firstNonBlank(System.getenv(URL_VAR), values.get(URL_VAR));
        String key = firstNonBlank(System.getenv(KEY_VAR), values.get(KEY_VAR));
        if (url == null || key == null) {
            throw new IllegalStateException("Missing " + URL_VAR + " / " + KEY_VAR
                    + ". Set them as environment variables or in a .env file (see .env.example).");
        }
        return new AppConfig(URI.create(stripTrailingSlash(url)), key, defaultDataDir());
    }

    /** Rejects anything that is not a client-safe key. */
    static void validateClientKey(String key) {
        if (key == null || key.isBlank()) throw new IllegalArgumentException(KEY_VAR + " is empty");
        if (key.startsWith("sb_secret_")) {
            throw new IllegalArgumentException("Refusing to start: a Supabase SECRET key was configured. Use the publishable key.");
        }
        if (key.startsWith("eyJ")) {
            String[] parts = key.split("\\.");
            if (parts.length == 3) {
                String payload = new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8);
                if (payload.replace(" ", "").contains("\"role\":\"service_role\"")) {
                    throw new IllegalArgumentException("Refusing to start: a service_role key was configured. Use the anon/publishable key.");
                }
            }
        }
    }

    static Path defaultDataDir() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        String appData = System.getenv("APPDATA");
        if (os.contains("win") && appData != null) return Path.of(appData, "BLOXA");
        if (os.contains("mac")) return Path.of(System.getProperty("user.home"), "Library", "Application Support", "BLOXA");
        String xdg = System.getenv("XDG_DATA_HOME");
        return xdg != null ? Path.of(xdg, "bloxa") : Path.of(System.getProperty("user.home"), ".local", "share", "bloxa");
    }

    /** Lowest priority: config baked into packaged builds (see desktop/build.gradle: bundleClientConfig). */
    private static void readBundled(Map<String, String> into) {
        try (var in = AppConfig.class.getResourceAsStream("/bloxa-client.env")) {
            if (in != null) parseEnv(new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().toList(), into);
        } catch (IOException ignored) {
            // no bundled config
        }
    }

    private static boolean readEnvFile(Path file, Map<String, String> into) {
        if (!Files.isRegularFile(file)) return false;
        try {
            parseEnv(Files.readAllLines(file, StandardCharsets.UTF_8), into);
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    private static void parseEnv(java.util.List<String> lines, Map<String, String> into) {
        for (String raw : lines) {
            String line = raw.strip();
            if (line.isEmpty() || line.startsWith("#") || !line.contains("=")) continue;
            int eq = line.indexOf('=');
            String k = line.substring(0, eq).strip();
            String v = line.substring(eq + 1).strip();
            if (v.length() >= 2 && (v.startsWith("\"") && v.endsWith("\"") || v.startsWith("'") && v.endsWith("'"))) {
                v = v.substring(1, v.length() - 1);
            }
            into.putIfAbsent(k, v);
        }
    }

    private static String firstNonBlank(String a, String b) {
        if (a != null && !a.isBlank()) return a.strip();
        if (b != null && !b.isBlank()) return b.strip();
        return null;
    }

    private static String stripTrailingSlash(String s) {
        return s.endsWith("/") ? s.substring(0, s.length() - 1) : s;
    }
}
