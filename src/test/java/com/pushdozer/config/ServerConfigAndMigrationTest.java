package com.pushdozer.config;

import com.pushdozer.PushdozerTestBase;
import com.pushdozer.util.OperationPermissions;
import net.minecraft.entity.player.PlayerAbilities;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServerConfigAndMigrationTest extends PushdozerTestBase {

    @AfterEach
    void resetServerConfig() {
        PushdozerServerConfig.setInstanceForTest(new PushdozerServerConfig());
    }

    @Test
    void serverConfig_defaultsDisallowExcavateUnbreakable() {
        PushdozerServerConfig cfg = new PushdozerServerConfig();
        assertFalse(cfg.isAllowExcavateUnbreakable());
        assertEquals(PushdozerServerConfig.DEFAULT_MAX_BLOCKS_PER_OPERATION, cfg.getMaxBlocksPerOperation());

        PushdozerServerConfig fromJson = PushdozerServerConfig.fromJson(
            "{\"allowExcavateUnbreakable\":true,\"maxBlocksPerOperation\":1000}");
        assertTrue(fromJson.isAllowExcavateUnbreakable());
        assertEquals(1000, fromJson.getMaxBlocksPerOperation());
    }

    @Test
    void legacySmoothWorkModes_migrateCleanlyFromJson() {
        PushdozerConfig raise = PushdozerConfig.fromJson("{\"workMode\":\"SMOOTH_RAISE\"}");
        assertEquals(PushdozerConfig.WorkMode.SMOOTH, raise.getWorkMode());
        assertEquals(PushdozerConfig.SmoothVariant.RAISE, raise.getSmoothVariant());

        PushdozerConfig lower = PushdozerConfig.fromJson("{\"workMode\":\"SMOOTH_LOWER\"}");
        assertEquals(PushdozerConfig.WorkMode.SMOOTH, lower.getWorkMode());
        assertEquals(PushdozerConfig.SmoothVariant.LOWER, lower.getSmoothVariant());

        PushdozerConfig adaptive = PushdozerConfig.fromJson("{\"workMode\":\"ADAPTIVE_SMOOTH\"}");
        assertEquals(PushdozerConfig.WorkMode.SMOOTH, adaptive.getWorkMode());
        assertEquals(PushdozerConfig.SmoothVariant.ADAPTIVE, adaptive.getSmoothVariant());
    }

    @Test
    void serverConfig_enforcesMaxRadiusDisabledModeAndWhitelist() {
        UUID allowedId = UUID.randomUUID();
        UUID blockedId = UUID.randomUUID();

        PushdozerServerConfig serverCfg = new PushdozerServerConfig();
        serverCfg.setMaxBrushRadius(12);
        serverCfg.setWhitelistEnabled(true);
        serverCfg.setAllowedPlayers(Set.of("BuilderA"));
        serverCfg.setDisabledWorkModes(Set.of("FLUID_FILL"));
        PushdozerServerConfig.setInstanceForTest(serverCfg);

        ServerWorld world = Mockito.mock(ServerWorld.class);
        MinecraftServer server = Mockito.mock(MinecraftServer.class);
        Mockito.when(world.getServer()).thenReturn(server);
        Mockito.when(server.isSingleplayer()).thenReturn(false);

        PlayerAbilities abilities = new PlayerAbilities();
        abilities.allowModifyWorld = true;

        ServerPlayerEntity allowedPlayer = Mockito.mock(ServerPlayerEntity.class);
        Mockito.when(allowedPlayer.getUuid()).thenReturn(allowedId);
        Mockito.when(allowedPlayer.getName()).thenReturn(Text.literal("BuilderA"));
        Mockito.when(allowedPlayer.getAbilities()).thenReturn(abilities);
        Mockito.when(allowedPlayer.getEntityWorld()).thenReturn(world);

        ServerPlayerEntity blockedPlayer = Mockito.mock(ServerPlayerEntity.class);
        Mockito.when(blockedPlayer.getUuid()).thenReturn(blockedId);
        Mockito.when(blockedPlayer.getName()).thenReturn(Text.literal("GuestB"));
        Mockito.when(blockedPlayer.getAbilities()).thenReturn(abilities);
        Mockito.when(blockedPlayer.getEntityWorld()).thenReturn(world);

        PushdozerConfig cfg = new PushdozerConfig();
        cfg.setWorkMode(PushdozerConfig.WorkMode.EXCAVATE);
        cfg.setRadius(8);

        // Allowed whitelisted player within radius
        assertTrue(OperationPermissions.checkForTerrainOperation(allowedPlayer, world, cfg));

        // Non-whitelisted player denied
        assertFalse(OperationPermissions.checkForTerrainOperation(blockedPlayer, world, cfg));

        // Disabled mode denied
        cfg.setWorkMode(PushdozerConfig.WorkMode.FLUID_FILL);
        assertFalse(OperationPermissions.checkForTerrainOperation(allowedPlayer, world, cfg));

        // Oversized brush denied by server maxBrushRadius=12 (active geometry footprint)
        cfg.setWorkMode(PushdozerConfig.WorkMode.EXCAVATE);
        cfg.setGeometryType(PushdozerConfig.GeometryType.SPHERE);
        cfg.setSphereRadius(16);
        assertFalse(OperationPermissions.checkForTerrainOperation(allowedPlayer, world, cfg));
    }
}
