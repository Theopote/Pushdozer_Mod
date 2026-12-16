package com.pushdozer.config.domain;

import com.google.gson.annotations.Expose;
import com.pushdozer.config.PushdozerConfig;

/**
 * Configuration for the Fluid Fill / Drain work mode.
 */
public class FluidConfig {
    @Expose
    private PushdozerConfig.FluidOperation operation = PushdozerConfig.FluidOperation.FILL;
    @Expose
    private PushdozerConfig.FluidType fluidType = PushdozerConfig.FluidType.WATER;

    private ConfigChangeNotifier onChange = () -> {};

    public void setOnChange(ConfigChangeNotifier onChange) {
        this.onChange = onChange != null ? onChange : () -> {};
    }

    public void normalize() {
        if (operation == null) {
            operation = PushdozerConfig.FluidOperation.FILL;
        }
        if (fluidType == null) {
            fluidType = PushdozerConfig.FluidType.WATER;
        }
    }

    public PushdozerConfig.FluidOperation getOperation() {
        return operation != null ? operation : PushdozerConfig.FluidOperation.FILL;
    }

    public void setOperation(PushdozerConfig.FluidOperation operation) {
        this.operation = operation != null ? operation : PushdozerConfig.FluidOperation.FILL;
        onChange.onConfigChanged();
    }

    public PushdozerConfig.FluidType getFluidType() {
        return fluidType != null ? fluidType : PushdozerConfig.FluidType.WATER;
    }

    public void setFluidType(PushdozerConfig.FluidType fluidType) {
        this.fluidType = fluidType != null ? fluidType : PushdozerConfig.FluidType.WATER;
        onChange.onConfigChanged();
    }
}
