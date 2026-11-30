package com.bloxa;

import com.bloxa.core.BloxaException;
import com.bloxa.models.Games;
import com.bloxa.services.DeveloperService;
import com.bloxa.storage.CacheStore;
import com.fasterxml.jackson.core.type.TypeReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class StorageAndPackageTest {
    @TempDir Path tmp;

    @Test
    void cacheIsPerUserAndSurvivesCorruption() throws Exception {
        CacheStore cache = new CacheStore(tmp);
        UUID alice = UUID.randomUUID(), bob = UUID.randomUUID();
        cache.switchUser(alice);
        cache.put("friends", List.of("x", "y"));
        assertEquals(List.of("x", "y"), cache.get("friends", new TypeReference<List<String>>() {}).orElseThrow().data());

        cache.switchUser(bob);
        assertTrue(cache.get("friends", new TypeReference<List<String>>() {}).isEmpty(), "users must not see each other's cache");

        cache.switchUser(alice);
        Files.writeString(tmp.resolve(alice.toString()).resolve("friends.json"), "{not json");
        assertTrue(cache.get("friends", new TypeReference<List<String>>() {}).isEmpty(), "corrupt entry is a miss, not a crash");

        cache.put("friends", List.of("z"));
        cache.clearUser();
        assertTrue(cache.get("friends", new TypeReference<List<String>>() {}).isEmpty());
        assertThrows(IllegalArgumentException.class, () -> cache.put("../escape", 1));
    }

    static byte[] zip(String... nameContentPairs) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(bos)) {
            for (int i = 0; i < nameContentPairs.length; i += 2) {
                z.putNextEntry(new ZipEntry(nameContentPairs[i]));
                z.write(nameContentPairs[i + 1].getBytes());
                z.closeEntry();
            }
        }
        return bos.toByteArray();
    }

    static final String MANIFEST = "{\"format\":\"bloxa-package\",\"format_version\":\"1\",\"runtime\":\"bloxa-scene-v1\","
            + "\"entry_scene\":\"scenes/main.json\",\"title\":\"Sky Obby\"}";

    @Test
    void validPackageAccepted() throws Exception {
        Games.PackageManifest m = DeveloperService.readAndValidateManifest(zip("manifest.json", MANIFEST, "scenes/main.json", "{}"));
        assertEquals("Sky Obby", m.title());
    }

    @Test
    void unsafePackagesRejected() throws Exception {
        assertInvalid(zip("scenes/main.json", "{}"));                                               // no manifest
        assertInvalid(zip("manifest.json", MANIFEST));                                              // entry scene missing
        assertInvalid(zip("manifest.json", MANIFEST.replace("}", ",\"scripts\":[\"a.lua\"]}"), "scenes/main.json", "{}"));
        assertInvalid(zip("manifest.json", MANIFEST, "scenes/main.json", "{}", "bin/run.exe", "MZ"));
        assertInvalid(zip("manifest.json", MANIFEST, "scenes/main.json", "{}", "../evil.json", "{}"));
        assertInvalid(zip("manifest.json", MANIFEST.replace("bloxa-scene-v1", "native"), "scenes/main.json", "{}"));
        assertInvalid("not a zip".getBytes());
    }

    private static void assertInvalid(byte[] pkg) {
        BloxaException e = assertThrows(BloxaException.class, () -> DeveloperService.readAndValidateManifest(pkg));
        assertEquals("INVALID_PACKAGE", e.code());
    }
}
