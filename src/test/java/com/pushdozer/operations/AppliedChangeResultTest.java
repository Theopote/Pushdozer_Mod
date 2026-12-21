package com.pushdozer.operations;

import com.pushdozer.PushdozerTestBase;
import net.minecraft.block.Blocks;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AppliedChangeResultTest extends PushdozerTestBase {

    @Test
    void mergedWithCombinesBothResults() {
        AppliedChangeResult first = new AppliedChangeResult(
            java.util.List.of(new BlockPos(0, 64, 0)),
            java.util.List.of(Blocks.STONE.getDefaultState()),
            java.util.List.of(Blocks.DIRT.getDefaultState())
        );
        AppliedChangeResult second = new AppliedChangeResult(
            java.util.List.of(new BlockPos(1, 64, 0)),
            java.util.List.of(Blocks.GRASS_BLOCK.getDefaultState()),
            java.util.List.of(Blocks.SAND.getDefaultState())
        );

        AppliedChangeResult merged = first.mergedWith(second);

        assertEquals(2, merged.positions().size());
        assertEquals(new BlockPos(0, 64, 0), merged.positions().get(0));
        assertEquals(new BlockPos(1, 64, 0), merged.positions().get(1));
    }

    @Test
    void emptyMergedWithReturnsOther() {
        AppliedChangeResult other = new AppliedChangeResult(
            java.util.List.of(new BlockPos(0, 64, 0)),
            java.util.List.of(Blocks.STONE.getDefaultState()),
            java.util.List.of(Blocks.AIR.getDefaultState())
        );

        assertEquals(other, AppliedChangeResult.empty().mergedWith(other));
        assertTrue(AppliedChangeResult.empty().isEmpty());
    }

    @Test
    void mergedWith_dedupesSamePositionKeepingFirstOriginalAndLastApplied() {
        BlockPos pos = new BlockPos(0, 64, 0);
        AppliedChangeResult vegetationClear = new AppliedChangeResult(
            java.util.List.of(pos),
            java.util.List.of(Blocks.SHORT_GRASS.getDefaultState()),
            java.util.List.of(Blocks.AIR.getDefaultState())
        );
        AppliedChangeResult heightRaise = new AppliedChangeResult(
            java.util.List.of(pos),
            java.util.List.of(Blocks.AIR.getDefaultState()),
            java.util.List.of(Blocks.DIRT.getDefaultState())
        );

        AppliedChangeResult merged = vegetationClear.mergedWith(heightRaise);

        assertEquals(1, merged.positions().size());
        assertEquals(pos, merged.positions().getFirst());
        assertEquals(Blocks.SHORT_GRASS.getDefaultState(), merged.originalStates().getFirst());
        assertEquals(Blocks.DIRT.getDefaultState(), merged.appliedStates().getFirst());
    }

    @Test
    void builder_dedupesRepeatedWritesToSamePosition() {
        BlockPos pos = new BlockPos(1, 70, 2);
        AppliedChangeResult.Builder builder = new AppliedChangeResult.Builder();
        builder.addSuccess(pos, Blocks.POPPY.getDefaultState(), Blocks.AIR.getDefaultState());
        builder.addSuccess(pos, Blocks.AIR.getDefaultState(), Blocks.GRASS_BLOCK.getDefaultState());

        AppliedChangeResult result = builder.build();

        assertEquals(1, result.positions().size());
        assertEquals(Blocks.POPPY.getDefaultState(), result.originalStates().getFirst());
        assertEquals(Blocks.GRASS_BLOCK.getDefaultState(), result.appliedStates().getFirst());
    }

    @Test
    void collapseInto_keepsFirstOriginalAndLastApplied() {
        java.util.List<BlockPos> positions = new java.util.ArrayList<>();
        java.util.List<net.minecraft.block.BlockState> originals = new java.util.ArrayList<>();
        java.util.List<net.minecraft.block.BlockState> applied = new java.util.ArrayList<>();
        BlockPos pos = new BlockPos(3, 64, 3);
        positions.add(pos);
        originals.add(Blocks.FERN.getDefaultState());
        applied.add(Blocks.AIR.getDefaultState());
        positions.add(pos);
        originals.add(Blocks.FERN.getDefaultState());
        applied.add(Blocks.STONE.getDefaultState());

        AppliedChangeResult.collapseInto(positions, originals, applied);

        assertEquals(1, positions.size());
        assertEquals(Blocks.FERN.getDefaultState(), originals.getFirst());
        assertEquals(Blocks.STONE.getDefaultState(), applied.getFirst());
    }
}
