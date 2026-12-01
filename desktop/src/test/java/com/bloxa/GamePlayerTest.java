package com.bloxa;

import com.bloxa.features.play.GamePlayer;
import com.bloxa.services.DeveloperService;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The bundled BLOXA player is served on loopback with the package; nothing else is reachable. */
class GamePlayerTest {
    private final HttpClient http = HttpClient.newHttpClient();

    private HttpResponse<byte[]> get(URI u) throws Exception {
        return http.send(HttpRequest.newBuilder(u).GET().build(), HttpResponse.BodyHandlers.ofByteArray());
    }

    @Test
    void servesPlayerAndPackageOnLoopbackOnly() throws Exception {
        assertTrue(GamePlayer.isBundled(), "web/play must be packaged into the app");
        Path built = Path.of("..", "web", "play", "games", "operasi-pelabuhan.bloxa"); // node scripts/pack-game.mjs games/operasi-pelabuhan
        org.junit.jupiter.api.Assumptions.assumeTrue(Files.exists(built), "package not built");
        byte[] pkg = Files.readAllBytes(built);
        assertEquals("Operasi Pelabuhan", DeveloperService.readAndValidateManifest(pkg).title());

        UUID id = UUID.randomUUID();
        URI play = GamePlayer.get().serve(id, pkg);
        assertEquals("127.0.0.1", play.getHost());
        assertTrue(play.getQuery().equals("pkg=games/" + id + ".bloxa"));

        HttpResponse<byte[]> index = get(play);
        assertEquals(200, index.statusCode());
        assertTrue(new String(index.body()).contains("js/main.js"));
        String base = play.toString().substring(0, play.toString().indexOf('?'));
        assertEquals(200, get(URI.create(base + "js/main.js")).statusCode());
        assertEquals(200, get(URI.create(base + "vendor/three.module.min.js")).statusCode());
        HttpResponse<byte[]> p = get(URI.create(base + "games/" + id + ".bloxa"));
        assertEquals(200, p.statusCode());
        assertArrayEquals(pkg, p.body());

        // multiplayer session: only for a game being served, never to other sites
        GamePlayer.get().setSessionProvider(g -> java.util.Map.of("accessToken", "jwt-for-" + g, "userId", "u1"));
        String apiBase = base.replace("/play/", "/api/");
        HttpResponse<byte[]> sess = get(URI.create(apiBase + "session?game=" + id));
        assertEquals(200, sess.statusCode());
        assertTrue(new String(sess.body()).contains("jwt-for-" + id));
        assertEquals(404, get(URI.create(apiBase + "session?game=" + UUID.randomUUID())).statusCode());
        HttpResponse<byte[]> cross = http.send(HttpRequest.newBuilder(URI.create(apiBase + "session?game=" + id)).header("Sec-Fetch-Site", "cross-site").GET().build(),
                HttpResponse.BodyHandlers.ofByteArray());
        assertEquals(403, cross.statusCode());

        // no path traversal, no access without the per-run secret, unknown packages 404
        assertEquals(404, get(URI.create(base + "games/" + UUID.randomUUID() + ".bloxa")).statusCode());
        assertEquals(404, get(URI.create("http://127.0.0.1:" + play.getPort() + "/play/index.html")).statusCode());
        assertEquals(404, get(URI.create(base + "..%2F..%2Fbuild.gradle")).statusCode());
    }
}
