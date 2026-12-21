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

    @Test
    void ensureDefaults_normalizesLockedOnceFlagWithHeightModeEnum() {
        // Legacy divergent state: flag true but enum still CUSTOM (pre–PD-20 UI write path).
        String json = """
            {
              "brush": {
                "heightMode": "CUSTOM",
                "isLockedOnceMode": true,
                "lockedHeight": 64
              }
            }
            """;
        var parsed = PushdozerConfig.tryFromJson(json);
        assertTrue(parsed.isPresent());
        PushdozerConfig config = parsed.get();
        assertEquals(PushdozerConfig.HeightMode.LOCKED_ONCE, config.getHeightMode());
        assertTrue(config.isLockedOnceMode());
        assertEquals(PushdozerConfig.HeightMode.LOCKED_ONCE, config.getEffectiveHeightMode());
        assertEquals(64, config.getLockedHeight());
    }

    @Test
    void ensureDefaults_promotesLockedOnceEnumToFlag() {
        String json = """
            {
              "brush": {
                "heightMode": "LOCKED_ONCE",
                "isLockedOnceMode": false,
                "lockedHeight": 12
              }
            }
            """;
        var parsed = PushdozerConfig.tryFromJson(json);
        assertTrue(parsed.isPresent());
        PushdozerConfig config = parsed.get();
        assertEquals(PushdozerConfig.HeightMode.LOCKED_ONCE, config.getHeightMode());
        assertTrue(config.isLockedOnceMode());
        assertEquals(PushdozerConfig.HeightMode.LOCKED_ONCE, config.getEffectiveHeightMode());
    }

    @Test
    void setters_keepHeightModeAndLockFlagAligned() {
        PushdozerConfig config = new PushdozerConfig();
        PushdozerConfig.ensureDefaults(config);

        config.setHeightMode(PushdozerConfig.HeightMode.LOCKED_ONCE);
        assertTrue(config.isLockedOnceMode());

        config.setHeightMode(PushdozerConfig.HeightMode.FOLLOW_PLAYER);
        assertFalse(config.isLockedOnceMode());
        assertEquals(PushdozerConfig.HeightMode.FOLLOW_PLAYER, config.getEffectiveHeightMode());

        config.setLockedOnceMode(true);
        assertEquals(PushdozerConfig.HeightMode.LOCKED_ONCE, config.getHeightMode());

        config.setLockedOnceMode(false);
        assertEquals(PushdozerConfig.HeightMode.CUSTOM, config.getHeightMode());
        assertEquals(PushdozerConfig.HeightMode.CUSTOM, config.getEffectiveHeightMode());
    }
}
