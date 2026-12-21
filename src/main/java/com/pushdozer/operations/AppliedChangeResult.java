package com.pushdozer.operations;

import net.minecraft.block.BlockState;
import net.minecraft.util.math.BlockPos;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Records block writes that actually succeeded on the server.
 * Duplicate positions collapse to first-seen original + last-seen applied (PD-47),
 * so undo restores the pre-operation block instead of an intermediate air write.
 */
public record AppliedChangeResult(
    List<BlockPos> positions,
    List<BlockState> originalStates,
    List<BlockState> appliedStates
) {
    public static AppliedChangeResult empty() {
        return new AppliedChangeResult(List.of(), List.of(), List.of());
    }

    public boolean isEmpty() {
        return positions.isEmpty();
    }

    public AppliedChangeResult mergedWith(AppliedChangeResult other) {
        if (other.isEmpty()) {
            return this;
        }
        if (isEmpty()) {
            return other;
        }
        return collapse(positions, originalStates, appliedStates)
            .mergedWithRaw(other.positions(), other.originalStates(), other.appliedStates());
    }

    /**
     * Collapse parallel change lists so each position appears once:
     * keep the earliest original and the latest applied state.
     */
    public static void collapseInto(List<BlockPos> positions,
                                    List<BlockState> originalStates,
                                    List<BlockState> appliedStates) {
        if (positions.size() <= 1) {
            return;
        }
        AppliedChangeResult collapsed = collapse(positions, originalStates, appliedStates);
        positions.clear();
        originalStates.clear();
        appliedStates.clear();
        positions.addAll(collapsed.positions());
        originalStates.addAll(collapsed.originalStates());
        appliedStates.addAll(collapsed.appliedStates());
    }

    private static AppliedChangeResult collapse(List<BlockPos> positions,
                                                List<BlockState> originalStates,
                                                List<BlockState> appliedStates) {
        Map<BlockPos, BlockState> originals = new LinkedHashMap<>();
        Map<BlockPos, BlockState> applied = new LinkedHashMap<>();
        int count = Math.min(positions.size(), Math.min(originalStates.size(), appliedStates.size()));
        for (int i = 0; i < count; i++) {
            BlockPos pos = positions.get(i).toImmutable();
            originals.putIfAbsent(pos, originalStates.get(i));
            applied.put(pos, appliedStates.get(i));
        }
        List<BlockPos> outPos = new ArrayList<>(originals.size());
        List<BlockState> outOrig = new ArrayList<>(originals.size());
        List<BlockState> outApplied = new ArrayList<>(originals.size());
        for (Map.Entry<BlockPos, BlockState> entry : originals.entrySet()) {
            BlockPos pos = entry.getKey();
            outPos.add(pos);
            outOrig.add(entry.getValue());
            outApplied.add(applied.get(pos));
        }
        return new AppliedChangeResult(List.copyOf(outPos), List.copyOf(outOrig), List.copyOf(outApplied));
    }

    private AppliedChangeResult mergedWithRaw(List<BlockPos> otherPositions,
                                              List<BlockState> otherOriginals,
                                              List<BlockState> otherApplied) {
        Map<BlockPos, BlockState> originals = new LinkedHashMap<>();
        Map<BlockPos, BlockState> applied = new LinkedHashMap<>();
        appendCollapsed(originals, applied, positions, originalStates, appliedStates);
        appendCollapsed(originals, applied, otherPositions, otherOriginals, otherApplied);

        List<BlockPos> outPos = new ArrayList<>(originals.size());
        List<BlockState> outOrig = new ArrayList<>(originals.size());
        List<BlockState> outApplied = new ArrayList<>(originals.size());
        for (Map.Entry<BlockPos, BlockState> entry : originals.entrySet()) {
            BlockPos pos = entry.getKey();
            outPos.add(pos);
            outOrig.add(entry.getValue());
            outApplied.add(applied.get(pos));
        }
        return new AppliedChangeResult(List.copyOf(outPos), List.copyOf(outOrig), List.copyOf(outApplied));
    }

    private static void appendCollapsed(Map<BlockPos, BlockState> originals,
                                        Map<BlockPos, BlockState> applied,
                                        List<BlockPos> positions,
                                        List<BlockState> originalStates,
                                        List<BlockState> appliedStates) {
        int count = Math.min(positions.size(), Math.min(originalStates.size(), appliedStates.size()));
        for (int i = 0; i < count; i++) {
            BlockPos pos = positions.get(i).toImmutable();
            originals.putIfAbsent(pos, originalStates.get(i));
            applied.put(pos, appliedStates.get(i));
        }
    }

    static final class Builder {
        private final Map<BlockPos, Integer> indexByPos = new LinkedHashMap<>();
        private final List<BlockPos> positions = new ArrayList<>();
        private final List<BlockState> originalStates = new ArrayList<>();
        private final List<BlockState> appliedStates = new ArrayList<>();

        void addSuccess(BlockPos pos, BlockState original, BlockState applied) {
            BlockPos key = pos.toImmutable();
            Integer existing = indexByPos.get(key);
            if (existing == null) {
                indexByPos.put(key, positions.size());
                positions.add(key);
                originalStates.add(original);
                appliedStates.add(applied);
                return;
            }
            // Keep first-seen original (true pre-op state); update to latest applied.
            appliedStates.set(existing, applied);
        }

        AppliedChangeResult build() {
            return new AppliedChangeResult(
                List.copyOf(positions),
                List.copyOf(originalStates),
                List.copyOf(appliedStates)
            );
        }

        void mergeFrom(AppliedChangeResult result) {
            int count = Math.min(result.positions().size(),
                Math.min(result.originalStates().size(), result.appliedStates().size()));
            for (int i = 0; i < count; i++) {
                addSuccess(result.positions().get(i), result.originalStates().get(i), result.appliedStates().get(i));
            }
        }
    }
}
