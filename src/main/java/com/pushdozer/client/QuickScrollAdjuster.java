package com.pushdozer.client;

import com.pushdozer.config.PushdozerConfig;
import com.pushdozer.items.PushdozerItem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;
import org.lwjgl.glfw.GLFW;

/**
 * Handles modifier + mouse scroll wheel quick adjustments while holding the Pushdozer tool:
 * - Ctrl + Scroll: adjust current brush shape dimensions (+Shift for faster 3-block steps)
 * - Alt + Scroll: adjust maximum operation distance (+Shift for faster 5-block steps)
 */
public final class QuickScrollAdjuster {
    private static final long SAVE_DEBOUNCE_MS = 250L;

    private static boolean pendingSave = false;
    private static long lastAdjustedAtMs = 0L;

    private QuickScrollAdjuster() {
    }

    /**
     * @return true if the scroll event was consumed (cancels hotbar scrolling)
     */
    public static boolean handleMouseScroll(double vertical) {
        if (vertical == 0.0) {
            return false;
        }
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.player == null || client.world == null || client.currentScreen != null) {
            return false;
        }
        if (!isHoldingPushdozer(client)) {
            return false;
        }

        boolean ctrlDown = isCtrlDown(client);
        boolean altDown = isAltDown(client);
        if (!ctrlDown && !altDown) {
            return false;
        }

        boolean shiftDown = isShiftDown(client);
        int direction = vertical > 0 ? 1 : -1;
        PushdozerConfig config = PushdozerConfig.getInstance();

        if (ctrlDown) {
            int step = direction * (shiftDown ? 3 : 1);
            adjustBrushSize(client, config, step);
            markPendingSave();
            return true;
        }

        int step = direction * (shiftDown ? 5 : 1);
        adjustDistance(client, config, step);
        markPendingSave();
        return true;
    }

    public static void tick() {
        if (pendingSave && System.currentTimeMillis() - lastAdjustedAtMs >= SAVE_DEBOUNCE_MS) {
            pendingSave = false;
            PushdozerConfig.getInstance().save();
        }
    }

    /**
     * Flush pending disk save before an operation. Network sync already happens on each adjust (PD-28);
     * this only ensures the debounced local file write is not left pending across a use.
     */
    public static void flushPending() {
        if (!pendingSave) {
            return;
        }
        pendingSave = false;
        PushdozerConfig.getInstance().save();
    }

    static boolean adjustBrushSize(PushdozerConfig config, int delta) {
        PushdozerConfig.GeometryType type = config.getGeometryType();
        if (type == null) {
            type = PushdozerConfig.GeometryType.SPHERE;
            config.setGeometryType(type);
        }

        return switch (type) {
            case SPHERE -> {
                int next = clampBrush(config.getSphereRadius() + delta);
                boolean changed = next != config.getSphereRadius();
                config.setSphereRadius(next);
                yield changed;
            }
            case BOX -> {
                int nextL = clampBrush(config.getLength() + delta);
                int nextW = clampBrush(config.getWidth() + delta);
                int nextH = clampBrush(config.getBoxHeight() + delta);
                boolean changed = nextL != config.getLength() || nextW != config.getWidth() || nextH != config.getBoxHeight();
                config.setLength(nextL);
                config.setWidth(nextW);
                config.setBoxHeight(nextH);
                yield changed;
            }
            case OCTAHEDRON -> {
                int next = clampBrush(config.getOctahedronRadius() + delta);
                boolean changed = next != config.getOctahedronRadius();
                config.setOctahedronRadius(next);
                yield changed;
            }
            case CYLINDER -> {
                int nextR = clampBrush(config.getCylinderRadius() + delta);
                int nextH = clampBrush(config.getCylinderHeight() + delta);
                boolean changed = nextR != config.getCylinderRadius() || nextH != config.getCylinderHeight();
                config.setCylinderRadius(nextR);
                config.setCylinderHeight(nextH);
                yield changed;
            }
            case CONE -> {
                int nextR = clampBrush(config.getConeRadius() + delta);
                int nextH = clampBrush(config.getConeHeight() + delta);
                boolean changed = nextR != config.getConeRadius() || nextH != config.getConeHeight();
                config.setConeRadius(nextR);
                config.setConeHeight(nextH);
                yield changed;
            }
            case ELLIPSOID -> {
                int nextL = clampBrush(config.getLength() + delta);
                int nextW = clampBrush(config.getWidth() + delta);
                int nextH = clampBrush(config.getEllipsoidHeight() + delta);
                boolean changed = nextL != config.getLength() || nextW != config.getWidth() || nextH != config.getEllipsoidHeight();
                config.setLength(nextL);
                config.setWidth(nextW);
                config.setEllipsoidHeight(nextH);
                yield changed;
            }
            case TETRAHEDRON -> {
                int next = clampBrush(config.getTetrahedronEdgeLength() + delta);
                boolean changed = next != config.getTetrahedronEdgeLength();
                config.setTetrahedronEdgeLength(next);
                yield changed;
            }
            case TRIANGULAR_PRISM -> {
                int nextS = clampBrush(config.getTriangularPrismSideLength() + delta);
                int nextH = clampBrush(config.getTriangularPrismHeight() + delta);
                boolean changed = nextS != config.getTriangularPrismSideLength() || nextH != config.getTriangularPrismHeight();
                config.setTriangularPrismSideLength(nextS);
                config.setTriangularPrismHeight(nextH);
                yield changed;
            }
        };
    }

    private static void adjustBrushSize(MinecraftClient client, PushdozerConfig config, int delta) {
        adjustBrushSize(config, delta);
        PushdozerConfig.GeometryType type = config.getGeometryType();
        String dims = PushdozerHudOverlay.formatBrushDimensions(config, type);
        if (client.player != null) {
            client.player.sendMessage(
                Text.translatable("pushdozer.message.brush_size_adjusted", type.getDisplayText(), dims),
                true
            );
        }
    }

    private static void adjustDistance(MinecraftClient client, PushdozerConfig config, int delta) {
        int next = MathHelper.clamp(config.getMaxOperationDistance() + delta, 1, PushdozerConfig.MAX_OPERATION_DISTANCE);
        config.setMaxOperationDistance(next);
        if (client.player != null) {
            client.player.sendMessage(
                Text.translatable("pushdozer.message.maximum_distance", next),
                true
            );
        }
    }

    private static int clampBrush(int value) {
        return MathHelper.clamp(value, PushdozerConfig.MIN_BRUSH_RADIUS, PushdozerConfig.MAX_BRUSH_RADIUS);
    }

    private static void markPendingSave() {
        // Sync immediately so right-click within the debounce window uses the new size (PD-28).
        // Disk write stays debounced via tick().
        PushdozerConfig.getInstance().syncToServer();
        pendingSave = true;
        lastAdjustedAtMs = System.currentTimeMillis();
    }

    private static boolean isHoldingPushdozer(MinecraftClient client) {
        if (client.player == null) {
            return false;
        }
        return client.player.getMainHandStack().getItem() instanceof PushdozerItem
            || client.player.getOffHandStack().getItem() instanceof PushdozerItem;
    }

    private static boolean isCtrlDown(MinecraftClient client) {
        return InputUtil.isKeyPressed(client.getWindow(), GLFW.GLFW_KEY_LEFT_CONTROL)
            || InputUtil.isKeyPressed(client.getWindow(), GLFW.GLFW_KEY_RIGHT_CONTROL);
    }

    private static boolean isAltDown(MinecraftClient client) {
        return InputUtil.isKeyPressed(client.getWindow(), GLFW.GLFW_KEY_LEFT_ALT)
            || InputUtil.isKeyPressed(client.getWindow(), GLFW.GLFW_KEY_RIGHT_ALT);
    }

    private static boolean isShiftDown(MinecraftClient client) {
        return InputUtil.isKeyPressed(client.getWindow(), GLFW.GLFW_KEY_LEFT_SHIFT)
            || InputUtil.isKeyPressed(client.getWindow(), GLFW.GLFW_KEY_RIGHT_SHIFT);
    }
}
