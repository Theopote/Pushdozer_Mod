package com.pushdozer.operations;

import com.pushdozer.PushdozerTestBase;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class BlockOperationTickChunkingTest extends PushdozerTestBase {

    @AfterEach
    void clearScheduler() {
        MainThreadScheduler.clearForTest();
    }

    @Test
    void batchSetBlockStates_defersRemainderToNextTickQueue() {
        int totalBlocks = BlockOperation.BLOCKS_PER_TICK + 1; // 1025
        List<BlockPos> positions = new ArrayList<>(totalBlocks);
        List<BlockState> states = new ArrayList<>(totalBlocks);
        BlockState stone = Blocks.STONE.getDefaultState();
        for (int i = 0; i < totalBlocks; i++) {
            positions.add(new BlockPos(i, 64, 0));
            states.add(stone);
        }

        AtomicInteger writes = new AtomicInteger();
        ServerWorld world = mockWorld(writes);

        AtomicBoolean completed = new AtomicBoolean(false);
        boolean sync = BlockOperation.batchSetBlockStates(
            positions, states, world, BlockOperation.BULK_WRITE_FLAGS, () -> completed.set(true)
        );

        assertFalse(sync);
        assertEquals(BlockOperation.BLOCKS_PER_TICK, writes.get());
        assertEquals(1, MainThreadScheduler.pendingCountForTest());
        assertFalse(completed.get());

        MainThreadScheduler.drainQueuedTasks();

        assertEquals(totalBlocks, writes.get());
        assertTrue(completed.get());
        assertEquals(0, MainThreadScheduler.pendingCountForTest());
    }

    @Test
    void batchSetBlockStates_spansMultipleNextTicksWithoutSameTickCollapse() {
        int totalBlocks = (2 * BlockOperation.BLOCKS_PER_TICK) + 1; // 2049
        List<BlockPos> positions = new ArrayList<>(totalBlocks);
        List<BlockState> states = new ArrayList<>(totalBlocks);
        BlockState stone = Blocks.STONE.getDefaultState();
        for (int i = 0; i < totalBlocks; i++) {
            positions.add(new BlockPos(i, 64, 0));
            states.add(stone);
        }

        AtomicInteger writes = new AtomicInteger();
        ServerWorld world = mockWorld(writes);

        AtomicBoolean completed = new AtomicBoolean(false);
        boolean sync = BlockOperation.batchSetBlockStates(
            positions, states, world, BlockOperation.BULK_WRITE_FLAGS, () -> completed.set(true)
        );

        assertFalse(sync);
        assertEquals(BlockOperation.BLOCKS_PER_TICK, writes.get());
        assertFalse(completed.get());

        int drains = 0;
        while (!completed.get() && MainThreadScheduler.pendingCountForTest() > 0 && drains++ < 8) {
            int before = writes.get();
            MainThreadScheduler.drainQueuedTasks();
            assertTrue(writes.get() > before, "each tick should apply another batch");
        }
        assertTrue(completed.get());
        assertEquals(totalBlocks, writes.get());
        assertEquals(0, MainThreadScheduler.pendingCountForTest());
        assertTrue(drains >= 2, "2049 blocks must span more than one deferred tick");
    }

    private static ServerWorld mockWorld(AtomicInteger writes) {
        MainThreadScheduler.clearForTest();
        ServerWorld world = mock(ServerWorld.class);
        MinecraftServer server = mock(MinecraftServer.class);
        when(world.getServer()).thenReturn(server);
        when(world.isChunkLoaded(anyLong())).thenReturn(true);
        when(world.getBlockState(any())).thenReturn(Blocks.DIRT.getDefaultState());
        when(world.setBlockState(any(), any(), anyInt())).thenAnswer(invocation -> {
            writes.incrementAndGet();
            return true;
        });
        return world;
    }
}
