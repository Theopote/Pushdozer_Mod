package com.pushdozer.util;

import com.pushdozer.PushdozerTestBase;
import com.pushdozer.config.PushdozerConfig;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

class BrushVolumeEstimatorTest extends PushdozerTestBase {

    @Test
    void estimate_sphereGrowsWithRadius() {
        PushdozerConfig small = new PushdozerConfig();
        small.setGeometryType(PushdozerConfig.GeometryType.SPHERE);
        small.setSphereRadius(4);

        PushdozerConfig large = new PushdozerConfig();
        large.setGeometryType(PushdozerConfig.GeometryType.SPHERE);
        large.setSphereRadius(32);

        assertTrue(BrushVolumeEstimator.estimate(large) > BrushVolumeEstimator.estimate(small));
        assertTrue(BrushVolumeEstimator.estimate(large) > 100_000);
    }

    @Test
    void estimate_boxMatchesProduct() {
        PushdozerConfig config = new PushdozerConfig();
        config.setGeometryType(PushdozerConfig.GeometryType.BOX);
        config.setLength(10);
        config.setWidth(8);
        config.setBoxHeight(6);

        assertTrue(BrushVolumeEstimator.estimate(config) == 10 * 8 * 6);
    }
}
