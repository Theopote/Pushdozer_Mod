package com.pushdozer.network;

import com.pushdozer.PushdozerMod;
import com.pushdozer.config.PushdozerConfig;
import com.pushdozer.items.handlers.RampPathHandler;
import com.pushdozer.items.handlers.TerrainToolHandler;
import com.pushdozer.services.ConfigService;
import com.pushdozer.services.UndoRedoService;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerWorldEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.block.BlockState;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import com.pushdozer.util.ExceptionPolicy;
import com.pushdozer.util.OperationPermissions;
import net.minecraft.util.math.BlockPos;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.util.List;

/**
 * 网络管理器
 * 统一管理所有网络包的注册和处理
 */
public class NetworkManager {
    private static final Logger LOGGER = LoggerFactory.getLogger("pushdozer");
    
    /**
     * 注册服务器端网络包类型和处理器
     */
    public static void registerNetworking() {
        PushdozerPayloads.registerC2S();
        PushdozerPayloads.registerS2C();
        
        // 注册服务器端处理器
        registerServerHandlers();
        
        // 注册玩家连接事件
        registerConnectionEvents();
        registerLifecycleEvents();
        
        LOGGER.info("Pushdozer服务器端网络包注册完成");
    }
    
    /**
     * 注册服务器端网络包处理器
     */
    private static void registerServerHandlers() {
        // 撤销/重做处理器
        ServerPlayNetworking.registerGlobalReceiver(
            UndoRedoPayload.ID,
            (payload, context) -> context.server().execute(() -> {
                try {
                    var player = context.player();
                    var world = player.getEntityWorld();
                    if (!OperationPermissions.checkForUndoRedo(player, world)) {
                        return;
                    }
                    if (payload.isUndo()) {
                        LOGGER.info("服务器收到撤销请求，玩家: {}", player.getName().getString());
                        UndoRedoService.getInstance().undoLastAction(player, world);
                    } else {
                        LOGGER.info("服务器收到重做请求，玩家: {}", player.getName().getString());
                        UndoRedoService.getInstance().redoLastAction(player, world);
                    }
                } catch (RuntimeException e) {
                    ExceptionPolicy.logBenignOrRethrow("处理撤销/重做操作", e, LOGGER);
                }
            })
        );
        
        // 配置同步处理器（C2S：客户端 -> 服务端，仅更新当前玩家的服务端副本，不广播给其他玩家）
        // 注意：每个玩家的配置是独立的
        ServerPlayNetworking.registerGlobalReceiver(
            ConfigSyncPayload.ID,
            (payload, context) -> context.server().execute(() -> {
                try {
                    if (hasPermissionToChangeConfig(context.player())) {
                        ConfigService.getInstance().applySync(context.player(), payload);
                        LOGGER.debug("玩家 {} 更新了个人 Pushdozer 配置", context.player().getName().getString());
                    }
                } catch (RuntimeException e) {
                    ExceptionPolicy.logBenignOrRethrow("处理配置同步", e, LOGGER);
                }
            })
        );
        
        // 权限检查处理器
        ServerPlayNetworking.registerGlobalReceiver(
            PermissionCheckPayload.ID,
            (payload, context) -> context.server().execute(() -> {
                try {
                    checkTerrainOperationPermission(
                        context.player(),
                        payload.operationType(),
                        payload.centerPos(),
                        payload.radius()
                    );
                } catch (RuntimeException e) {
                    ExceptionPolicy.logBenignOrRethrow("处理权限检查", e, LOGGER);
                }
            })
        );

        // 连续涂抹状态处理器（合并同一次按住涂抹为单次撤销）
        ServerPlayNetworking.registerGlobalReceiver(
            StrokeStatePayload.ID,
            (payload, context) -> context.server().execute(() -> {
                try {
                    if (payload.active()) {
                        UndoRedoService.getInstance().beginStroke(context.player());
                    } else {
                        UndoRedoService.getInstance().endStroke(context.player());
                    }
                } catch (RuntimeException e) {
                    ExceptionPolicy.logBenignOrRethrow("处理连续涂抹状态", e, LOGGER);
                }
            })
        );
    }

    /**
     * 注册连接事件
     */
    private static void registerConnectionEvents() {
        // 玩家断开时清理配置缓存、连续涂抹状态和坡道起点锚点
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            ConfigService.getInstance().removePlayer(handler.player.getUuid());
            UndoRedoService.getInstance().clearPlayer(handler.player.getUuid());
            OperationPermissions.clearCooldown(handler.player.getUuid());
            TerrainToolHandler rampHandler = PushdozerMod.getHandler(PushdozerConfig.WorkMode.RAMP_PATH);
            if (rampHandler instanceof RampPathHandler rampPathHandler) {
                rampPathHandler.clearAnchor(handler.player.getUuid());
            }
        });
    }

    /** PD-09 / R2-05: drop undo and next-tick work on unload / stop so leftover state cannot cross sessions. */
    private static void registerLifecycleEvents() {
        ServerWorldEvents.UNLOAD.register((server, world) -> {
            UndoRedoService.getInstance().clearWorld(world.getRegistryKey());
            // Pending next-tick work may still reference this world; drop it (verify R2-05).
            com.pushdozer.operations.MainThreadScheduler.clear();
        });
        // MainThreadScheduler.clear() also runs on SERVER_STOPPING via its own register().
        ServerLifecycleEvents.SERVER_STOPPING.register(server ->
            UndoRedoService.getInstance().clearAll());
    }
    
    /**
     * Previously broadcast custom terrain payloads to all players in the dimension.
     * That path is disabled: {@code setBlockState} with {@code NOTIFY_LISTENERS} already
     * syncs nearby clients, and delayed full-dimension batches could overwrite newer states
     * (ghost blocks / cross-dimension confusion — PD-12).
     */
    public static void broadcastTerrainOperation(ServerWorld world, String operationType,
                                               List<BlockPos> positions, List<BlockState> states) {
        LOGGER.debug("Skip custom terrain broadcast ({}, {} blocks); relying on vanilla block sync",
            operationType, positions != null ? positions.size() : 0);
    }

    /**
     * 检查玩家是否有权限修改配置
     * 每个玩家都可以修改自己的配置
     */
    private static boolean hasPermissionToChangeConfig(ServerPlayerEntity player) {
        // 所有玩家都可以修改自己的配置
        return true;
    }
    
    /**
     * 检查玩家是否有权限执行地形操作
     */
    private static boolean checkTerrainOperationPermission(ServerPlayerEntity player, String operationType,
                                                         BlockPos centerPos, int radius) {
        return OperationPermissions.checkBrushRadius(player, radius);
    }
}