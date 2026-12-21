package com.pushdozer.services;

import com.pushdozer.PushdozerMod;
import com.pushdozer.config.PushdozerConfig;
import com.pushdozer.items.handlers.RampPathHandler;
import com.pushdozer.items.handlers.TerrainToolHandler;
import com.pushdozer.network.ConfigSyncPayload;
import net.minecraft.entity.player.PlayerEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 按玩家 UUID 管理 Pushdozer 配置（服务端专用）。
 * 客户端 UI/预览仍使用 {@link PushdozerConfig#getInstance()} 本地单例。
 */
public class ConfigService {
    private static final Logger LOGGER = LoggerFactory.getLogger("pushdozer");
    private static ConfigService instance;

    private final Map<UUID, PushdozerConfig> playerConfigs = new ConcurrentHashMap<>();

    private ConfigService() {
    }

    public static ConfigService getInstance() {
        if (instance == null) {
            instance = new ConfigService();
        }
        return instance;
    }

    /**
     * 获取玩家当前配置；若尚未同步则返回带默认值的新实例。
     */
    public PushdozerConfig getConfig(PlayerEntity player) {
        return playerConfigs.computeIfAbsent(player.getUuid(), uuid -> {
            PushdozerConfig config = new PushdozerConfig();
            PushdozerConfig.ensureDefaults(config);
            LOGGER.debug("为玩家 {} 创建默认 Pushdozer 配置", player.getName().getString());
            return config;
        });
    }

    /**
     * 将客户端同步过来的完整配置写入该玩家的服务端副本。
     * 解析失败时保留旧配置，避免伪造 JSON 覆盖或抛入服务端任务队列。
     */
    public void applySync(PlayerEntity player, ConfigSyncPayload payload) {
        var parsed = PushdozerConfig.tryFromJson(payload.configJson());
        if (parsed.isEmpty()) {
            LOGGER.warn("Rejected invalid Pushdozer config sync from {}, keeping previous config",
                player.getName().getString());
            return;
        }
        PushdozerConfig previous = playerConfigs.get(player.getUuid());
        PushdozerConfig next = parsed.get();
        playerConfigs.put(player.getUuid(), next);
        // Leaving ramp mode must drop the start anchor so it cannot form an accidental path (PD-25).
        if (previous != null
            && previous.getWorkMode() == PushdozerConfig.WorkMode.RAMP_PATH
            && next.getWorkMode() != PushdozerConfig.WorkMode.RAMP_PATH) {
            TerrainToolHandler handler = PushdozerMod.getHandler(PushdozerConfig.WorkMode.RAMP_PATH);
            if (handler instanceof RampPathHandler rampPathHandler) {
                rampPathHandler.clearAnchorAndNotify(player);
            }
        }
        LOGGER.debug("已更新玩家 {} 的 Pushdozer 配置", player.getName().getString());
    }

    public void removePlayer(UUID playerId) {
        playerConfigs.remove(playerId);
    }
}
