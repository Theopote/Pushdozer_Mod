package com.pushdozer.items.handlers;

import com.pushdozer.PushdozerTestBase;
import com.pushdozer.util.BlockSafetyPolicy;
import net.minecraft.block.Blocks;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RampPathHandlerTest extends PushdozerTestBase {

    @Test
    void computeRampColumns_interpolatesHeightLinearlyAlongCenterline() {
        BlockPos start = new BlockPos(0, 60, 0);
        BlockPos end = new BlockPos(10, 70, 0);

        List<RampPathHandler.RampColumn> columns = RampPathHandler.computeRampColumns(start, end, 3, 0);
        assertFalse(columns.isEmpty());

        Optional<RampPathHandler.RampColumn> startCol = columns.stream()
            .filter(c -> c.x() == 0 && c.z() == 0).findFirst();
        Optional<RampPathHandler.RampColumn> midCol = columns.stream()
            .filter(c -> c.x() == 5 && c.z() == 0).findFirst();
        Optional<RampPathHandler.RampColumn> endCol = columns.stream()
            .filter(c -> c.x() == 10 && c.z() == 0).findFirst();

        assertTrue(startCol.isPresent());
        assertTrue(midCol.isPresent());
        assertTrue(endCol.isPresent());

        assertEquals(60, startCol.get().rampY());
        assertEquals(65, midCol.get().rampY());
        assertEquals(70, endCol.get().rampY());
        assertTrue(midCol.get().isCore());
    }

    @Test
    void computeRampColumns_includesSoftEdgeBlendColumns() {
        BlockPos start = new BlockPos(0, 64, 0);
        BlockPos end = new BlockPos(8, 64, 0);

        List<RampPathHandler.RampColumn> columns = RampPathHandler.computeRampColumns(start, end, 2, 3);
        boolean hasCore = columns.stream().anyMatch(RampPathHandler.RampColumn::isCore);
        boolean hasSoftEdge = columns.stream().anyMatch(c -> !c.isCore() && c.edgeBlend() > 0.0 && c.edgeBlend() < 1.0);

        assertTrue(hasCore);
        assertTrue(hasSoftEdge);
    }

    @Test
    void computeRampColumns_evenWidthMatchesExactColumnCount() {
        BlockPos start = new BlockPos(0, 64, 0);
        BlockPos end = new BlockPos(20, 64, 0);

        for (int width : new int[] {1, 2, 3, 4, 5, 8}) {
            List<RampPathHandler.RampColumn> columns = RampPathHandler.computeRampColumns(start, end, width, 0);
            long coreAtMid = columns.stream()
                .filter(RampPathHandler.RampColumn::isCore)
                .filter(c -> c.x() == 10)
                .count();
            assertEquals(width, coreAtMid, "width=" + width + " should span exactly that many core columns");
        }
    }

    @Test
    void computeRampColumns_doesNotExtendCorePastStartOrEnd() {
        BlockPos start = new BlockPos(0, 64, 0);
        BlockPos end = new BlockPos(10, 64, 0);

        List<RampPathHandler.RampColumn> columns = RampPathHandler.computeRampColumns(start, end, 10, 4);
        boolean anyCoreBeforeStart = columns.stream().anyMatch(c -> c.isCore() && c.x() < 0);
        boolean anyCoreAfterEnd = columns.stream().anyMatch(c -> c.isCore() && c.x() > 10);

        assertFalse(anyCoreBeforeStart, "Core ramp should not protrude behind start point");
        assertFalse(anyCoreAfterEnd, "Core ramp should not protrude past end point");
    }

    @Test
    void rampPlacementOverwritePolicyAllowsAirButProtectsBedrockAndChests() {
        assertFalse(BlockSafetyPolicy.isProtectedFromOverwrite(Blocks.AIR.getDefaultState()),
            "Ramp fill must be allowed to place surface and subsurface blocks into air");
        assertTrue(BlockSafetyPolicy.isProtectedFromOverwrite(Blocks.BEDROCK.getDefaultState()));
        assertTrue(BlockSafetyPolicy.isProtectedFromOverwrite(Blocks.CHEST.getDefaultState()));
    }
}
