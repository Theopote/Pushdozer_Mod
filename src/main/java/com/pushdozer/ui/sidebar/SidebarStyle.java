package com.pushdozer.ui.sidebar;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.math.MathHelper;

/**
 * Shared layout constants, color palette, and drawing helpers for the docked left sidebar UI.
 */
public final class SidebarStyle {
    public static final int MIN_SIDEBAR_WIDTH = 190;
    public static final int MAX_SIDEBAR_WIDTH = 240;

    public static final int HEADER_HEIGHT = 20;
    public static final int FOOTER_HEIGHT = 24;
    public static final int SIDEBAR_PADDING = 3;
    public static final int SECTION_GAP = 4;
    public static final int CARD_PADDING = 3;
    public static final int CARD_TITLE_HEIGHT = 10;
    public static final int ROW_HEIGHT = 20;
    public static final int ROW_GAP = 3;
    public static final int SCROLLBAR_WIDTH = 3;
    public static final int SCROLLBAR_GAP = 2;

    public static final int FLYOUT_GAP = 4;
    public static final int FLYOUT_WIDTH = 220;
    public static final int FLYOUT_PADDING = 6;
    public static final int FLYOUT_TITLE_HEIGHT = 20;

    // Color palette (ARGB)
    public static final int COLOR_SIDEBAR_BG = 0xCC121216;
    public static final int COLOR_HEADER_BG = 0xE61C1C22;
    public static final int COLOR_FOOTER_BG = 0xE61C1C22;
    public static final int COLOR_SIDEBAR_BORDER = 0xFF42424E;
    public static final int COLOR_DIVIDER = 0xFF32323D;

    public static final int COLOR_CARD_BG = 0x6622222C;
    public static final int COLOR_CARD_BORDER = 0xFF3A3A46;
    public static final int COLOR_CARD_ACCENT = 0xFFFFC857;
    public static final int COLOR_SECTION_TITLE = 0xFFE8CA72;
    public static final int COLOR_MUTED_TEXT = 0xFFB0B0BC;

    public static final int COLOR_FLYOUT_BG = 0xEB181820;
    public static final int COLOR_FLYOUT_TITLE_BG = 0xF0262632;
    public static final int COLOR_FLYOUT_BORDER = 0xFF7A7A8E;

    public static final int COLOR_SELECTED_BORDER = 0xFFFFD166;
    public static final int COLOR_SCROLLBAR_TRACK = 0x33FFFFFF;
    public static final int COLOR_SCROLLBAR_THUMB = 0xAA9A9AA8;
    public static final int COLOR_SCROLLBAR_THUMB_HOVER = 0xDDE0E0EC;

    private SidebarStyle() {
    }

    public static int computeSidebarWidth(int screenWidth) {
        return MathHelper.clamp(screenWidth / 4, MIN_SIDEBAR_WIDTH, MAX_SIDEBAR_WIDTH);
    }

    public static void drawBorder(DrawContext context, int x, int y, int width, int height, int color) {
        if (width <= 0 || height <= 0) {
            return;
        }
        context.fill(x, y, x + width, y + 1, color);
        context.fill(x, y + height - 1, x + width, y + height, color);
        context.fill(x, y, x + 1, y + height, color);
        context.fill(x + width - 1, y, x + width, y + height, color);
    }

    /**
     * Draws a crisp, font-independent 5x9 filled triangle arrow on the right side of a flyout trigger button.
     */
    public static void drawFlyoutArrow(DrawContext context, int buttonX, int buttonY, int buttonWidth, int buttonHeight, boolean open) {
        int arrowWidth = 5;
        int rightMargin = 6;
        int ax = buttonX + buttonWidth - rightMargin - arrowWidth;
        int cy = buttonY + buttonHeight / 2;
        int color = open ? COLOR_SELECTED_BORDER : 0xFFF2F2F2;
        int shadowColor = 0xAA000000;

        for (int col = 0; col < arrowWidth; col++) {
            int halfSpan = open ? col : (arrowWidth - 1 - col);
            int top = cy - halfSpan;
            int bottom = cy + halfSpan + 1;
            context.fill(ax + col + 1, top + 1, ax + col + 2, bottom + 1, shadowColor);
            context.fill(ax + col, top, ax + col + 1, bottom, color);
        }
    }
}
