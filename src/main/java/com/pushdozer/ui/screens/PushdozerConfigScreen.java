package com.pushdozer.ui.screens;

import com.pushdozer.PushdozerMod;
import com.pushdozer.config.PushdozerConfig;
import com.pushdozer.items.PushdozerItem;
import com.pushdozer.ui.sidebar.BrushShapeSection;
import com.pushdozer.ui.sidebar.DisplayModeSection;
import com.pushdozer.ui.sidebar.FlyoutSelectionPopup;
import com.pushdozer.ui.sidebar.GeneralSection;
import com.pushdozer.ui.sidebar.HeightSection;
import com.pushdozer.ui.sidebar.SidebarHost;
import com.pushdozer.ui.sidebar.SidebarSection;
import com.pushdozer.ui.sidebar.SidebarStyle;
import com.pushdozer.ui.sidebar.WorkModeSection;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.util.InputUtil;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.MathHelper;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * Pushdozer configuration screen docked to the left edge of the screen.
 * Keeps the central 3D viewport unobstructed for live brush preview while exposing
 * right-expanding flyout selectors and inline parameter controls.
 */
public class PushdozerConfigScreen extends Screen implements SidebarHost {
    private static final long CLOSE_DELAY_MS = 150;
    private static final int SCROLL_STEP = 18;

    private final PushdozerConfig config;
    private final long openTime;

    private final List<SidebarSection> sections = new ArrayList<>();
    private GeneralSection generalSection;

    private ButtonWidget saveAndCloseButton;
    @Nullable
    private FlyoutSelectionPopup<?> activeFlyout;
    @Nullable
    private SidebarSection activeDragSection;

    private int sidebarWidth;
    private int viewportTop;
    private int viewportBottom;
    private int totalContentHeight;
    private int scrollOffset;

    private boolean draggingScrollbar;
    private double scrollbarDragStartY;
    private int scrollbarDragStartOffset;

    public PushdozerConfigScreen(PushdozerConfig config) {
        super(Text.translatable("pushdozer.config.title"));
        this.config = config;
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player != null) {
            ItemStack mainHand = client.player.getMainHandStack();
            ItemStack offHand = client.player.getOffHandStack();
            boolean holdingPushdozer = mainHand.getItem() instanceof PushdozerItem
                || offHand.getItem() instanceof PushdozerItem;
            if (!holdingPushdozer) {
                client.setScreen(null);
            }
        }
        this.openTime = System.currentTimeMillis();
    }

    @Override
    protected void init() {
        super.init();
        if (config == null) {
            PushdozerMod.LOGGER.error(Text.translatable("pushdozer.error.config_null").getString());
            return;
        }

        if (config.getDisplayMode() == null) {
            config.setDisplayMode(PushdozerConfig.DisplayMode.WIREFRAME);
        }
        if (config.getWorkMode() == null) {
            config.setWorkMode(PushdozerConfig.WorkMode.EXCAVATE);
        }
        if (config.getGeometryType() == null) {
            config.setGeometryType(PushdozerConfig.GeometryType.SPHERE);
        }

        this.sidebarWidth = SidebarStyle.computeSidebarWidth(this.width);
        this.viewportTop = SidebarStyle.HEADER_HEIGHT;
        this.viewportBottom = Math.max(viewportTop + 40, this.height - SidebarStyle.FOOTER_HEIGHT);

        if (sections.isEmpty()) {
            WorkModeSection workModeSection = new WorkModeSection(this, config);
            BrushShapeSection brushShapeSection = new BrushShapeSection(this, config);
            HeightSection heightSection = new HeightSection(this, config);
            DisplayModeSection displayModeSection = new DisplayModeSection(this, config);
            this.generalSection = new GeneralSection(config);

            sections.add(workModeSection);
            sections.add(brushShapeSection);
            sections.add(heightSection);
            sections.add(displayModeSection);
            sections.add(generalSection);

            for (SidebarSection section : sections) {
                section.setOnCollapseToggle(() -> {
                    closeFlyout();
                    relayoutSections();
                });
            }
        }

        int footerButtonX = SidebarStyle.SIDEBAR_PADDING;
        int footerButtonY = viewportBottom + (SidebarStyle.FOOTER_HEIGHT - SidebarStyle.ROW_HEIGHT) / 2;
        int footerButtonWidth = sidebarWidth - SidebarStyle.SIDEBAR_PADDING * 2;
        this.saveAndCloseButton = ButtonWidget.builder(
            Text.translatable("pushdozer.config.save_and_close"),
            btn -> applyAndClose()
        )
            .dimensions(footerButtonX, footerButtonY, footerButtonWidth, SidebarStyle.ROW_HEIGHT)
            .tooltip(Tooltip.of(Text.translatable("pushdozer.tooltip.save_close")))
            .build();

        relayoutSections();
    }

    private void relayoutSections() {
        int viewportHeight = viewportBottom - viewportTop;

        // First pass: measure without scrollbar to determine if scrolling is needed
        int fullSectionWidth = sidebarWidth - SidebarStyle.SIDEBAR_PADDING * 2;
        int measuredHeight = layoutSectionsAt(fullSectionWidth, 0);
        boolean needsScrollbar = measuredHeight > viewportHeight;

        int sectionWidth = needsScrollbar
            ? sidebarWidth - SidebarStyle.SIDEBAR_PADDING - SidebarStyle.SCROLLBAR_WIDTH - SidebarStyle.SCROLLBAR_GAP - 2
            : fullSectionWidth;

        // Re-measure with final section width if scrollbar was added
        if (needsScrollbar) {
            measuredHeight = layoutSectionsAt(sectionWidth, 0);
        }

        this.totalContentHeight = measuredHeight;
        int maxScroll = getMaxScroll();
        this.scrollOffset = MathHelper.clamp(this.scrollOffset, 0, maxScroll);

        // Final pass at scrolled Y coordinates
        layoutSectionsAt(sectionWidth, scrollOffset);
    }

    private int layoutSectionsAt(int sectionWidth, int currentScroll) {
        int x = SidebarStyle.SIDEBAR_PADDING;
        int y = viewportTop + SidebarStyle.SIDEBAR_PADDING - currentScroll;
        int totalHeight = SidebarStyle.SIDEBAR_PADDING;

        for (SidebarSection section : sections) {
            section.layout(x, y, sectionWidth);
            int h = section.getHeight();
            y += h + SidebarStyle.SECTION_GAP;
            totalHeight += h + SidebarStyle.SECTION_GAP;
        }
        return totalHeight;
    }

    private int getMaxScroll() {
        return Math.max(0, totalContentHeight - (viewportBottom - viewportTop));
    }

    private boolean hasScrollbar() {
        return getMaxScroll() > 0;
    }

    private int getScrollbarX() {
        return sidebarWidth - 1 - SidebarStyle.SCROLLBAR_WIDTH - 1;
    }

    private int getScrollbarTrackTop() {
        return viewportTop + 2;
    }

    private int getScrollbarTrackHeight() {
        return Math.max(10, (viewportBottom - viewportTop) - 4);
    }

    private int getScrollbarThumbHeight() {
        int trackHeight = getScrollbarTrackHeight();
        if (totalContentHeight <= 0) {
            return trackHeight;
        }
        int viewportHeight = viewportBottom - viewportTop;
        return MathHelper.clamp((int) ((long) trackHeight * viewportHeight / totalContentHeight), 20, trackHeight);
    }

    private int getScrollbarThumbTop() {
        int maxScroll = getMaxScroll();
        int trackTop = getScrollbarTrackTop();
        int trackHeight = getScrollbarTrackHeight();
        int thumbHeight = getScrollbarThumbHeight();
        if (maxScroll <= 0 || trackHeight <= thumbHeight) {
            return trackTop;
        }
        return trackTop + (int) ((long) (trackHeight - thumbHeight) * scrollOffset / maxScroll);
    }

    // ==================== Rendering ====================

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        TextRenderer renderer = resolveTextRenderer();
        boolean mouseOverFlyout = activeFlyout != null && activeFlyout.isMouseOver(mouseX, mouseY);
        boolean mouseInViewport = !mouseOverFlyout
            && mouseX >= 0 && mouseX <= sidebarWidth
            && mouseY >= viewportTop && mouseY <= viewportBottom;

        // 1. Sidebar full-height backdrop and right divider border
        context.fill(0, 0, sidebarWidth, this.height, SidebarStyle.COLOR_SIDEBAR_BG);
        context.fill(sidebarWidth - 1, 0, sidebarWidth, this.height, SidebarStyle.COLOR_SIDEBAR_BORDER);

        // 2. Scrollable section viewport (scissor clipped)
        context.enableScissor(0, viewportTop, sidebarWidth - 1, viewportBottom);
        for (SidebarSection section : sections) {
            if (section.getY() + section.getHeight() < viewportTop || section.getY() > viewportBottom) {
                continue;
            }
            section.render(context, renderer, mouseX, mouseY, delta, mouseInViewport);
        }
        context.disableScissor();

        // 3. Scrollbar (if content overflows)
        if (hasScrollbar()) {
            renderScrollbar(context, mouseX, mouseY);
        }

        // 4. Pinned header bar
        context.fill(0, 0, sidebarWidth - 1, SidebarStyle.HEADER_HEIGHT, SidebarStyle.COLOR_HEADER_BG);
        context.fill(0, SidebarStyle.HEADER_HEIGHT - 1, sidebarWidth - 1, SidebarStyle.HEADER_HEIGHT, SidebarStyle.COLOR_DIVIDER);
        if (renderer != null) {
            Text titleText = Text.translatable("pushdozer.config.title").formatted(Formatting.BOLD, Formatting.YELLOW);
            int titleWidth = renderer.getWidth(titleText);
            int tx = Math.max(SidebarStyle.SIDEBAR_PADDING, (sidebarWidth - titleWidth) / 2);
            int ty = (SidebarStyle.HEADER_HEIGHT - renderer.fontHeight) / 2;
            context.drawText(renderer, titleText, tx, ty, 0xFFFFFFFF, true);
        }

        // 5. Pinned footer bar
        context.fill(0, viewportBottom, sidebarWidth - 1, this.height, SidebarStyle.COLOR_FOOTER_BG);
        context.fill(0, viewportBottom, sidebarWidth - 1, viewportBottom + 1, SidebarStyle.COLOR_DIVIDER);
        if (saveAndCloseButton != null) {
            int btnMouseX = mouseOverFlyout ? -1 : mouseX;
            int btnMouseY = mouseOverFlyout ? -1 : mouseY;
            saveAndCloseButton.render(context, btnMouseX, btnMouseY, delta);
        }

        // 6. Custom section tooltips (rendered outside scissor)
        if (mouseInViewport) {
            for (SidebarSection section : sections) {
                if (!section.isCollapsed() && section.getY() + section.getHeight() >= viewportTop && section.getY() <= viewportBottom) {
                    section.renderTooltips(context, renderer, mouseX, mouseY);
                }
            }
        }

        // 7. Right-expanding flyout popup on top
        if (activeFlyout != null) {
            activeFlyout.render(context, renderer, mouseX, mouseY, delta);
        }
    }

    private void renderScrollbar(DrawContext context, int mouseX, int mouseY) {
        int barX = getScrollbarX();
        int trackTop = getScrollbarTrackTop();
        int trackHeight = getScrollbarTrackHeight();
        int thumbTop = getScrollbarThumbTop();
        int thumbHeight = getScrollbarThumbHeight();

        context.fill(barX, trackTop, barX + SidebarStyle.SCROLLBAR_WIDTH, trackTop + trackHeight, SidebarStyle.COLOR_SCROLLBAR_TRACK);
        boolean hovered = draggingScrollbar
            || (mouseX >= barX - 2 && mouseX <= barX + SidebarStyle.SCROLLBAR_WIDTH + 2
                && mouseY >= thumbTop && mouseY <= thumbTop + thumbHeight);
        int thumbColor = hovered ? SidebarStyle.COLOR_SCROLLBAR_THUMB_HOVER : SidebarStyle.COLOR_SCROLLBAR_THUMB;
        context.fill(barX, thumbTop, barX + SidebarStyle.SCROLLBAR_WIDTH, thumbTop + thumbHeight, thumbColor);
    }

    // ==================== Input Handling ====================

    @Override
    public void tick() {
        super.tick();
        if (InputUtil.isKeyPressed(MinecraftClient.getInstance().getWindow(), GLFW.GLFW_KEY_K)
            && System.currentTimeMillis() - openTime > CLOSE_DELAY_MS) {
            this.close();
        }
    }

    @Override
    public boolean keyPressed(KeyInput input) {
        int keyCode = input.key();
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            if (activeFlyout != null) {
                closeFlyout();
                return true;
            }
            this.close();
            return true;
        }

        if ((keyCode == GLFW.GLFW_KEY_UP || keyCode == GLFW.GLFW_KEY_DOWN) && generalSection != null) {
            int delta = (keyCode == GLFW.GLFW_KEY_UP) ? 1 : -1;
            if (generalSection.adjustDistance(delta)) {
                return true;
            }
        }

        return super.keyPressed(input);
    }

    @Override
    public boolean mouseClicked(Click click, boolean doubleClick) {
        double mouseX = click.x();
        double mouseY = click.y();

        // 1. Active flyout gets priority
        if (activeFlyout != null) {
            if (activeFlyout.isMouseOver(mouseX, mouseY)) {
                return activeFlyout.mouseClicked(click, doubleClick);
            }
            // Clicked outside flyout: close it; if click was outside sidebar too, consume
            String closedFlyoutId = activeFlyout.getId();
            closeFlyout();
            if (mouseX > sidebarWidth) {
                return true;
            }
            // If user clicked inside sidebar, allow seamless 1-click switch to another control
            // (re-clicking the same trigger button just stays closed because toggleFlyout wouldn't reopen it
            //  if we didn't guard, so let's guard against reopening the exact same flyout on outside-close)
            if (handleSidebarClick(click, doubleClick, closedFlyoutId)) {
                return true;
            }
            return true;
        }

        return handleSidebarClick(click, doubleClick, null) || super.mouseClicked(click, doubleClick);
    }

    private boolean handleSidebarClick(Click click, boolean doubleClick, @Nullable String justClosedFlyoutId) {
        double mouseX = click.x();
        double mouseY = click.y();

        if (mouseX < 0 || mouseX > sidebarWidth) {
            return false;
        }

        // Footer button
        if (saveAndCloseButton != null && saveAndCloseButton.isMouseOver(mouseX, mouseY)) {
            return saveAndCloseButton.mouseClicked(click, doubleClick);
        }

        // Scrollbar click / drag start
        if (hasScrollbar() && mouseY >= viewportTop && mouseY <= viewportBottom) {
            int barX = getScrollbarX();
            if (mouseX >= barX - 2 && mouseX <= barX + SidebarStyle.SCROLLBAR_WIDTH + 2) {
                int thumbTop = getScrollbarThumbTop();
                int thumbHeight = getScrollbarThumbHeight();
                if (mouseY >= thumbTop && mouseY <= thumbTop + thumbHeight) {
                    draggingScrollbar = true;
                    scrollbarDragStartY = mouseY;
                    scrollbarDragStartOffset = scrollOffset;
                } else {
                    // Jump scroll toward click
                    int trackTop = getScrollbarTrackTop();
                    int trackHeight = getScrollbarTrackHeight();
                    double ratio = MathHelper.clamp((mouseY - trackTop - thumbHeight / 2.0) / Math.max(1, trackHeight - thumbHeight), 0.0, 1.0);
                    scrollOffset = (int) Math.round(ratio * getMaxScroll());
                    relayoutSections();
                }
                return true;
            }
        }

        // Viewport sections
        if (mouseY >= viewportTop && mouseY <= viewportBottom) {
            for (SidebarSection section : sections) {
                if (section.getY() + section.getHeight() < viewportTop || section.getY() > viewportBottom) {
                    continue;
                }
                if (section.mouseClicked(click, doubleClick)) {
                    activeDragSection = section;
                    // If clicking the same trigger that we just closed, keep it closed
                    if (justClosedFlyoutId != null && activeFlyout != null && justClosedFlyoutId.equals(activeFlyout.getId())) {
                        closeFlyout();
                    }
                    return true;
                }
            }
            return true; // Consume clicks on sidebar background
        }

        return true;
    }

    @Override
    public boolean mouseDragged(Click click, double deltaX, double deltaY) {
        if (draggingScrollbar) {
            int trackHeight = getScrollbarTrackHeight();
            int thumbHeight = getScrollbarThumbHeight();
            int maxScroll = getMaxScroll();
            if (maxScroll > 0 && trackHeight > thumbHeight) {
                double dy = click.y() - scrollbarDragStartY;
                int nextOffset = scrollbarDragStartOffset + (int) Math.round(dy * maxScroll / (trackHeight - thumbHeight));
                scrollOffset = MathHelper.clamp(nextOffset, 0, maxScroll);
                relayoutSections();
            }
            return true;
        }

        if (activeFlyout != null && activeFlyout.mouseDragged(click, deltaX, deltaY)) {
            return true;
        }

        if (activeDragSection != null && activeDragSection.mouseDragged(click, deltaX, deltaY)) {
            return true;
        }

        return super.mouseDragged(click, deltaX, deltaY);
    }

    @Override
    public boolean mouseReleased(Click click) {
        boolean handled = false;
        if (draggingScrollbar) {
            draggingScrollbar = false;
            handled = true;
        }
        if (activeFlyout != null && activeFlyout.mouseReleased(click)) {
            handled = true;
        }
        if (activeDragSection != null) {
            if (activeDragSection.mouseReleased(click)) {
                handled = true;
            }
            activeDragSection = null;
        }
        if (saveAndCloseButton != null && saveAndCloseButton.mouseReleased(click)) {
            handled = true;
        }
        return handled || super.mouseReleased(click);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (mouseX >= 0 && mouseX <= sidebarWidth && mouseY >= viewportTop && mouseY <= viewportBottom) {
            if (hasScrollbar()) {
                int nextOffset = MathHelper.clamp(scrollOffset - (int) Math.round(verticalAmount * SCROLL_STEP), 0, getMaxScroll());
                if (nextOffset != scrollOffset) {
                    scrollOffset = nextOffset;
                    closeFlyout();
                    relayoutSections();
                    return true;
                }
            }
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    // ==================== SidebarHost ====================

    @Override
    public PushdozerConfigScreen getScreen() {
        return this;
    }

    @Override
    public MinecraftClient getClient() {
        return this.client;
    }

    @Override
    public TextRenderer resolveTextRenderer() {
        if (this.client != null) {
            return this.client.textRenderer;
        }
        return MinecraftClient.getInstance().textRenderer;
    }

    @Override
    public void toggleFlyout(FlyoutSelectionPopup<?> popup, int anchorY) {
        if (activeFlyout != null && activeFlyout.getId().equals(popup.getId())) {
            closeFlyout();
            return;
        }
        this.activeFlyout = popup;
        int anchorX = sidebarWidth + SidebarStyle.FLYOUT_GAP;
        popup.layout(anchorX, anchorY, this.width, this.height);
        relayoutSections();
    }

    @Override
    public boolean isFlyoutOpen(String flyoutId) {
        return activeFlyout != null && activeFlyout.getId().equals(flyoutId);
    }

    @Override
    public void closeFlyout() {
        if (activeFlyout != null) {
            activeFlyout = null;
            relayoutSections();
        }
    }

    @Override
    public void requestRelayout() {
        relayoutSections();
    }

    @Override
    public void showActionBarMessage(Text message) {
        if (this.client != null && this.client.player != null) {
            this.client.player.sendMessage(message, true);
        }
    }

    // ==================== Lifecycle & Compatibility ====================

    private void applyAndClose() {
        config.save();
        this.close();
    }

    @Override
    public void close() {
        PushdozerMod.saveConfig();
        super.close();
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    @Override
    public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {
        // Keep the 3D world crisp and unblurred so users can inspect the live brush preview
    }

    public void updatePreview() {
        // Config setters notify preview listeners automatically
    }

    public int getScreenWidth() {
        return this.width;
    }

    public int getScreenHeight() {
        return this.height;
    }
}
