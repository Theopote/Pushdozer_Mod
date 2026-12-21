package com.pushdozer.ui.sidebar;

import com.pushdozer.PushdozerMod;
import com.pushdozer.config.PushdozerConfig;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.CyclingButtonWidget;
import net.minecraft.client.gui.widget.SliderWidget;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;

/**
 * Brush shape selector (with right flyout) and inline dimension sliders for the active shape.
 */
public class BrushShapeSection extends SidebarSection {
    private static final String FLYOUT_ID = "brush_shape";

    private final SidebarHost host;
    private final PushdozerConfig config;
    private ButtonWidget triggerButton;
    private ButtonWidget selectedAnchorButton;

    public BrushShapeSection(SidebarHost host, PushdozerConfig config) {
        this.host = host;
        this.config = config;
    }

    @Override
    protected Text getTitle() {
        return Text.translatable("pushdozer.label.brush_shape");
    }

    @Override
    protected int layoutContent(int contentX, int contentY, int contentWidth) {
        PushdozerConfig.GeometryType type = config.getGeometryType();
        if (type == null) {
            type = PushdozerConfig.GeometryType.SPHERE;
            config.setGeometryType(type);
        }

        int currentY = contentY;
        final int triggerAnchorY = currentY;
        triggerButton = ButtonWidget.builder(type.getDisplayText(), btn -> openFlyout(triggerAnchorY))
            .dimensions(contentX, currentY, contentWidth, SidebarStyle.ROW_HEIGHT)
            .tooltip(Tooltip.of(Text.translatable("pushdozer.tooltip.brush_shape_selection")))
            .build();
        widgets.add(triggerButton);
        currentY += SidebarStyle.ROW_HEIGHT + SidebarStyle.ROW_GAP;

        currentY = addGeometrySliders(type, contentX, currentY, contentWidth);
        currentY = addAnchorRow(contentX, currentY, contentWidth);
        if (supportsBrushFalloff(config.getWorkMode())) {
            currentY = addFalloffRow(contentX, currentY, contentWidth);
        }
        return currentY - SidebarStyle.ROW_GAP;
    }

    static boolean supportsBrushFalloff(PushdozerConfig.WorkMode mode) {
        return mode == PushdozerConfig.WorkMode.SMOOTH
            || mode == PushdozerConfig.WorkMode.SURFACE_ROUGHEN
            || mode == PushdozerConfig.WorkMode.FLATTEN;
    }

    private int addFalloffRow(int x, int y, int width) {
        CyclingButtonWidget<PushdozerConfig.BrushFalloff> falloffButton = CyclingButtonWidget
            .builder(PushdozerConfig.BrushFalloff::getDisplayText)
            .values(PushdozerConfig.BrushFalloff.values())
            .initially(config.getBrushFalloff())
            .build(
                x, y, width, SidebarStyle.ROW_HEIGHT,
                Text.translatable("pushdozer.config.brush_falloff"),
                (btn, falloff) -> {
                    config.setBrushFalloff(falloff);
                    PushdozerMod.saveConfig();
                }
            );
        falloffButton.setTooltip(Tooltip.of(Text.translatable("pushdozer.tooltip.brush_falloff")));
        widgets.add(falloffButton);
        return y + SidebarStyle.ROW_HEIGHT + SidebarStyle.ROW_GAP;
    }

    private int addAnchorRow(int x, int y, int width) {
        selectedAnchorButton = null;
        PushdozerConfig.BrushAnchor currentAnchor = config.getBrushAnchor();
        PushdozerConfig.BrushAnchor[] anchors = PushdozerConfig.BrushAnchor.values();
        int gap = SidebarStyle.ROW_GAP;
        int cellWidth = (width - gap * (anchors.length - 1)) / anchors.length;

        for (int i = 0; i < anchors.length; i++) {
            PushdozerConfig.BrushAnchor anchor = anchors[i];
            int bx = x + i * (cellWidth + gap);
            int bw = (i == anchors.length - 1) ? (width - i * (cellWidth + gap)) : cellWidth;
            boolean selected = anchor == currentAnchor;
            Text label = selected ? Text.literal("☑").append(anchor.getDisplayText()) : anchor.getDisplayText();

            ButtonWidget button = ButtonWidget.builder(label, btn -> {
                if (config.getBrushAnchor() != anchor) {
                    config.setBrushAnchor(anchor);
                    PushdozerMod.saveConfig();
                    host.requestRelayout();
                    host.getScreen().updatePreview();
                }
            })
                .dimensions(bx, y, bw, SidebarStyle.ROW_HEIGHT)
                .tooltip(Tooltip.of(Text.translatable("pushdozer.tooltip.brush_anchor")))
                .build();
            widgets.add(button);
            if (selected) {
                selectedAnchorButton = button;
            }
        }
        return y + SidebarStyle.ROW_HEIGHT + SidebarStyle.ROW_GAP;
    }

    @Override
    protected void renderAfterWidgets(DrawContext context, TextRenderer textRenderer, int mouseX, int mouseY, float delta) {
        if (triggerButton != null) {
            boolean open = host.isFlyoutOpen(FLYOUT_ID);
            if (open) {
                SidebarStyle.drawBorder(
                    context,
                    triggerButton.getX(),
                    triggerButton.getY(),
                    triggerButton.getWidth(),
                    triggerButton.getHeight(),
                    SidebarStyle.COLOR_SELECTED_BORDER
                );
            }
            SidebarStyle.drawFlyoutArrow(
                context,
                triggerButton.getX(),
                triggerButton.getY(),
                triggerButton.getWidth(),
                triggerButton.getHeight(),
                open
            );
        }
        if (selectedAnchorButton != null) {
            SidebarStyle.drawBorder(
                context,
                selectedAnchorButton.getX(),
                selectedAnchorButton.getY(),
                selectedAnchorButton.getWidth(),
                selectedAnchorButton.getHeight(),
                SidebarStyle.COLOR_SELECTED_BORDER
            );
        }
    }

    private int addGeometrySliders(PushdozerConfig.GeometryType type, int x, int y, int width) {
        int currentY = y;
        switch (type) {
            case SPHERE -> currentY = addBrushSlider(x, currentY, width,
                Text.translatable("pushdozer.config.radius"),
                config.getSphereRadius(),
                config::setSphereRadius);
            case BOX -> {
                currentY = addBrushSlider(x, currentY, width,
                    Text.translatable("pushdozer.config.length"),
                    config.getLength(),
                    config::setLength);
                currentY = addBrushSlider(x, currentY, width,
                    Text.translatable("pushdozer.config.width"),
                    config.getWidth(),
                    config::setWidth);
                currentY = addBrushSlider(x, currentY, width,
                    Text.translatable("pushdozer.config.height"),
                    config.getBoxHeight(),
                    config::setBoxHeight);
            }
            case OCTAHEDRON -> currentY = addBrushSlider(x, currentY, width,
                Text.translatable("pushdozer.config.radius"),
                config.getOctahedronRadius(),
                config::setOctahedronRadius);
            case CYLINDER -> {
                currentY = addBrushSlider(x, currentY, width,
                    Text.translatable("pushdozer.config.radius"),
                    config.getCylinderRadius(),
                    config::setCylinderRadius);
                currentY = addBrushSlider(x, currentY, width,
                    Text.translatable("pushdozer.dimension.height"),
                    config.getCylinderHeight(),
                    config::setCylinderHeight);
            }
            case CONE -> {
                currentY = addBrushSlider(x, currentY, width,
                    Text.translatable("pushdozer.config.radius"),
                    config.getConeRadius(),
                    config::setConeRadius);
                currentY = addBrushSlider(x, currentY, width,
                    Text.translatable("pushdozer.dimension.height"),
                    config.getConeHeight(),
                    config::setConeHeight);
            }
            case ELLIPSOID -> {
                currentY = addBrushSlider(x, currentY, width,
                    Text.translatable("pushdozer.dimension.radius_x"),
                    config.getLength(),
                    config::setLength);
                currentY = addBrushSlider(x, currentY, width,
                    Text.translatable("pushdozer.dimension.radius_z"),
                    config.getWidth(),
                    config::setWidth);
                currentY = addBrushSlider(x, currentY, width,
                    Text.translatable("pushdozer.dimension.radius_y"),
                    config.getEllipsoidHeight(),
                    config::setEllipsoidHeight);
            }
            case TETRAHEDRON -> currentY = addBrushSlider(x, currentY, width,
                Text.translatable("pushdozer.config.edge_length"),
                config.getTetrahedronEdgeLength(),
                config::setTetrahedronEdgeLength);
            case TRIANGULAR_PRISM -> {
                currentY = addBrushSlider(x, currentY, width,
                    Text.translatable("pushdozer.config.side_length"),
                    config.getTriangularPrismSideLength(),
                    config::setTriangularPrismSideLength);
                currentY = addBrushSlider(x, currentY, width,
                    Text.translatable("pushdozer.config.height"),
                    config.getTriangularPrismHeight(),
                    config::setTriangularPrismHeight);
            }
        }
        return currentY;
    }

    private int addBrushSlider(int x, int y, int width, Text label, int initialValue, IntConsumer setter) {
        IntRangeSlider slider = new IntRangeSlider(
            x,
            y,
            width,
            SidebarStyle.ROW_HEIGHT,
            label.getString(),
            PushdozerConfig.MIN_BRUSH_RADIUS,
            PushdozerConfig.MAX_BRUSH_RADIUS,
            initialValue,
            value -> {
                setter.accept(value);
                host.getScreen().updatePreview();
            }
        );
        widgets.add(slider);
        return y + SidebarStyle.ROW_HEIGHT + SidebarStyle.ROW_GAP;
    }

    private void openFlyout(int anchorY) {
        List<FlyoutSelectionPopup.Option<PushdozerConfig.GeometryType>> options = new ArrayList<>();
        for (PushdozerConfig.GeometryType type : PushdozerConfig.GeometryType.values()) {
            options.add(new FlyoutSelectionPopup.Option<>(type, type.getDisplayText()));
        }

        FlyoutSelectionPopup<PushdozerConfig.GeometryType> popup = new FlyoutSelectionPopup<>(
            FLYOUT_ID,
            Text.translatable("pushdozer.panel.brush_shape_selection.title"),
            options,
            config::getGeometryType,
            selected -> {
                config.setGeometryType(selected);
                PushdozerMod.saveConfig();
                host.closeFlyout();
                host.requestRelayout();
                host.getScreen().updatePreview();
                host.showActionBarMessage(Text.translatable("pushdozer.message.shape_switch", selected.getDisplayText()));
            },
            2
        );
        host.toggleFlyout(popup, anchorY);
    }

    private static final class IntRangeSlider extends SliderWidget {
        private final String label;
        private final int min;
        private final int max;
        private final IntConsumer onValueChange;

        IntRangeSlider(int x, int y, int width, int height, String label, int min, int max, int initialValue, IntConsumer onValueChange) {
            super(x, y, width, height, Text.empty(), normalize(initialValue, min, max));
            this.label = label;
            this.min = min;
            this.max = max;
            this.onValueChange = onValueChange;
            updateMessage();
        }

        private static double normalize(int value, int min, int max) {
            if (max <= min) {
                return 0.0;
            }
            return MathHelper.clamp((double) (value - min) / (max - min), 0.0, 1.0);
        }

        @Override
        protected void updateMessage() {
            setMessage(Text.literal(label + ": " + getIntValue()));
        }

        @Override
        protected void applyValue() {
            onValueChange.accept(getIntValue());
        }

        int getIntValue() {
            return (int) Math.round(MathHelper.lerp(this.value, min, max));
        }
    }
}
