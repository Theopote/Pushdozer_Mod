package com.pushdozer.config;

import com.pushdozer.PushdozerTestBase;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PushdozerConfigParseHardeningTest extends PushdozerTestBase {

    @Test
    void tryFromJson_acceptsNullBrushByRehydratingNestedConfigs() {
        var parsed = PushdozerConfig.tryFromJson("{\"brush\":null}");
        assertTrue(parsed.isPresent());
        assertNotNull(parsed.get().getBrush());
        assertEquals(PushdozerConfig.WorkMode.EXCAVATE, parsed.get().getWorkMode());
    }

    @Test
    void tryFromJson_rejectsArrayRoot() {
        assertTrue(PushdozerConfig.tryFromJson("[]").isEmpty());
    }

    @Test
    void tryFromJson_clampsExtremeNoiseOctavesAndDistance() {
        String json = """
            {
              "preview": { "maxOperationDistance": 999999 },
              "surface": { "noiseOctaves": 2147483647, "noiseFrequency": 1.0e40 }
            }
            """;
        var parsed = PushdozerConfig.tryFromJson(json);
        assertTrue(parsed.isPresent());
        assertEquals(PushdozerConfig.MAX_OPERATION_DISTANCE, parsed.get().getMaxOperationDistance());
        assertEquals(6, parsed.get().getNoiseOctaves());
        assertFalse(Float.isInfinite(parsed.get().getNoiseFrequency()));
    }
}
