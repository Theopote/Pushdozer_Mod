package com.pushdozer.items.handlers;

import com.pushdozer.PushdozerMod;
import com.pushdozer.config.PushdozerConfig;
import com.pushdozer.network.NetworkManager;
import com.pushdozer.operations.AppliedChangeResult;
import com.pushdozer.operations.BlockOperation;
import com.pushdozer.operations.UndoAction;
import com.pushdozer.shapes.GeometryShape;
import com.pushdozer.util.OperationPermissions;
import com.pushdozer.util.ShapeUtil;
import com.pushdozer.util.TerrainOperationFeedback;
import com.pushdozer.util.WorldBounds;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.fluid.Fluids;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.property.Properties;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;

/**
 * Handler for Fluid Fill / Drain mode.
 * - FILL: Fills air and replaceable blocks inside the brush at or below the target fluid surface Y
 *   with water or lava (and waterlogs waterloggable blocks for water).
 * - DRAIN: Removes water (including waterlogged blocks and bubble columns) or lava inside the brush.
 */
public class FluidFillHandler implements TerrainToolHandler {
    private static final Logger LOGGER = LoggerFactory.getLogger("pushdozer");

    @Override
    public void handleFluidFill(PlayerEntity player, World world, PushdozerConfig config) {
        if (world.isClient() || !(world instanceof ServerWorld serverWorld)) {
            return;
        }
        if (!OperationPermissions.checkForTerrainOperation(player, world, config)) {
            return;
        }

        BlockPos basePos = ShapeUtil.getTargetBlockPos(player, config);
        BlockPos rawAimPos = ShapeUtil.getRawTargetBlockPos(player, config);
        GeometryShape shape = ShapeUtil.createShape(player, config, basePos);
        if (shape == null) {
            LOGGER.error("Failed to create brush shape for fluid operation");
            return;
        }

        PushdozerConfig.FluidOperation operation = config.getFluid().getOperation();
        PushdozerConfig.FluidType fluidType = config.getFluid().getFluidType();
        int surfaceY = resolveSurfaceY(player, config, rawAimPos != null ? rawAimPos : basePos);

        List<BlockPos> positions = new ArrayList<>();
        List<BlockState> newStates = new ArrayList<>();

        for (BlockPos rawPos : shape.getBlockPositions()) {
            BlockPos pos = rawPos.toImmutable();
            if (!WorldBounds.isLoadedBuildablePos(serverWorld, pos)) {
                continue;
            }
            if (!OperationPermissions.canModifyAt(player, world, pos)) {
                continue;
            }
            BlockState current = serverWorld.getBlockState(pos);
            BlockState target = computeTargetState(current, pos.getY(), surfaceY, operation, fluidType);
            if (target != null && !target.equals(current)) {
                positions.add(pos);
                newStates.add(target);
            }
        }

        if (positions.isEmpty()) {
            return;
        }

        boolean isDrain = operation == PushdozerConfig.FluidOperation.DRAIN;
        if (!BlockOperation.applyPlacementChanges(serverWorld, positions, newStates, applied ->
            onFluidApplied(player, serverWorld, applied, isDrain)
        )) {
            TerrainOperationFeedback.notifyRegionBusy(player);
        }
    }

    static int resolveSurfaceY(PlayerEntity player, PushdozerConfig config, BlockPos basePos) {
        return switch (config.getEffectiveHeightMode()) {
            case LOCKED_ONCE, CUSTOM -> config.getLockedHeight();
            case FOLLOW_PLAYER -> player != null ? player.getBlockY() - 1 : basePos.getY();
            case NO_LIMIT -> basePos.getY();
        };
    }

    static BlockState computeTargetState(BlockState current,
                                         int blockY,
                                         int surfaceY,
                                         PushdozerConfig.FluidOperation operation,
                                         PushdozerConfig.FluidType fluidType) {
        if (operation == PushdozerConfig.FluidOperation.FILL) {
            if (blockY > surfaceY) {
                return null;
            }
            BlockState targetFluid = (fluidType == PushdozerConfig.FluidType.LAVA)
                ? Blocks.LAVA.getDefaultState()
                : Blocks.WATER.getDefaultState();

            if (current.equals(targetFluid)) {
                return null;
            }
            if (fluidType == PushdozerConfig.FluidType.WATER
                    && current.contains(Properties.WATERLOGGED)
                    && !current.get(Properties.WATERLOGGED)) {
                return current.with(Properties.WATERLOGGED, true);
            }
            if (current.isAir() || current.isReplaceable()) {
                return targetFluid;
            }
            return null;
        }

        // DRAIN
        if (fluidType == PushdozerConfig.FluidType.WATER) {
            if (current.isOf(Blocks.WATER) || current.isOf(Blocks.BUBBLE_COLUMN)) {
                return Blocks.AIR.getDefaultState();
            }
            if (current.contains(Properties.WATERLOGGED) && current.get(Properties.WATERLOGGED)) {
                return current.with(Properties.WATERLOGGED, false);
            }
            // Also clear inherently submerged aquatic blocks without WATERLOGGED (seagrass, kelp, etc.)
            if (!current.contains(Properties.WATERLOGGED)
                    && (current.getFluidState().isOf(Fluids.WATER) || current.getFluidState().isOf(Fluids.FLOWING_WATER))) {
                return Blocks.AIR.getDefaultState();
            }
            return null;
        }

        if (current.isOf(Blocks.LAVA)) {
            return Blocks.AIR.getDefaultState();
        }
        return null;
    }

    private void onFluidApplied(PlayerEntity player, ServerWorld world, AppliedChangeResult applied, boolean isDrain) {
        if (applied.isEmpty()) {
            return;
        }
        UndoAction undoAction = new UndoAction(
            UndoAction.ActionType.FLUID_FILL,
            world.getRegistryKey(),
            applied.positions(),
            applied.originalStates(),
            applied.appliedStates()
        );
        PushdozerMod.pushUndoAction(player, undoAction);
        NetworkManager.broadcastTerrainOperation(
            world,
            isDrain ? "FLUID_DRAIN" : "FLUID_FILL",
            applied.positions(),
            applied.appliedStates()
        );
        String msgKey = isDrain ? "pushdozer.message.fluid_drain_complete" : "pushdozer.message.fluid_fill_complete";
        player.sendMessage(Text.translatable(msgKey, applied.positions().size()), true);
    }
}
