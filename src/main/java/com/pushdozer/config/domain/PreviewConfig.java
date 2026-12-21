package com.pushdozer.config.domain;

import com.google.gson.annotations.Expose;
import com.pushdozer.config.PushdozerConfig;

public class PreviewConfig {
    @Expose
    private PushdozerConfig.DisplayMode displayMode = PushdozerConfig.DisplayMode.WIREFRAME;
    @Expose
    private int maxOperationDistance = 20;
    @Expose
    private boolean hudEnabled = true;
    @Expose
    private boolean showElevationPlane = true;

    private ConfigChangeNotifier onChange = () -> {};

    public void setOnChange(ConfigChangeNotifier onChange) {
        this.onChange = onChange != null ? onChange : () -> {};
    }

    public PushdozerConfig.DisplayMode getDisplayMode() {
        return displayMode;
    }

    public void setDisplayMode(PushdozerConfig.DisplayMode displayMode) {
        this.displayMode = displayMode;
        onChange.onConfigChanged();
    }

    public int getMaxOperationDistance() {
        return clampDistance(maxOperationDistance);
    }

    public void setMaxOperationDistance(int distance) {
        this.maxOperationDistance = clampDistance(distance);
        onChange.onConfigChanged();
    }

    void normalize() {
        maxOperationDistance = clampDistance(maxOperationDistance);
    }

    private static int clampDistance(int distance) {
        return Math.clamp(distance, 1, PushdozerConfig.MAX_OPERATION_DISTANCE);
    }

    public boolean isHudEnabled() {
        return hudEnabled;
    }

    public void setHudEnabled(boolean hudEnabled) {
        this.hudEnabled = hudEnabled;
        onChange.onConfigChanged();
    }

    public boolean isShowElevationPlane() {
        return showElevationPlane;
    }

    public void setShowElevationPlane(boolean showElevationPlane) {
        this.showElevationPlane = showElevationPlane;
        onChange.onConfigChanged();
    }
}
