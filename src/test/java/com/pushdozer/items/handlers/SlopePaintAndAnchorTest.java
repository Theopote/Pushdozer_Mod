package com.pushdozer.items.handlers;

import com.pushdozer.PushdozerTestBase;
import com.pushdozer.config.PushdozerConfig;
import com.pushdozer.util.ShapeUtil;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SlopePaintAndAnchorTest extends PushdozerTestBase {

    @Test
    void computeSlopeDegrees_handlesFlatAndSteepTerrain() {
        // Perfectly flat
        assertEquals(0.0, SurfaceConvertHandler.computeSlopeDegrees(64, 64, 64, 64), 0.001);
        // 1:1 slope along X (east=65, west=63 -> dhdx = 1.0 -> 45 deg)
        assertEquals(45.0, SurfaceConvertHandler.computeSlopeDegrees(65, 63, 64, 64), 0.001);
        // Steep cliff (east=68, west=64 -> dhdx = 2.0 -> ~63.43 deg)
        assertEquals(63.435, SurfaceConvertHandler.computeSlopeDegrees(68, 64, 64, 64), 0.05);
    }

    @Test
    void matchesSlopeFilter_filtersFlatAndSteepCorrectly() {
        assertTrue(SurfaceConvertHandler.matchesSlopeFilter(10.0, PushdozerConfig.SlopeFilterMode.ALL, 35));
        assertTrue(SurfaceConvertHandler.matchesSlopeFilter(60.0, PushdozerConfig.SlopeFilterMode.ALL, 35));

        assertTrue(SurfaceConvertHandler.matchesSlopeFilter(20.0, PushdozerConfig.SlopeFilterMode.FLAT_ONLY, 35));
        assertFalse(SurfaceConvertHandler.matchesSlopeFilter(45.0, PushdozerConfig.SlopeFilterMode.FLAT_ONLY, 35));

        assertFalse(SurfaceConvertHandler.matchesSlopeFilter(20.0, PushdozerConfig.SlopeFilterMode.STEEP_ONLY, 35));
        assertTrue(SurfaceConvertHandler.matchesSlopeFilter(45.0, PushdozerConfig.SlopeFilterMode.STEEP_ONLY, 35));
    }

    @Test
    void computeAnchorOffsetY_shiftsCenterForBottomAndTopAnchors() {
        PushdozerConfig config = new PushdozerConfig();
        config.setGeometryType(PushdozerConfig.GeometryType.SPHERE);
        config.setSphereRadius(8);

        config.setBrushAnchor(PushdozerConfig.BrushAnchor.CENTER);
        assertEquals(0, ShapeUtil.computeAnchorOffsetY(config));

        config.setBrushAnchor(PushdozerConfig.BrushAnchor.BOTTOM);
        assertEquals(8, ShapeUtil.computeAnchorOffsetY(config));

        config.setBrushAnchor(PushdozerConfig.BrushAnchor.TOP);
        assertEquals(-8, ShapeUtil.computeAnchorOffsetY(config));

        config.setGeometryType(PushdozerConfig.GeometryType.BOX);
        config.setBoxHeight(10);
        config.setBrushAnchor(PushdozerConfig.BrushAnchor.BOTTOM);
        // Even height uses (H-1)/2 so the bottom face rests on the aimed block (PD-38).
        assertEquals(4, ShapeUtil.computeAnchorOffsetY(config));

        config.setBrushAnchor(PushdozerConfig.BrushAnchor.TOP);
        assertEquals(-5, ShapeUtil.computeAnchorOffsetY(config));

        config.setBoxHeight(9);
        config.setBrushAnchor(PushdozerConfig.BrushAnchor.BOTTOM);
        assertEquals(4, ShapeUtil.computeAnchorOffsetY(config));
        config.setBrushAnchor(PushdozerConfig.BrushAnchor.TOP);
        assertEquals(-4, ShapeUtil.computeAnchorOffsetY(config));
    }

    @Test
    void computeAnchorOffsetY_bottomPlacesBoxMinYOnAim() {
        PushdozerConfig config = new PushdozerConfig();
        config.setGeometryType(PushdozerConfig.GeometryType.BOX);
        config.setLength(4);
        config.setWidth(4);
        config.setBoxHeight(10);
        config.setBrushAnchor(PushdozerConfig.BrushAnchor.BOTTOM);

        int offset = ShapeUtil.computeAnchorOffsetY(config);
        var shape = com.pushdozer.shapes.GeometryShapeFactory.createShape(
            config.getGeometryType(), config, new net.minecraft.util.math.BlockPos(0, 64 + offset, 0));
        assertEquals(64, shape.getMinY(new net.minecraft.util.math.BlockPos(0, 64 + offset, 0)));
    }
}
