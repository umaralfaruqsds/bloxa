package com.bloxa;

import com.bloxa.services.DeveloperService;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class VersionLabelTest {
    @Test
    void normalizesWhatPeopleType() {
        assertEquals("1.0.0", DeveloperService.normalizeVersion(""));
        assertEquals("1.0.0", DeveloperService.normalizeVersion("1"));
        assertEquals("1.0.0", DeveloperService.normalizeVersion("1.00"));
        assertEquals("1.2.0", DeveloperService.normalizeVersion(" v1.2 "));
        assertEquals("2.10.3", DeveloperService.normalizeVersion("2.10.3"));
        assertNull(DeveloperService.normalizeVersion("1.0.0.0"));
        assertNull(DeveloperService.normalizeVersion("beta"));
        assertEquals("1.0.1", DeveloperService.nextVersion("1.0.0"));
    }
}
