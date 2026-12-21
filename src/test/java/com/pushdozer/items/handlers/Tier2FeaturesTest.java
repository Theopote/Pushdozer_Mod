package com.pushdozer.items.handlers;

import com.pushdozer.client.UndoStatusClientState;
import com.pushdozer.config.PushdozerConfig;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class Tier2FeaturesTest {

    @Test
    void brushFalloffCurvesBehaveAsExpected() {
        BlockPos center = new BlockPos(0, 64, 0);
        BlockPos mid = new BlockPos(7, 64, 0);   // 70% of radius 10
        BlockPos nearEdge = new BlockPos(9, 64, 0); // 90% of radius 10
        BlockPos edge = new BlockPos(10, 64, 0); // 100% of radius 10

        // HARD: 1 inside/on radius, 0 outside
        assertEquals(1.0f, AbstractTerrainToolHandler.calculateBrushEdgeFalloff(
            nearEdge, center, 10, PushdozerConfig.BrushFalloff.HARD), 1e-5f);
        assertEquals(0.0f, AbstractTerrainToolHandler.calculateBrushEdgeFalloff(
            new BlockPos(11, 64, 0), center, 10, PushdozerConfig.BrushFalloff.HARD), 1e-5f);

        // LINEAR: 1 inside 50%, decays linearly to 0 at edge
        assertEquals(1.0f, AbstractTerrainToolHandler.calculateBrushEdgeFalloff(
            new BlockPos(4, 64, 0), center, 10, PushdozerConfig.BrushFalloff.LINEAR), 1e-5f);
        float linMid = AbstractTerrainToolHandler.calculateBrushEdgeFalloff(
            mid, center, 10, PushdozerConfig.BrushFalloff.LINEAR);
        float linNear = AbstractTerrainToolHandler.calculateBrushEdgeFalloff(
            nearEdge, center, 10, PushdozerConfig.BrushFalloff.LINEAR);
        assertTrue(linMid > linNear && linNear > 0.0f && linMid < 1.0f);
        assertEquals(0.0f, AbstractTerrainToolHandler.calculateBrushEdgeFalloff(
            edge, center, 10, PushdozerConfig.BrushFalloff.LINEAR), 1e-5f);

        // COSINE: 1 inside 80%, smooth decay 80%..100%
        assertEquals(1.0f, AbstractTerrainToolHandler.calculateBrushEdgeFalloff(
            mid, center, 10, PushdozerConfig.BrushFalloff.COSINE), 1e-5f);
        float cosNear = AbstractTerrainToolHandler.calculateBrushEdgeFalloff(
            nearEdge, center, 10, PushdozerConfig.BrushFalloff.COSINE);
        assertTrue(cosNear > 0.0f && cosNear < 1.0f);
        assertEquals(0.0f, AbstractTerrainToolHandler.calculateBrushEdgeFalloff(
            edge, center, 10, PushdozerConfig.BrushFalloff.COSINE), 1e-5f);

        // GAUSSIAN: 1 at center, monotonically decreasing to 0 at edge
        assertEquals(1.0f, AbstractTerrainToolHandler.calculateBrushEdgeFalloff(
            center, center, 10, PushdozerConfig.BrushFalloff.GAUSSIAN), 1e-5f);
        float gMid = AbstractTerrainToolHandler.calculateBrushEdgeFalloff(
            mid, center, 10, PushdozerConfig.BrushFalloff.GAUSSIAN);
        float gNear = AbstractTerrainToolHandler.calculateBrushEdgeFalloff(
            nearEdge, center, 10, PushdozerConfig.BrushFalloff.GAUSSIAN);
        assertTrue(gMid > gNear && gNear > 0.0f && gMid < 1.0f);
        assertEquals(0.0f, AbstractTerrainToolHandler.calculateBrushEdgeFalloff(
            edge, center, 10, PushdozerConfig.BrushFalloff.GAUSSIAN), 1e-5f);
    }

    @Test
    void flattenResolvesTargetElevationAndBlendsCutAndFill() {
        PushdozerConfig config = new PushdozerConfig();
        BlockPos aim = new BlockPos(10, 70, 10);

        config.setHeightMode(PushdozerConfig.HeightMode.NO_LIMIT);
        assertEquals(70, FlattenHandler.resolveTargetElevation(null, config, aim));

        config.setHeightMode(PushdozerConfig.HeightMode.CUSTOM);
        config.setLockedHeight(64);
        assertEquals(64, FlattenHandler.resolveTargetElevation(null, config, aim));

        // Cut above & fill below with full weight
        assertEquals(64, FlattenHandler.computeFlattenedHeight(80, 64, 1.0f));
        assertEquals(64, FlattenHandler.computeFlattenedHeight(50, 64, 1.0f));
        // Half falloff blends halfway
        assertEquals(72, FlattenHandler.computeFlattenedHeight(80, 64, 0.5f));
        assertEquals(57, FlattenHandler.computeFlattenedHeight(50, 64, 0.5f));
        // Zero falloff preserves original
        assertEquals(80, FlattenHandler.computeFlattenedHeight(80, 64, 0.0f));
    }

    @Test
    void undoStatusClientStateTracksAndClampsCounts() {
        UndoStatusClientState.update(4, 2, 30);
        assertEquals(4, UndoStatusClientState.getUndoCount());
        assertEquals(2, UndoStatusClientState.getRedoCount());
        assertEquals(30, UndoStatusClientState.getMaxSteps());

        UndoStatusClientState.update(-3, -1, 0);
        assertEquals(0, UndoStatusClientState.getUndoCount());
        assertEquals(0, UndoStatusClientState.getRedoCount());
        assertEquals(1, UndoStatusClientState.getMaxSteps());

        UndoStatusClientState.clear();
        assertEquals(0, UndoStatusClientState.getUndoCount());
        assertEquals(30, UndoStatusClientState.getMaxSteps());
    }

    @Test
    void defaultConfigUsesCosineFalloffAndIncludesFlattenMode() {
        PushdozerConfig config = new PushdozerConfig();
        assertEquals(PushdozerConfig.BrushFalloff.COSINE, config.getBrushFalloff());
        config.setWorkMode(PushdozerConfig.WorkMode.FLATTEN);
        assertEquals(PushdozerConfig.WorkMode.FLATTEN, config.getWorkMode());
    }
}
