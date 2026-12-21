package com.pushdozer.util;

import com.pushdozer.config.PushdozerConfig;
import net.minecraft.entity.player.PlayerEntity;

/**
 * Shared elevation-plane rules so excavate / place / column modes agree (PD-19 / PD-20).
 */
public final class HeightConstraints {
    private HeightConstraints() {
    }

    /**
     * Plane Y used by FOLLOW (player feet) and LOCKED/CUSTOM (stored height).
     * {@code null} when mode is {@link PushdozerConfig.HeightMode#NO_LIMIT}.
     */
    public static Integer resolvePlaneY(PlayerEntity player, PushdozerConfig config) {
        if (config == null) {
            return null;
        }
        return switch (config.getEffectiveHeightMode()) {
            case NO_LIMIT -> null;
            case FOLLOW_PLAYER -> player != null ? player.getBlockY() - 1 : null;
            case LOCKED_ONCE, CUSTOM -> config.getLockedHeight();
        };
    }

    /**
     * Column-mode edits (smooth / roughen / surface / plant): only touch columns whose
     * ground is at or above the elevation plane, matching excavation's "protect below".
     */
    public static boolean isGroundAllowedForColumnEdit(int groundY, PlayerEntity player, PushdozerConfig config) {
        Integer planeY = resolvePlaneY(player, config);
        if (planeY == null) {
            return true;
        }
        return groundY >= planeY;
    }

    /**
     * Planting surface must lie inside the brush Y band (PD-19).
     */
    public static boolean isYInsideBrushBand(int y, int brushMinY, int brushMaxY) {
        return y >= brushMinY && y <= brushMaxY;
    }
}
