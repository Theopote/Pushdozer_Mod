package com.pushdozer.items.handlers;

import com.pushdozer.PushdozerTestBase;
import com.pushdozer.util.HeightConstraints;
import com.pushdozer.util.TerrainBlockSelector;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.world.World;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

class PlacementHandlerTest extends PushdozerTestBase {

    @Test
    void intersectsPlayer_detectsBoundingBoxOverlap() {
        PlayerEntity player = Mockito.mock(PlayerEntity.class);
        when(player.getBoundingBox()).thenReturn(new Box(1.0, 64.0, 1.0, 2.0, 65.0, 2.0));

        assertTrue(PlacementHandler.intersectsPlayer(player, new BlockPos(1, 64, 1)));
        assertFalse(PlacementHandler.intersectsPlayer(player, new BlockPos(5, 64, 5)));
    }

    @Test
    void isAllowedBlock_allowsReplaceableNonSolidBlocks() {
        PlacementHandler handler = new PlacementHandler();
        World world = Mockito.mock(World.class);
        BlockState air = Blocks.AIR.getDefaultState();
        BlockPos pos = new BlockPos(0, 64, 0);
        when(world.getBlockState(any())).thenReturn(air);

        assertTrue(handler.isAllowedBlock(air, world, pos));
    }

    @Test
    void isAllowedBlock_rejectsBlockEntityTargets() {
        PlacementHandler handler = new PlacementHandler();
        World world = Mockito.mock(World.class);
        BlockPos pos = new BlockPos(0, 64, 0);
        BlockState sign = Mockito.mock(BlockState.class);
        when(sign.isAir()).thenReturn(false);
        when(sign.hasBlockEntity()).thenReturn(true);
        when(sign.getBlock()).thenReturn(Blocks.OAK_SIGN);
        when(sign.getCollisionShape(any(), any())).thenReturn(net.minecraft.util.shape.VoxelShapes.empty());

        assertFalse(handler.isAllowedBlock(sign, world, pos));
    }

    @Test
    void columnFillMaterials_dirtGroundUsesGrassTopAndDirtFiller() {
        World world = Mockito.mock(World.class);
        BlockPos ground = new BlockPos(0, 60, 0);
        BlockState grass = Mockito.mock(BlockState.class);
        when(grass.getBlock()).thenReturn(Blocks.GRASS_BLOCK);
        when(grass.isIn(net.minecraft.registry.tag.BlockTags.DIRT)).thenReturn(true);
        when(world.getBlockState(ground)).thenReturn(grass);

        TerrainBlockSelector.ColumnFillMaterials mats =
            TerrainBlockSelector.resolveColumnFillMaterials(world, ground, ground.up());
        assertEquals(Blocks.GRASS_BLOCK, mats.surface());
        assertEquals(Blocks.DIRT, mats.filler());
    }

    @Test
    void findSolidGroundBelow_respectsMaxDepth() {
        World world = Mockito.mock(World.class);
        when(world.getBottomY()).thenReturn(-64);
        BlockState air = Mockito.mock(BlockState.class);
        when(air.isAir()).thenReturn(true);
        when(air.getFluidState()).thenReturn(net.minecraft.fluid.Fluids.EMPTY.getDefaultState());
        when(world.getBlockState(any())).thenReturn(air);

        BlockPos start = new BlockPos(0, 100, 0);
        assertNull(TerrainBlockSelector.findSolidGroundBelow(start, world, 8));
    }

    @Test
    void heightConstraints_brushBandAndColumnPlane() {
        assertTrue(HeightConstraints.isYInsideBrushBand(64, 60, 70));
        assertFalse(HeightConstraints.isYInsideBrushBand(80, 60, 70));
    }
}
