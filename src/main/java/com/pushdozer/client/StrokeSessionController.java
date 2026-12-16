package com.pushdozer.client;

import com.pushdozer.items.PushdozerItem;
import com.pushdozer.network.ClientNetworkHandler;
import net.minecraft.client.MinecraftClient;

/**
 * Tracks continuous right-click hold sessions on the client and notifies the server
 * so all operations performed during a single hold-drag-release stroke merge into one undo action.
 */
public final class StrokeSessionController {
    private static boolean strokeActive = false;

    private StrokeSessionController() {
    }

    public static boolean isStrokeActive() {
        return strokeActive;
    }

    public static void tick(MinecraftClient client) {
        boolean shouldBeActive = client != null
            && client.player != null
            && client.world != null
            && client.currentScreen == null
            && isHoldingPushdozer(client)
            && client.options.useKey.isPressed();

        if (shouldBeActive && !strokeActive) {
            strokeActive = true;
            ClientNetworkHandler.sendStrokeState(true);
        } else if (!shouldBeActive && strokeActive) {
            strokeActive = false;
            ClientNetworkHandler.sendStrokeState(false);
        }
    }

    public static void reset() {
        strokeActive = false;
    }

    private static boolean isHoldingPushdozer(MinecraftClient client) {
        return client.player.getMainHandStack().getItem() instanceof PushdozerItem
            || client.player.getOffHandStack().getItem() instanceof PushdozerItem;
    }
}
