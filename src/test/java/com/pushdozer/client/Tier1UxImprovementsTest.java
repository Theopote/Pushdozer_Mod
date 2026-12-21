package com.pushdozer.client;

import com.pushdozer.config.PushdozerConfig;
import com.pushdozer.config.domain.SurfaceConfig;
import com.pushdozer.ui.sidebar.WorkModeSection;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class Tier1UxImprovementsTest {

    @Test
    void rampSlopeMetricsComputesDistanceGradeAndLimit() {
        BlockPos anchor = new BlockPos(0, 64, 0);
        BlockPos target = new BlockPos(30, 79, 40); // horiz = 50, dy = +15, grade = 30%
        PushdozerHudOverlay.RampSlopeMetrics metrics = PushdozerHudOverlay.computeRampSlopeMetrics(anchor, target);

        assertNotNull(metrics);
        assertEquals(50.0, metrics.horizontalDistance(), 1e-6);
        assertEquals(15, metrics.deltaY());
        assertEquals(30.0, metrics.gradePercent(), 1e-6);
        assertFalse(metrics.tooLong());
        assertEquals("L=50 ΔY=+15 30%", PushdozerHudOverlay.formatRampSlopeMetrics(metrics));

        BlockPos tooFar = new BlockPos(130, 60, 0);
        PushdozerHudOverlay.RampSlopeMetrics farMetrics = PushdozerHudOverlay.computeRampSlopeMetrics(anchor, tooFar);
        assertNotNull(farMetrics);
        assertTrue(farMetrics.tooLong());
        assertTrue(PushdozerHudOverlay.formatRampSlopeMetrics(farMetrics).contains(">128!"));
    }

    @Test
    void eyedropperSamplesHeightToCustomMode() {
        PushdozerConfig config = new PushdozerConfig();
        config.setHeightMode(PushdozerConfig.HeightMode.NO_LIMIT);
        config.setLockedOnceMode(true);

        ClientEyedropper.applyHeightPick(config, 72);

        assertEquals(PushdozerConfig.HeightMode.CUSTOM, config.getHeightMode());
        assertFalse(config.isLockedOnceMode());
        assertEquals(72, config.getLockedHeight());
    }

    @Test
    void eyedropperSamplesMaterialAcrossSupportedModes() {
        PushdozerConfig config = new PushdozerConfig();

        // Place mode
        config.setWorkMode(PushdozerConfig.WorkMode.PLACE);
        assertEquals(ClientEyedropper.PickOutcome.PLACE_BLOCK,
            ClientEyedropper.applyMaterialPick(config, "minecraft:deepslate"));
        assertEquals(PushdozerConfig.PlaceMode.NATURAL_BLOCK, config.getPlaceMode());

        // Ramp mode
        config.setWorkMode(PushdozerConfig.WorkMode.RAMP_PATH);
        assertEquals(ClientEyedropper.PickOutcome.RAMP_BLOCK,
            ClientEyedropper.applyMaterialPick(config, "minecraft:stone_bricks"));
        assertEquals(PushdozerConfig.PlaceMode.NATURAL_BLOCK, config.getRamp().getSurfaceMode());
        assertEquals("minecraft:stone_bricks", config.getRamp().getSurfaceBlockId());

        // Surface convert: single block replaces 100%, duplicate returns ALREADY_IN_LIST
        config.setWorkMode(PushdozerConfig.WorkMode.SURFACE_CONVERT);
        assertEquals(ClientEyedropper.PickOutcome.SURFACE_BLOCK,
            ClientEyedropper.applyMaterialPick(config, "minecraft:moss_block"));
        List<SurfaceConfig.SurfaceConvertBlock> blocks = config.getSurfaceConvertBlocks();
        assertEquals(1, blocks.size());
        assertEquals("minecraft:moss_block", blocks.getFirst().getBlockId());
        assertEquals(100.0f, blocks.getFirst().getPercentage(), 1e-4f);
        assertEquals(ClientEyedropper.PickOutcome.ALREADY_IN_LIST,
            ClientEyedropper.applyMaterialPick(config, "minecraft:moss_block"));

        // Excavate mode: adds to whitelist, duplicate returns ALREADY_IN_LIST
        config.setWorkMode(PushdozerConfig.WorkMode.EXCAVATE);
        assertEquals(ClientEyedropper.PickOutcome.EXCAVATE_ADDED,
            ClientEyedropper.applyMaterialPick(config, "minecraft:stone"));
        assertTrue(config.getBrush().getBreakableBlockIds().contains("minecraft:stone"));
        assertEquals(ClientEyedropper.PickOutcome.ALREADY_IN_LIST,
            ClientEyedropper.applyMaterialPick(config, "minecraft:stone"));

        // Unsupported mode falls back cleanly
        config.setWorkMode(PushdozerConfig.WorkMode.BONE_MEAL);
        assertEquals(ClientEyedropper.PickOutcome.UNSUPPORTED_MODE,
            ClientEyedropper.applyMaterialPick(config, "minecraft:stone"));
    }

    @Test
    void formattingHelpersProduceUnifiedUnitsAndShortSeed() {
        assertEquals("50%", WorkModeSection.formatPercent(0.5f));
        assertEquals("150%", WorkModeSection.formatPercent(1.5f));
        assertEquals("00ABCD", WorkModeSection.formatShortSeed(0x123400ABCDL));
        assertFalse(WorkModeSection.COMMON_TERRAIN_BLOCK_IDS.isEmpty());
        assertTrue(WorkModeSection.COMMON_TERRAIN_BLOCK_IDS.contains("minecraft:stone"));
    }
}
