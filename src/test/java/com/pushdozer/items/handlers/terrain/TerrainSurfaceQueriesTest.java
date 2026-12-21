package com.pushdozer.items.handlers.terrain;

import com.pushdozer.PushdozerTestBase;
import net.minecraft.block.Blocks;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.registry.tag.TagKey;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

class TerrainSurfaceQueriesTest extends PushdozerTestBase {

    @Test
    void findGroundInYBand_doesNotClimbAboveMaxY() {
        World world = mockColumnWorld();
        // Continuous solid pillar 55..80 (buried brush would otherwise climb to world surface).
        when(world.getBlockState(any())).thenAnswer(inv -> {
            BlockPos pos = inv.getArgument(0);
            int y = pos.getY();
            if (y >= 55 && y <= 80) {
                return solidState();
            }
            return airState();
        });
        when(world.isAir(any())).thenAnswer(inv -> {
            BlockPos pos = inv.getArgument(0);
            int y = pos.getY();
            return y < 55 || y > 80;
        });
        when(world.getHeight()).thenReturn(320);

        BlockPos inBand = TerrainSurfaceQueries.findGroundInYBand(world, 0, 0, 50, 60);
        assertEquals(60, inBand.getY());

        BlockPos climbed = TerrainSurfaceQueries.findGroundBlock(world, new BlockPos(0, 55, 0));
        assertEquals(80, climbed.getY());
    }

    @Test
    void findGroundInYBand_returnsNullWhenSurfaceOutsideBand() {
        World world = mockColumnWorld();
        when(world.getBlockState(any())).thenAnswer(inv -> {
            BlockPos pos = inv.getArgument(0);
            return pos.getY() == 40 ? solidState() : airState();
        });

        assertNull(TerrainSurfaceQueries.findGroundInYBand(world, 0, 0, 50, 60));
    }

    private static World mockColumnWorld() {
        World world = Mockito.mock(World.class);
        when(world.getBottomY()).thenReturn(-64);
        when(world.getFluidState(any())).thenReturn(net.minecraft.fluid.Fluids.EMPTY.getDefaultState());
        return world;
    }

    private static BlockState airState() {
        BlockState state = Mockito.mock(BlockState.class);
        when(state.isAir()).thenReturn(true);
        when(state.isIn(any(TagKey.class))).thenReturn(false);
        when(state.getFluidState()).thenReturn(net.minecraft.fluid.Fluids.EMPTY.getDefaultState());
        return state;
    }

    private static BlockState solidState() {
        BlockState state = Mockito.mock(BlockState.class);
        when(state.isAir()).thenReturn(false);
        when(state.isIn(any(TagKey.class))).thenReturn(false);
        when(state.getBlock()).thenReturn(Blocks.STONE);
        when(state.isOf(Blocks.SHORT_GRASS)).thenReturn(false);
        when(state.isOf(Blocks.TALL_GRASS)).thenReturn(false);
        when(state.isOf(Blocks.FERN)).thenReturn(false);
        when(state.isOf(Blocks.LARGE_FERN)).thenReturn(false);
        when(state.getFluidState()).thenReturn(net.minecraft.fluid.Fluids.EMPTY.getDefaultState());
        return state;
    }
}
