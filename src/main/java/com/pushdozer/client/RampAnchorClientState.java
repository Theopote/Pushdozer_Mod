package com.pushdozer.client;

import net.minecraft.util.math.BlockPos;

/**
 * Client-side copy of the server ramp start anchor for HUD and world highlight.
 */
public final class RampAnchorClientState {
    private static BlockPos anchorPos;

    private RampAnchorClientState() {
    }

    public static void set(BlockPos pos) {
        anchorPos = pos != null ? pos.toImmutable() : null;
    }

    public static void clear() {
        anchorPos = null;
    }

    public static boolean hasAnchor() {
        return anchorPos != null;
    }

    public static BlockPos getAnchor() {
        return anchorPos;
    }
}
