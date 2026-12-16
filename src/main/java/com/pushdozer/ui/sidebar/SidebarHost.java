package com.pushdozer.ui.sidebar;

import com.pushdozer.ui.screens.PushdozerConfigScreen;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.text.Text;

/**
 * Callback interface exposed by {@link PushdozerConfigScreen} to sidebar sections.
 */
public interface SidebarHost {
    PushdozerConfigScreen getScreen();

    MinecraftClient getClient();

    TextRenderer resolveTextRenderer();

    void toggleFlyout(FlyoutSelectionPopup<?> popup, int anchorY);

    boolean isFlyoutOpen(String flyoutId);

    void closeFlyout();

    void requestRelayout();

    void showActionBarMessage(Text message);
}
