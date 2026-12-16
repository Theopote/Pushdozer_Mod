package com.pushdozer.ui.sidebar;

import com.pushdozer.PushdozerMod;
import com.pushdozer.config.PushdozerConfig;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

import java.util.EnumMap;
import java.util.Map;

/**
 * Inline 2x2 toggle grid for selecting preview display mode in a single click.
 */
public class DisplayModeSection extends SidebarSection {
    private final SidebarHost host;
    private final PushdozerConfig config;
    private final Map<PushdozerConfig.DisplayMode, ButtonWidget> modeButtons = new EnumMap<>(PushdozerConfig.DisplayMode.class);

    public DisplayModeSection(SidebarHost host, PushdozerConfig config) {
        this.host = host;
        this.config = config;
    }

    @Override
    protected Text getTitle() {
        return Text.translatable("pushdozer.config.display_mode");
    }

    @Override
    protected int layoutContent(int contentX, int contentY, int contentWidth) {
        modeButtons.clear();
        if (config.getDisplayMode() == null) {
            config.setDisplayMode(PushdozerConfig.DisplayMode.WIREFRAME);
        }

        PushdozerConfig.DisplayMode[] modes = PushdozerConfig.DisplayMode.values();
        int colGap = SidebarStyle.ROW_GAP;
        int buttonWidth = (contentWidth - colGap) / 2;
        int currentY = contentY;

        for (int i = 0; i < modes.length; i++) {
            PushdozerConfig.DisplayMode mode = modes[i];
            int row = i / 2;
            int col = i % 2;
            int bx = contentX + col * (buttonWidth + colGap);
            int by = contentY + row * (SidebarStyle.ROW_HEIGHT + SidebarStyle.ROW_GAP);

            ButtonWidget button = ButtonWidget.builder(formatButtonText(mode), btn -> selectDisplayMode(mode))
                .dimensions(bx, by, buttonWidth, SidebarStyle.ROW_HEIGHT)
                .tooltip(Tooltip.of(Text.translatable("pushdozer.tooltip.display_mode")))
                .build();
            widgets.add(button);
            modeButtons.put(mode, button);

            currentY = by + SidebarStyle.ROW_HEIGHT;
        }

        return currentY;
    }

    @Override
    protected void renderAfterWidgets(DrawContext context, TextRenderer textRenderer, int mouseX, int mouseY, float delta) {
        ButtonWidget active = modeButtons.get(config.getDisplayMode());
        if (active != null) {
            SidebarStyle.drawBorder(
                context,
                active.getX(),
                active.getY(),
                active.getWidth(),
                active.getHeight(),
                SidebarStyle.COLOR_SELECTED_BORDER
            );
        }
    }

    private Text formatButtonText(PushdozerConfig.DisplayMode mode) {
        boolean selected = config.getDisplayMode() == mode;
        return selected
            ? Text.literal("☑ ").append(mode.getDisplayText())
            : mode.getDisplayText();
    }

    private void selectDisplayMode(PushdozerConfig.DisplayMode mode) {
        if (config.getDisplayMode() == mode) {
            return;
        }
        config.setDisplayMode(mode);
        PushdozerMod.saveConfig();
        for (Map.Entry<PushdozerConfig.DisplayMode, ButtonWidget> entry : modeButtons.entrySet()) {
            entry.getValue().setMessage(formatButtonText(entry.getKey()));
        }
        host.showActionBarMessage(Text.translatable("pushdozer.message.display_mode_switch", mode.getDisplayText()));
    }
}
