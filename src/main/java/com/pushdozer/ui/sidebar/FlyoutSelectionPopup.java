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
 * Supports both flat option grids and workflow-grouped option sections.
 */
public class FlyoutSelectionPopup<T> {
    private static final int GROUP_HEADER_HEIGHT = 12;
    private static final int GROUP_GAP = 5;

    public record Option<T>(T value, Text label, @Nullable Tooltip tooltip) {
        public Option(T value, Text label) {
            this(value, label, null);
        }
    }

    public record Group<T>(@Nullable Text header, List<Option<T>> options) {
    }

    private record HeaderDrawPos(int x, int y, Text text) {
    }

    private final String id;
    private final Text title;
    private final List<Group<T>> groups;
    private final Supplier<T> currentSelectionSupplier;
    private final Consumer<T> onSelect;
    private final int columns;

    private final List<ButtonWidget> buttons = new ArrayList<>();
    private final List<T> buttonValues = new ArrayList<>();
    private final List<HeaderDrawPos> headerPositions = new ArrayList<>();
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
        this(id, title, List.of(new Group<>(null, List.copyOf(options))), currentSelectionSupplier, onSelect, columns, true);
    }

    private FlyoutSelectionPopup(String id,
                                 Text title,
                                 List<Group<T>> groups,
                                 Supplier<T> currentSelectionSupplier,
                                 Consumer<T> onSelect,
                                 int columns,
                                 boolean groupedMarker) {
        this.id = id;
        this.title = title;
        this.groups = List.copyOf(groups);
        this.currentSelectionSupplier = currentSelectionSupplier;
        this.onSelect = onSelect;
        this.columns = Math.max(1, columns);
    }

    public static <T> FlyoutSelectionPopup<T> grouped(String id,
                                                      Text title,
                                                      List<Group<T>> groups,
                                                      Supplier<T> currentSelectionSupplier,
                                                      Consumer<T> onSelect,
                                                      int columns) {
        return new FlyoutSelectionPopup<>(id, title, groups, currentSelectionSupplier, onSelect, columns, true);
    }

    public String getId() {
        return id;
    }

    public void layout(int anchorX, int anchorY, int screenWidth, int screenHeight) {
        this.panelWidth = Math.min(SidebarStyle.FLYOUT_WIDTH, Math.max(140, screenWidth - anchorX - 4));
        int contentHeight = measureContentHeight();
        this.panelHeight = SidebarStyle.FLYOUT_TITLE_HEIGHT
            + SidebarStyle.FLYOUT_PADDING * 2
            + contentHeight;

        this.panelLeft = MathHelper.clamp(anchorX, 2, Math.max(2, screenWidth - panelWidth - 2));
        this.panelTop = MathHelper.clamp(anchorY, 4, Math.max(4, screenHeight - panelHeight - 4));

        rebuildButtons();
    }

    private int measureContentHeight() {
        int h = 0;
        for (int g = 0; g < groups.size(); g++) {
            Group<T> group = groups.get(g);
            if (g > 0) {
                h += GROUP_GAP;
            }
            if (group.header() != null) {
                h += GROUP_HEADER_HEIGHT;
            }
            int rows = (group.options().size() + columns - 1) / columns;
            if (rows > 0) {
                h += rows * SidebarStyle.ROW_HEIGHT + Math.max(0, rows - 1) * SidebarStyle.ROW_GAP;
            }
        }
        return h;
    }

    private void rebuildButtons() {
        buttons.clear();
        buttonValues.clear();
        headerPositions.clear();
        T current = currentSelectionSupplier.get();

        int innerWidth = panelWidth - SidebarStyle.FLYOUT_PADDING * 2;
        int colGap = SidebarStyle.ROW_GAP;
        int buttonWidth = (innerWidth - (columns - 1) * colGap) / columns;
        int startX = panelLeft + SidebarStyle.FLYOUT_PADDING;
        int currentY = panelTop + SidebarStyle.FLYOUT_TITLE_HEIGHT + SidebarStyle.FLYOUT_PADDING;

        for (int g = 0; g < groups.size(); g++) {
            Group<T> group = groups.get(g);
            if (g > 0) {
                currentY += GROUP_GAP;
            }
            if (group.header() != null) {
                headerPositions.add(new HeaderDrawPos(startX, currentY, group.header()));
                currentY += GROUP_HEADER_HEIGHT;
            }

            List<Option<T>> opts = group.options();
            for (int i = 0; i < opts.size(); i++) {
                Option<T> option = opts.get(i);
                int row = i / columns;
                int col = i % columns;
                int bx = startX + col * (buttonWidth + colGap);
                int by = currentY + row * (SidebarStyle.ROW_HEIGHT + SidebarStyle.ROW_GAP);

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
                buttonValues.add(option.value());
            }

            int rows = (opts.size() + columns - 1) / columns;
            if (rows > 0) {
                currentY += rows * SidebarStyle.ROW_HEIGHT + Math.max(0, rows - 1) * SidebarStyle.ROW_GAP;
            }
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

            for (HeaderDrawPos h : headerPositions) {
                context.drawText(textRenderer, h.text(), h.x(), h.y() + 1, SidebarStyle.COLOR_SECTION_TITLE, false);
                int lineX = h.x() + textRenderer.getWidth(h.text()) + 4;
                int lineRight = panelLeft + panelWidth - SidebarStyle.FLYOUT_PADDING;
                if (lineRight > lineX + 4) {
                    context.fill(lineX, h.y() + 5, lineRight, h.y() + 6, SidebarStyle.COLOR_DIVIDER);
                }
            }
        }

        T current = currentSelectionSupplier.get();
        for (int i = 0; i < buttons.size(); i++) {
            ButtonWidget button = buttons.get(i);
            boolean selected = Objects.equals(current, buttonValues.get(i));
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
