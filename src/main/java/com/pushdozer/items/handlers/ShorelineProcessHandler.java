package com.pushdozer.items.handlers;

import com.pushdozer.PushdozerMod;
import com.pushdozer.config.PushdozerConfig;
import com.pushdozer.config.domain.ShorelineConfig;
import com.pushdozer.items.handlers.shoreline.ShorelineBlockGenerator;
import com.pushdozer.items.handlers.shoreline.ShorelineEdgeFinder;
import com.pushdozer.items.handlers.shoreline.ShorelineTransitionPlanner;
import com.pushdozer.items.handlers.shoreline.ShorelineVegetationPlanner;
import com.pushdozer.items.handlers.shoreline.model.ShorelineResult;
import com.pushdozer.items.handlers.shoreline.model.ShorelineTransition;
import com.pushdozer.items.handlers.shoreline.model.VegetationPlacement;
import com.pushdozer.operations.AppliedChangeResult;
import com.pushdozer.operations.BlockOperation;
import com.pushdozer.operations.UndoAction;
import com.pushdozer.shapes.GeometryShape;
import com.pushdozer.util.OperationPermissions;
import com.pushdozer.util.ShapeUtil;
import com.pushdozer.util.TerrainOperationFeedback;
import net.minecraft.block.BlockState;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * 水岸材质过渡处理器：从水体边缘向内陆按水平距离混合地表材质，可选种植植被。
 * 不调整地形高程或岸坡形态。
 */
public class ShorelineProcessHandler implements TerrainToolHandler {
    private static final int DEFAULT_SHORELINE_WIDTH = 5;
    private static final float DEFAULT_VEGETATION_DENSITY = 0.3f;

    public ShorelineProcessHandler() {
    }

    private static void validateConfig(PushdozerConfig config) {
        config.getShoreline().normalize();

        if (config.getShorelineWidth() < 1) {
            PushdozerMod.LOGGER.warn("Invalid shoreline width {}, resetting to default ({})",
                config.getShorelineWidth(), DEFAULT_SHORELINE_WIDTH);
            config.setShorelineWidth(DEFAULT_SHORELINE_WIDTH);
        }

        if (config.getVegetationDensity() < 0.0f || config.getVegetationDensity() > 1.0f) {
            PushdozerMod.LOGGER.warn("Invalid vegetation density {}, resetting to default ({})",
                config.getVegetationDensity(), DEFAULT_VEGETATION_DENSITY);
            config.setVegetationDensity(DEFAULT_VEGETATION_DENSITY);
        }

        if (config.getShorelineWidth() > ShorelineConfig.MAX_SHORELINE_WIDTH) {
            PushdozerMod.LOGGER.warn("Shoreline width {} is too large, capping at {}",
                config.getShorelineWidth(), ShorelineConfig.MAX_SHORELINE_WIDTH);
            config.setShorelineWidth(ShorelineConfig.MAX_SHORELINE_WIDTH);
        }
    }

    private static boolean validateParameters(PlayerEntity player, World world) {
        if (player == null) {
            PushdozerMod.LOGGER.warn("Invalid parameters for shoreline processing: player is null");
            return false;
        }
        return true;
    }

    private static GeometryShape getProcessingShape(PlayerEntity player, PushdozerConfig config) {
        BlockPos basePos = ShapeUtil.getTargetBlockPos(player, config);
        GeometryShape shape = ShapeUtil.createShape(player, config, basePos);

        if (shape == null) {
            PushdozerMod.LOGGER.debug("No valid shape created for shoreline processing");
            return null;
        }
        return shape;
    }

    public void handleShorelineProcess(PlayerEntity player, World world, PushdozerConfig config) {
        validateConfig(config);

        if (world.isClient()) {
            return;
        }

        if (!OperationPermissions.checkForTerrainOperation(player, world, config)) {
            return;
        }

        if (!validateParameters(player, world)) {
            return;
        }

        BlockPos brushCenter = ShapeUtil.getTargetBlockPos(player, config);
        GeometryShape shape = getProcessingShape(player, config);
        if (shape == null) {
            return;
        }

        ShorelineBlockGenerator blockGenerator = new ShorelineBlockGenerator(config);
        ShorelineEdgeFinder edgeFinder = new ShorelineEdgeFinder(config);
        ShorelineTransitionPlanner transitionPlanner = new ShorelineTransitionPlanner(config, blockGenerator, edgeFinder);
        ShorelineVegetationPlanner vegetationPlanner = new ShorelineVegetationPlanner(config, edgeFinder, transitionPlanner);

        Set<BlockPos> waterBlocks = edgeFinder.collectWaterBlocks(world, shape);
        if (waterBlocks.isEmpty()) {
            return;
        }

        Set<BlockPos> shorelineEdges = edgeFinder.findEdges(world, shape);
        if (shorelineEdges.isEmpty()) {
            return;
        }

        transitionPlanner.beginOperation(player);
        Map<BlockPos, ShorelineTransition> transitions = transitionPlanner.computeShorelineTransitions(
            world, shape, brushCenter, waterBlocks);
        ShorelineResult result = transitionPlanner.collectApplyableTransitions(world, player, transitions, vegetationPlanner);
        if (result.affectedPositions.isEmpty()) {
            return;
        }

        if (!(world instanceof ServerWorld serverWorld)) {
            return;
        }

        Optional<BlockOperation.TerrainOperationToken> operationToken =
            BlockOperation.beginTerrainOperation(serverWorld, result.affectedPositions);
        if (operationToken.isEmpty()) {
            TerrainOperationFeedback.notifyRegionBusy(player);
            return;
        }

        BlockOperation.TerrainOperationToken token = operationToken.get();
        final AppliedChangeResult[] accumulated = {AppliedChangeResult.empty()};

        boolean distanceTruncated = transitionPlanner.wasDistanceTruncated();

        BlockOperation.applyTerrainPhase(token, result.affectedPositions, result.newStates, phase1 -> {
            accumulated[0] = accumulated[0].mergedWith(phase1);

            List<VegetationPlacement> vegetationPlacements =
                vegetationPlanner.collectVegetationPositions(world, result.vegetationPositions);
            List<BlockPos> vegetationPositions = new ArrayList<>();
            List<BlockState> vegetationOriginal = new ArrayList<>();
            List<BlockState> vegetationNew = new ArrayList<>();
            int vegetationCount = vegetationPlanner.planVegetation(
                world, vegetationPlacements, vegetationPositions, vegetationOriginal, vegetationNew, player
            );
            boolean vegetationTruncated = vegetationPlanner.wasVegetationTruncated();

            Runnable finish = () -> createUndoActionAndNotifyPlayer(
                player, serverWorld, result, vegetationCount, accumulated[0], distanceTruncated, vegetationTruncated);

            if (vegetationPositions.isEmpty()) {
                try {
                    finish.run();
                } finally {
                    BlockOperation.releaseTerrainOperation(token);
                }
                return;
            }

            if (!BlockOperation.extendTerrainOperation(token, vegetationPositions)) {
                TerrainOperationFeedback.notifyRegionBusy(player);
                try {
                    finish.run();
                } finally {
                    BlockOperation.releaseTerrainOperation(token);
                }
                return;
            }

            BlockOperation.applyTerrainPhase(token, vegetationPositions, vegetationNew, phase2 -> {
                accumulated[0] = accumulated[0].mergedWith(phase2);
                try {
                    finish.run();
                } finally {
                    BlockOperation.releaseTerrainOperation(token);
                }
            });
        });
    }

    private void createUndoActionAndNotifyPlayer(PlayerEntity player, ServerWorld world, ShorelineResult result,
                                                   int vegetationCount, AppliedChangeResult applied,
                                                   boolean distanceTruncated, boolean vegetationTruncated) {
        if (!applied.isEmpty()) {
            UndoAction undoAction = new UndoAction(
                UndoAction.ActionType.PLACE,
                world.getRegistryKey(),
                applied.positions(),
                applied.originalStates(),
                applied.appliedStates()
            );
            PushdozerMod.pushUndoAction(player, undoAction);
        }

        int changed = applied.positions().size();
        if (changed > 0) {
            if (vegetationCount > 0) {
                TerrainOperationFeedback.notifyOperationComplete(player,
                    "pushdozer.message.shoreline_process_complete_with_vegetation", changed, vegetationCount);
            } else {
                TerrainOperationFeedback.notifyOperationComplete(player,
                    "pushdozer.message.shoreline_process_complete", changed);
            }
        }
        TerrainOperationFeedback.notifyShorelineTruncated(player, distanceTruncated, vegetationTruncated);
    }
}
