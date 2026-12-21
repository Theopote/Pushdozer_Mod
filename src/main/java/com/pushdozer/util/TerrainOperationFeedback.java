package com.pushdozer.util;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Visible player feedback when terrain operations cannot proceed.
 */
public final class TerrainOperationFeedback {
    private static final Logger LOGGER = LoggerFactory.getLogger("pushdozer");

    private TerrainOperationFeedback() {
    }

    public static void notifyRegionBusy(PlayerEntity player) {
        LOGGER.debug("Terrain operation skipped for {}: target region is busy", player.getName().getString());
        if (player instanceof ServerPlayerEntity serverPlayer) {
            serverPlayer.sendMessage(Text.translatable("pushdozer.message.operation_denied.region_busy"), true);
        }
    }

    public static void notifyUndoConflict(PlayerEntity player) {
        LOGGER.debug("Undo/redo skipped for {}: block state conflict or busy region", player.getName().getString());
        if (player instanceof ServerPlayerEntity serverPlayer) {
            serverPlayer.sendMessage(Text.translatable("pushdozer.message.operation_denied.undo_conflict"), true);
        }
    }

    public static void notifyPartialUndoRedo(PlayerEntity player, boolean isUndo, int applied, int total) {
        LOGGER.debug("Partial {} for {}: {}/{} blocks applied",
            isUndo ? "undo" : "redo", player.getName().getString(), applied, total);
        if (player instanceof ServerPlayerEntity serverPlayer) {
            String key = isUndo
                ? "pushdozer.message.undo_redo.partial.undo"
                : "pushdozer.message.undo_redo.partial.redo";
            serverPlayer.sendMessage(Text.translatable(key, applied, total), true);
        }
    }

    public static void notifyUndoRedoComplete(PlayerEntity player, boolean isUndo, int applied) {
        if (player instanceof ServerPlayerEntity serverPlayer) {
            String key = isUndo
                ? "pushdozer.message.undo_redo.complete.undo"
                : "pushdozer.message.undo_redo.complete.redo";
            serverPlayer.sendMessage(Text.translatable(key, applied), true);
        }
    }

    public static void notifyEmptyBreakableList(PlayerEntity player) {
        LOGGER.debug("Excavation skipped for {}: breakable block list is empty", player.getName().getString());
        if (player instanceof ServerPlayerEntity serverPlayer) {
            serverPlayer.sendMessage(Text.translatable("pushdozer.message.operation_denied.empty_breakable_list"), true);
        }
    }

    public static void notifyEmptyUndoRedo(PlayerEntity player, boolean isUndo) {
        if (player instanceof ServerPlayerEntity serverPlayer) {
            String key = isUndo
                ? "pushdozer.message.undo_redo.empty.undo"
                : "pushdozer.message.undo_redo.empty.redo";
            serverPlayer.sendMessage(Text.translatable(key), true);
        }
    }

    public static void notifyUndoRedoBusy(PlayerEntity player) {
        if (player instanceof ServerPlayerEntity serverPlayer) {
            serverPlayer.sendMessage(Text.translatable("pushdozer.message.undo_redo.busy"), true);
        }
    }

    public static void notifyOperationComplete(PlayerEntity player, String translationKey, Object... args) {
        if (player instanceof ServerPlayerEntity serverPlayer) {
            serverPlayer.sendMessage(Text.translatable(translationKey, args), true);
        }
    }

    public static void notifyShorelineTruncated(PlayerEntity player, boolean distance, boolean vegetation) {
        if (!(player instanceof ServerPlayerEntity serverPlayer)) {
            return;
        }
        if (distance && vegetation) {
            serverPlayer.sendMessage(Text.translatable("pushdozer.message.shoreline.truncated.both"), true);
        } else if (distance) {
            serverPlayer.sendMessage(Text.translatable("pushdozer.message.shoreline.truncated.distance"), true);
        } else if (vegetation) {
            serverPlayer.sendMessage(Text.translatable("pushdozer.message.shoreline.truncated.vegetation"), true);
        }
    }

    public static void notifyInvalidSurfaceConvertConfig(PlayerEntity player) {
        LOGGER.debug("Surface convert skipped for {}: no valid target materials", player.getName().getString());
        if (player instanceof ServerPlayerEntity serverPlayer) {
            serverPlayer.sendMessage(Text.translatable("pushdozer.message.surface_convert.invalid_materials"), true);
        }
    }

    /** Fill/placement rejected a blocked material and fell back to stone (R2-11). */
    public static void notifyFillMaterialReplaced(PlayerEntity player) {
        if (player instanceof ServerPlayerEntity serverPlayer) {
            serverPlayer.sendMessage(Text.translatable("pushdozer.message.fill_material_replaced"), true);
        }
    }

    /** Excavation skipped unbreakable targets because the server gate is off (PD-02). */
    public static void notifyExcavateUnbreakableDenied(PlayerEntity player) {
        if (player instanceof ServerPlayerEntity serverPlayer) {
            serverPlayer.sendMessage(
                Text.translatable("pushdozer.message.operation_denied.excavate_unbreakable"), true);
        }
    }
}
