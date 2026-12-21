package com.pushdozer.items.handlers.shoreline;

import com.pushdozer.PushdozerMod;
import com.pushdozer.config.PushdozerConfig;
import com.pushdozer.items.handlers.shoreline.model.ShorelineResult;
import com.pushdozer.items.handlers.shoreline.model.ShorelineTransition;
import com.pushdozer.shapes.GeometryShape;
import com.pushdozer.util.OperationPermissions;
import net.minecraft.block.BlockState;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.biome.Biome;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class ShorelineTransitionPlanner {
    private static final int VERTICAL_SCAN_PADDING = 2;

    private final PushdozerConfig config;
    private final ShorelineBlockGenerator blockGenerator;
    private final ShorelineEdgeFinder edgeFinder;
    private Integer playerHeightSnapshot;
    private boolean lastDistanceTruncated;

    public ShorelineTransitionPlanner(PushdozerConfig config, ShorelineBlockGenerator blockGenerator, ShorelineEdgeFinder edgeFinder) {
        this.config = config;
        this.blockGenerator = blockGenerator;
        this.edgeFinder = edgeFinder;
    }

    public void beginOperation(PlayerEntity player) {
        // Match FluidFill / lock-to-feet: FOLLOW uses player feet Y (blockY - 1), not eye/body Y (PD-20).
        playerHeightSnapshot = config.getEffectiveHeightMode() == PushdozerConfig.HeightMode.FOLLOW_PLAYER
            ? player.getBlockY() - 1
            : null;
        lastDistanceTruncated = false;
    }

    public boolean wasDistanceTruncated() {
        return lastDistanceTruncated;
    }

    public Map<BlockPos, ShorelineTransition> computeShorelineTransitions(
            World world,
            GeometryShape shape,
            BlockPos brushCenter,
            Set<BlockPos> waterBlocks) {
        int width = config.getShorelineWidth();
        Set<BlockPos> allowedColumns = ShorelineModifyBounds.allowedModifyColumns(shape);
        ShorelineHorizontalDistance.Result distanceResult =
            ShorelineHorizontalDistance.computeDetailed(waterBlocks, width);
        lastDistanceTruncated = distanceResult.truncated();
        Map<BlockPos, Integer> columnDistances = distanceResult.distances();

        int minY = shape.getMinY(brushCenter) - VERTICAL_SCAN_PADDING;
        int maxY = shape.getMaxY(brushCenter) + VERTICAL_SCAN_PADDING;

        Map<BlockPos, ShorelineTransition> transitions = new HashMap<>();
        Map<BlockPos, Biome> biomeCache = new HashMap<>();

        for (Map.Entry<BlockPos, Integer> entry : columnDistances.entrySet()) {
            BlockPos column = entry.getKey();
            int distance = entry.getValue();
            if (distance < 1 || distance > width) {
                continue;
            }
            if (!allowedColumns.contains(column)) {
                continue;
            }

            for (int y = minY; y <= maxY; y++) {
                BlockPos pos = new BlockPos(column.getX(), y, column.getZ());
                BlockState current = world.getBlockState(pos);
                if (!edgeFinder.isReplaceableLandBlock(world, pos, current)) {
                    continue;
                }

                Biome biome = biomeCache.computeIfAbsent(pos, p -> world.getBiome(p).value());
                BlockState newState = blockGenerator.generate(world, pos, distance, biome);
                if (newState != null) {
                    transitions.put(pos, ShorelineTransition.valid(pos, newState, distance));
                }
            }
        }

        return transitions;
    }

    public ShorelineResult collectApplyableTransitions(World world, PlayerEntity player,
                                                       Map<BlockPos, ShorelineTransition> transitions,
                                                       ShorelineVegetationPlanner vegetationPlanner) {
        List<BlockPos> affectedPositions = new ArrayList<>();
        List<BlockState> originalStates = new ArrayList<>();
        List<BlockState> newStates = new ArrayList<>();
        List<BlockPos> vegetationPositions = new ArrayList<>();
        int processedCount = 0;

        for (ShorelineTransition transition : transitions.values()) {
            if (transition.isValid() && isValidHeightForShorelineProcess(transition.pos, player)) {
                if (!edgeFinder.isChunkLoaded(world, transition.pos)) {
                    continue;
                }
                if (!OperationPermissions.canModifyAt(player, world, transition.pos)) {
                    continue;
                }

                BlockState originalState = world.getBlockState(transition.pos);
                affectedPositions.add(transition.pos);
                originalStates.add(originalState);
                newStates.add(transition.newState);
                processedCount++;

                if (vegetationPlanner.shouldPlantVegetation(world, transition.pos, transition.distance, player)) {
                    vegetationPositions.add(transition.pos);
                    PushdozerMod.LOGGER.debug("Added vegetation position at {} with distance {}",
                        transition.pos, transition.distance);
                }
            }
        }

        return new ShorelineResult(affectedPositions, originalStates, newStates, vegetationPositions, processedCount, 0);
    }

    public boolean isValidHeightForShorelineProcess(BlockPos pos, PlayerEntity player) {
        if (config.getEffectiveHeightMode() == PushdozerConfig.HeightMode.NO_LIMIT) {
            return true;
        }

        if (!config.isShorelineHeightAboveEnabled() && !config.isShorelineHeightBelowEnabled()) {
            return true;
        }

        int targetHeight = getTargetHeight(player);
        int posY = pos.getY();

        if (config.isShorelineHeightAboveEnabled()) {
            return posY >= targetHeight;
        }
        if (config.isShorelineHeightBelowEnabled()) {
            return posY <= targetHeight;
        }

        return true;
    }

    public int getTargetHeight(PlayerEntity player) {
        return switch (config.getEffectiveHeightMode()) {
            case FOLLOW_PLAYER -> playerHeightSnapshot != null ? playerHeightSnapshot : player.getBlockY() - 1;
            case LOCKED_ONCE, CUSTOM -> config.getLockedHeight();
            case NO_LIMIT -> player.getBlockY() - 1;
        };
    }
}
