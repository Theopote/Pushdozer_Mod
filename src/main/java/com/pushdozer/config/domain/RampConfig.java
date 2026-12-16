package com.pushdozer.config.domain;

import com.google.gson.annotations.Expose;
import com.pushdozer.config.PushdozerConfig;
import com.pushdozer.util.RegistryBlocks;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;

/**
 * Configuration for the Two-Point Ramp / Path work mode.
 */
public class RampConfig {
    public static final int MIN_WIDTH = 1;
    public static final int MAX_WIDTH = 25;
    public static final int MIN_SOFT_EDGE = 0;
    public static final int MAX_SOFT_EDGE = 8;
    public static final int MIN_CLEARANCE = 0;
    public static final int MAX_CLEARANCE = 12;

    @Expose
    private int width = 5;
    @Expose
    private int softEdge = 2;
    @Expose
    private int clearanceHeight = 4;
    @Expose
    private PushdozerConfig.PlaceMode surfaceMode = PushdozerConfig.PlaceMode.ADAPTIVE_BIOME;
    @Expose
    private String surfaceBlockId = "minecraft:cobblestone";

    private ConfigChangeNotifier onChange = () -> {};

    public void setOnChange(ConfigChangeNotifier onChange) {
        this.onChange = onChange != null ? onChange : () -> {};
    }

    public void normalize() {
        width = Math.clamp(width, MIN_WIDTH, MAX_WIDTH);
        softEdge = Math.clamp(softEdge, MIN_SOFT_EDGE, MAX_SOFT_EDGE);
        clearanceHeight = Math.clamp(clearanceHeight, MIN_CLEARANCE, MAX_CLEARANCE);
        if (surfaceMode == null) {
            surfaceMode = PushdozerConfig.PlaceMode.ADAPTIVE_BIOME;
        }
        if (surfaceBlockId == null || surfaceBlockId.isBlank()) {
            surfaceBlockId = "minecraft:cobblestone";
        }
    }

    public int getWidth() {
        return Math.clamp(width, MIN_WIDTH, MAX_WIDTH);
    }

    public void setWidth(int width) {
        this.width = Math.clamp(width, MIN_WIDTH, MAX_WIDTH);
        onChange.onConfigChanged();
    }

    public int getSoftEdge() {
        return Math.clamp(softEdge, MIN_SOFT_EDGE, MAX_SOFT_EDGE);
    }

    public void setSoftEdge(int softEdge) {
        this.softEdge = Math.clamp(softEdge, MIN_SOFT_EDGE, MAX_SOFT_EDGE);
        onChange.onConfigChanged();
    }

    public int getClearanceHeight() {
        return Math.clamp(clearanceHeight, MIN_CLEARANCE, MAX_CLEARANCE);
    }

    public void setClearanceHeight(int clearanceHeight) {
        this.clearanceHeight = Math.clamp(clearanceHeight, MIN_CLEARANCE, MAX_CLEARANCE);
        onChange.onConfigChanged();
    }

    public PushdozerConfig.PlaceMode getSurfaceMode() {
        return surfaceMode != null ? surfaceMode : PushdozerConfig.PlaceMode.ADAPTIVE_BIOME;
    }

    public void setSurfaceMode(PushdozerConfig.PlaceMode surfaceMode) {
        this.surfaceMode = surfaceMode != null ? surfaceMode : PushdozerConfig.PlaceMode.ADAPTIVE_BIOME;
        onChange.onConfigChanged();
    }

    public String getSurfaceBlockId() {
        return (surfaceBlockId != null && !surfaceBlockId.isBlank()) ? surfaceBlockId : "minecraft:cobblestone";
    }

    public void setSurfaceBlockId(String surfaceBlockId) {
        this.surfaceBlockId = (surfaceBlockId != null && !surfaceBlockId.isBlank()) ? surfaceBlockId : "minecraft:cobblestone";
        onChange.onConfigChanged();
    }

    public Block getSurfaceBlock() {
        Block block = RegistryBlocks.resolveOrAir(getSurfaceBlockId());
        return block != Blocks.AIR ? block : Blocks.COBBLESTONE;
    }
}
