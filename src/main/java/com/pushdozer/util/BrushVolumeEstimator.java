package com.pushdozer.util;

import com.pushdozer.config.PushdozerConfig;
import com.pushdozer.items.handlers.RampPathHandler;

/**
 * Closed-form brush volume estimates used to reject oversized plans before enumeration (PD-06).
 */
public final class BrushVolumeEstimator {
    private BrushVolumeEstimator() {
    }

    /**
     * Approximate maximum blocks a single operation may plan/touch for the active mode & brush.
     */
    public static int estimate(PushdozerConfig config) {
        if (config == null) {
            return 0;
        }
        if (config.getWorkMode() == PushdozerConfig.WorkMode.RAMP_PATH) {
            int width = config.getRamp().getWidth();
            int soft = config.getRamp().getSoftEdge();
            int clearance = config.getRamp().getClearanceHeight();
            // Path length × cross-section × (fill depth + clearance).
            return RampPathHandler.MAX_RAMP_LENGTH
                * Math.max(1, width + soft * 2)
                * (24 + Math.max(1, clearance));
        }

        PushdozerConfig.GeometryType type = config.getGeometryType();
        if (type == null) {
            type = PushdozerConfig.GeometryType.SPHERE;
        }
        return switch (type) {
            case SPHERE -> sphereVolume(config.getSphereRadius());
            case BOX -> safeProduct(config.getLength(), config.getWidth(), config.getBoxHeight());
            case CYLINDER -> cylinderVolume(config.getCylinderRadius(), config.getCylinderHeight());
            case CONE -> cylinderVolume(config.getConeRadius(), config.getConeHeight()) / 3;
            case ELLIPSOID -> ellipsoidVolume(config.getLength(), config.getWidth(), config.getEllipsoidHeight());
            case OCTAHEDRON -> sphereVolume(config.getOctahedronRadius());
            case TETRAHEDRON -> {
                int edge = config.getTetrahedronEdgeLength();
                yield Math.max(1, (edge * edge * edge) / 6);
            }
            case TRIANGULAR_PRISM -> {
                int side = config.getTriangularPrismSideLength();
                int height = config.getTriangularPrismHeight();
                yield Math.max(1, (side * side * height) / 2);
            }
        };
    }

    private static int sphereVolume(int radius) {
        int r = Math.max(1, radius);
        return (int) Math.ceil((4.0 / 3.0) * Math.PI * r * r * r);
    }

    private static int cylinderVolume(int radius, int height) {
        int r = Math.max(1, radius);
        int h = Math.max(1, height);
        return (int) Math.ceil(Math.PI * r * r * h);
    }

    private static int ellipsoidVolume(int rx, int rz, int ry) {
        // Config stores ellipsoid horizontal as full-ish axes in places; treat as radii-like extents.
        int a = Math.max(1, rx);
        int b = Math.max(1, rz);
        int c = Math.max(1, ry);
        return (int) Math.ceil((4.0 / 3.0) * Math.PI * a * b * c);
    }

    private static int safeProduct(int a, int b, int c) {
        long product = (long) Math.max(1, a) * Math.max(1, b) * Math.max(1, c);
        return (int) Math.min(Integer.MAX_VALUE, product);
    }
}
