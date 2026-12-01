package com.bloxa;

import com.bloxa.features.play.GamePlayer;
import com.bloxa.models.Games;
import com.bloxa.services.DeveloperService;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** BLOXA Studio is served on loopback; its upload API only accepts same-origin POSTs and goes through the backend. */
class StudioServerTest {
    private final HttpClient http = HttpClient.newHttpClient();

    @Test
    void servesStudioAndGuardsUpload() throws Exception {
        assertTrue(GamePlayer.isStudioBundled(), "web/studio must be packaged into the app");
        AtomicReference<String> seen = new AtomicReference<>();
        GamePlayer.get().setStudioBackend(new GamePlayer.StudioBackend() {
            public boolean signedIn() { return true; }
            public Map<String, Object> upload(byte[] zip, String title, String description, UUID gameId) {
                seen.set(title + "|" + description + "|" + gameId + "|" + zip.length);
                return Map.of("gameId", "00000000-0000-0000-0000-000000000001", "version", "1.0.0");
            }
            public Map<String, Object> ai(String prompt) {
                return Map.of("message", "Rumah jadi: " + prompt, "objects", java.util.List.of(Map.of("type", "block", "pos", java.util.List.of(0, 1, 0), "size", java.util.List.of(2, 2, 2))));
            }
        });
        URI studio = GamePlayer.get().studio(null, null, null);
        String base = studio.toString();
        HttpResponse<String> index = http.send(HttpRequest.newBuilder(studio).build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(200, index.statusCode());
        assertTrue(index.body().contains("BLOXA Studio"));
        assertEquals(200, http.send(HttpRequest.newBuilder(URI.create(base + "js/main.js")).build(), HttpResponse.BodyHandlers.discarding()).statusCode());
        // Studio imports the shared engine from ../play/
        assertEquals(200, http.send(HttpRequest.newBuilder(URI.create(base + "../play/js/schema.js").normalize()).build(), HttpResponse.BodyHandlers.discarding()).statusCode());

        URI info = URI.create(base + "../api/info").normalize();
        String infoBody = http.send(HttpRequest.newBuilder(info).build(), HttpResponse.BodyHandlers.ofString()).body();
        assertTrue(infoBody.contains("\"signedIn\":true"), infoBody);

        Path sample = Path.of("..", "web", "studio", "samples", "contoh-parkour.bloxa");
        byte[] zip = Files.readAllBytes(sample);
        URI upload = URI.create(base + "../api/upload").normalize();
        String origin = "http://127.0.0.1:" + studio.getPort();
        // wrong origin (another website) is refused
        HttpResponse<String> evil = http.send(HttpRequest.newBuilder(upload).header("Origin", "https://evil.example")
                .POST(HttpRequest.BodyPublishers.ofByteArray(zip)).build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(403, evil.statusCode());
        // same origin goes to the backend with decoded headers
        HttpResponse<String> ok = http.send(HttpRequest.newBuilder(upload).header("Origin", origin)
                .header("X-Bloxa-Title", "Contoh%20Parkour").header("X-Bloxa-Description", "Halo%20dunia")
                .POST(HttpRequest.BodyPublishers.ofByteArray(zip)).build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(200, ok.statusCode(), ok.body());
        assertTrue(ok.body().contains("\"version\":\"1.0.0\""));
        assertEquals("Contoh Parkour|Halo dunia|null|" + zip.length, seen.get());

        // AI helper goes through the backend too (same-origin only)
        URI ai = URI.create(base + "../api/ai").normalize();
        HttpResponse<String> aiOk = http.send(HttpRequest.newBuilder(ai).header("Origin", origin).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"prompt\":\"rumah kecil\"}")).build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(200, aiOk.statusCode(), aiOk.body());
        assertTrue(aiOk.body().contains("Rumah jadi: rumah kecil"));
        assertEquals(403, http.send(HttpRequest.newBuilder(ai).header("Origin", "https://evil.example")
                .POST(HttpRequest.BodyPublishers.ofString("{\"prompt\":\"rumah\"}")).build(), HttpResponse.BodyHandlers.ofString()).statusCode());
        assertEquals(400, http.send(HttpRequest.newBuilder(ai).header("Origin", origin)
                .POST(HttpRequest.BodyPublishers.ofString("{\"prompt\":\"x\"}")).build(), HttpResponse.BodyHandlers.ofString()).statusCode());

        // an existing game opens its package for editing
        UUID id = UUID.randomUUID();
        URI edit = GamePlayer.get().studio(id, "X", zip);
        assertTrue(edit.getQuery().contains("pkg=games/" + id + ".bloxa"));
        URI pkg = URI.create(edit.toString().substring(0, edit.toString().indexOf('?')) + "games/" + id + ".bloxa");
        assertEquals(zip.length, http.send(HttpRequest.newBuilder(pkg).build(), HttpResponse.BodyHandlers.ofByteArray()).body().length);
    }

    @Test
    void nextFreeVersionBumpsTheHighest() {
        assertEquals("1.0.0", DeveloperService.nextFreeVersion(List.of()));
        assertEquals("1.2.4", DeveloperService.nextFreeVersion(List.of(v("1.0.0"), v("1.2.3"), v("0.9.9"))));
    }

    private static Games.GameVersion v(String label) {
        return new Games.GameVersion(UUID.randomUUID(), UUID.randomUUID(), label, "", null, null, null, Games.VersionStatus.APPROVED, null);
    }
}
