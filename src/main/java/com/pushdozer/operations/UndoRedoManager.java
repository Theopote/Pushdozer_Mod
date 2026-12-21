package com.pushdozer.operations;

import com.pushdozer.network.UndoStatusPayload;
import com.pushdozer.util.ExceptionPolicy;
import com.pushdozer.util.OperationPermissions;
import com.pushdozer.util.TerrainOperationFeedback;
import com.pushdozer.util.WorldBounds;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.registry.RegistryKey;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;
import net.minecraft.block.BlockState;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.s2c.play.BlockUpdateS2CPacket;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Deque;
import java.util.ArrayDeque;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class UndoRedoManager {
    private static final Logger LOGGER = LoggerFactory.getLogger("pushdozer");
    private static final int MAX_UNDO_REDO_STEPS = 30;
    /** Soft cap: stop merging a stroke once it would exceed this many recorded blocks (PD-09). */
    static final int MAX_STROKE_MERGE_BLOCKS = 100_000;
    private final Map<StackKey, PlayerUndoRedoStacks> playerStacks = new ConcurrentHashMap<>();

    private final Map<UUID, Long> lastActionTime = new ConcurrentHashMap<>();
    private static final long ACTION_COOLDOWN_MS = 300;
    private static final long STROKE_IDLE_TIMEOUT_MS = 10_000;
    private static final long POST_STROKE_GRACE_MS = 600;
    private final Set<UUID> executingPlayers = ConcurrentHashMap.newKeySet();
    private final Map<UUID, StrokeSession> strokeSessions = new ConcurrentHashMap<>();

    private static final class StrokeSession {
        boolean active;
        boolean hasMergedBase;
        long endedAtMs;
        long lastActivityMs;
    }

    public void beginStroke(PlayerEntity player) {
        if (player == null) {
            return;
        }
        long now = System.currentTimeMillis();
        StrokeSession session = new StrokeSession();
        session.active = true;
        session.hasMergedBase = false;
        session.lastActivityMs = now;
        strokeSessions.put(player.getUuid(), session);
    }

    public void endStroke(PlayerEntity player) {
        if (player == null) {
            return;
        }
        StrokeSession session = strokeSessions.get(player.getUuid());
        if (session != null) {
            session.active = false;
            session.endedAtMs = System.currentTimeMillis();
        }
    }

    public void clearStroke(UUID playerId) {
        if (playerId != null) {
            strokeSessions.remove(playerId);
        }
    }

    /** Clears all undo/redo stacks and stroke state for a disconnected player. */
    public void clearPlayer(UUID playerId) {
        if (playerId == null) {
            return;
        }
        clearStroke(playerId);
        lastActionTime.remove(playerId);
        executingPlayers.remove(playerId);
        playerStacks.keySet().removeIf(key -> key.playerId().equals(playerId));
    }

    /** Drop stacks for one world (PD-09): avoids applying leftover undo after world unload. */
    public void clearWorld(RegistryKey<World> worldKey) {
        if (worldKey == null) {
            return;
        }
        playerStacks.keySet().removeIf(key -> key.worldKey().equals(worldKey));
    }

    /** Full reset on server stop so a reused JVM process cannot leak undo across sessions (PD-09). */
    public void clearAll() {
        playerStacks.clear();
        strokeSessions.clear();
        lastActionTime.clear();
        executingPlayers.clear();
    }

    private record StackKey(UUID playerId, RegistryKey<World> worldKey) {
    }

    private static class PlayerUndoRedoStacks {
        final Deque<UndoAction> undoStack = new ArrayDeque<>();
        final Deque<UndoAction> redoStack = new ArrayDeque<>();
    }

    public void pushUndoAction(PlayerEntity player, UndoAction action) {
        if (action == null || !action.isValid()) {
            LOGGER.warn("Rejected invalid undo action for player {}", player.getName().getString());
            return;
        }

        StackKey key = stackKey(player, action.getWorldKey());
        PlayerUndoRedoStacks stacks = playerStacks.computeIfAbsent(key, k -> new PlayerUndoRedoStacks());

        long now = System.currentTimeMillis();
        StrokeSession session = strokeSessions.get(player.getUuid());
        boolean withinActiveStroke = session != null && session.active && (now - session.lastActivityMs <= STROKE_IDLE_TIMEOUT_MS);
        boolean withinPostGrace = session != null && !session.active && session.hasMergedBase && (now - session.endedAtMs <= POST_STROKE_GRACE_MS);

        if ((withinActiveStroke || withinPostGrace)
                && session.hasMergedBase
                && !stacks.undoStack.isEmpty()
                && stacks.undoStack.peek().getWorldKey().equals(action.getWorldKey())
                && stacks.undoStack.peek().getPositions().size() + action.getPositions().size()
                    <= MAX_STROKE_MERGE_BLOCKS) {
            UndoAction top = stacks.undoStack.pop();
            UndoAction merged = UndoAction.merge(top, action);
            if (merged != null) {
                stacks.undoStack.push(merged);
            } else {
                stacks.undoStack.push(top);
                stacks.undoStack.push(action);
                if (stacks.undoStack.size() > MAX_UNDO_REDO_STEPS) {
                    stacks.undoStack.removeFirst();
                }
            }
            stacks.redoStack.clear();
            session.lastActivityMs = now;
            LOGGER.debug("Player {} merged stroke undo action in {}, stack size: {}",
                player.getName().getString(), action.getWorldKey().getValue(), stacks.undoStack.size());
            syncUndoStatus(player, stacks);
            return;
        }

        if (stacks.undoStack.size() >= MAX_UNDO_REDO_STEPS) {
            stacks.undoStack.removeFirst();
        }
        stacks.undoStack.push(action);
        stacks.redoStack.clear();
        if (withinActiveStroke) {
            session.hasMergedBase = true;
            session.lastActivityMs = now;
        } else if (session != null && !session.active && now - session.endedAtMs > POST_STROKE_GRACE_MS) {
            strokeSessions.remove(player.getUuid());
        }
        LOGGER.debug("Player {} added undo action in {}, type: {}, blocks: {}, stack size: {}",
            player.getName().getString(), action.getWorldKey().getValue(), action.getType(),
            action.getPositions().size(), stacks.undoStack.size());
        syncUndoStatus(player, stacks);
    }

    public void undoLastAction(PlayerEntity player, World world) {
        UUID playerId = player.getUuid();
        clearStroke(playerId);
        LOGGER.debug("Player {} attempting undo in {}", player.getName().getString(), world.getRegistryKey().getValue());

        if (isCoolingDownOrExecuting(playerId)) {
            TerrainOperationFeedback.notifyUndoRedoBusy(player);
            return;
        }

        StackKey key = stackKey(player, world);
        PlayerUndoRedoStacks stacks = playerStacks.get(key);
        if (stacks == null || stacks.undoStack.isEmpty()) {
            LOGGER.debug("Player {} has no undo entries for {}", player.getName().getString(), world.getRegistryKey().getValue());
            TerrainOperationFeedback.notifyEmptyUndoRedo(player, true);
            return;
        }

        markExecuting(playerId);
        UndoAction action = stacks.undoStack.pop();
        try {
            executeUndoRedoAction(action, player, world, true, success ->
                finishUndoRedo(player, playerId, stacks, action, true, success));
        } catch (RuntimeException e) {
            stacks.undoStack.push(action);
            releaseExecution(playerId);
            LOGGER.error("Player {} undo failed with exception", player.getName().getString(), e);
            throw e;
        }
    }

    public void redoLastAction(PlayerEntity player, World world) {
        UUID playerId = player.getUuid();
        clearStroke(playerId);
        if (isCoolingDownOrExecuting(playerId)) {
            TerrainOperationFeedback.notifyUndoRedoBusy(player);
            return;
        }

        StackKey key = stackKey(player, world);
        PlayerUndoRedoStacks stacks = playerStacks.get(key);
        if (stacks == null || stacks.redoStack.isEmpty()) {
            LOGGER.debug("Player {} has no redo entries for {}", player.getName().getString(), world.getRegistryKey().getValue());
            TerrainOperationFeedback.notifyEmptyUndoRedo(player, false);
            return;
        }

        markExecuting(playerId);
        UndoAction action = stacks.redoStack.pop();
        try {
            executeUndoRedoAction(action, player, world, false, success ->
                finishUndoRedo(player, playerId, stacks, action, false, success));
        } catch (RuntimeException e) {
            stacks.redoStack.push(action);
            releaseExecution(playerId);
            LOGGER.error("Player {} redo failed with exception", player.getName().getString(), e);
            throw e;
        }
    }

    private void finishUndoRedo(PlayerEntity player, UUID playerId, PlayerUndoRedoStacks stacks, UndoAction action,
                                boolean wasUndo, boolean success) {
        try {
            if (success) {
                if (wasUndo) {
                    stacks.redoStack.push(action);
                } else {
                    stacks.undoStack.push(action);
                }
            } else {
                if (wasUndo) {
                    stacks.undoStack.push(action);
                    LOGGER.warn("Undo failed; restored action to undo stack");
                } else {
                    stacks.redoStack.push(action);
                    LOGGER.warn("Redo failed; restored action to redo stack");
                }
            }
            syncUndoStatus(player, stacks);
        } finally {
            releaseExecution(playerId);
        }
    }

    private void syncUndoStatus(PlayerEntity player, PlayerUndoRedoStacks stacks) {
        if (!(player instanceof ServerPlayerEntity serverPlayer) || serverPlayer.networkHandler == null) {
            return;
        }
        try {
            if (ServerPlayNetworking.canSend(serverPlayer, UndoStatusPayload.ID)) {
                ServerPlayNetworking.send(serverPlayer, new UndoStatusPayload(
                    stacks.undoStack.size(),
                    stacks.redoStack.size(),
                    MAX_UNDO_REDO_STEPS
                ));
            }
        } catch (RuntimeException e) {
            LOGGER.debug("Skipped undo status sync: {}", e.getMessage());
        }
    }

    private void releaseExecution(UUID playerId) {
        updateCooldown(playerId);
        unmarkExecuting(playerId);
    }

    protected void executeUndoRedoAction(UndoAction action, PlayerEntity player, World world, boolean isUndo,
                                         java.util.function.Consumer<Boolean> onFinished) {
        if (!(world instanceof ServerWorld serverWorld)) {
            LOGGER.error("Action must be performed on the server side.");
            onFinished.accept(false);
            return;
        }
        if (action == null || player == null) {
            LOGGER.error("Invalid action or player.");
            onFinished.accept(false);
            return;
        }

        if (!action.isValid()) {
            LOGGER.error("Invalid action data.");
            onFinished.accept(false);
            return;
        }

        if (!action.matchesWorld(serverWorld)) {
            LOGGER.warn("Undo/redo action targets {} but player is in {}",
                action.getWorldKey().getValue(), serverWorld.getRegistryKey().getValue());
            onFinished.accept(false);
            return;
        }

        List<BlockPos> positions = action.getExecutionPositions();
        List<BlockState> originalStates = action.getExecutionOriginalStates();
        List<BlockState> newStates = action.getExecutionNewStates();

        LOGGER.debug("Starting {} operation, player: {}, affected blocks: {}",
            isUndo ? "undo" : "redo", player.getName().getString(), positions.size());

        UUID operationId = UUID.randomUUID();
        TerrainOperationScheduler scheduler = TerrainOperationScheduler.getInstance();
        if (!scheduler.tryAcquire(serverWorld, operationId, positions)) {
            LOGGER.warn("Undo/redo skipped due to chunk conflict");
            TerrainOperationFeedback.notifyUndoConflict(player);
            onFinished.accept(false);
            return;
        }

        ValidatedUndoTargets validated = validateUndoTargets(
            serverWorld, player, action.getType(), positions, originalStates, newStates, isUndo);
        if (validated.skippedUnavailable() > 0) {
            LOGGER.debug("Position validation skipped {} unavailable positions", validated.skippedUnavailable());
        }
        if (validated.skippedConflict() > 0) {
            LOGGER.debug("Skipped {} positions with conflicting block state during {}",
                validated.skippedConflict(), isUndo ? "undo" : "redo");
        }

        if (validated.positions().isEmpty()) {
            scheduler.release(serverWorld, operationId);
            TerrainOperationFeedback.notifyUndoConflict(player);
            onFinished.accept(false);
            return;
        }

        List<BlockPos> validPositions = validated.positions();
        List<BlockState> validNewStates = validated.states();

        BlockOperation.batchSetBlockStates(validPositions, validNewStates, serverWorld,
            BlockOperation.BULK_WRITE_FLAGS, applied -> {
                if (applied.isEmpty()) {
                    scheduler.release(serverWorld, operationId);
                    onFinished.accept(false);
                    return;
                }

                Runnable afterPostProcess = () -> {
                    try {
                        syncUndoChangesToClient(serverWorld, player, applied.positions(), isUndo);
                        int totalBlocks = positions.size();
                        int appliedBlocks = applied.positions().size();
                        if (appliedBlocks < totalBlocks) {
                            TerrainOperationFeedback.notifyPartialUndoRedo(player, isUndo, appliedBlocks, totalBlocks);
                        } else {
                            TerrainOperationFeedback.notifyUndoRedoComplete(player, isUndo, appliedBlocks);
                        }
                        onFinished.accept(true);
                    } finally {
                        scheduler.release(serverWorld, operationId);
                    }
                };

                BlockOperation.postProcessBlockChanges(
                    serverWorld, applied.positions(), applied.appliedStates(), afterPostProcess);
            });
    }

    private record ValidatedUndoTargets(List<BlockPos> positions, List<BlockState> states,
                                        int skippedUnavailable, int skippedConflict) {
    }

    private static ValidatedUndoTargets validateUndoTargets(ServerWorld serverWorld, PlayerEntity player,
                                                            UndoAction.ActionType actionType,
                                                            List<BlockPos> positions,
                                                            List<BlockState> originalStates, List<BlockState> newStates,
                                                            boolean isUndo) {
        List<BlockPos> validPositions = new ArrayList<>(positions.size());
        List<BlockState> validNewStates = new ArrayList<>(positions.size());
        int skippedUnavailable = 0;
        int skippedConflict = 0;

        for (int i = 0; i < positions.size(); i++) {
            BlockPos pos = positions.get(i);
            if (!WorldBounds.isLoadedBuildablePos(serverWorld, pos)) {
                skippedUnavailable++;
                continue;
            }
            if (!OperationPermissions.canModifyAt(player, serverWorld, pos)) {
                skippedUnavailable++;
                continue;
            }

            BlockState expectedCurrent = isUndo ? newStates.get(i) : originalStates.get(i);
            BlockState actualCurrent = serverWorld.getBlockState(pos);
            if (!isUndoStateCompatible(actionType, expectedCurrent, actualCurrent)) {
                skippedConflict++;
                continue;
            }

            validPositions.add(pos);
            validNewStates.add(isUndo ? originalStates.get(i) : newStates.get(i));
        }

        return new ValidatedUndoTargets(validPositions, validNewStates, skippedUnavailable, skippedConflict);
    }

    /**
     * Checks whether the current world state matches what undo/redo expects.
     * For fluid operations, flowing fluid that crept back into a drained air cell is allowed
     * so partial-lake drains can still be undone cleanly.
     */
    public static boolean isUndoStateCompatible(UndoAction.ActionType actionType,
                                                BlockState expectedCurrent,
                                                BlockState actualCurrent) {
        if (actualCurrent.equals(expectedCurrent)) {
            return true;
        }
        if (actionType == UndoAction.ActionType.FLUID_FILL
                && expectedCurrent.isAir()
                && !actualCurrent.getFluidState().isEmpty()
                && !actualCurrent.getFluidState().isStill()) {
            return true;
        }
        return false;
    }

    protected void syncUndoChangesToClient(ServerWorld serverWorld, PlayerEntity player, List<BlockPos> validPositions,
                                          boolean isUndo) {
        if (!(player instanceof ServerPlayerEntity serverPlayer)) {
            LOGGER.debug("Completed {} operation, updated valid positions: {}",
                isUndo ? "undo" : "redo", validPositions.size());
            return;
        }

        syncBlockUpdatesToClient(serverWorld, serverPlayer, validPositions);

        LOGGER.debug("Completed {} operation, updated valid positions: {}",
            isUndo ? "undo" : "redo", validPositions.size());
    }

    protected void syncBlockUpdatesToClient(ServerWorld serverWorld, ServerPlayerEntity serverPlayer,
                                            List<BlockPos> validPositions) {
        for (BlockPos pos : validPositions) {
            if (!serverWorld.isChunkLoaded(new ChunkPos(pos).toLong())) {
                continue;
            }
            ExceptionPolicy.runPerItem("Send block update " + pos, () -> {
                BlockState currentState = serverWorld.getBlockState(pos);
                sendPacket(serverPlayer, new BlockUpdateS2CPacket(pos, currentState));
            }, LOGGER);
        }
    }

    protected void sendPacket(ServerPlayerEntity player, Packet<?> packet) {
        player.networkHandler.sendPacket(packet);
    }

    private StackKey stackKey(PlayerEntity player, World world) {
        return new StackKey(player.getUuid(), world.getRegistryKey());
    }

    private StackKey stackKey(PlayerEntity player, RegistryKey<World> worldKey) {
        return new StackKey(player.getUuid(), worldKey);
    }

    private boolean isCoolingDownOrExecuting(UUID playerId) {
        long now = System.currentTimeMillis();
        Long last = lastActionTime.get(playerId);
        if (executingPlayers.contains(playerId)) {
            return true;
        }
        return last != null && now - last < ACTION_COOLDOWN_MS;
    }

    private void updateCooldown(UUID playerId) {
        lastActionTime.put(playerId, System.currentTimeMillis());
    }

    private void markExecuting(UUID playerId) {
        executingPlayers.add(playerId);
    }

    private void unmarkExecuting(UUID playerId) {
        executingPlayers.remove(playerId);
    }

    public void debugPlayerStacks(PlayerEntity player) {
        World world = player.getEntityWorld();
        StackKey key = stackKey(player, world);
        PlayerUndoRedoStacks stacks = playerStacks.get(key);

        if (stacks == null) {
            LOGGER.debug("Player {} has no undo stack in {}", player.getName().getString(), world.getRegistryKey().getValue());
        } else {
            LOGGER.debug("Player {} undo stack in {}: undo={}, redo={}",
                player.getName().getString(), world.getRegistryKey().getValue(),
                stacks.undoStack.size(), stacks.redoStack.size());

            if (!stacks.undoStack.isEmpty()) {
                UndoAction topAction = stacks.undoStack.peek();
                LOGGER.debug("Top undo: type={}, blocks={}", topAction.getType(), topAction.getPositions().size());
            }
        }
    }

    public int getUndoStackSize(PlayerEntity player) {
        StackKey key = stackKey(player, player.getEntityWorld());
        PlayerUndoRedoStacks stacks = playerStacks.get(key);
        return stacks != null ? stacks.undoStack.size() : 0;
    }
}
