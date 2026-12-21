package com.pushdozer.items.handlers;

import com.pushdozer.PushdozerTestBase;
import com.pushdozer.config.PushdozerConfig;
import com.pushdozer.config.PushdozerServerConfig;
import com.pushdozer.util.OperationPermissions;
import net.minecraft.block.Blocks;
import net.minecraft.entity.player.PlayerAbilities;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ExcavationHandlerTest extends PushdozerTestBase {

    @AfterEach
    void resetServerConfig() {
        PushdozerServerConfig.setInstanceForTest(new PushdozerServerConfig());
    }

    @Test
    void handleExcavation_returnsEmptyWhenPermissionDenied() {
        ServerWorld world = Mockito.mock(ServerWorld.class);
        PushdozerConfig config = new PushdozerConfig();

        try (MockedStatic<OperationPermissions> permissions = Mockito.mockStatic(OperationPermissions.class)) {
            permissions.when(() -> OperationPermissions.checkForTerrainOperation(Mockito.any(), Mockito.eq(world), Mockito.eq(config)))
                .thenReturn(false);

            List<BlockPos> result = new ExcavationHandler().handleExcavation(null, world, config);

            assertTrue(result.isEmpty());
            permissions.verify(() -> OperationPermissions.checkForTerrainOperation(Mockito.any(), Mockito.eq(world), Mockito.eq(config)));
        }
    }

    @Test
    void excavateBlocksAt_rejectsBedrockWhenAllowExcavateUnbreakableIsOff() {
        PushdozerServerConfig serverCfg = new PushdozerServerConfig();
        serverCfg.setAllowExcavateUnbreakable(false);
        PushdozerServerConfig.setInstanceForTest(serverCfg);

        MinecraftServer server = mock(MinecraftServer.class);
        ServerWorld world = mock(ServerWorld.class);
        when(world.getServer()).thenReturn(server);
        when(world.isChunkLoaded(anyLong())).thenReturn(true);
        when(world.getBottomY()).thenReturn(-64);
        when(world.getHeight()).thenReturn(384);
        BlockPos bedrockPos = new BlockPos(0, 64, 0);
        when(world.getBlockState(bedrockPos)).thenReturn(Blocks.BEDROCK.getDefaultState());

        ServerPlayerEntity player = mock(ServerPlayerEntity.class);
        when(player.getUuid()).thenReturn(UUID.randomUUID());
        when(player.getName()).thenReturn(net.minecraft.text.Text.literal("test"));
        PlayerAbilities abilities = new PlayerAbilities();
        abilities.allowModifyWorld = true;
        when(player.getAbilities()).thenReturn(abilities);
        when(world.canEntityModifyAt(eq(player), any())).thenReturn(true);

        PushdozerConfig config = new PushdozerConfig();
        config.setBreakableBlocks(List.of(Blocks.BEDROCK));
        config.setHeightMode(PushdozerConfig.HeightMode.NO_LIMIT);

        try (MockedStatic<OperationPermissions> permissions = Mockito.mockStatic(OperationPermissions.class, Mockito.CALLS_REAL_METHODS)) {
            permissions.when(() -> OperationPermissions.checkForTerrainOperation(eq(player), eq(world), eq(config)))
                .thenReturn(true);

            new ExcavationHandler().excavateBlocksAt(player, world, config, List.of(bedrockPos));
        }

        verify(world, never()).setBlockState(any(), any(), Mockito.anyInt());
    }

    @Test
    void excavateBlocksAt_allowsBedrockWhenServerOptsIn() {
        PushdozerServerConfig serverCfg = new PushdozerServerConfig();
        serverCfg.setAllowExcavateUnbreakable(true);
        PushdozerServerConfig.setInstanceForTest(serverCfg);

        MinecraftServer server = mock(MinecraftServer.class);
        ServerWorld world = mock(ServerWorld.class);
        when(world.getServer()).thenReturn(server);
        when(world.isChunkLoaded(anyLong())).thenReturn(true);
        when(world.getBottomY()).thenReturn(-64);
        when(world.getHeight()).thenReturn(384);
        when(world.getRegistryKey()).thenReturn(net.minecraft.world.World.OVERWORLD);
        when(world.getLightingProvider()).thenReturn(mock(net.minecraft.world.chunk.light.LightingProvider.class));
        BlockPos bedrockPos = new BlockPos(0, 64, 0);
        when(world.getBlockState(any())).thenReturn(Blocks.BEDROCK.getDefaultState());
        when(world.setBlockState(any(), any(), Mockito.anyInt())).thenReturn(true);

        ServerPlayerEntity player = mock(ServerPlayerEntity.class);
        when(player.getUuid()).thenReturn(UUID.randomUUID());
        when(player.getName()).thenReturn(net.minecraft.text.Text.literal("test"));
        PlayerAbilities abilities = new PlayerAbilities();
        abilities.allowModifyWorld = true;
        when(player.getAbilities()).thenReturn(abilities);
        when(world.canEntityModifyAt(eq(player), any())).thenReturn(true);

        PushdozerConfig config = new PushdozerConfig();
        config.setBreakableBlocks(List.of(Blocks.BEDROCK));
        config.setHeightMode(PushdozerConfig.HeightMode.NO_LIMIT);

        try (MockedStatic<OperationPermissions> permissions = Mockito.mockStatic(OperationPermissions.class, Mockito.CALLS_REAL_METHODS)) {
            permissions.when(() -> OperationPermissions.checkForTerrainOperation(eq(player), eq(world), eq(config)))
                .thenReturn(true);

            new ExcavationHandler().excavateBlocksAt(player, world, config, List.of(bedrockPos));
        }

        verify(world).setBlockState(eq(bedrockPos), eq(Blocks.AIR.getDefaultState()), Mockito.anyInt());
    }
}
