package com.pushdozer.ui.sidebar;

import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.MathHelper;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Reusable right-expanding flyout selection menu anchored next to a sidebar section trigger.
 */
public class FlyoutSelectionPopup<T> {
    public record Option<T>(T value, Text label, @Nullable Tooltip tooltip) {
        public Option(T value, Text label) {
            this(value, label, null);
        }
    }

    private final String id;
    private final Text title;
    private final List<Option<T>> options;
    private final Supplier<T> currentSelectionSupplier;
    private final Consumer<T> onSelect;
    private final int columns;

    private final List<ButtonWidget> buttons = new ArrayList<>();
    private int panelLeft;
    private int panelTop;
    private int panelWidth;
    private int panelHeight;

    public FlyoutSelectionPopup(String id,
                                Text title,
                                List<Option<T>> options,
                                Supplier<T> currentSelectionSupplier,
                                Consumer<T> onSelect,
                                int columns) {
        this.id = id;
        this.title = title;
        this.options = List.copyOf(options);
        this.currentSelectionSupplier = currentSelectionSupplier;
        this.onSelect = onSelect;
        this.columns = Math.max(1, columns);
    }

    public String getId() {
        return id;
    }

    public void layout(int anchorX, int anchorY, int screenWidth, int screenHeight) {
        int rows = (options.size() + columns - 1) / columns;
        this.panelWidth = Math.min(SidebarStyle.FLYOUT_WIDTH, Math.max(140, screenWidth - anchorX - 4));
        this.panelHeight = SidebarStyle.FLYOUT_TITLE_HEIGHT
            + SidebarStyle.FLYOUT_PADDING * 2
            + rows * SidebarStyle.ROW_HEIGHT
            + Math.max(0, rows - 1) * SidebarStyle.ROW_GAP;

        this.panelLeft = MathHelper.clamp(anchorX, 2, Math.max(2, screenWidth - panelWidth - 2));
        this.panelTop = MathHelper.clamp(anchorY, 4, Math.max(4, screenHeight - panelHeight - 4));

        rebuildButtons();
    }

    private void rebuildButtons() {
        buttons.clear();
        T current = currentSelectionSupplier.get();

        int innerWidth = panelWidth - SidebarStyle.FLYOUT_PADDING * 2;
        int colGap = SidebarStyle.ROW_GAP;
        int buttonWidth = (innerWidth - (columns - 1) * colGap) / columns;
        int startX = panelLeft + SidebarStyle.FLYOUT_PADDING;
        int startY = panelTop + SidebarStyle.FLYOUT_TITLE_HEIGHT + SidebarStyle.FLYOUT_PADDING;

        for (int i = 0; i < options.size(); i++) {
            Option<T> option = options.get(i);
            int row = i / columns;
            int col = i % columns;
            int bx = startX + col * (buttonWidth + colGap);
            int by = startY + row * (SidebarStyle.ROW_HEIGHT + SidebarStyle.ROW_GAP);

            boolean selected = Objects.equals(current, option.value());
            Text buttonText = selected
                ? Text.literal("☑ ").append(option.label())
                : option.label();

            ButtonWidget.Builder builder = ButtonWidget.builder(buttonText, btn -> onSelect.accept(option.value()))
                .dimensions(bx, by, buttonWidth, SidebarStyle.ROW_HEIGHT);
            if (option.tooltip() != null) {
                builder.tooltip(option.tooltip());
            }
            buttons.add(builder.build());
        }
    }

    public boolean isMouseOver(double mouseX, double mouseY) {
        return mouseX >= panelLeft && mouseX <= panelLeft + panelWidth
            && mouseY >= panelTop && mouseY <= panelTop + panelHeight;
    }

    public void render(DrawContext context, TextRenderer textRenderer, int mouseX, int mouseY, float delta) {
        // Drop shadow
        context.fill(panelLeft + 3, panelTop + 3, panelLeft + panelWidth + 3, panelTop + panelHeight + 3, 0x66000000);

        // Panel background & title bar
        context.fill(panelLeft, panelTop, panelLeft + panelWidth, panelTop + panelHeight, SidebarStyle.COLOR_FLYOUT_BG);
        context.fill(panelLeft, panelTop, panelLeft + panelWidth, panelTop + SidebarStyle.FLYOUT_TITLE_HEIGHT, SidebarStyle.COLOR_FLYOUT_TITLE_BG);
        SidebarStyle.drawBorder(context, panelLeft, panelTop, panelWidth, panelHeight, SidebarStyle.COLOR_FLYOUT_BORDER);

        if (textRenderer != null) {
            Text displayTitle = title.copy().formatted(Formatting.BOLD, Formatting.YELLOW);
            int titleWidth = textRenderer.getWidth(displayTitle);
            int tx = panelLeft + (panelWidth - titleWidth) / 2;
            int ty = panelTop + (SidebarStyle.FLYOUT_TITLE_HEIGHT - textRenderer.fontHeight) / 2;
            context.drawText(textRenderer, displayTitle, tx, ty, 0xFFFFFFFF, true);
        }

        T current = currentSelectionSupplier.get();
        for (int i = 0; i < buttons.size(); i++) {
            ButtonWidget button = buttons.get(i);
            boolean selected = Objects.equals(current, options.get(i).value());
            button.render(context, mouseX, mouseY, delta);
            if (selected) {
                SidebarStyle.drawBorder(
                    context,
                    button.getX(),
                    button.getY(),
                    button.getWidth(),
                    button.getHeight(),
                    SidebarStyle.COLOR_SELECTED_BORDER
                );
            }
        }
    }

    public boolean mouseClicked(Click click, boolean doubleClick) {
        if (!isMouseOver(click.x(), click.y())) {
            return false;
        }
        for (ButtonWidget button : buttons) {
            if (button.isMouseOver(click.x(), click.y()) && button.mouseClicked(click, doubleClick)) {
                return true;
            }
        }
        return true; // Consume clicks inside popup background
    }

    public boolean mouseDragged(Click click, double deltaX, double deltaY) {
        for (ButtonWidget button : buttons) {
            if (button.mouseDragged(click, deltaX, deltaY)) {
                return true;
            }
        }
        return false;
    }

    public boolean mouseReleased(Click click) {
        for (ButtonWidget button : buttons) {
            if (button.mouseReleased(click)) {
                return true;
            }
        }
        return false;
    }
}
