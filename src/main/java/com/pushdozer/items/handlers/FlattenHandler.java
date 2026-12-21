package com.pushdozer.items.handlers;

import com.pushdozer.config.PushdozerConfig;
import com.pushdozer.operations.UndoAction;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import java.util.Map;

/**
 * First-class Flatten / Level mode: cuts columns above the target elevation and fills columns below
 * in a single pass, respecting the configured {@link PushdozerConfig.BrushFalloff} curve so edges
 * can either step cleanly (HARD) or blend smoothly into surrounding terrain (LINEAR/COSINE/GAUSSIAN).
 */
public class FlattenHandler extends AbstractTerrainToolHandler {
    private PlayerEntity activePlayer;

    @Override
    public void handleFlatten(PlayerEntity player, World world, PushdozerConfig config) {
        this.activePlayer = player;
        try {
            handleOperation(player, world, UndoAction.ActionType.FLATTEN, config);
        } finally {
            this.activePlayer = null;
        }
    }

    @Override
    protected int getSamplePaddingBlocks(PushdozerConfig config) {
        return 0;
    }

    public static int resolveTargetElevation(PlayerEntity player, PushdozerConfig config, BlockPos brushCenter) {
        PushdozerConfig.HeightMode hm = config.getEffectiveHeightMode();
        return switch (hm) {
            case LOCKED_ONCE, CUSTOM -> config.getLockedHeight();
            case FOLLOW_PLAYER -> player != null ? player.getBlockY() - 1 : brushCenter.getY();
            case NO_LIMIT -> brushCenter.getY();
        };
    }

    public static int computeFlattenedHeight(int originalHeight, int targetElevation, float falloff) {
        float clamped = Math.clamp(falloff, 0.0f, 1.0f);
        if (clamped <= 0.0f) {
            return originalHeight;
        }
        if (clamped >= 1.0f) {
            return targetElevation;
        }
        return Math.round(originalHeight + (targetElevation - originalHeight) * clamped);
    }

    @Override
    protected int calculateTargetHeight(Map<BlockPos, TerrainColumn> columns,
                                        TerrainColumn currentColumn,
                                        BlockPos columnXZ,
                                        BlockPos brushCenter) {
        int targetElevation = resolveTargetElevation(activePlayer, config, brushCenter);
        int brushRadius = getEffectiveBrushRadius(config);
        float falloff = calculateBrushEdgeFalloff(columnXZ, brushCenter, brushRadius, config.getBrushFalloff());
        return computeFlattenedHeight(currentColumn.originalHeight(), targetElevation, falloff);
    }
}
