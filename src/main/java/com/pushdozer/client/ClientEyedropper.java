package com.pushdozer.client;

import com.pushdozer.config.PushdozerConfig;
import com.pushdozer.config.domain.SurfaceConfig;
import com.pushdozer.items.PushdozerItem;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.util.InputUtil;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import org.lwjgl.glfw.GLFW;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Middle-click eyedropper while holding the Pushdozer tool:
 * - Shift + Middle-click: sample aimed block Y as Custom Height
 * - Middle-click: sample aimed block material into the active mode
 *   (Place -> Specific Block, Ramp -> Road Surface, Surface Convert -> Block list, Excavate -> Whitelist)
 */
public final class ClientEyedropper {
    private static final int MAX_SURFACE_BLOCKS = 5;

    public enum PickOutcome {
        PLACE_BLOCK,
        RAMP_BLOCK,
        SURFACE_BLOCK,
        EXCAVATE_ADDED,
        ALREADY_IN_LIST,
        UNSUPPORTED_MODE
    }

    private ClientEyedropper() {
    }

    /**
     * @return true if the middle-click was consumed by Pushdozer (cancels vanilla item pick)
     */
    public static boolean handleMiddleClick() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.player == null || client.world == null || client.currentScreen != null) {
            return false;
        }
        if (!isHoldingPushdozer(client)) {
            return false;
        }

        PushdozerConfig config = PushdozerConfig.getInstance();
        if (config == null) {
            return false;
        }

        HitResult hit = client.player.raycast(config.getMaxOperationDistance(), 1.0F, false);
        if (hit.getType() != HitResult.Type.BLOCK || !(hit instanceof BlockHitResult blockHit)) {
            return false;
        }

        BlockPos targetPos = blockHit.getBlockPos();
        if (isShiftDown(client) || client.player.isSneaking()) {
            applyHeightPick(config, targetPos.getY());
            config.save();
            client.player.sendMessage(
                Text.translatable("pushdozer.message.eyedropper.height_picked", targetPos.getY()),
                true
            );
            return true;
        }

        BlockState state = client.world.getBlockState(targetPos);
        if (state.isAir()) {
            return false;
        }

        Block block = state.getBlock();
        String blockId = Registries.BLOCK.getId(block).toString();
        PickOutcome outcome = applyMaterialPick(config, blockId);
        if (outcome == PickOutcome.UNSUPPORTED_MODE) {
            return false;
        }

        if (outcome != PickOutcome.ALREADY_IN_LIST) {
            config.save();
        }

        Text message = switch (outcome) {
            case PLACE_BLOCK -> Text.translatable("pushdozer.message.eyedropper.place_picked", block.getName());
            case RAMP_BLOCK -> Text.translatable("pushdozer.message.eyedropper.ramp_picked", block.getName());
            case SURFACE_BLOCK -> Text.translatable("pushdozer.message.eyedropper.surface_picked", block.getName());
            case EXCAVATE_ADDED -> Text.translatable("pushdozer.message.eyedropper.excavate_added", block.getName());
            case ALREADY_IN_LIST -> Text.translatable("pushdozer.message.eyedropper.already_in_list", block.getName());
            case UNSUPPORTED_MODE -> Text.empty();
        };
        if (!message.getString().isEmpty()) {
            client.player.sendMessage(message, true);
        }
        return true;
    }

    public static void applyHeightPick(PushdozerConfig config, int targetY) {
        config.setLockedHeight(targetY);
        config.setHeightMode(PushdozerConfig.HeightMode.CUSTOM);
        config.setLockedOnceMode(false);
    }

    public static PickOutcome applyMaterialPick(PushdozerConfig config, String blockId) {
        if (config == null || blockId == null || blockId.isBlank()) {
            return PickOutcome.UNSUPPORTED_MODE;
        }
        PushdozerConfig.WorkMode mode = config.getWorkMode();
        if (mode == null) {
            return PickOutcome.UNSUPPORTED_MODE;
        }

        return switch (mode) {
            case PLACE -> {
                config.setPlaceMode(PushdozerConfig.PlaceMode.NATURAL_BLOCK);
                config.setSelectedNaturalBlockId(blockId);
                yield PickOutcome.PLACE_BLOCK;
            }
            case RAMP_PATH -> {
                config.getRamp().setSurfaceMode(PushdozerConfig.PlaceMode.NATURAL_BLOCK);
                config.getRamp().setSurfaceBlockId(blockId);
                yield PickOutcome.RAMP_BLOCK;
            }
            case SURFACE_CONVERT -> {
                List<SurfaceConfig.SurfaceConvertBlock> list = config.getSurfaceConvertBlocks();
                if (list.stream().anyMatch(b -> blockId.equals(b.getBlockId()))) {
                    yield PickOutcome.ALREADY_IN_LIST;
                }
                if (list.size() <= 1) {
                    list.clear();
                    list.add(new SurfaceConfig.SurfaceConvertBlock(blockId, 100.0f));
                } else {
                    if (list.size() >= MAX_SURFACE_BLOCKS) {
                        list.set(list.size() - 1, new SurfaceConfig.SurfaceConvertBlock(blockId, 0f));
                    } else {
                        list.add(new SurfaceConfig.SurfaceConvertBlock(blockId, 0f));
                    }
                    float equal = 100.0f / list.size();
                    for (SurfaceConfig.SurfaceConvertBlock b : list) {
                        b.setPercentage(equal);
                    }
                }
                yield PickOutcome.SURFACE_BLOCK;
            }
            case EXCAVATE -> {
                Set<String> ids = new LinkedHashSet<>(config.getBrush().getBreakableBlockIds());
                if (!ids.add(blockId)) {
                    yield PickOutcome.ALREADY_IN_LIST;
                }
                config.getBrush().setBreakableBlockIds(ids);
                yield PickOutcome.EXCAVATE_ADDED;
            }
            default -> PickOutcome.UNSUPPORTED_MODE;
        };
    }

    private static boolean isHoldingPushdozer(MinecraftClient client) {
        return client.player.getMainHandStack().getItem() instanceof PushdozerItem
            || client.player.getOffHandStack().getItem() instanceof PushdozerItem;
    }

    private static boolean isShiftDown(MinecraftClient client) {
        return InputUtil.isKeyPressed(client.getWindow(), GLFW.GLFW_KEY_LEFT_SHIFT)
            || InputUtil.isKeyPressed(client.getWindow(), GLFW.GLFW_KEY_RIGHT_SHIFT);
    }
}
