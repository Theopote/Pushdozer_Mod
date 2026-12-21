package com.pushdozer.items.handlers;

import com.pushdozer.PushdozerMod;
import com.pushdozer.config.PushdozerConfig;
import com.pushdozer.operations.BlockOperation;
import com.pushdozer.operations.UndoAction;
import com.pushdozer.operations.VegetationOperation;
import com.pushdozer.shapes.GeometryShape;
import com.pushdozer.util.OperationPermissions;
import com.pushdozer.util.ShapeUtil;
import com.pushdozer.util.TerrainOperationFeedback;

import net.minecraft.block.*;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.BoneMealItem;
import net.minecraft.item.ItemStack;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 骨粉模式处理器
 * 在指定区域使用骨粉促进植物生长
 */
public class BoneMealHandler implements TerrainToolHandler {
    private static final int POSITIONS_PER_TICK = 48;

    /** Compact snapshot for grass / crops / moss (PD-21). */
    private static final int SMALL_SCAN_HORIZONTAL = 2;
    private static final int SMALL_SCAN_UP = 2;
    private static final int SMALL_SCAN_DOWN = 1;

    /** Expanded snapshot only for tree/fungus growth that can sprawl (PD-21). */
    private static final int TREE_SCAN_HORIZONTAL = 6;
    private static final int TREE_SCAN_UP = 24;
    private static final int TREE_SCAN_DOWN = 2;

    public BoneMealHandler() {
    }

    /**
     * 处理骨粉操作
     */
    public void handleBoneMeal(PlayerEntity player, World world, PushdozerConfig config) {
        if (world.isClient() || !(world instanceof ServerWorld serverWorld)) {
            return;
        }

        if (!OperationPermissions.checkForTerrainOperation(player, world, config)) {
            return;
        }

        BlockPos basePos = ShapeUtil.getTargetBlockPos(player, config);
        GeometryShape shape = ShapeUtil.createShape(player, config, basePos);

        if (shape == null) {
            return;
        }

        // One fertilizable surface cell per XZ column inside the brush (PD-21).
        List<BlockPos> targetPositions = collectBoneMealTargets(serverWorld, shape).stream()
            .filter(pos -> OperationPermissions.canModifyAt(player, world, pos))
            .toList();
        if (targetPositions.isEmpty()) {
            return;
        }

        Set<BlockPos> lockPositions = collectLockPositions(serverWorld, targetPositions);
        var operation = VegetationOperation.tryBegin(serverWorld, lockPositions);
        if (operation.isEmpty()) {
            TerrainOperationFeedback.notifyRegionBusy(player);
            return;
        }

        Map<BlockPos, BlockOperation.BlockChange> changes = new LinkedHashMap<>();
        scheduleBoneMeal(serverWorld, player, operation.get(), targetPositions, 0, changes);
    }

    private void scheduleBoneMeal(ServerWorld world, PlayerEntity player, VegetationOperation operation,
                                  List<BlockPos> targetPositions, int startIndex,
                                  Map<BlockPos, BlockOperation.BlockChange> changes) {
        int endIndex = Math.min(startIndex + POSITIONS_PER_TICK, targetPositions.size());
        int totalBoneMealUsed = 0;

        for (int i = startIndex; i < endIndex; i++) {
            totalBoneMealUsed += applyBoneMealAt(world, targetPositions.get(i), changes);
        }

        if (totalBoneMealUsed > 0) {
            PushdozerMod.LOGGER.debug("本 tick 骨粉处理 {} 个位置，累计变化 {} 个方块",
                endIndex - startIndex, changes.size());
        }

        if (endIndex >= targetPositions.size()) {
            finishBoneMeal(world, player, operation, changes);
            return;
        }

        operation.scheduleNextBatch(() ->
            scheduleBoneMeal(world, player, operation, targetPositions, endIndex, changes)
        );
    }

    private void finishBoneMeal(ServerWorld world, PlayerEntity player, VegetationOperation operation,
                                Map<BlockPos, BlockOperation.BlockChange> changes) {
        try {
            if (!changes.isEmpty()) {
                List<BlockPos> affectedPositions = new ArrayList<>(changes.size());
                List<BlockState> originalStates = new ArrayList<>(changes.size());
                List<BlockState> newStates = new ArrayList<>(changes.size());

                for (BlockOperation.BlockChange change : changes.values()) {
                    affectedPositions.add(change.pos());
                    originalStates.add(change.before());
                    newStates.add(change.after());
                }

                UndoAction undoAction = new UndoAction(
                    UndoAction.ActionType.BONE_MEAL,
                    world.getRegistryKey(),
                    affectedPositions,
                    originalStates,
                    newStates
                );
                PushdozerMod.pushUndoAction(player, undoAction);
                TerrainOperationFeedback.notifyOperationComplete(player,
                    "pushdozer.message.blocks_changed", affectedPositions.size());
                PushdozerMod.LOGGER.info("骨粉操作完成，检测到 {} 个方块变化", affectedPositions.size());
            }
        } finally {
            operation.release();
        }
    }

    private int applyBoneMealAt(World world, BlockPos pos, Map<BlockPos, BlockOperation.BlockChange> changes) {
        BlockState targetState = world.getBlockState(pos);
        Set<BlockPos> positionsToCheck = getPositionsToCheck(pos, targetState);
        Map<BlockPos, BlockState> statesBefore = new HashMap<>();

        for (BlockPos checkPos : positionsToCheck) {
            statesBefore.put(checkPos, world.getBlockState(checkPos));
        }

        ItemStack boneMealStack = new ItemStack(net.minecraft.item.Items.BONE_MEAL);
        boolean boneMealUsed = false;
        int maxAttempts = 3;
        int uses = 0;

        for (int attempt = 0; attempt < maxAttempts; attempt++) {
            if (BoneMealItem.useOnFertilizable(boneMealStack, world, pos)) {
                boneMealUsed = true;
                uses++;
                recordChanges(positionsToCheck, statesBefore, world, changes);
            }
        }

        if (!boneMealUsed) {
            recordChanges(positionsToCheck, statesBefore, world, changes);
        }

        return uses;
    }

    public static void recordChanges(Set<BlockPos> positionsToCheck, Map<BlockPos, BlockState> statesBefore,
                                     World world, Map<BlockPos, BlockOperation.BlockChange> changes) {
        for (BlockPos checkPos : positionsToCheck) {
            BlockState stateAfter = world.getBlockState(checkPos);
            BlockState stateBefore = statesBefore.get(checkPos);

            if (stateBefore == null || stateBefore.equals(stateAfter)) {
                continue;
            }

            BlockOperation.BlockChange existing = changes.get(checkPos);
            if (existing == null) {
                changes.put(checkPos, new BlockOperation.BlockChange(checkPos, stateBefore, stateAfter));
            } else {
                changes.put(checkPos, new BlockOperation.BlockChange(checkPos, existing.before(), stateAfter));
            }
        }
    }

    /**
     * Collect fertilizable targets: one per XZ column, preferring the highest fertilizable block in-band (PD-21).
     */
    static List<BlockPos> collectBoneMealTargets(World world, GeometryShape shape) {
        BlockPos center = shape.getCenter();
        int minY = shape.getMinY(center);
        int maxY = shape.getMaxY(center);
        Map<Long, BlockPos> bestByColumn = new LinkedHashMap<>();

        for (BlockPos pos : shape.getBlockPositions()) {
            if (!isBoneMealTarget(world, pos)) {
                continue;
            }
            long key = BlockPos.asLong(pos.getX(), 0, pos.getZ());
            BlockPos existing = bestByColumn.get(key);
            if (existing == null || pos.getY() > existing.getY()) {
                // Prefer exposed surface cells inside the brush band.
                if (pos.getY() >= minY && pos.getY() <= maxY) {
                    bestByColumn.put(key, pos.toImmutable());
                }
            }
        }
        return new ArrayList<>(bestByColumn.values());
    }

    public static Set<BlockPos> collectLockPositions(List<BlockPos> targetPositions) {
        return collectLockPositions(null, targetPositions);
    }

    public static Set<BlockPos> collectLockPositions(World world, List<BlockPos> targetPositions) {
        Set<BlockPos> lockPositions = new HashSet<>();
        for (BlockPos pos : targetPositions) {
            BlockState state = world != null ? world.getBlockState(pos) : null;
            lockPositions.addAll(getPositionsToCheck(pos, state));
        }
        return lockPositions;
    }

    /**
     * Snapshot / lock volume graded by target type (PD-21).
     */
    static Set<BlockPos> getPositionsToCheck(BlockPos groundPos) {
        return getPositionsToCheck(groundPos, null);
    }

    static Set<BlockPos> getPositionsToCheck(BlockPos groundPos, BlockState targetState) {
        ScanExtent extent = resolveScanExtent(targetState);
        Set<BlockPos> positions = new HashSet<>();
        BlockPos min = groundPos.add(-extent.horizontal, -extent.down, -extent.horizontal);
        BlockPos max = groundPos.add(extent.horizontal, extent.up, extent.horizontal);
        for (BlockPos pos : BlockPos.iterate(min, max)) {
            positions.add(pos.toImmutable());
        }
        return positions;
    }

    private static ScanExtent resolveScanExtent(BlockState targetState) {
        if (targetState != null && needsTreeSizedSnapshot(targetState.getBlock())) {
            return new ScanExtent(TREE_SCAN_HORIZONTAL, TREE_SCAN_UP, TREE_SCAN_DOWN);
        }
        return new ScanExtent(SMALL_SCAN_HORIZONTAL, SMALL_SCAN_UP, SMALL_SCAN_DOWN);
    }

    private static boolean needsTreeSizedSnapshot(Block block) {
        return block instanceof SaplingBlock
            || block instanceof FungusBlock
            || block instanceof PropaguleBlock
            || block == Blocks.CRIMSON_FUNGUS
            || block == Blocks.WARPED_FUNGUS
            || block == Blocks.MANGROVE_PROPAGULE;
    }

    /**
     * Only fertilizable blocks that the game itself accepts right now — no bare dirt/sand (PD-21).
     */
    static boolean isBoneMealTarget(World world, BlockPos pos) {
        BlockState state = world.getBlockState(pos);
        Block block = state.getBlock();
        if (!(block instanceof Fertilizable fertilizable)) {
            return false;
        }
        return fertilizable.isFertilizable(world, pos, state);
    }

    private record ScanExtent(int horizontal, int up, int down) {
    }
}
