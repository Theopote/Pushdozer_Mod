package com.pushdozer.render;

import com.pushdozer.config.PushdozerConfig;
import com.pushdozer.util.ExceptionPolicy;
import com.pushdozer.util.ShapeUtil;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.BlockPos;
import org.joml.Matrix4f;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Renders a subtle 3D horizontal reference grid at the active elevation plane
 * whenever Height Mode is not NO_LIMIT, giving immediate visual feedback on the Y cut plane.
 */
public final class ElevationPlaneRenderer {
    private static final Logger LOGGER = LoggerFactory.getLogger("pushdozer");
    private static final int GRID_STEP = 2;

    private ElevationPlaneRenderer() {
    }

    public static void render(MatrixStack matrices,
                              VertexConsumerProvider vertexConsumers,
                              PlayerEntity player,
                              PushdozerConfig config,
                              BlockPos basePos) {
        if (matrices == null || vertexConsumers == null || player == null || config == null || basePos == null) {
            return;
        }
        if (!shouldRender(config)) {
            return;
        }

        double planeY = resolvePlaneY(player, config);
        int radius = Math.clamp(ShapeUtil.computeHorizontalRadius(config) + 3, 6, 26);

        float centerX = basePos.getX() + 0.5f;
        float centerZ = basePos.getZ() + 0.5f;
        float minX = centerX - radius;
        float maxX = centerX + radius;
        float minZ = centerZ - radius;
        float maxZ = centerZ + radius;
        float y = (float) planeY;

        try {
            VertexConsumer lines = vertexConsumers.getBuffer(RenderLayer.getLines());
            Matrix4f matrix = matrices.peek().getPositionMatrix();

            // Outer amber border (high visibility)
            drawColoredLine(lines, matrix, minX, y, minZ, maxX, y, minZ, 1.0f, 0.78f, 0.22f, 0.85f);
            drawColoredLine(lines, matrix, maxX, y, minZ, maxX, y, maxZ, 1.0f, 0.78f, 0.22f, 0.85f);
            drawColoredLine(lines, matrix, maxX, y, maxZ, minX, y, maxZ, 1.0f, 0.78f, 0.22f, 0.85f);
            drawColoredLine(lines, matrix, minX, y, maxZ, minX, y, minZ, 1.0f, 0.78f, 0.22f, 0.85f);

            // Subtle interior grid lines
            for (int offset = -radius + GRID_STEP; offset < radius; offset += GRID_STEP) {
                float gx = centerX + offset;
                float gz = centerZ + offset;
                float alpha = (offset == 0) ? 0.65f : 0.35f;
                drawColoredLine(lines, matrix, gx, y, minZ, gx, y, maxZ, 1.0f, 0.82f, 0.32f, alpha);
                drawColoredLine(lines, matrix, minX, y, gz, maxX, y, gz, 1.0f, 0.82f, 0.32f, alpha);
            }

            // Small vertical tick at brush XZ projection onto the elevation plane
            drawColoredLine(lines, matrix, centerX, y - 0.5f, centerZ, centerX, y + 0.5f, centerZ, 1.0f, 0.92f, 0.45f, 0.95f);
        } catch (RuntimeException e) {
            ExceptionPolicy.rethrowIfProgrammingError(e);
            LOGGER.debug("ElevationPlaneRenderer error: {}", e.getMessage());
        }
    }

    public static boolean shouldRender(PushdozerConfig config) {
        if (config == null || !config.isShowElevationPlane()) {
            return false;
        }
        return config.isLockedOnceMode()
            || (config.getHeightMode() != null && config.getHeightMode() != PushdozerConfig.HeightMode.NO_LIMIT);
    }

    public static double resolvePlaneY(PlayerEntity player, PushdozerConfig config) {
        if (config.isLockedOnceMode() || config.getHeightMode() == PushdozerConfig.HeightMode.CUSTOM) {
            return config.getLockedHeight() + 1.005;
        }
        return (player.getBlockY() - 1) + 1.005;
    }

    private static void drawColoredLine(VertexConsumer lines, Matrix4f matrix,
                                        float x1, float y1, float z1,
                                        float x2, float y2, float z2,
                                        float r, float g, float b, float a) {
        float dx = x2 - x1;
        float dy = y2 - y1;
        float dz = z2 - z1;
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        float nx = len > 1e-5f ? dx / len : 1.0f;
        float ny = len > 1e-5f ? dy / len : 0.0f;
        float nz = len > 1e-5f ? dz / len : 0.0f;
        lines.vertex(matrix, x1, y1, z1).color(r, g, b, a).normal(nx, ny, nz);
        lines.vertex(matrix, x2, y2, z2).color(r, g, b, a).normal(nx, ny, nz);
    }
}
