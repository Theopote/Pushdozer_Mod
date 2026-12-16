package com.pushdozer.operations;

import com.pushdozer.PushdozerTestBase;
import net.minecraft.block.BlockState;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class StrokeUndoMergeTest extends PushdozerTestBase {

    @Test
    void merge_preservesEarliestOriginalAndLatestNewState() {
        BlockPos shared = new BlockPos(1, 64, 1);
        BlockPos onlyFirst = new BlockPos(2, 64, 1);
        BlockPos onlySecond = new BlockPos(3, 64, 1);

        BlockState stateA = mock(BlockState.class);
        BlockState stateB = mock(BlockState.class);
        BlockState stateC = mock(BlockState.class);

        UndoAction first = new UndoAction(
            UndoAction.ActionType.SMOOTH,
            World.OVERWORLD,
            List.of(shared, onlyFirst),
            List.of(stateA, stateA),
            List.of(stateB, stateB)
        );
        UndoAction second = new UndoAction(
            UndoAction.ActionType.SMOOTH,
            World.OVERWORLD,
            List.of(shared, onlySecond),
            List.of(stateB, stateA),
            List.of(stateC, stateC)
        );

        UndoAction merged = UndoAction.merge(first, second);
        assertNotNull(merged);
        assertEquals(List.of(shared, onlyFirst, onlySecond), merged.getPositions());
        assertEquals(List.of(stateA, stateA, stateA), merged.getOriginalStates());
        assertEquals(List.of(stateC, stateB, stateC), merged.getNewStates());
    }

    @Test
    void merge_dropsCancelledOutPositions() {
        BlockPos pos = new BlockPos(10, 64, 10);
        BlockState stateA = mock(BlockState.class);
        BlockState stateB = mock(BlockState.class);

        UndoAction first = new UndoAction(UndoAction.ActionType.PLACE, World.OVERWORLD, List.of(pos), List.of(stateA), List.of(stateB));
        UndoAction second = new UndoAction(UndoAction.ActionType.BREAK, World.OVERWORLD, List.of(pos), List.of(stateB), List.of(stateA));

        assertNull(UndoAction.merge(first, second));
    }

    @Test
    void undoRedoManager_mergesMultipleActionsWithinOneStrokeAndSeparatesNextStroke() {
        UndoRedoManager manager = new UndoRedoManager();
        PlayerEntity player = mock(PlayerEntity.class);
        World world = mock(World.class);
        when(world.getRegistryKey()).thenReturn(World.OVERWORLD);
        when(player.getUuid()).thenReturn(UUID.randomUUID());
        when(player.getName()).thenReturn(Text.literal("Builder"));
        when(player.getEntityWorld()).thenReturn(world);

        BlockState stateA = mock(BlockState.class);
        BlockState stateB = mock(BlockState.class);
        BlockState stateC = mock(BlockState.class);

        UndoAction step1 = new UndoAction(UndoAction.ActionType.SMOOTH, World.OVERWORLD, List.of(new BlockPos(0, 64, 0)), List.of(stateA), List.of(stateB));
        UndoAction step2 = new UndoAction(UndoAction.ActionType.SMOOTH, World.OVERWORLD, List.of(new BlockPos(1, 64, 0)), List.of(stateA), List.of(stateB));
        UndoAction step3 = new UndoAction(UndoAction.ActionType.SMOOTH, World.OVERWORLD, List.of(new BlockPos(0, 64, 0)), List.of(stateB), List.of(stateC));

        // Stroke 1: 3 operations -> merged into 1 undo entry
        manager.beginStroke(player);
        manager.pushUndoAction(player, step1);
        manager.pushUndoAction(player, step2);
        manager.pushUndoAction(player, step3);
        manager.endStroke(player);

        assertEquals(1, manager.getUndoStackSize(player));

        // Stroke 2: starts fresh -> 2 undo entries total
        UndoAction stroke2Step = new UndoAction(UndoAction.ActionType.SMOOTH, World.OVERWORLD, List.of(new BlockPos(5, 64, 5)), List.of(stateA), List.of(stateC));
        manager.beginStroke(player);
        manager.pushUndoAction(player, stroke2Step);
        manager.endStroke(player);

        assertEquals(2, manager.getUndoStackSize(player));
    }
}
