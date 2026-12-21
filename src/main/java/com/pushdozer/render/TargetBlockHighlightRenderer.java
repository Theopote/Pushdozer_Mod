package com.pushdozer.render;

import com.pushdozer.client.RampAnchorClientState;
import com.pushdozer.config.PushdozerConfig;
import com.pushdozer.items.handlers.RampPathHandler;
import com.pushdozer.util.ExceptionPolicy;
import com.pushdozer.util.ShapeUtil;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import org.joml.Matrix4f;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Renders a crisp 3D highlight outline box around the exact block targeted by the crosshair
 * (including long-range targets beyond vanilla reach).
 */
public final class TargetBlockHighlightRenderer {
    private static final Logger LOGGER = LoggerFactory.getLogger("pushdozer");
    private static final float EXPAND = 0.004f;

    private TargetBlockHighlightRenderer() {
    }

    public static void render(MatrixStack matrices,
                              VertexConsumerProvider vertexConsumers,
                              PlayerEntity player,
                              PushdozerConfig config) {
        if (matrices == null || vertexConsumers == null || player == null || config == null) {
            return;
        }

        BlockPos targetPos = ShapeUtil.getRawTargetBlockPos(player, config);
        boolean drawRampAnchor = config.getWorkMode() == PushdozerConfig.WorkMode.RAMP_PATH
            && RampAnchorClientState.hasAnchor();
        if (targetPos == null && !drawRampAnchor) {
            return;
        }

        try {
            VertexConsumer lines = vertexConsumers.getBuffer(RenderLayer.getLines());
            Matrix4f matrix = matrices.peek().getPositionMatrix();

            if (targetPos != null) {
                HitResult hit = player.raycast(config.getMaxOperationDistance(), 1.0F, false);
                boolean hitBlock = hit.getType() == HitResult.Type.BLOCK;
                float r = 0.20f;
                float g = 0.95f;
                float b = 1.00f;
                float a = hitBlock ? 0.95f : 0.45f;
                float minX = targetPos.getX() - EXPAND;
                float minY = targetPos.getY() - EXPAND;
                float minZ = targetPos.getZ() - EXPAND;
                float maxX = targetPos.getX() + 1.0f + EXPAND;
                float maxY = targetPos.getY() + 1.0f + EXPAND;
                float maxZ = targetPos.getZ() + 1.0f + EXPAND;
                drawBox(lines, matrix, minX, minY, minZ, maxX, maxY, maxZ, r, g, b, a);
            }

            // Ramp start anchor marker (PD-25) & live A -> B guide line
            if (drawRampAnchor) {
                BlockPos anchor = RampAnchorClientState.getAnchor();
                float aminX = anchor.getX() - EXPAND;
                float aminY = anchor.getY() - EXPAND;
                float aminZ = anchor.getZ() - EXPAND;
                float amaxX = anchor.getX() + 1.0f + EXPAND;
                float amaxY = anchor.getY() + 1.0f + EXPAND;
                float amaxZ = anchor.getZ() + 1.0f + EXPAND;
                drawBox(lines, matrix, aminX, aminY, aminZ, amaxX, amaxY, amaxZ, 0.20f, 1.00f, 0.35f, 0.95f);

                if (targetPos != null && !targetPos.equals(anchor)) {
                    double horizDist = Math.hypot(targetPos.getX() - anchor.getX(), targetPos.getZ() - anchor.getZ());
                    boolean tooLong = horizDist > RampPathHandler.MAX_RAMP_LENGTH;
                    float lr = tooLong ? 1.00f : 1.00f;
                    float lg = tooLong ? 0.25f : 0.85f;
                    float lb = tooLong ? 0.25f : 0.25f;
                    drawLine(
                        lines, matrix,
                        anchor.getX() + 0.5f, anchor.getY() + 1.02f, anchor.getZ() + 0.5f,
                        targetPos.getX() + 0.5f, targetPos.getY() + 1.02f, targetPos.getZ() + 0.5f,
                        lr, lg, lb, 0.92f
                    );
                }
            }
        } catch (RuntimeException e) {
            ExceptionPolicy.rethrowIfProgrammingError(e);
            LOGGER.debug("TargetBlockHighlightRenderer error: {}", e.getMessage());
        }
    }

    private static void drawBox(VertexConsumer lines, Matrix4f matrix,
                                float minX, float minY, float minZ,
                                float maxX, float maxY, float maxZ,
                                float r, float g, float b, float a) {
        drawLine(lines, matrix, minX, minY, minZ, maxX, minY, minZ, r, g, b, a);
        drawLine(lines, matrix, maxX, minY, minZ, maxX, minY, maxZ, r, g, b, a);
        drawLine(lines, matrix, maxX, minY, maxZ, minX, minY, maxZ, r, g, b, a);
        drawLine(lines, matrix, minX, minY, maxZ, minX, minY, minZ, r, g, b, a);
        drawLine(lines, matrix, minX, maxY, minZ, maxX, maxY, minZ, r, g, b, a);
        drawLine(lines, matrix, maxX, maxY, minZ, maxX, maxY, maxZ, r, g, b, a);
        drawLine(lines, matrix, maxX, maxY, maxZ, minX, maxY, maxZ, r, g, b, a);
        drawLine(lines, matrix, minX, maxY, maxZ, minX, maxY, minZ, r, g, b, a);
        drawLine(lines, matrix, minX, minY, minZ, minX, maxY, minZ, r, g, b, a);
        drawLine(lines, matrix, maxX, minY, minZ, maxX, maxY, minZ, r, g, b, a);
        drawLine(lines, matrix, maxX, minY, maxZ, maxX, maxY, maxZ, r, g, b, a);
        drawLine(lines, matrix, minX, minY, maxZ, minX, maxY, maxZ, r, g, b, a);
    }

    private static void drawLine(VertexConsumer lines, Matrix4f matrix,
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
