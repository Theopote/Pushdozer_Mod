package com.pushdozer.util;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;

/**
 * Server-side block policy for terrain tools: reject unbreakable / technical / container blocks
 * that client UI filtering alone cannot enforce.
 */
public final class BlockSafetyPolicy {

    private BlockSafetyPolicy() {
    }

    /** Hardness &lt; 0 (bedrock, barriers, command blocks, etc.). */
    public static boolean isUnbreakable(BlockState state) {
        return state != null && isUnbreakable(state.getBlock());
    }

    public static boolean isUnbreakable(Block block) {
        return block != null && block.getHardness() < 0.0f;
    }

    public static boolean hasBlockEntity(BlockState state) {
        return state != null && state.hasBlockEntity();
    }

    /**
     * Blocks that must not be deleted by column lower / ramp carve / similar silent clears
     * (unrecoverable without NBT, or permanently indestructible).
     * Excavation with an explicit breakable whitelist may still remove unbreakable blocks;
     * it must keep rejecting {@link #hasBlockEntity(BlockState)} targets.
     */
    public static boolean isProtectedFromBreak(BlockState state) {
        return state == null || state.isAir() || isUnbreakable(state) || hasBlockEntity(state);
    }

    /**
     * Existing world blocks that placement must not overwrite (PD-44):
     * block entities (signs, banners, chests, …) and unbreakable technical blocks.
     * Empty-collision alone is not enough — rails/signs would otherwise be erased without NBT undo.
     */
    public static boolean isProtectedFromOverwrite(BlockState state) {
        return state != null && !state.isAir() && (hasBlockEntity(state) || isUnbreakable(state));
    }

    /**
     * Fill / convert target material that clients must not force onto the world.
     */
    public static boolean isAllowedFillBlock(Block block) {
        if (block == null || block == Blocks.AIR || block == Blocks.CAVE_AIR || block == Blocks.VOID_AIR) {
            return false;
        }
        if (isUnbreakable(block) || block.getDefaultState().hasBlockEntity()) {
            return false;
        }
        Identifier id = Registries.BLOCK.getId(block);
        String path = id.getPath();
        return !isTechnicalBlockPath(path);
    }

    private static boolean isTechnicalBlockPath(String path) {
        return path.equals("barrier")
            || path.equals("light")
            || path.equals("structure_void")
            || path.equals("structure_block")
            || path.equals("jigsaw")
            || path.equals("command_block")
            || path.equals("repeating_command_block")
            || path.equals("chain_command_block")
            || path.equals("bedrock")
            || path.equals("end_portal_frame")
            || path.equals("end_portal")
            || path.equals("nether_portal")
            || path.equals("end_gateway")
            || path.equals("spawner")
            || path.equals("trial_spawner")
            || path.equals("tnt")
            || path.equals("test_block")
            || path.equals("test_instance_block");
    }
}
