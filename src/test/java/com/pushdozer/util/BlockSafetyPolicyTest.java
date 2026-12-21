package com.pushdozer.util;

import com.pushdozer.PushdozerTestBase;
import net.minecraft.block.Blocks;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BlockSafetyPolicyTest extends PushdozerTestBase {

    @Test
    void rejectsUnbreakableAndTechnicalFillBlocks() {
        assertTrue(BlockSafetyPolicy.isUnbreakable(Blocks.BEDROCK));
        assertTrue(BlockSafetyPolicy.isUnbreakable(Blocks.BARRIER));
        assertFalse(BlockSafetyPolicy.isAllowedFillBlock(Blocks.BEDROCK));
        assertFalse(BlockSafetyPolicy.isAllowedFillBlock(Blocks.BARRIER));
        assertFalse(BlockSafetyPolicy.isAllowedFillBlock(Blocks.COMMAND_BLOCK));
        assertFalse(BlockSafetyPolicy.isAllowedFillBlock(Blocks.TNT));
        assertFalse(BlockSafetyPolicy.isAllowedFillBlock(Blocks.SPAWNER));
        assertTrue(BlockSafetyPolicy.isAllowedFillBlock(Blocks.STONE));
        assertTrue(BlockSafetyPolicy.isAllowedFillBlock(Blocks.DIRT));
    }

    @Test
    void protectsBlockEntitiesFromBreak() {
        assertTrue(BlockSafetyPolicy.isProtectedFromBreak(Blocks.CHEST.getDefaultState()));
        assertTrue(BlockSafetyPolicy.isProtectedFromBreak(Blocks.BEDROCK.getDefaultState()));
        assertFalse(BlockSafetyPolicy.isProtectedFromBreak(Blocks.STONE.getDefaultState()));
    }

    @Test
    void protectsBlockEntitiesFromPlacementOverwrite() {
        assertTrue(BlockSafetyPolicy.isProtectedFromOverwrite(Blocks.CHEST.getDefaultState()));
        assertTrue(BlockSafetyPolicy.isProtectedFromOverwrite(Blocks.OAK_SIGN.getDefaultState()));
        assertTrue(BlockSafetyPolicy.isProtectedFromOverwrite(Blocks.BEDROCK.getDefaultState()));
        assertFalse(BlockSafetyPolicy.isProtectedFromOverwrite(Blocks.SHORT_GRASS.getDefaultState()));
        assertFalse(BlockSafetyPolicy.isProtectedFromOverwrite(Blocks.AIR.getDefaultState()));
    }
}
