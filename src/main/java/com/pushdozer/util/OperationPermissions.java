package com.pushdozer.util;

import com.pushdozer.config.PushdozerConfig;
import com.pushdozer.config.PushdozerServerConfig;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.world.World;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 地形工具操作权限校验；拒绝时向玩家发送可见反馈，避免静默失败。
 */
public final class OperationPermissions {

    private static final Logger LOGGER = LoggerFactory.getLogger("pushdozer");
    private static final Map<UUID, Long> LAST_OPERATION_TIME = new ConcurrentHashMap<>();

    private OperationPermissions() {}

    public static boolean checkForTerrainOperation(PlayerEntity player, World world, PushdozerConfig config) {
        if (world.getServer() != null && world.getServer().isSingleplayer()) {
            return true;
        }

        PushdozerServerConfig serverConfig = PushdozerServerConfig.getInstance();

        if (!checkPlayerAccess(player, serverConfig)) {
            return false;
        }
        if (config != null && serverConfig.isWorkModeDisabled(config.getWorkMode())) {
            notifyDenied(player, Text.translatable("pushdozer.message.operation_denied.mode_disabled",
                config.getWorkMode().getDisplayText()));
            return false;
        }
        if (config != null && !checkBrushSize(player, config.getLargestBrushDimension(), serverConfig)) {
            return false;
        }
        return checkCooldown(player, serverConfig);
    }

    /**
     * Undo/redo access check: whitelist / creative / permission level only (no brush or cooldown).
     */
    public static boolean checkForUndoRedo(PlayerEntity player, World world) {
        if (world.getServer() != null && world.getServer().isSingleplayer()) {
            return true;
        }
        return checkPlayerAccess(player, PushdozerServerConfig.getInstance());
    }

    public static boolean checkBrushRadius(ServerPlayerEntity player, int radius) {
        return checkBrushSize(player, radius, PushdozerServerConfig.getInstance());
    }

    public static void clearCooldown(UUID playerId) {
        if (playerId != null) {
            LAST_OPERATION_TIME.remove(playerId);
        }
    }

    private static boolean checkPlayerAccess(PlayerEntity player, PushdozerServerConfig serverConfig) {
        if (serverConfig.isRequireCreativeMode() && !player.isCreative()) {
            notifyDenied(player, Text.translatable("pushdozer.message.operation_denied.creative_required"));
            return false;
        }
        if (serverConfig.getMinPermissionLevel() > 0 && !player.hasPermissionLevel(serverConfig.getMinPermissionLevel())) {
            notifyDenied(player, Text.translatable("pushdozer.message.operation_denied.no_permission"));
            return false;
        }
        if (serverConfig.isWhitelistEnabled()
                && !player.hasPermissionLevel(2)
                && !serverConfig.isPlayerWhitelisted(player.getUuid(), player.getName().getString())) {
            notifyDenied(player, Text.translatable("pushdozer.message.operation_denied.not_whitelisted"));
            return false;
        }
        return true;
    }

    private static boolean checkBrushSize(PlayerEntity player, int brushSize, PushdozerServerConfig serverConfig) {
        int maxAllowed = Math.min(PushdozerConfig.MAX_BRUSH_RADIUS, serverConfig.getMaxBrushRadius());
        if (brushSize >= PushdozerConfig.MIN_BRUSH_RADIUS && brushSize <= maxAllowed) {
            return true;
        }
        LOGGER.warn("玩家 {} 操作被拒绝：笔刷尺寸 {} 超出允许范围 ({}-{})",
            player.getName().getString(), brushSize, PushdozerConfig.MIN_BRUSH_RADIUS, maxAllowed);
        notifyDenied(player, Text.translatable(
            "pushdozer.message.operation_denied.brush_too_large",
            brushSize,
            PushdozerConfig.MIN_BRUSH_RADIUS,
            maxAllowed
        ));
        return false;
    }

    private static boolean checkCooldown(PlayerEntity player, PushdozerServerConfig serverConfig) {
        long cooldownMs = serverConfig.getOperationCooldownMs();
        if (cooldownMs <= 0L || player.getUuid() == null) {
            return true;
        }
        long now = System.currentTimeMillis();
        Long last = LAST_OPERATION_TIME.get(player.getUuid());
        if (last != null && now - last < cooldownMs) {
            long remainingMs = cooldownMs - (now - last);
            notifyDenied(player, Text.translatable("pushdozer.message.operation_denied.cooldown",
                String.format("%.1f", remainingMs / 1000.0)));
            return false;
        }
        LAST_OPERATION_TIME.put(player.getUuid(), now);
        return true;
    }

    private static void notifyDenied(PlayerEntity player, Text message) {
        if (player instanceof ServerPlayerEntity serverPlayer) {
            serverPlayer.sendMessage(message, true);
        }
    }
}
