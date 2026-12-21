package com.pushdozer.items.handlers;

import com.pushdozer.PushdozerTestBase;
import com.pushdozer.config.PushdozerConfig;
import com.pushdozer.operations.UndoAction;
import com.pushdozer.operations.UndoRedoManager;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.fluid.Fluids;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FluidFillHandlerTest extends PushdozerTestBase {

    @Test
    void resolveSurfaceY_respectsCustomAndNoLimitHeightModes() {
        PushdozerConfig config = new PushdozerConfig();
        BlockPos aimPos = new BlockPos(10, 72, 10);

        config.setHeightMode(PushdozerConfig.HeightMode.NO_LIMIT);
        config.setLockedOnceMode(false);
        assertEquals(72, FluidFillHandler.resolveSurfaceY(null, config, aimPos));

        config.setHeightMode(PushdozerConfig.HeightMode.CUSTOM);
        config.setLockedHeight(62);
        assertEquals(62, FluidFillHandler.resolveSurfaceY(null, config, aimPos));
    }

    @Test
    void computeTargetState_fillsAirAtOrBelowSurfaceAndSkipsAbove() {
        BlockState air = Blocks.AIR.getDefaultState();
        BlockState stone = Blocks.STONE.getDefaultState();

        assertEquals(
            Blocks.WATER.getDefaultState(),
            FluidFillHandler.computeTargetState(air, 62, 62, PushdozerConfig.FluidOperation.FILL, PushdozerConfig.FluidType.WATER)
        );
        assertNull(
            FluidFillHandler.computeTargetState(air, 63, 62, PushdozerConfig.FluidOperation.FILL, PushdozerConfig.FluidType.WATER)
        );
        assertNull(
            FluidFillHandler.computeTargetState(stone, 60, 62, PushdozerConfig.FluidOperation.FILL, PushdozerConfig.FluidType.WATER)
        );
        assertEquals(
            Blocks.LAVA.getDefaultState(),
            FluidFillHandler.computeTargetState(air, 50, 62, PushdozerConfig.FluidOperation.FILL, PushdozerConfig.FluidType.LAVA)
        );
    }

    @Test
    void computeTargetState_drainsOnlyMatchingFluid() {
        BlockState water = Blocks.WATER.getDefaultState();
        BlockState lava = Blocks.LAVA.getDefaultState();

        assertEquals(
            Blocks.AIR.getDefaultState(),
            FluidFillHandler.computeTargetState(water, 60, 62, PushdozerConfig.FluidOperation.DRAIN, PushdozerConfig.FluidType.WATER)
        );
        assertNull(
            FluidFillHandler.computeTargetState(lava, 60, 62, PushdozerConfig.FluidOperation.DRAIN, PushdozerConfig.FluidType.WATER)
        );
        assertEquals(
            Blocks.AIR.getDefaultState(),
            FluidFillHandler.computeTargetState(lava, 60, 62, PushdozerConfig.FluidOperation.DRAIN, PushdozerConfig.FluidType.LAVA)
        );
    }

    @Test
    void computeTargetState_drainsSubmergedAquaticPlantsWithoutWaterloggedProperty() {
        assertEquals(
            Blocks.AIR.getDefaultState(),
            FluidFillHandler.computeTargetState(
                Blocks.SEAGRASS.getDefaultState(), 60, 62,
                PushdozerConfig.FluidOperation.DRAIN, PushdozerConfig.FluidType.WATER)
        );
        assertEquals(
            Blocks.AIR.getDefaultState(),
            FluidFillHandler.computeTargetState(
                Blocks.KELP_PLANT.getDefaultState(), 60, 62,
                PushdozerConfig.FluidOperation.DRAIN, PushdozerConfig.FluidType.WATER)
        );
    }

    @Test
    void undoCompatibility_allowsFlowingFluidBackfillOnFluidDrainUndo() {
        BlockState air = Blocks.AIR.getDefaultState();
        BlockState flowingWater = Fluids.FLOWING_WATER.getFlowing(4, false).getBlockState();
        BlockState stillWater = Blocks.WATER.getDefaultState();

        assertTrue(UndoRedoManager.isUndoStateCompatible(UndoAction.ActionType.FLUID_FILL, air, flowingWater));
        assertFalse(UndoRedoManager.isUndoStateCompatible(UndoAction.ActionType.FLUID_FILL, air, stillWater));
        assertFalse(UndoRedoManager.isUndoStateCompatible(UndoAction.ActionType.BREAK, air, flowingWater));
    }
}
