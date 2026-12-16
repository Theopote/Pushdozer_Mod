package com.pushdozer.ui.sidebar;

import com.pushdozer.config.PushdozerConfig;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.SliderWidget;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;

/**
 * General settings section containing the maximum operation distance slider.
 */
public class GeneralSection extends SidebarSection {
    private final PushdozerConfig config;
    private DistanceSlider distanceSlider;

    public GeneralSection(PushdozerConfig config) {
        this.config = config;
    }

    @Override
    protected Text getTitle() {
        return Text.translatable("pushdozer.config.distance");
    }

    @Override
    protected int layoutContent(int contentX, int contentY, int contentWidth) {
        int currentDistance = MathHelper.clamp(config.getMaxOperationDistance(), 1, PushdozerConfig.MAX_OPERATION_DISTANCE);
        distanceSlider = new DistanceSlider(
            contentX,
            contentY,
            contentWidth,
            SidebarStyle.ROW_HEIGHT,
            currentDistance
        );
        distanceSlider.setTooltip(Tooltip.of(Text.translatable("pushdozer.tooltip.distance_slider")));
        widgets.add(distanceSlider);
        return contentY + SidebarStyle.ROW_HEIGHT;
    }

    public boolean adjustDistance(int delta) {
        int current = config.getMaxOperationDistance();
        int updated = MathHelper.clamp(current + delta, 1, PushdozerConfig.MAX_OPERATION_DISTANCE);
        if (updated == current) {
            return false;
        }
        if (distanceSlider != null) {
            distanceSlider.setDistance(updated);
        } else {
            config.setMaxOperationDistance(updated);
        }
        return true;
    }

    private final class DistanceSlider extends SliderWidget {
        DistanceSlider(int x, int y, int width, int height, int initialDistance) {
            super(
                x,
                y,
                width,
                height,
                Text.translatable("pushdozer.label.maximum_operation_distance", initialDistance),
                normalize(initialDistance)
            );
        }

        private static double normalize(int distance) {
            return MathHelper.clamp((distance - 1) / (double) (PushdozerConfig.MAX_OPERATION_DISTANCE - 1), 0.0, 1.0);
        }

        private int currentDistance() {
            return MathHelper.clamp(
                (int) Math.round(this.value * (PushdozerConfig.MAX_OPERATION_DISTANCE - 1)) + 1,
                1,
                PushdozerConfig.MAX_OPERATION_DISTANCE
            );
        }

        @Override
        protected void updateMessage() {
            setMessage(Text.translatable("pushdozer.label.maximum_operation_distance", currentDistance()));
        }

        @Override
        protected void applyValue() {
            config.setMaxOperationDistance(currentDistance());
        }

        void setDistance(int distance) {
            this.value = normalize(distance);
            updateMessage();
            applyValue();
        }
    }
}
