package com.pushdozer.items.handlers;

import com.pushdozer.PushdozerMod;
import com.pushdozer.config.PushdozerConfig;
import com.pushdozer.config.domain.RampConfig;
import com.pushdozer.items.ModItems;
import com.pushdozer.network.NetworkManager;
import com.pushdozer.network.RampAnchorPayload;
import com.pushdozer.operations.AppliedChangeResult;
import com.pushdozer.operations.BlockOperation;
import com.pushdozer.operations.UndoAction;
import com.pushdozer.util.BlockSafetyPolicy;
import com.pushdozer.util.OperationPermissions;
import com.pushdozer.util.ShapeUtil;
import com.pushdozer.util.TerrainBlockSelector;
import com.pushdozer.util.TerrainOperationFeedback;
import com.pushdozer.util.WorldBounds;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.registry.RegistryKey;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Handler for Two-Point Ramp / Path mode.
 * 1st right-click sets start point A; 2nd right-click builds a smooth graded ramp/path to point B
 * with configurable width, soft side blending, and headroom clearance.
 * Sneak + right-click clears the stored start point.
 */
public class RampPathHandler implements TerrainToolHandler {
    public static final int MAX_RAMP_LENGTH = 128;
    private static final int MAX_FILL_DEPTH = 24;
    /** Prevents hold-right-click from consuming the start point in the same press (PD-25). */
    private static final long RAMP_USE_DEBOUNCE_MS = 300L;

    private record AnchorPoint(RegistryKey<World> worldKey, BlockPos pos) {
    }

    public record RampColumn(int x, int z, int rampY, double edgeBlend, boolean isCore) {
    }

    private final Map<UUID, AnchorPoint> anchors = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastUseMs = new ConcurrentHashMap<>();

    public void clearAnchor(UUID playerId) {
        if (playerId != null) {
            anchors.remove(playerId);
            lastUseMs.remove(playerId);
        }
    }

    public void clearAnchorAndNotify(PlayerEntity player) {
        if (player == null) {
            return;
        }
        UUID playerId = player.getUuid();
        boolean had = anchors.remove(playerId) != null;
        lastUseMs.remove(playerId);
        if (had) {
            syncAnchor(player, null);
            if (player instanceof ServerPlayerEntity) {
                player.sendMessage(Text.translatable("pushdozer.message.ramp_anchor_cleared"), true);
            }
        }
    }

    @Override
    public void handleRampPath(PlayerEntity player, World world, PushdozerConfig config) {
        if (world.isClient() || !(world instanceof ServerWorld serverWorld)) {
            return;
        }
        if (!OperationPermissions.checkForTerrainOperation(player, world, config)) {
            return;
        }

        UUID playerId = player.getUuid();
        long now = System.currentTimeMillis();
        Long last = lastUseMs.get(playerId);
        if (last != null && now - last < RAMP_USE_DEBOUNCE_MS) {
            return;
        }
        lastUseMs.put(playerId, now);

        if (player.isSneaking()) {
            clearAnchorAndNotify(player);
            return;
        }

        BlockPos targetPos = ShapeUtil.getRawTargetBlockPos(player, config);
        if (!OperationPermissions.canModifyAt(player, world, targetPos)) {
            OperationPermissions.notifyCannotModify(player);
            return;
        }

        AnchorPoint existing = anchors.get(playerId);
        if (existing == null || !existing.worldKey().equals(serverWorld.getRegistryKey())) {
            anchors.put(playerId, new AnchorPoint(serverWorld.getRegistryKey(), targetPos.toImmutable()));
            syncAnchor(player, targetPos);
            player.sendMessage(
                Text.translatable("pushdozer.message.ramp_start_set", targetPos.getX(), targetPos.getY(), targetPos.getZ()),
                true
            );
            return;
        }

        BlockPos start = existing.pos();
        BlockPos end = targetPos.toImmutable();
        double horizontalDist = Math.hypot(end.getX() - start.getX(), end.getZ() - start.getZ());
        if (horizontalDist > MAX_RAMP_LENGTH) {
            player.sendMessage(Text.translatable("pushdozer.message.ramp_too_long", MAX_RAMP_LENGTH), true);
            return;
        }

        // Keep start anchor until apply succeeds (region-busy must not wipe it — PD-25).
        RampConfig rampCfg = config.getRamp();
        List<RampColumn> columns = computeRampColumns(start, end, rampCfg.getWidth(), rampCfg.getSoftEdge());
        if (columns.isEmpty()) {
            return;
        }

        int clearance = rampCfg.getClearanceHeight();
        boolean useSpecificBlock = rampCfg.getSurfaceMode() == PushdozerConfig.PlaceMode.NATURAL_BLOCK;
        Block specificBlock = rampCfg.getSurfaceBlock();

        Map<BlockPos, BlockState> plannedChanges = new LinkedHashMap<>();

        for (RampColumn col : columns) {
            int groundY = findSurfaceY(serverWorld, col.x(), col.z(), col.rampY());
            int targetY;
            if (col.isCore()) {
                targetY = col.rampY();
            } else {
                if (groundY == Integer.MIN_VALUE) {
                    continue;
                }
                targetY = (int) Math.round(groundY + (col.rampY() - groundY) * col.edgeBlend());
            }

            BlockPos surfacePos = new BlockPos(col.x(), targetY, col.z());
            if (!WorldBounds.isLoadedBuildablePos(serverWorld, surfacePos)) {
                continue;
            }
            if (!OperationPermissions.canModifyAt(player, world, surfacePos)) {
                continue;
            }

            Block surfaceBlock = resolveSurfaceBlock(serverWorld, surfacePos, col.isCore(), useSpecificBlock, specificBlock);
            BlockState surfaceState = surfaceBlock.getDefaultState();
            BlockState subState = resolveSubsurfaceState(surfaceBlock);

            // 1. Place surface block & fill down to existing solid ground (up to MAX_FILL_DEPTH)
            int fillFloorY = Math.max(serverWorld.getBottomY(), targetY - MAX_FILL_DEPTH);
            if (groundY != Integer.MIN_VALUE) {
                fillFloorY = Math.max(fillFloorY, Math.min(groundY, targetY));
            }
            for (int y = targetY; y >= fillFloorY; y--) {
                BlockPos p = new BlockPos(col.x(), y, col.z());
                if (!WorldBounds.isLoadedBuildablePos(serverWorld, p)) {
                    break;
                }
                BlockState current = serverWorld.getBlockState(p);
                if (BlockSafetyPolicy.isProtectedFromOverwrite(current)) {
                    if (y == targetY) {
                        break;
                    }
                    continue;
                }
                if (y == targetY) {
                    if (!current.equals(surfaceState)) {
                        plannedChanges.put(p, surfaceState);
                    }
                } else {
                    if (isSolidSupport(current)) {
                        break;
                    }
                    if (!current.equals(subState)) {
                        plannedChanges.put(p, subState);
                    }
                }
            }

            // 2. Carve above targetY — skip unbreakable / block-entity blocks
            int carveTopY = col.isCore()
                ? targetY + clearance
                : Math.max(groundY, targetY);
            if (!col.isCore() && groundY <= targetY) {
                carveTopY = targetY;
            }
            for (int y = targetY + 1; y <= carveTopY; y++) {
                BlockPos p = new BlockPos(col.x(), y, col.z());
                if (!WorldBounds.isLoadedBuildablePos(serverWorld, p)) {
                    break;
                }
                BlockState current = serverWorld.getBlockState(p);
                if (!current.isAir()
                    && current.getFluidState().isEmpty()
                    && !BlockSafetyPolicy.isProtectedFromBreak(current)) {
                    plannedChanges.put(p, Blocks.AIR.getDefaultState());
                }
            }
        }

        if (plannedChanges.isEmpty()) {
            return;
        }

        List<BlockPos> positions = new ArrayList<>(plannedChanges.keySet());
        List<BlockState> newStates = new ArrayList<>(plannedChanges.values());

        if (!BlockOperation.applyPlacementChanges(serverWorld, positions, newStates, applied ->
            onRampApplied(player, serverWorld, applied)
        )) {
            TerrainOperationFeedback.notifyRegionBusy(player);
            // Anchor intentionally retained so the player can retry the endpoint click.
        }
    }

    private static void syncAnchor(PlayerEntity player, BlockPos pos) {
        if (!(player instanceof ServerPlayerEntity serverPlayer)) {
            return;
        }
        if (!ServerPlayNetworking.canSend(serverPlayer, RampAnchorPayload.ID)) {
            return;
        }
        ServerPlayNetworking.send(serverPlayer, pos != null ? RampAnchorPayload.set(pos) : RampAnchorPayload.clear());
    }

    /**
     * Computes all XZ columns covered by a ramp from {@code start} to {@code end}
     * with flat core width {@code width} and cosine-blended side margin {@code softEdge}.
     * Core width is exact column count (even widths no longer span width+1 — PD-41).
     */
    public static List<RampColumn> computeRampColumns(BlockPos start, BlockPos end, int width, int softEdge) {
        int safeWidth = Math.max(1, width);
        int minLane = -((safeWidth - 1) / 2);
        int maxLane = safeWidth / 2;
        double coreOuter = safeWidth / 2.0;
        double soft = Math.max(0, softEdge);
        double totalRadius = coreOuter + soft;
        int pad = (int) Math.ceil(totalRadius);

        int minX = Math.min(start.getX(), end.getX()) - pad;
        int maxX = Math.max(start.getX(), end.getX()) + pad;
        int minZ = Math.min(start.getZ(), end.getZ()) - pad;
        int maxZ = Math.max(start.getZ(), end.getZ()) + pad;

        double dx = end.getX() - start.getX();
        double dz = end.getZ() - start.getZ();
        double len = Math.hypot(dx, dz);
        double lenSq = len * len;
        double nx = len > 1e-6 ? -dz / len : 0.0;
        double nz = len > 1e-6 ? dx / len : 1.0;

        List<RampColumn> result = new ArrayList<>();
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                double px = x - start.getX();
                double pz = z - start.getZ();

                double proj = (len > 1e-6) ? (px * dx + pz * dz) / len : 0.0;
                double t = (lenSq > 1e-6) ? Math.clamp((px * dx + pz * dz) / lenSq, 0.0, 1.0) : 0.0;
                double closestX = start.getX() + t * dx;
                double closestZ = start.getZ() + t * dz;
                double lateralX = x - closestX;
                double lateralZ = z - closestZ;
                double dist = Math.hypot(lateralX, lateralZ);
                if (dist > totalRadius + 0.5) {
                    continue;
                }

                int lane = (int) Math.round(lateralX * nx + lateralZ * nz);
                int rampY = (int) Math.round(start.getY() + t * (end.getY() - start.getY()));
                boolean withinSegment = len <= 1e-6 ? dist <= coreOuter : (proj >= -0.5 && proj <= len + 0.5);
                if (withinSegment && lane >= minLane && lane <= maxLane) {
                    result.add(new RampColumn(x, z, rampY, 1.0, true));
                } else if (soft > 0) {
                    double excessDist = withinSegment ? (dist - coreOuter) : (dist - 0.5);
                    if (excessDist >= 0.0 && excessDist <= soft) {
                        double ratio = excessDist / soft;
                        double blend = 0.5 * (1.0 + Math.cos(Math.PI * Math.clamp(ratio, 0.0, 1.0)));
                        if (blend > 0.01) {
                            result.add(new RampColumn(x, z, rampY, blend, false));
                        }
                    }
                }
            }
        }
        return result;
    }

    private static int findSurfaceY(ServerWorld world, int x, int z, int hintY) {
        int topY = Math.min(world.getTopYInclusive(), hintY + 32);
        int bottomY = Math.max(world.getBottomY(), hintY - 32);
        BlockPos.Mutable mutable = new BlockPos.Mutable(x, topY, z);
        for (int y = topY; y >= bottomY; y--) {
            mutable.setY(y);
            BlockState state = world.getBlockState(mutable);
            if (isSolidSupport(state)) {
                return y;
            }
        }
        return Integer.MIN_VALUE;
    }

    private static boolean isSolidSupport(BlockState state) {
        return !state.isAir() && !state.isReplaceable() && state.getFluidState().isEmpty();
    }

    private static Block resolveSurfaceBlock(ServerWorld world, BlockPos pos, boolean isCore,
                                             boolean useSpecificBlock, Block specificBlock) {
        if (isCore && useSpecificBlock && BlockSafetyPolicy.isAllowedFillBlock(specificBlock)) {
            return specificBlock;
        }
        Block natural = TerrainBlockSelector.getNaturalTerrainBlock(pos, world);
        return BlockSafetyPolicy.isAllowedFillBlock(natural) ? natural : Blocks.STONE;
    }

    private static BlockState resolveSubsurfaceState(Block surfaceBlock) {
        if (surfaceBlock == Blocks.GRASS_BLOCK || surfaceBlock == Blocks.PODZOL || surfaceBlock == Blocks.MYCELIUM || surfaceBlock == Blocks.DIRT_PATH) {
            return Blocks.DIRT.getDefaultState();
        }
        if (surfaceBlock == Blocks.SAND || surfaceBlock == Blocks.RED_SAND) {
            return surfaceBlock == Blocks.RED_SAND ? Blocks.RED_SANDSTONE.getDefaultState() : Blocks.SANDSTONE.getDefaultState();
        }
        if (!BlockSafetyPolicy.isAllowedFillBlock(surfaceBlock)) {
            return Blocks.STONE.getDefaultState();
        }
        return surfaceBlock.getDefaultState();
    }

    private void onRampApplied(PlayerEntity player, ServerWorld world, AppliedChangeResult applied) {
        if (applied.isEmpty()) {
            return;
        }
        anchors.remove(player.getUuid());
        syncAnchor(player, null);
        UndoAction undoAction = new UndoAction(
            UndoAction.ActionType.RAMP_PATH,
            world.getRegistryKey(),
            applied.positions(),
            applied.originalStates(),
            applied.appliedStates()
        );
        PushdozerMod.pushUndoAction(player, undoAction);
        NetworkManager.broadcastTerrainOperation(world, "RAMP_PATH", applied.positions(), applied.appliedStates());
        player.sendMessage(Text.translatable("pushdozer.message.ramp_complete", applied.positions().size()), true);
    }
}
