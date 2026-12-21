package com.pushdozer.util;

import com.pushdozer.PushdozerMod;
import com.pushdozer.config.PushdozerConfig;
import com.pushdozer.shapes.GeometryShape;
import com.pushdozer.shapes.GeometryShapeFactory;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

public class ShapeUtil {
    public static GeometryShape createShape(PlayerEntity player, PushdozerConfig config, BlockPos basePos) {
        if (basePos == null) {
            PushdozerMod.LOGGER.error("(basePos) 为 null，Cannot create GeometryShape。");
            return null;
        }

        return GeometryShapeFactory.createShape(config.getGeometryType(), config, basePos);
    }

    /**
     * Returns the aimed target block position adjusted by the configured {@link PushdozerConfig.BrushAnchor}.
     */
    public static BlockPos getTargetBlockPos(PlayerEntity player, PushdozerConfig config) {
        BlockPos raw = getRawTargetBlockPos(player, config);
        int offsetY = computeAnchorOffsetY(config);
        return offsetY != 0 ? raw.up(offsetY) : raw;
    }

    /**
     * Returns the exact aimed block position without brush anchor Y offset (used by two-point tools like Ramp).
     */
    public static BlockPos getRawTargetBlockPos(PlayerEntity player, PushdozerConfig config) {
        int maxDistance = Math.clamp(config.getMaxOperationDistance(), 1, PushdozerConfig.MAX_OPERATION_DISTANCE);
        Vec3d lookVec = player.getRotationVec(1.0F).normalize();
        Vec3d eyePos = player.getEyePos();
        HitResult hitResult = player.raycast(maxDistance, 1.0F, false);

        if (hitResult.getType() == HitResult.Type.BLOCK) {
            BlockHitResult blockHit = (BlockHitResult) hitResult;
            double distance = eyePos.distanceTo(blockHit.getPos());
            if (distance <= maxDistance) {
                return blockHit.getBlockPos();
            }
        }

        Vec3d farPoint = eyePos.add(lookVec.multiply(maxDistance));
        return new BlockPos((int) Math.floor(farPoint.x), (int) Math.floor(farPoint.y), (int) Math.floor(farPoint.z));
    }

    /**
     * Computes vertical center offset (in blocks) for the active brush shape and anchor alignment:
     * - CENTER: 0
     * - BOTTOM: +halfHeight (brush bottom rests at aimed Y)
     * - TOP: -halfHeight (brush top rests at aimed Y)
     */
    public static int computeAnchorOffsetY(PushdozerConfig config) {
        if (config == null) {
            return 0;
        }
        PushdozerConfig.BrushAnchor anchor = config.getBrushAnchor();
        if (anchor == null || anchor == PushdozerConfig.BrushAnchor.CENTER) {
            return 0;
        }

        PushdozerConfig.GeometryType type = config.getGeometryType();
        if (type == null) {
            type = PushdozerConfig.GeometryType.SPHERE;
        }

        int halfHeight = switch (type) {
            case SPHERE -> config.getSphereRadius();
            case BOX -> config.getBoxHeight() / 2;
            case OCTAHEDRON -> config.getOctahedronRadius();
            case CYLINDER -> config.getCylinderHeight() / 2;
            case CONE -> config.getConeHeight() / 2;
            case ELLIPSOID -> config.getEllipsoidHeight();
            case TETRAHEDRON -> (int) Math.round(config.getTetrahedronEdgeLength() * Math.sqrt(6.0) / 8.0);
            case TRIANGULAR_PRISM -> config.getTriangularPrismHeight() / 2;
        };

        return anchor == PushdozerConfig.BrushAnchor.BOTTOM ? halfHeight : -halfHeight;
    }

    /**
     * Computes an approximate horizontal radius for the active brush (used for elevation reference grid sizing).
     */
    public static int computeHorizontalRadius(PushdozerConfig config) {
        if (config == null || config.getGeometryType() == null) {
            return 5;
        }
        return switch (config.getGeometryType()) {
            case SPHERE -> config.getSphereRadius();
            case BOX -> Math.max(config.getLength(), config.getWidth()) / 2;
            case OCTAHEDRON -> config.getOctahedronRadius();
            case CYLINDER -> config.getCylinderRadius();
            case CONE -> config.getConeRadius();
            case ELLIPSOID -> Math.max(config.getLength(), config.getWidth());
            case TETRAHEDRON -> config.getTetrahedronEdgeLength() / 2;
            case TRIANGULAR_PRISM -> config.getTriangularPrismSideLength() / 2;
        };
    }
}
