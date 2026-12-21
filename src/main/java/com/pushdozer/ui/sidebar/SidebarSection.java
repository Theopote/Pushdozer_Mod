package com.pushdozer.ui.sidebar;

import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.Drawable;
import net.minecraft.client.gui.Element;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.text.Text;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Base class for a visual section card inside the scrollable left sidebar.
 * Supports clicking the section header to collapse/expand while remembering state across opens.
 */
public abstract class SidebarSection {
    private static final Map<String, Boolean> COLLAPSED_STATES = new HashMap<>();

    protected final List<ClickableWidget> widgets = new ArrayList<>();
    @Nullable
    private ClickableWidget activeWidget;
    @Nullable
    private Runnable onCollapseToggle;
    private boolean collapsed;
    protected int x;
    protected int y;
    protected int width;
    protected int height;

    protected SidebarSection() {
        this.collapsed = COLLAPSED_STATES.getOrDefault(getClass().getSimpleName(), false);
    }

    public void setOnCollapseToggle(@Nullable Runnable onCollapseToggle) {
        this.onCollapseToggle = onCollapseToggle;
    }

    public boolean isCollapsed() {
        return collapsed;
    }

    public void setCollapsed(boolean collapsed) {
        this.collapsed = collapsed;
        COLLAPSED_STATES.put(getClass().getSimpleName(), collapsed);
    }

    protected int getHeaderHeight() {
        return SidebarStyle.CARD_PADDING * 2 + SidebarStyle.CARD_TITLE_HEIGHT;
    }

    protected abstract Text getTitle();

    /**
     * Populates {@link #widgets} inside the content area and returns the final Y coordinate
     * after the last row (excluding bottom card padding).
     */
    protected abstract int layoutContent(int contentX, int contentY, int contentWidth);

    /**
     * Rebuilds and positions all widgets for this section at the given coordinates.
     */
    public final void layout(int x, int y, int width) {
        this.x = x;
        this.y = y;
        this.width = width;
        this.widgets.clear();
        this.activeWidget = null;

        int headerH = getHeaderHeight();
        if (collapsed) {
            this.height = headerH;
            return;
        }

        int contentX = x + SidebarStyle.CARD_PADDING;
        int contentY = y + SidebarStyle.CARD_PADDING + SidebarStyle.CARD_TITLE_HEIGHT + 1;
        int contentWidth = width - SidebarStyle.CARD_PADDING * 2;

        int endY = layoutContent(contentX, contentY, contentWidth);
        this.height = Math.max(headerH, endY - y + SidebarStyle.CARD_PADDING);
    }

    public int getX() {
        return x;
    }

    public int getY() {
        return y;
    }

    public int getWidth() {
        return width;
    }

    public int getHeight() {
        return height;
    }

    public void render(DrawContext context, TextRenderer textRenderer, int mouseX, int mouseY, float delta, boolean allowHover) {
        // Card background, border, and left gold accent stripe
        context.fill(x, y, x + width, y + height, SidebarStyle.COLOR_CARD_BG);
        SidebarStyle.drawBorder(context, x, y, width, height, SidebarStyle.COLOR_CARD_BORDER);
        context.fill(x, y + 1, x + 2, y + height - 1, SidebarStyle.COLOR_CARD_ACCENT);

        int headerH = getHeaderHeight();
        boolean headerHovered = allowHover
            && mouseX >= x && mouseX <= x + width
            && mouseY >= y && mouseY < y + headerH;
        if (headerHovered) {
            context.fill(x + 2, y + 1, x + width - 1, y + headerH - 1, 0x22FFFFFF);
        }

        // Section title & collapse indicator
        if (textRenderer != null) {
            context.drawText(
                textRenderer,
                getTitle(),
                x + SidebarStyle.CARD_PADDING + 2,
                y + SidebarStyle.CARD_PADDING,
                SidebarStyle.COLOR_SECTION_TITLE,
                false
            );
            String chevron = collapsed ? "▸" : "▾";
            int cw = textRenderer.getWidth(chevron);
            context.drawText(
                textRenderer,
                chevron,
                x + width - SidebarStyle.CARD_PADDING - cw - 1,
                y + SidebarStyle.CARD_PADDING,
                headerHovered ? 0xFFFFFFFF : SidebarStyle.COLOR_MUTED_TEXT,
                false
            );
        }

        if (collapsed) {
            return;
        }

        int effectiveMouseX = allowHover ? mouseX : -1;
        int effectiveMouseY = allowHover ? mouseY : -1;

        renderBeforeWidgets(context, textRenderer, effectiveMouseX, effectiveMouseY, delta);
        for (ClickableWidget widget : widgets) {
            if (widget instanceof Drawable drawable) {
                drawable.render(context, effectiveMouseX, effectiveMouseY, delta);
            }
        }
        renderAfterWidgets(context, textRenderer, effectiveMouseX, effectiveMouseY, delta);
    }

    protected void renderBeforeWidgets(DrawContext context, TextRenderer textRenderer, int mouseX, int mouseY, float delta) {
    }

    protected void renderAfterWidgets(DrawContext context, TextRenderer textRenderer, int mouseX, int mouseY, float delta) {
    }

    /**
     * Renders any custom tooltips outside of scissor clipping.
     */
    public void renderTooltips(DrawContext context, TextRenderer textRenderer, int mouseX, int mouseY) {
    }

    public boolean mouseClicked(Click click, boolean doubleClick) {
        this.activeWidget = null;
        int headerH = getHeaderHeight();
        if (click.x() >= x && click.x() <= x + width && click.y() >= y && click.y() < y + headerH) {
            setCollapsed(!collapsed);
            if (onCollapseToggle != null) {
                onCollapseToggle.run();
            }
            return true;
        }
        if (collapsed) {
            return false;
        }
        for (ClickableWidget widget : widgets) {
            if (widget.visible && widget.isMouseOver(click.x(), click.y())) {
                this.activeWidget = widget;
                if (widget.mouseClicked(click, doubleClick)) {
                    return true;
                }
                this.activeWidget = null;
            }
        }
        return false;
    }

    public boolean mouseDragged(Click click, double deltaX, double deltaY) {
        if (this.activeWidget != null && this.activeWidget.visible) {
            return this.activeWidget.mouseDragged(click, deltaX, deltaY);
        }
        return false;
    }

    public boolean mouseReleased(Click click) {
        if (this.activeWidget != null) {
            ClickableWidget widget = this.activeWidget;
            this.activeWidget = null;
            if (widget.visible) {
                return widget.mouseReleased(click);
            }
        }
        return false;
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        for (ClickableWidget widget : widgets) {
            if (widget.visible && widget.isMouseOver(mouseX, mouseY)) {
                if (widget.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount)) {
                    return true;
                }
            }
        }
        return false;
    }

    public List<? extends Element> getWidgets() {
        return widgets;
    }
}
