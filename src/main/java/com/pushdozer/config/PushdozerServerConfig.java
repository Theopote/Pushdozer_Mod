package com.pushdozer.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonSyntaxException;
import com.google.gson.annotations.Expose;
import com.pushdozer.PushdozerMod;
import net.fabricmc.loader.api.FabricLoader;

import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Server-side administrator configuration persisted in {@code config/pushdozer_server.json}.
 * Controls multiplayer building server limits: max brush size, OP level, creative requirement,
 * per-player cooldown, player whitelist, and disabled work modes.
 */
public class PushdozerServerConfig {
    private static final String FILE_NAME = "pushdozer_server.json";
    private static final Gson GSON = new GsonBuilder()
        .setPrettyPrinting()
        .excludeFieldsWithoutExposeAnnotation()
        .create();

    /** Soft upper bound for a single planned operation; 0 disables the check. */
    public static final int DEFAULT_MAX_BLOCKS_PER_OPERATION = 250_000;
    public static final int ABS_MAX_BLOCKS_PER_OPERATION = 1_000_000;

    @Expose
    private int maxBrushRadius = PushdozerConfig.MAX_BRUSH_RADIUS;
    @Expose
    private int maxBlocksPerOperation = DEFAULT_MAX_BLOCKS_PER_OPERATION;
    @Expose
    private int minPermissionLevel = 0;
    @Expose
    private boolean requireCreativeMode = false;
    @Expose
    private long operationCooldownMs = 0L;
    /**
     * When false (default), excavation cannot remove hardness &lt; 0 blocks even if the
     * player put them on their personal breakable list (R2-01 / PD-02).
     */
    @Expose
    private boolean allowExcavateUnbreakable = false;
    @Expose
    private boolean whitelistEnabled = false;
    @Expose
    private Set<String> allowedPlayers = new LinkedHashSet<>();
    @Expose
    private Set<String> disabledWorkModes = new LinkedHashSet<>();

    private static volatile PushdozerServerConfig instance;

    public static PushdozerServerConfig getInstance() {
        if (instance == null) {
            synchronized (PushdozerServerConfig.class) {
                if (instance == null) {
                    instance = load();
                }
            }
        }
        return instance;
    }

    /**
     * Reloads from disk. On parse failure keeps the previous instance and returns empty
     * so commands can report failure instead of silently resetting to open defaults.
     */
    public static java.util.Optional<PushdozerServerConfig> reload() {
        PushdozerServerConfig previous = instance;
        try {
            PushdozerServerConfig loaded = loadStrict();
            instance = loaded;
            return java.util.Optional.of(loaded);
        } catch (RuntimeException e) {
            PushdozerMod.LOGGER.error("Failed to reload {}; keeping previous server config", FILE_NAME, e);
            if (previous != null) {
                instance = previous;
            }
            return java.util.Optional.empty();
        }
    }

    /**
     * Test hook for injecting deterministic server limits without touching disk.
     */
    public static void setInstanceForTest(PushdozerServerConfig testConfig) {
        if (testConfig != null) {
            testConfig.normalize();
        }
        instance = testConfig;
    }

    public static PushdozerServerConfig fromJson(String json) {
        if (json == null || json.isBlank()) {
            PushdozerServerConfig cfg = new PushdozerServerConfig();
            cfg.normalize();
            return cfg;
        }
        try {
            PushdozerServerConfig cfg = GSON.fromJson(json, PushdozerServerConfig.class);
            if (cfg == null) {
                cfg = new PushdozerServerConfig();
            }
            cfg.normalize();
            return cfg;
        } catch (JsonSyntaxException e) {
            PushdozerMod.LOGGER.error("Failed to parse {}", FILE_NAME, e);
            PushdozerServerConfig cfg = new PushdozerServerConfig();
            cfg.normalize();
            return cfg;
        }
    }

    public static PushdozerServerConfig load() {
        try {
            return loadStrict();
        } catch (RuntimeException e) {
            PushdozerMod.LOGGER.error("Failed to load {}; using defaults", FILE_NAME, e);
            PushdozerServerConfig cfg = new PushdozerServerConfig();
            cfg.normalize();
            return cfg;
        }
    }

    /**
     * Loads server config from disk. Throws if an existing file cannot be parsed,
     * so reload can keep the previous in-memory config (fail-visible).
     */
    public static PushdozerServerConfig loadStrict() {
        File configFile = resolveConfigFile();
        PushdozerServerConfig cfg = null;

        if (configFile != null && configFile.exists()) {
            try (FileReader reader = new FileReader(configFile)) {
                cfg = GSON.fromJson(reader, PushdozerServerConfig.class);
            } catch (IOException | JsonSyntaxException e) {
                throw new IllegalStateException("Failed to parse " + FILE_NAME, e);
            }
            if (cfg == null) {
                throw new IllegalStateException(FILE_NAME + " parsed to null");
            }
        }

        if (cfg == null) {
            cfg = new PushdozerServerConfig();
        }
        cfg.normalize();

        if (configFile != null && !configFile.exists()) {
            try {
                File parent = configFile.getParentFile();
                if (parent != null) {
                    parent.mkdirs();
                }
                try (FileWriter writer = new FileWriter(configFile)) {
                    GSON.toJson(cfg, writer);
                }
                PushdozerMod.LOGGER.info("Created default server config: {}", configFile.getName());
            } catch (IOException e) {
                PushdozerMod.LOGGER.error("Failed to write default {}", FILE_NAME, e);
            }
        }

        return cfg;
    }

    private static File resolveConfigFile() {
        try {
            Path configDir = FabricLoader.getInstance().getConfigDir();
            return configDir != null ? configDir.resolve(FILE_NAME).toFile() : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    public void normalize() {
        maxBrushRadius = Math.clamp(maxBrushRadius, PushdozerConfig.MIN_BRUSH_RADIUS, PushdozerConfig.MAX_BRUSH_RADIUS);
        maxBlocksPerOperation = Math.clamp(maxBlocksPerOperation, 0, ABS_MAX_BLOCKS_PER_OPERATION);
        minPermissionLevel = Math.clamp(minPermissionLevel, 0, 4);
        operationCooldownMs = Math.clamp(operationCooldownMs, 0L, 60_000L);
        if (allowedPlayers == null) {
            allowedPlayers = new LinkedHashSet<>();
        }
        if (disabledWorkModes == null) {
            disabledWorkModes = new LinkedHashSet<>();
        }
    }

    public int getMaxBrushRadius() {
        return maxBrushRadius;
    }

    public void setMaxBrushRadius(int maxBrushRadius) {
        this.maxBrushRadius = Math.clamp(maxBrushRadius, PushdozerConfig.MIN_BRUSH_RADIUS, PushdozerConfig.MAX_BRUSH_RADIUS);
    }

    public int getMaxBlocksPerOperation() {
        return maxBlocksPerOperation;
    }

    public void setMaxBlocksPerOperation(int maxBlocksPerOperation) {
        this.maxBlocksPerOperation = Math.clamp(maxBlocksPerOperation, 0, ABS_MAX_BLOCKS_PER_OPERATION);
    }

    public boolean isAllowExcavateUnbreakable() {
        return allowExcavateUnbreakable;
    }

    public void setAllowExcavateUnbreakable(boolean allowExcavateUnbreakable) {
        this.allowExcavateUnbreakable = allowExcavateUnbreakable;
    }

    public int getMinPermissionLevel() {
        return minPermissionLevel;
    }

    public void setMinPermissionLevel(int minPermissionLevel) {
        this.minPermissionLevel = Math.clamp(minPermissionLevel, 0, 4);
    }

    public boolean isRequireCreativeMode() {
        return requireCreativeMode;
    }

    public void setRequireCreativeMode(boolean requireCreativeMode) {
        this.requireCreativeMode = requireCreativeMode;
    }

    public long getOperationCooldownMs() {
        return operationCooldownMs;
    }

    public void setOperationCooldownMs(long operationCooldownMs) {
        this.operationCooldownMs = Math.clamp(operationCooldownMs, 0L, 60_000L);
    }

    public boolean isWhitelistEnabled() {
        return whitelistEnabled;
    }

    public void setWhitelistEnabled(boolean whitelistEnabled) {
        this.whitelistEnabled = whitelistEnabled;
    }

    public Set<String> getAllowedPlayers() {
        return allowedPlayers;
    }

    public void setAllowedPlayers(Set<String> allowedPlayers) {
        this.allowedPlayers = allowedPlayers != null ? new LinkedHashSet<>(allowedPlayers) : new LinkedHashSet<>();
    }

    public Set<String> getDisabledWorkModes() {
        return disabledWorkModes;
    }

    public void setDisabledWorkModes(Set<String> disabledWorkModes) {
        this.disabledWorkModes = disabledWorkModes != null ? new LinkedHashSet<>(disabledWorkModes) : new LinkedHashSet<>();
    }

    public boolean isPlayerWhitelisted(UUID playerId, String playerName) {
        if (!whitelistEnabled) {
            return true;
        }
        String uuidStr = playerId != null ? playerId.toString().toLowerCase(Locale.ROOT) : "";
        String nameLower = playerName != null ? playerName.toLowerCase(Locale.ROOT) : "";
        for (String entry : allowedPlayers) {
            if (entry == null) {
                continue;
            }
            String normalized = entry.trim().toLowerCase(Locale.ROOT);
            if (!normalized.isEmpty() && (normalized.equals(uuidStr) || normalized.equals(nameLower))) {
                return true;
            }
        }
        return false;
    }

    public boolean isWorkModeDisabled(PushdozerConfig.WorkMode mode) {
        if (mode == null || disabledWorkModes.isEmpty()) {
            return false;
        }
        String modeName = mode.name();
        for (String entry : disabledWorkModes) {
            if (entry != null && entry.trim().equalsIgnoreCase(modeName)) {
                return true;
            }
        }
        return false;
    }
}
