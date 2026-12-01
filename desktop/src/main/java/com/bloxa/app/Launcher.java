package com.bloxa.app;

import com.bloxa.core.AppConfig;
import com.bloxa.networking.JdkHttpTransport;
import com.bloxa.networking.SupabaseClient;
import com.bloxa.storage.MemorySessionStore;
import javafx.application.Application;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Plain main class so the fat JAR / packaged EXE can start JavaFX without module-path flags.
 *
 * {@code --self-check <report-file>} verifies a packaged build WITHOUT opening any window: configuration loads,
 * JavaFX + stylesheet are present, and a public read over TLS reaches the Supabase backend. Exit code 0 = healthy.
 */
public final class Launcher {
    private Launcher() {}

    public static void main(String[] args) {
        if (args.length >= 1 && "--self-check".equals(args[0])) {
            System.exit(selfCheck(args.length > 1 ? Path.of(args[1]) : null));
        }
        Application.launch(BloxaApp.class, args);
    }

    static int selfCheck(Path report) {
        List<String> lines = new ArrayList<>();
        boolean ok = true;
        lines.add("BLOXA Desktop self-check · Java " + System.getProperty("java.version") + " · " + System.getProperty("os.name"));
        try {
            ClassLoader cl = Launcher.class.getClassLoader();
            Class.forName("javafx.application.Application", false, cl); // load without initializing the toolkit
            Class.forName("javafx.scene.control.Button", false, cl);
            Class.forName("com.sun.glass.ui.win.WinApplication", false, cl); // native Windows glass backend present
            lines.add("OK   JavaFX runtime present");
        } catch (ClassNotFoundException e) {
            ok = false;
            lines.add("FAIL JavaFX runtime missing: " + e.getMessage());
        }
        if (Launcher.class.getResource("/com/bloxa/ui/bloxa.css") != null) lines.add("OK   stylesheet bundled");
        else { ok = false; lines.add("FAIL stylesheet missing"); }
        if (Launcher.class.getResource("/contracts/common/error-codes.json") != null) lines.add("OK   shared contracts bundled");
        else { ok = false; lines.add("FAIL shared contracts missing"); }
        try {
            AppConfig cfg = AppConfig.load();
            lines.add("OK   configuration (" + cfg.supabaseUrl().getHost() + ")");
            SupabaseClient client = new SupabaseClient(cfg, new JdkHttpTransport());
            new com.bloxa.authentication.AuthService(client, new MemorySessionStore()); // wires the token provider
            var cats = client.call(com.bloxa.networking.Endpoints.Route.of(com.bloxa.networking.Endpoints.CATEGORIES), null,
                    com.fasterxml.jackson.databind.JsonNode.class);
            lines.add("OK   backend reachable over HTTPS (" + cats.size() + " categories)");
        } catch (RuntimeException e) {
            ok = false;
            lines.add("FAIL " + e.getClass().getSimpleName() + ": " + e.getMessage());
        }
        lines.add(ok ? "RESULT: HEALTHY" : "RESULT: PROBLEMS FOUND");
        String text = String.join(System.lineSeparator(), lines);
        System.out.println(text);
        if (report != null) {
            try {
                Files.writeString(report, text, StandardCharsets.UTF_8);
            } catch (IOException ignored) {
                // stdout already has it
            }
        }
        return ok ? 0 : 1;
    }
}
