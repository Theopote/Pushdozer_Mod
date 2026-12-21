package com.pushdozer.util;

import com.pushdozer.PushdozerTestBase;
import com.pushdozer.config.PushdozerConfig;
import com.pushdozer.config.PushdozerServerConfig;
import net.minecraft.entity.player.PlayerAbilities;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OperationPermissionsTest extends PushdozerTestBase {

    @AfterEach
    void resetServerConfig() {
        PushdozerServerConfig.setInstanceForTest(null);
        PushdozerServerConfig.getInstance();
    }

    @Test
    void allowsValidBrushSizeInMultiplayer() {
        ServerPlayerEntity player = mockPlayer();
        ServerWorld world = Mockito.mock(ServerWorld.class);
        MinecraftServer server = Mockito.mock(MinecraftServer.class);
        PushdozerConfig config = new PushdozerConfig();
        config.setRadius(PushdozerConfig.MAX_BRUSH_RADIUS);

        Mockito.when(world.getServer()).thenReturn(server);
        Mockito.when(server.isSingleplayer()).thenReturn(false);
        Mockito.when(player.getEntityWorld()).thenReturn(world);

        assertTrue(OperationPermissions.checkForTerrainOperation(player, world, config));
    }

    @Test
    void lanGuestDoesNotBypassServerLimits() {
        PushdozerServerConfig locked = new PushdozerServerConfig();
        locked.setMinPermissionLevel(2);
        PushdozerServerConfig.setInstanceForTest(locked);

        ServerPlayerEntity guest = mockPlayer();
        Mockito.when(guest.hasPermissionLevel(2)).thenReturn(false);
        ServerWorld world = Mockito.mock(ServerWorld.class);
        MinecraftServer server = Mockito.mock(MinecraftServer.class);
        Mockito.when(world.getServer()).thenReturn(server);
        Mockito.when(server.isSingleplayer()).thenReturn(true);
        Mockito.when(server.isHost(Mockito.any())).thenReturn(false);
        Mockito.when(guest.getEntityWorld()).thenReturn(world);

        PushdozerConfig config = new PushdozerConfig();
        assertFalse(OperationPermissions.checkForTerrainOperation(guest, world, config));
    }

    @Test
    void integratedHostStillBypassesServerLimits() {
        PushdozerServerConfig locked = new PushdozerServerConfig();
        locked.setMinPermissionLevel(4);
        PushdozerServerConfig.setInstanceForTest(locked);

        ServerPlayerEntity host = mockPlayer();
        ServerWorld world = Mockito.mock(ServerWorld.class);
        MinecraftServer server = Mockito.mock(MinecraftServer.class);
        Mockito.when(world.getServer()).thenReturn(server);
        Mockito.when(server.isSingleplayer()).thenReturn(true);
        Mockito.when(server.isHost(Mockito.any())).thenReturn(true);
        Mockito.when(host.getEntityWorld()).thenReturn(world);

        PushdozerConfig config = new PushdozerConfig();
        assertTrue(OperationPermissions.checkForTerrainOperation(host, world, config));
    }

    @Test
    void deniesOversizedBrushAndNotifiesPlayer() {
        ServerPlayerEntity player = mockPlayer();
        Mockito.when(player.getName()).thenReturn(Text.literal("test"));

        assertFalse(OperationPermissions.checkBrushRadius(player, PushdozerConfig.MAX_BRUSH_RADIUS + 1));
        Mockito.verify(player).sendMessage(Mockito.any(), Mockito.eq(true));
    }

    @Test
    void deniesOversizedVolumeBudget() {
        PushdozerServerConfig serverCfg = new PushdozerServerConfig();
        serverCfg.setMaxBlocksPerOperation(1_000);
        PushdozerServerConfig.setInstanceForTest(serverCfg);

        ServerPlayerEntity player = mockPlayer();
        Mockito.when(player.getName()).thenReturn(Text.literal("test"));
        ServerWorld world = Mockito.mock(ServerWorld.class);
        MinecraftServer server = Mockito.mock(MinecraftServer.class);
        Mockito.when(world.getServer()).thenReturn(server);
        Mockito.when(server.isSingleplayer()).thenReturn(false);
        Mockito.when(player.getEntityWorld()).thenReturn(world);

        PushdozerConfig config = new PushdozerConfig();
        config.setGeometryType(PushdozerConfig.GeometryType.SPHERE);
        config.setSphereRadius(32);

        assertFalse(OperationPermissions.checkForTerrainOperation(player, world, config));
        Mockito.verify(player).sendMessage(Mockito.any(), Mockito.eq(true));
    }

    @Test
    void activeBrushDimensionIgnoresUnusedGeometryFields() {
        PushdozerConfig config = new PushdozerConfig();
        config.setGeometryType(PushdozerConfig.GeometryType.BOX);
        config.setLength(3);
        config.setWidth(3);
        config.setBoxHeight(3);
        config.setSphereRadius(64);

        assertTrue(config.getActiveBrushDimension() <= 3);
        assertTrue(config.getLargestBrushDimension() >= 64);
    }

    private static ServerPlayerEntity mockPlayer() {
        ServerPlayerEntity player = Mockito.mock(ServerPlayerEntity.class);
        PlayerAbilities abilities = new PlayerAbilities();
        abilities.allowModifyWorld = true;
        Mockito.when(player.getAbilities()).thenReturn(abilities);
        Mockito.when(player.getName()).thenReturn(Text.literal("tester"));
        return player;
    }
}
