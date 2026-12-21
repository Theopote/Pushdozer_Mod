package com.pushdozer.ui.sidebar;

import com.pushdozer.PushdozerMod;
import com.pushdozer.config.PushdozerConfig;
import com.pushdozer.config.domain.RampConfig;
import com.pushdozer.config.domain.ShorelineConfig;
import com.pushdozer.config.domain.SurfaceConfig;
import com.pushdozer.ui.screens.BlockSelectionScreen;
import com.pushdozer.ui.screens.EntityBlockSelectionScreen;
import com.pushdozer.ui.screens.MultiSelectPlantSelectionScreen;
import com.pushdozer.ui.screens.NaturalBlockSelectionScreen;
import com.pushdozer.util.BlockDisplayIcons;
import com.pushdozer.util.RegistryBlocks;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.CheckboxWidget;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.gui.widget.CyclingButtonWidget;
import net.minecraft.client.gui.widget.SliderWidget;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/**
 * Work mode selector (with right flyout) and inline parameter controls for all 8 work modes.
 */
public class WorkModeSection extends SidebarSection {
    private static final String FLYOUT_ID = "work_mode";
    private static final int MAX_SURFACE_BLOCKS = 5;
    private static final int BLOCK_ICON_SIZE = 20;
    private static final int COLOR_WARNING_TEXT = 0xFFFFB74D;

    public static final List<String> COMMON_TERRAIN_BLOCK_IDS = List.of(
        "minecraft:dirt",
        "minecraft:grass_block",
        "minecraft:coarse_dirt",
        "minecraft:podzol",
        "minecraft:stone",
        "minecraft:deepslate",
        "minecraft:cobblestone",
        "minecraft:granite",
        "minecraft:diorite",
        "minecraft:andesite",
        "minecraft:tuff",
        "minecraft:gravel",
        "minecraft:sand",
        "minecraft:red_sand",
        "minecraft:sandstone",
        "minecraft:clay",
        "minecraft:netherrack",
        "minecraft:snow_block"
    );

    private final SidebarHost host;
    private final PushdozerConfig config;

    private final List<ClickableWidget> highlightedButtons = new ArrayList<>();
    private final List<BlockIconSlot> blockIconSlots = new ArrayList<>();
    private final List<PercentageSlider> percentageSliders = new ArrayList<>();
    private ButtonWidget triggerButton;
    private MutedHintLine mutedHintLine;

    public WorkModeSection(SidebarHost host, PushdozerConfig config) {
        this.host = host;
        this.config = config;
    }

    @Override
    protected Text getTitle() {
        return Text.translatable("pushdozer.config.work_mode");
    }

    @Override
    protected int layoutContent(int contentX, int contentY, int contentWidth) {
        highlightedButtons.clear();
        blockIconSlots.clear();
        percentageSliders.clear();
        mutedHintLine = null;

        PushdozerConfig.WorkMode mode = normalizeWorkMode(config.getWorkMode());
        int currentY = contentY;

        final int triggerAnchorY = currentY;
        triggerButton = ButtonWidget.builder(mode.getDisplayText(), btn -> openFlyout(triggerAnchorY))
            .dimensions(contentX, currentY, contentWidth, SidebarStyle.ROW_HEIGHT)
            .tooltip(Tooltip.of(Text.translatable("pushdozer.tooltip.work_mode")))
            .build();
        widgets.add(triggerButton);
        currentY += SidebarStyle.ROW_HEIGHT + SidebarStyle.ROW_GAP;

        currentY = switch (mode) {
            case EXCAVATE -> layoutExcavate(contentX, currentY, contentWidth);
            case PLACE -> layoutPlace(contentX, currentY, contentWidth);
            case SMOOTH -> layoutSmooth(contentX, currentY, contentWidth);
            case SURFACE_ROUGHEN -> layoutSurfaceRoughen(contentX, currentY, contentWidth);
            case SURFACE_CONVERT -> layoutSurfaceConvert(contentX, currentY, contentWidth);
            case BONE_MEAL -> layoutBoneMeal(contentX, currentY, contentWidth);
            case BATCH_PLANT -> layoutBatchPlant(contentX, currentY, contentWidth);
            case SHORELINE_PROCESS -> layoutShoreline(contentX, currentY, contentWidth);
            case FLUID_FILL -> layoutFluidFill(contentX, currentY, contentWidth);
            case RAMP_PATH -> layoutRampPath(contentX, currentY, contentWidth);
            case FLATTEN -> layoutFlatten(contentX, currentY, contentWidth);
        };

        return currentY - SidebarStyle.ROW_GAP;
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

        for (ClickableWidget button : highlightedButtons) {
            SidebarStyle.drawBorder(
                context,
                button.getX(),
                button.getY(),
                button.getWidth(),
                button.getHeight(),
                SidebarStyle.COLOR_SELECTED_BORDER
            );
        }

        for (BlockIconSlot slot : blockIconSlots) {
            slot.render(context);
        }

        if (mutedHintLine != null && textRenderer != null) {
            int textWidth = textRenderer.getWidth(mutedHintLine.text());
            int tx = mutedHintLine.x() + Math.max(0, (mutedHintLine.width() - textWidth) / 2);
            int ty = mutedHintLine.y() + (SidebarStyle.ROW_HEIGHT - textRenderer.fontHeight) / 2;
            String trimmed = textRenderer.trimToWidth(mutedHintLine.text().getString(), mutedHintLine.width());
            context.drawText(textRenderer, trimmed, tx, ty, mutedHintLine.color(), false);
        }
    }

    @Override
    public void renderTooltips(DrawContext context, TextRenderer textRenderer, int mouseX, int mouseY) {
        if (textRenderer == null) {
            return;
        }
        for (BlockIconSlot slot : blockIconSlots) {
            if (slot.isMouseOver(mouseX, mouseY)) {
                Block block = RegistryBlocks.resolveOrAir(slot.blockId());
                if (block != Blocks.AIR) {
                    context.drawTooltip(textRenderer, block.getName(), mouseX, mouseY);
                }
                return;
            }
        }
    }

    // ==================== Flyout ====================

    private void openFlyout(int anchorY) {
        List<FlyoutSelectionPopup.Group<PushdozerConfig.WorkMode>> groups = List.of(
            new FlyoutSelectionPopup.Group<>(
                Text.translatable("pushdozer.mode_group.shaping"),
                List.of(
                    modeOption(PushdozerConfig.WorkMode.EXCAVATE),
                    modeOption(PushdozerConfig.WorkMode.PLACE),
                    modeOption(PushdozerConfig.WorkMode.FLATTEN),
                    modeOption(PushdozerConfig.WorkMode.SMOOTH)
                )
            ),
            new FlyoutSelectionPopup.Group<>(
                Text.translatable("pushdozer.mode_group.surface"),
                List.of(
                    modeOption(PushdozerConfig.WorkMode.SURFACE_ROUGHEN),
                    modeOption(PushdozerConfig.WorkMode.SURFACE_CONVERT),
                    modeOption(PushdozerConfig.WorkMode.SHORELINE_PROCESS)
                )
            ),
            new FlyoutSelectionPopup.Group<>(
                Text.translatable("pushdozer.mode_group.vegetation"),
                List.of(
                    modeOption(PushdozerConfig.WorkMode.BATCH_PLANT),
                    modeOption(PushdozerConfig.WorkMode.BONE_MEAL)
                )
            ),
            new FlyoutSelectionPopup.Group<>(
                Text.translatable("pushdozer.mode_group.engineering"),
                List.of(
                    modeOption(PushdozerConfig.WorkMode.FLUID_FILL),
                    modeOption(PushdozerConfig.WorkMode.RAMP_PATH)
                )
            )
        );

        FlyoutSelectionPopup<PushdozerConfig.WorkMode> popup = FlyoutSelectionPopup.grouped(
            FLYOUT_ID,
            Text.translatable("pushdozer.panel.work_mode_selection.title"),
            groups,
            () -> normalizeWorkMode(config.getWorkMode()),
            selected -> {
                config.setWorkMode(selected);
                PushdozerMod.saveConfig();
                host.closeFlyout();
                host.requestRelayout();
                host.getScreen().updatePreview();
                host.showActionBarMessage(Text.translatable("pushdozer.message.working_mode_switch", selected.getDisplayText()));
            },
            2
        );
        host.toggleFlyout(popup, anchorY);
    }

    private static FlyoutSelectionPopup.Option<PushdozerConfig.WorkMode> modeOption(PushdozerConfig.WorkMode mode) {
        return new FlyoutSelectionPopup.Option<>(mode, mode.getDisplayText());
    }

    private static List<PushdozerConfig.WorkMode> getVisibleWorkModes() {
        return List.of(PushdozerConfig.WorkMode.values());
    }

    private static PushdozerConfig.WorkMode normalizeWorkMode(PushdozerConfig.WorkMode mode) {
        return mode != null ? mode : PushdozerConfig.WorkMode.EXCAVATE;
    }

    // ==================== 1. Excavate ====================

    private int layoutExcavate(int x, int y, int width) {
        int currentY = y;
        int selectedCount = config.getBreakableBlocks().size();
        Text selectLabel = selectedCount > 0
            ? Text.translatable("pushdozer.config.block_selection_count", selectedCount)
            : Text.translatable("pushdozer.config.block_selection");

        ButtonWidget selectBlocksButton = ButtonWidget.builder(
            selectLabel,
            btn -> {
                MinecraftClient client = host.getClient();
                if (client != null) {
                    client.setScreen(new BlockSelectionScreen(host.getScreen(), config));
                }
            }
        )
            .dimensions(x, currentY, width, SidebarStyle.ROW_HEIGHT)
            .tooltip(Tooltip.of(Text.translatable("pushdozer.tooltip.block_selection")))
            .build();
        widgets.add(selectBlocksButton);
        currentY += SidebarStyle.ROW_HEIGHT + SidebarStyle.ROW_GAP;

        if (selectedCount == 0) {
            mutedHintLine = new MutedHintLine(
                x, currentY, width,
                Text.translatable("pushdozer.warning.excavate_whitelist_empty"),
                COLOR_WARNING_TEXT
            );
            currentY += SidebarStyle.ROW_HEIGHT + SidebarStyle.ROW_GAP;

            ButtonWidget quickFillButton = ButtonWidget.builder(
                Text.translatable("pushdozer.button.select_common_terrain"),
                btn -> {
                    config.getBrush().setBreakableBlockIds(new LinkedHashSet<>(COMMON_TERRAIN_BLOCK_IDS));
                    PushdozerMod.saveConfig();
                    host.requestRelayout();
                    host.showActionBarMessage(Text.translatable(
                        "pushdozer.message.common_terrain_selected", COMMON_TERRAIN_BLOCK_IDS.size()));
                }
            )
                .dimensions(x, currentY, width, SidebarStyle.ROW_HEIGHT)
                .tooltip(Tooltip.of(Text.translatable("pushdozer.tooltip.select_common_terrain")))
                .build();
            widgets.add(quickFillButton);
            currentY += SidebarStyle.ROW_HEIGHT + SidebarStyle.ROW_GAP;
        }

        return currentY;
    }

    // ==================== 2. Place ====================

    private int layoutPlace(int x, int y, int width) {
        int currentY = y;
        PushdozerConfig.PlaceMode placeMode = config.getPlaceMode();
        if (placeMode == null) {
            placeMode = PushdozerConfig.PlaceMode.ADAPTIVE_BIOME;
            config.setPlaceMode(placeMode);
        }

        int halfWidth = (width - SidebarStyle.ROW_GAP) / 2;
        boolean isAdaptive = placeMode == PushdozerConfig.PlaceMode.ADAPTIVE_BIOME;
        boolean isNatural = placeMode == PushdozerConfig.PlaceMode.NATURAL_BLOCK;

        ButtonWidget adaptiveButton = ButtonWidget.builder(
            withCheck(isAdaptive, PushdozerConfig.PlaceMode.ADAPTIVE_BIOME.getDisplayText()),
            btn -> {
                config.setPlaceMode(PushdozerConfig.PlaceMode.ADAPTIVE_BIOME);
                PushdozerMod.saveConfig();
                host.requestRelayout();
            }
        )
            .dimensions(x, currentY, halfWidth, SidebarStyle.ROW_HEIGHT)
            .tooltip(Tooltip.of(Text.translatable("pushdozer.tooltip.place_mode")))
            .build();
        widgets.add(adaptiveButton);
        if (isAdaptive) {
            highlightedButtons.add(adaptiveButton);
        }

        ButtonWidget naturalModeButton = ButtonWidget.builder(
            withCheck(isNatural, PushdozerConfig.PlaceMode.NATURAL_BLOCK.getDisplayText()),
            btn -> {
                config.setPlaceMode(PushdozerConfig.PlaceMode.NATURAL_BLOCK);
                PushdozerMod.saveConfig();
                host.requestRelayout();
            }
        )
            .dimensions(x + halfWidth + SidebarStyle.ROW_GAP, currentY, width - halfWidth - SidebarStyle.ROW_GAP, SidebarStyle.ROW_HEIGHT)
            .tooltip(Tooltip.of(Text.translatable("pushdozer.tooltip.terrain_block_selection")))
            .build();
        widgets.add(naturalModeButton);
        if (isNatural) {
            highlightedButtons.add(naturalModeButton);
        }

        currentY += SidebarStyle.ROW_HEIGHT + SidebarStyle.ROW_GAP;

        if (isNatural) {
            Block selectedBlock = config.getSelectedNaturalBlock();
            String blockId = Registries.BLOCK.getId(selectedBlock).toString();
            blockIconSlots.add(new BlockIconSlot(x, currentY, blockId));

            int btnX = x + BLOCK_ICON_SIZE + SidebarStyle.ROW_GAP;
            int btnWidth = width - BLOCK_ICON_SIZE - SidebarStyle.ROW_GAP;
            ButtonWidget pickBlockButton = ButtonWidget.builder(
                selectedBlock.getName(),
                btn -> {
                    MinecraftClient client = host.getClient();
                    if (client != null) {
                        client.setScreen(new NaturalBlockSelectionScreen(host.getScreen(), block -> {
                            config.setPlaceMode(PushdozerConfig.PlaceMode.NATURAL_BLOCK);
                            config.setSelectedNaturalBlockId(Registries.BLOCK.getId(block).toString());
                            PushdozerMod.saveConfig();
                        }));
                    }
                }
            )
                .dimensions(btnX, currentY, btnWidth, SidebarStyle.ROW_HEIGHT)
                .tooltip(Tooltip.of(Text.translatable("pushdozer.tooltip.terrain_block_selection")))
                .build();
            widgets.add(pickBlockButton);
            currentY += SidebarStyle.ROW_HEIGHT + SidebarStyle.ROW_GAP;
        }

        return currentY;
    }

    // ==================== 3. Smooth ====================

    private int layoutSmooth(int x, int y, int width) {
        int currentY = y;
        PushdozerConfig.SmoothVariant currentVariant = config.getSmoothVariant();
        if (currentVariant == null) {
            currentVariant = PushdozerConfig.SmoothVariant.STANDARD;
            config.setSmoothVariant(currentVariant);
        }

        PushdozerConfig.SmoothVariant[] variants = {
            PushdozerConfig.SmoothVariant.STANDARD,
            PushdozerConfig.SmoothVariant.ADAPTIVE,
            PushdozerConfig.SmoothVariant.RAISE,
            PushdozerConfig.SmoothVariant.LOWER
        };

        int halfWidth = (width - SidebarStyle.ROW_GAP) / 2;
        for (int i = 0; i < variants.length; i++) {
            PushdozerConfig.SmoothVariant variant = variants[i];
            int row = i / 2;
            int col = i % 2;
            int bx = x + col * (halfWidth + SidebarStyle.ROW_GAP);
            int bw = (col == 0) ? halfWidth : (width - halfWidth - SidebarStyle.ROW_GAP);
            int by = currentY + row * (SidebarStyle.ROW_HEIGHT + SidebarStyle.ROW_GAP);
            boolean selected = currentVariant == variant;

            ButtonWidget button = ButtonWidget.builder(
                withCheck(selected, variant.getDisplayText()),
                btn -> {
                    config.setSmoothVariant(variant);
                    PushdozerMod.saveConfig();
                    host.requestRelayout();
                }
            )
                .dimensions(bx, by, bw, SidebarStyle.ROW_HEIGHT)
                .tooltip(Tooltip.of(getSmoothVariantTooltip(variant)))
                .build();
            widgets.add(button);
            if (selected) {
                highlightedButtons.add(button);
            }
        }
        currentY += 2 * (SidebarStyle.ROW_HEIGHT + SidebarStyle.ROW_GAP);

        float currentStrength = MathHelper.clamp(config.getSmoothStrength(), 0.1f, 1.0f);
        SliderWidget strengthSlider = new SliderWidget(
            x,
            currentY,
            width,
            SidebarStyle.ROW_HEIGHT,
            getSmoothStrengthText(currentStrength),
            (currentStrength - 0.1f) / 0.9f
        ) {
            @Override
            protected void updateMessage() {
                float strength = (float) (this.value * 0.9f + 0.1f);
                setMessage(getSmoothStrengthText(strength));
            }

            @Override
            protected void applyValue() {
                float strength = (float) (this.value * 0.9f + 0.1f);
                config.setSmoothStrength(strength);
            }
        };
        strengthSlider.setTooltip(Tooltip.of(getSmoothStrengthTooltip()));
        widgets.add(strengthSlider);
        currentY += SidebarStyle.ROW_HEIGHT + SidebarStyle.ROW_GAP;

        if (currentVariant == PushdozerConfig.SmoothVariant.RAISE
                || currentVariant == PushdozerConfig.SmoothVariant.LOWER) {
            float currentBlend = MathHelper.clamp(config.getDirectionalSmoothBlend(), 0.0f, 1.0f);
            SliderWidget blendSlider = new SliderWidget(
                x, currentY, width, SidebarStyle.ROW_HEIGHT,
                Text.translatable("pushdozer.config.directional_blend", formatPercent(currentBlend)),
                currentBlend
            ) {
                @Override
                protected void updateMessage() {
                    setMessage(Text.translatable("pushdozer.config.directional_blend", formatPercent((float) this.value)));
                }

                @Override
                protected void applyValue() {
                    config.setDirectionalSmoothBlend((float) this.value);
                }
            };
            blendSlider.setTooltip(Tooltip.of(Text.translatable("pushdozer.tooltip.directional_blend")));
            widgets.add(blendSlider);
            currentY += SidebarStyle.ROW_HEIGHT + SidebarStyle.ROW_GAP;
        }

        currentY = addResetButton(x, currentY, width, () -> {
            config.setSmoothVariant(PushdozerConfig.SmoothVariant.ADAPTIVE);
            config.setSmoothStrength(0.5f);
            config.setDirectionalSmoothBlend(0.65f);
        });

        return currentY;
    }

    private Text getSmoothVariantTooltip(PushdozerConfig.SmoothVariant variant) {
        return switch (variant) {
            case STANDARD -> Text.translatable("pushdozer.tooltip.smooth_variant.standard");
            case ADAPTIVE -> Text.translatable("pushdozer.tooltip.smooth_variant.adaptive");
            case RAISE -> Text.translatable("pushdozer.tooltip.smooth_variant.raise");
            case LOWER -> Text.translatable("pushdozer.tooltip.smooth_variant.lower");
        };
    }

    private Text getSmoothStrengthText(float strength) {
        String formatted = Math.round(strength * 100.0f) + "%";
        return switch (config.getSmoothVariant()) {
            case RAISE -> Text.translatable("pushdozer.config.raise_depth", formatted);
            case LOWER -> Text.translatable("pushdozer.config.lower_depth", formatted);
            default -> Text.translatable("pushdozer.config.smooth_strength", formatted);
        };
    }

    private Text getSmoothStrengthTooltip() {
        return switch (config.getSmoothVariant()) {
            case RAISE -> Text.translatable("pushdozer.tooltip.raise_depth");
            case LOWER -> Text.translatable("pushdozer.tooltip.lower_depth");
            default -> Text.translatable("pushdozer.tooltip.smooth_strength");
        };
    }

    // ==================== 4. Surface Roughen ====================

    private int layoutSurfaceRoughen(int x, int y, int width) {
        int currentY = y;

        // Roughness strength (unified % display: 10%–200% for 0.1–2.0)
        float minStrength = 0.1f;
        float maxStrength = 2.0f;
        float currentStrength = MathHelper.clamp(config.getRoughnessStrength(), minStrength, maxStrength);
        SliderWidget strengthSlider = new SliderWidget(
            x, currentY, width, SidebarStyle.ROW_HEIGHT,
            Text.translatable("pushdozer.config.roughness_strength", formatPercent(currentStrength)),
            (currentStrength - minStrength) / (maxStrength - minStrength)
        ) {
            @Override
            protected void updateMessage() {
                float v = (float) (this.value * (maxStrength - minStrength) + minStrength);
                setMessage(Text.translatable("pushdozer.config.roughness_strength", formatPercent(v)));
            }

            @Override
            protected void applyValue() {
                float v = (float) (this.value * (maxStrength - minStrength) + minStrength);
                config.setRoughnessStrength(v);
            }
        };
        strengthSlider.setTooltip(Tooltip.of(Text.translatable("pushdozer.tooltip.roughness_strength")));
        widgets.add(strengthSlider);
        currentY += SidebarStyle.ROW_HEIGHT + SidebarStyle.ROW_GAP;

        // Smoothing intensity (unified % display: 0%–100%)
        float currentSmoothing = MathHelper.clamp(config.getSmoothingIntensity(), 0.0f, 1.0f);
        SliderWidget smoothingSlider = new SliderWidget(
            x, currentY, width, SidebarStyle.ROW_HEIGHT,
            Text.translatable("pushdozer.config.smoothing_intensity", formatPercent(currentSmoothing)),
            currentSmoothing
        ) {
            @Override
            protected void updateMessage() {
                setMessage(Text.translatable("pushdozer.config.smoothing_intensity", formatPercent((float) this.value)));
            }

            @Override
            protected void applyValue() {
                config.setSmoothingIntensity((float) this.value);
            }
        };
        smoothingSlider.setTooltip(Tooltip.of(Text.translatable("pushdozer.tooltip.smoothing_intensity")));
        widgets.add(smoothingSlider);
        currentY += SidebarStyle.ROW_HEIGHT + SidebarStyle.ROW_GAP;

        // Auto-scale toggle
        ButtonWidget autoScaleButton = ButtonWidget.builder(
            onOffLabel("pushdozer.config.noise_auto_scale", config.isNoiseAutoScale()),
            btn -> {
                config.setNoiseAutoScale(!config.isNoiseAutoScale());
                PushdozerMod.saveConfig();
                host.requestRelayout();
            }
        )
            .dimensions(x, currentY, width, SidebarStyle.ROW_HEIGHT)
            .tooltip(Tooltip.of(Text.translatable("pushdozer.tooltip.noise_auto_scale")))
            .build();
        widgets.add(autoScaleButton);
        currentY += SidebarStyle.ROW_HEIGHT + SidebarStyle.ROW_GAP;

        // Visible & re-rollable noise seed
        ButtonWidget seedButton = ButtonWidget.builder(
            Text.translatable("pushdozer.config.noise_seed", formatShortSeed(config.getNoiseSeed())),
            btn -> {
                long nextSeed = ThreadLocalRandom.current().nextLong();
                config.setNoiseSeed(nextSeed);
                PushdozerMod.saveConfig();
                btn.setMessage(Text.translatable("pushdozer.config.noise_seed", formatShortSeed(nextSeed)));
                host.showActionBarMessage(Text.translatable("pushdozer.message.noise_seed_rerolled", formatShortSeed(nextSeed)));
            }
        )
            .dimensions(x, currentY, width, SidebarStyle.ROW_HEIGHT)
            .tooltip(Tooltip.of(Text.translatable("pushdozer.tooltip.noise_seed")))
            .build();
        widgets.add(seedButton);
        currentY += SidebarStyle.ROW_HEIGHT + SidebarStyle.ROW_GAP;

        // Advanced noise parameters (only when auto-scale is off)
        if (!config.isNoiseAutoScale()) {
            float fMin = 0.01f;
            float fMax = 0.15f;
            float currentFreq = MathHelper.clamp(config.getNoiseFrequency(), fMin, fMax);
            SliderWidget freqSlider = new SliderWidget(
                x, currentY, width, SidebarStyle.ROW_HEIGHT,
                formatFrequencyLabel(currentFreq),
                (currentFreq - fMin) / (fMax - fMin)
            ) {
                @Override
                protected void updateMessage() {
                    float v = (float) (this.value * (fMax - fMin) + fMin);
                    setMessage(formatFrequencyLabel(v));
                }

                @Override
                protected void applyValue() {
                    float v = (float) (this.value * (fMax - fMin) + fMin);
                    config.setNoiseFrequency(v);
                }
            };
            freqSlider.setTooltip(Tooltip.of(Text.translatable("pushdozer.tooltip.noise_frequency")));
            widgets.add(freqSlider);
            currentY += SidebarStyle.ROW_HEIGHT + SidebarStyle.ROW_GAP;

            float pMin = 0.1f;
            float pMax = 0.9f;
            float currentPer = MathHelper.clamp(config.getNoisePersistence(), pMin, pMax);
            SliderWidget perSlider = new SliderWidget(
                x, currentY, width, SidebarStyle.ROW_HEIGHT,
                Text.translatable("pushdozer.config.noise_persistence", formatPercent(currentPer)),
                (currentPer - pMin) / (pMax - pMin)
            ) {
                @Override
                protected void updateMessage() {
                    float v = (float) (this.value * (pMax - pMin) + pMin);
                    setMessage(Text.translatable("pushdozer.config.noise_persistence", formatPercent(v)));
                }

                @Override
                protected void applyValue() {
                    float v = (float) (this.value * (pMax - pMin) + pMin);
                    config.setNoisePersistence(v);
                }
            };
            perSlider.setTooltip(Tooltip.of(Text.translatable("pushdozer.tooltip.noise_persistence")));
            widgets.add(perSlider);
            currentY += SidebarStyle.ROW_HEIGHT + SidebarStyle.ROW_GAP;

            int oMin = 1;
            int oMax = 6;
            int currentOct = MathHelper.clamp(config.getNoiseOctaves(), oMin, oMax);
            SliderWidget octSlider = new SliderWidget(
                x, currentY, width, SidebarStyle.ROW_HEIGHT,
                Text.translatable("pushdozer.config.noise_octaves", String.valueOf(currentOct)),
                (currentOct - oMin) / (double) (oMax - oMin)
            ) {
                @Override
                protected void updateMessage() {
                    int v = (int) Math.round(this.value * (oMax - oMin) + oMin);
                    setMessage(Text.translatable("pushdozer.config.noise_octaves", String.valueOf(v)));
                }

                @Override
                protected void applyValue() {
                    int v = (int) Math.round(this.value * (oMax - oMin) + oMin);
                    config.setNoiseOctaves(v);
                }
            };
            octSlider.setTooltip(Tooltip.of(Text.translatable("pushdozer.tooltip.noise_octaves")));
            widgets.add(octSlider);
            currentY += SidebarStyle.ROW_HEIGHT + SidebarStyle.ROW_GAP;
        }

        // Reset button
        currentY = addResetButton(x, currentY, width, () -> {
            config.setRoughnessStrength(0.5f);
            config.setSmoothingIntensity(0.5f);
            config.setNoiseAutoScale(true);
            config.setNoiseFrequency(0.02f);
            config.setNoisePersistence(0.5f);
            config.setNoiseOctaves(4);
        });

        return currentY;
    }

    // ==================== 5. Surface Convert ====================

    private int layoutSurfaceConvert(int x, int y, int width) {
        int currentY = y;
        List<SurfaceConfig.SurfaceConvertBlock> surfaceBlocks = config.getSurfaceConvertBlocks();
        boolean canRemove = surfaceBlocks.size() > 1;

        for (int i = 0; i < surfaceBlocks.size() && i < MAX_SURFACE_BLOCKS; i++) {
            SurfaceConfig.SurfaceConvertBlock block = surfaceBlocks.get(i);
            final int blockIndex = i;

            blockIconSlots.add(new BlockIconSlot(x, currentY, block.getBlockId()));

            int sliderX = x + BLOCK_ICON_SIZE + SidebarStyle.ROW_GAP;
            int sliderWidth = width - BLOCK_ICON_SIZE - SidebarStyle.ROW_GAP;

            if (canRemove) {
                ButtonWidget removeButton = ButtonWidget.builder(
                    Text.literal("×"),
                    btn -> removeSurfaceBlock(blockIndex)
                )
                    .dimensions(sliderX, currentY, 18, SidebarStyle.ROW_HEIGHT)
                    .build();
                widgets.add(removeButton);
                sliderX += 18 + SidebarStyle.ROW_GAP;
                sliderWidth -= 18 + SidebarStyle.ROW_GAP;
            }

            PercentageSlider slider = new PercentageSlider(
                sliderX,
                currentY,
                Math.max(40, sliderWidth),
                SidebarStyle.ROW_HEIGHT,
                block
            );
            slider.updateValueFromConfig();
            widgets.add(slider);
            percentageSliders.add(slider);

            currentY += SidebarStyle.ROW_HEIGHT + SidebarStyle.ROW_GAP;
        }

        // Distribution cycling button
        CyclingButtonWidget<PushdozerConfig.SurfaceConvertDistribution> distributionButton =
            CyclingButtonWidget.builder(PushdozerConfig.SurfaceConvertDistribution::getDisplayText)
                .values(PushdozerConfig.SurfaceConvertDistribution.values())
                .initially(config.getSurfaceConvertDistribution())
                .build(
                    x, currentY, width, SidebarStyle.ROW_HEIGHT,
                    Text.translatable("pushdozer.config.surface_convert_distribution",
                        config.getSurfaceConvertDistribution().getDisplayText()),
                    (button, value) -> {
                        config.setSurfaceConvertDistribution(value);
                        button.setMessage(Text.translatable("pushdozer.config.surface_convert_distribution",
                            value.getDisplayText()));
                    }
                );
        distributionButton.setTooltip(Tooltip.of(Text.translatable("pushdozer.tooltip.surface_convert_distribution")));
        widgets.add(distributionButton);
        currentY += SidebarStyle.ROW_HEIGHT + SidebarStyle.ROW_GAP;

        // Slope filter (Slope Paint) cycling button
        PushdozerConfig.SlopeFilterMode slopeFilter = config.getSurface().getSurfaceConvertSlopeFilter();
        CyclingButtonWidget<PushdozerConfig.SlopeFilterMode> slopeFilterButton =
            CyclingButtonWidget.builder(PushdozerConfig.SlopeFilterMode::getDisplayText)
                .values(PushdozerConfig.SlopeFilterMode.values())
                .initially(slopeFilter)
                .build(
                    x, currentY, width, SidebarStyle.ROW_HEIGHT,
                    Text.translatable("pushdozer.config.slope_filter"),
                    (button, value) -> {
                        config.getSurface().setSurfaceConvertSlopeFilter(value);
                        PushdozerMod.saveConfig();
                        host.requestRelayout();
                    }
                );
        slopeFilterButton.setTooltip(Tooltip.of(Text.translatable("pushdozer.tooltip.slope_filter")));
        widgets.add(slopeFilterButton);
        currentY += SidebarStyle.ROW_HEIGHT + SidebarStyle.ROW_GAP;

        if (slopeFilter != PushdozerConfig.SlopeFilterMode.ALL) {
            IntSlider slopeAngleSlider = new IntSlider(
                x, currentY, width, SidebarStyle.ROW_HEIGHT,
                "pushdozer.config.slope_angle",
                10, 80,
                config.getSurface().getSurfaceConvertSlopeAngle(),
                angle -> config.getSurface().setSurfaceConvertSlopeAngle(angle)
            );
            slopeAngleSlider.setTooltip(Tooltip.of(Text.translatable("pushdozer.tooltip.slope_angle")));
            widgets.add(slopeAngleSlider);
            currentY += SidebarStyle.ROW_HEIGHT + SidebarStyle.ROW_GAP;
        }

        // Below-surface conversion depth (previously JSON-only)
        int currentDepth = MathHelper.clamp(config.getSurfaceConvertMaxBelowSurfaceDepth(), 0, 16);
        IntSlider depthSlider = new IntSlider(
            x, currentY, width, SidebarStyle.ROW_HEIGHT,
            "pushdozer.config.surface_convert_depth",
            0, 16,
            currentDepth,
            config::setSurfaceConvertMaxBelowSurfaceDepth
        );
        depthSlider.setTooltip(Tooltip.of(Text.translatable("pushdozer.tooltip.surface_convert_depth")));
        widgets.add(depthSlider);
        currentY += SidebarStyle.ROW_HEIGHT + SidebarStyle.ROW_GAP;

        // Allow artificial surfaces toggle
        ButtonWidget artificialButton = ButtonWidget.builder(
            onOffLabel("pushdozer.config.convert_artificial_surfaces", config.isConvertArtificialSurfaces()),
            btn -> {
                config.setConvertArtificialSurfaces(!config.isConvertArtificialSurfaces());
                btn.setMessage(onOffLabel("pushdozer.config.convert_artificial_surfaces", config.isConvertArtificialSurfaces()));
            }
        )
            .dimensions(x, currentY, width, SidebarStyle.ROW_HEIGHT)
            .tooltip(Tooltip.of(Text.translatable("pushdozer.tooltip.convert_artificial_surfaces")))
            .build();
        widgets.add(artificialButton);
        currentY += SidebarStyle.ROW_HEIGHT + SidebarStyle.ROW_GAP;

        // Add block / Normalize percentages actions
        int count = surfaceBlocks.size();
        if (count <= 1) {
            ButtonWidget addButton = ButtonWidget.builder(
                Text.translatable("pushdozer.config.add_block"),
                btn -> openAddSurfaceBlockScreen()
            ).dimensions(x, currentY, width, SidebarStyle.ROW_HEIGHT).build();
            widgets.add(addButton);
            currentY += SidebarStyle.ROW_HEIGHT + SidebarStyle.ROW_GAP;
        } else if (count < MAX_SURFACE_BLOCKS) {
            int halfWidth = (width - SidebarStyle.ROW_GAP) / 2;
            ButtonWidget addButton = ButtonWidget.builder(
                Text.translatable("pushdozer.config.add_block"),
                btn -> openAddSurfaceBlockScreen()
            ).dimensions(x, currentY, halfWidth, SidebarStyle.ROW_HEIGHT).build();
            widgets.add(addButton);

            ButtonWidget normalizeButton = ButtonWidget.builder(
                Text.translatable("pushdozer.config.normalize_percentages"),
                btn -> normalizeSurfacePercentages()
            ).dimensions(x + halfWidth + SidebarStyle.ROW_GAP, currentY, width - halfWidth - SidebarStyle.ROW_GAP, SidebarStyle.ROW_HEIGHT).build();
            widgets.add(normalizeButton);
            currentY += SidebarStyle.ROW_HEIGHT + SidebarStyle.ROW_GAP;
        } else {
            ButtonWidget normalizeButton = ButtonWidget.builder(
                Text.translatable("pushdozer.config.normalize_percentages"),
                btn -> normalizeSurfacePercentages()
            ).dimensions(x, currentY, width, SidebarStyle.ROW_HEIGHT).build();
            widgets.add(normalizeButton);
            currentY += SidebarStyle.ROW_HEIGHT + SidebarStyle.ROW_GAP;
        }

        currentY = addResetButton(x, currentY, width, () -> {
            List<SurfaceConfig.SurfaceConvertBlock> list = config.getSurfaceConvertBlocks();
            list.clear();
            list.add(new SurfaceConfig.SurfaceConvertBlock("minecraft:grass_block", 100.0f));
            config.setSurfaceConvertDistribution(PushdozerConfig.SurfaceConvertDistribution.PATCHY);
            config.getSurface().setSurfaceConvertSlopeFilter(PushdozerConfig.SlopeFilterMode.ALL);
            config.getSurface().setSurfaceConvertSlopeAngle(35);
            config.setSurfaceConvertMaxBelowSurfaceDepth(3);
            config.setConvertArtificialSurfaces(false);
        });

        return currentY;
    }

    private void openAddSurfaceBlockScreen() {
        MinecraftClient client = host.getClient();
        if (client != null) {
            client.setScreen(new NaturalBlockSelectionScreen(host.getScreen(), block -> {
                List<SurfaceConfig.SurfaceConvertBlock> surfaceBlocks = config.getSurfaceConvertBlocks();
                String blockId = Registries.BLOCK.getId(block).toString();
                boolean exists = surfaceBlocks.stream().anyMatch(b -> b.getBlockId().equals(blockId));
                if (!exists && surfaceBlocks.size() < MAX_SURFACE_BLOCKS) {
                    surfaceBlocks.add(new SurfaceConfig.SurfaceConvertBlock(blockId, 0f));
                    normalizeSurfacePercentagesInternal();
                    PushdozerMod.saveConfig();
                }
            }));
        }
    }

    private void removeSurfaceBlock(int index) {
        List<SurfaceConfig.SurfaceConvertBlock> surfaceBlocks = config.getSurfaceConvertBlocks();
        if (index >= 0 && index < surfaceBlocks.size() && surfaceBlocks.size() > 1) {
            surfaceBlocks.remove(index);
            if (surfaceBlocks.size() == 1) {
                surfaceBlocks.getFirst().setPercentage(100.0f);
            }
            PushdozerMod.saveConfig();
            host.requestRelayout();
        }
    }

    private void normalizeSurfacePercentages() {
        normalizeSurfacePercentagesInternal();
        PushdozerMod.saveConfig();
        host.requestRelayout();
    }

    private void normalizeSurfacePercentagesInternal() {
        List<SurfaceConfig.SurfaceConvertBlock> surfaceBlocks = config.getSurfaceConvertBlocks();
        if (surfaceBlocks.size() == 1) {
            surfaceBlocks.getFirst().setPercentage(100.0f);
        } else if (surfaceBlocks.size() > 1) {
            float equal = 100.0f / surfaceBlocks.size();
            for (SurfaceConfig.SurfaceConvertBlock block : surfaceBlocks) {
                block.setPercentage(equal);
            }
        }
    }

    // ==================== 6. Bone Meal ====================

    private int layoutBoneMeal(int x, int y, int width) {
        mutedHintLine = new MutedHintLine(x, y, width, Text.translatable("pushdozer.info.bone_meal.no_config"), SidebarStyle.COLOR_MUTED_TEXT);
        return y + SidebarStyle.ROW_HEIGHT + SidebarStyle.ROW_GAP;
    }

    // ==================== 7. Batch Plant ====================

    private int layoutBatchPlant(int x, int y, int width) {
        int currentY = y;
        PushdozerConfig.PlantType plantType = config.getPlantType();
        if (plantType == null) {
            plantType = PushdozerConfig.PlantType.TREES;
            config.setPlantType(plantType);
        }

        CyclingButtonWidget<PushdozerConfig.PlantType> plantTypeButton = CyclingButtonWidget
            .builder(PushdozerConfig.PlantType::getDisplayText)
            .values(PushdozerConfig.PlantType.values())
            .initially(plantType)
            .build(
                x, currentY, width, SidebarStyle.ROW_HEIGHT,
                Text.translatable("pushdozer.config.plant_type"),
                (button, type) -> {
                    if (config.getPlantType() != type) {
                        config.setPlantType(type);
                        PushdozerMod.saveConfig();
                        host.requestRelayout();
                    }
                }
            );
        widgets.add(plantTypeButton);
        currentY += SidebarStyle.ROW_HEIGHT + SidebarStyle.ROW_GAP;

        switch (plantType) {
            case TREES -> {
                CyclingButtonWidget<PushdozerConfig.TreeSpecies> speciesButton = CyclingButtonWidget
                    .builder(PushdozerConfig.TreeSpecies::getDisplayText)
                    .values(PushdozerConfig.TreeSpecies.values())
                    .initially(config.getSelectedTree())
                    .build(
                        x, currentY, width, SidebarStyle.ROW_HEIGHT,
                        Text.translatable("pushdozer.config.tree_species"),
                        (btn, species) -> config.setSelectedTree(species)
                    );
                widgets.add(speciesButton);
                currentY += SidebarStyle.ROW_HEIGHT + SidebarStyle.ROW_GAP;
            }
            case FLOWERS -> {
                CyclingButtonWidget<PushdozerConfig.FlowerGroup> flowerGroupButton = CyclingButtonWidget
                    .builder(PushdozerConfig.FlowerGroup::getDisplayText)
                    .values(PushdozerConfig.FlowerGroup.values())
                    .initially(config.getSelectedFlowerGroup())
                    .build(
                        x, currentY, width, SidebarStyle.ROW_HEIGHT,
                        Text.translatable("pushdozer.config.flower_group"),
                        (btn, group) -> config.setSelectedFlowerGroup(group)
                    );
                widgets.add(flowerGroupButton);
                currentY += SidebarStyle.ROW_HEIGHT + SidebarStyle.ROW_GAP;
            }
            case GRASS -> {
                // No extra options
            }
            case CUSTOM -> {
                ButtonWidget selectPlantsButton = ButtonWidget.builder(
                    Text.translatable("pushdozer.config.select_plant_types"),
                    btn -> {
                        MinecraftClient client = host.getClient();
                        if (client != null) {
                            client.setScreen(new MultiSelectPlantSelectionScreen(
                                host.getScreen(),
                                selected -> {
                                    config.setCustomPlantBlocks(selected);
                                    PushdozerMod.saveConfig();
                                },
                                config.getCustomPlantBlocks()
                            ));
                        }
                    }
                )
                    .dimensions(x, currentY, width, SidebarStyle.ROW_HEIGHT)
                    .tooltip(Tooltip.of(Text.translatable("pushdozer.tooltip.select_plant_types")))
                    .build();
                widgets.add(selectPlantsButton);
                currentY += SidebarStyle.ROW_HEIGHT + SidebarStyle.ROW_GAP;
            }
        }

        FloatPercentSlider densitySlider = new FloatPercentSlider(
            x, currentY, width, SidebarStyle.ROW_HEIGHT,
            "pushdozer.config.plant_density",
            config.getPlantDensity(),
            config::setPlantDensity
        );
        densitySlider.setTooltip(Tooltip.of(Text.translatable("pushdozer.config.plant_density.tooltip")));
        widgets.add(densitySlider);
        currentY += SidebarStyle.ROW_HEIGHT + SidebarStyle.ROW_GAP;

        FloatPercentSlider clusterSlider = new FloatPercentSlider(
            x, currentY, width, SidebarStyle.ROW_HEIGHT,
            "pushdozer.config.cluster_scale",
            config.getClusterScale(),
            config::setClusterScale
        );
        clusterSlider.setTooltip(Tooltip.of(Text.translatable("pushdozer.config.cluster_scale.tooltip")));
        widgets.add(clusterSlider);
        currentY += SidebarStyle.ROW_HEIGHT + SidebarStyle.ROW_GAP;

        // Respect biomes toggle (previously JSON-only; translation keys already exist)
        CyclingButtonWidget<Boolean> respectBiomesButton = CyclingButtonWidget.onOffBuilder(config.getPlanting().isRespectBiomes())
            .build(
                x, currentY, width, SidebarStyle.ROW_HEIGHT,
                Text.translatable("pushdozer.config.respect_biomes"),
                (btn, enabled) -> {
                    config.getPlanting().setRespectBiomes(enabled);
                    PushdozerMod.saveConfig();
                }
            );
        respectBiomesButton.setTooltip(Tooltip.of(Text.translatable("pushdozer.config.respect_biomes.tooltip")));
        widgets.add(respectBiomesButton);
        currentY += SidebarStyle.ROW_HEIGHT + SidebarStyle.ROW_GAP;

        currentY = addResetButton(x, currentY, width, () -> {
            config.setPlantType(PushdozerConfig.PlantType.TREES);
            config.setSelectedTree(PushdozerConfig.TreeSpecies.BIOME_ADAPTIVE);
            config.setSelectedFlowerGroup(PushdozerConfig.FlowerGroup.BIOME_ADAPTIVE);
            config.setPlantDensity(0.3f);
            config.setClusterScale(0.05f);
            config.getPlanting().setRespectBiomes(true);
        });

        return currentY;
    }

    // ==================== 8. Shoreline Process ====================

    private int layoutShoreline(int x, int y, int width) {
        int currentY = y;

        CyclingButtonWidget<PushdozerConfig.ShorelineType> shorelineTypeButton = CyclingButtonWidget
            .builder(PushdozerConfig.ShorelineType::getDisplayText)
            .values(PushdozerConfig.ShorelineType.values())
            .initially(config.getShorelineType())
            .build(
                x, currentY, width, SidebarStyle.ROW_HEIGHT,
                Text.translatable("pushdozer.config.shoreline_type"),
                (btn, shorelineType) -> {
                    config.setShorelineType(shorelineType);
                    PushdozerMod.saveConfig();
                    host.requestRelayout();
                }
            );
        shorelineTypeButton.setTooltip(Tooltip.of(Text.translatable("pushdozer.config.shoreline_type.tooltip")));
        widgets.add(shorelineTypeButton);
        currentY += SidebarStyle.ROW_HEIGHT + SidebarStyle.ROW_GAP;

        ShorelineWidthSlider widthSlider = new ShorelineWidthSlider(
            x, currentY, width, SidebarStyle.ROW_HEIGHT,
            config.getShorelineWidth(),
            config::setShorelineWidth
        );
        widthSlider.setTooltip(Tooltip.of(Text.translatable("pushdozer.config.shoreline_width.tooltip")));
        widgets.add(widthSlider);
        currentY += SidebarStyle.ROW_HEIGHT + SidebarStyle.ROW_GAP;

        if (config.getShorelineType() == PushdozerConfig.ShorelineType.CUSTOM) {
            int halfWidth = (width - SidebarStyle.ROW_GAP) / 2;
            ButtonWidget selectBlocksButton = ButtonWidget.builder(
                Text.translatable("pushdozer.config.custom_shoreline.select_blocks"),
                btn -> openShorelineBlockSelection()
            )
                .dimensions(x, currentY, halfWidth, SidebarStyle.ROW_HEIGHT)
                .tooltip(Tooltip.of(Text.translatable("pushdozer.config.custom_shoreline.select_blocks.tooltip")))
                .build();
            widgets.add(selectBlocksButton);

            ButtonWidget selectPlantsButton = ButtonWidget.builder(
                Text.translatable("pushdozer.config.custom_shoreline.select_plants"),
                btn -> openShorelinePlantSelection()
            )
                .dimensions(x + halfWidth + SidebarStyle.ROW_GAP, currentY, width - halfWidth - SidebarStyle.ROW_GAP, SidebarStyle.ROW_HEIGHT)
                .tooltip(Tooltip.of(Text.translatable("pushdozer.config.custom_shoreline.select_plants.tooltip")))
                .build();
            widgets.add(selectPlantsButton);
        } else {
            CyclingButtonWidget<Boolean> plantVegetationButton = CyclingButtonWidget.onOffBuilder(config.isPlantVegetationEnabled())
                .build(
                    x, currentY, width, SidebarStyle.ROW_HEIGHT,
                    Text.translatable("pushdozer.config.plant_vegetation"),
                    (btn, enabled) -> {
                        config.setPlantVegetationEnabled(enabled);
                        PushdozerMod.saveConfig();
                        host.requestRelayout();
                    }
                );
            plantVegetationButton.setTooltip(Tooltip.of(Text.translatable("pushdozer.config.plant_vegetation.tooltip")));
            widgets.add(plantVegetationButton);
        }
        currentY += SidebarStyle.ROW_HEIGHT + SidebarStyle.ROW_GAP;

        if (config.getShorelineType() == PushdozerConfig.ShorelineType.CUSTOM || config.isPlantVegetationEnabled()) {
            VegetationDensitySlider densitySlider = new VegetationDensitySlider(
                x, currentY, width, SidebarStyle.ROW_HEIGHT,
                config.getVegetationDensity(),
                config::setVegetationDensity
            );
            densitySlider.setTooltip(Tooltip.of(Text.translatable("pushdozer.config.vegetation_density.tooltip")));
            widgets.add(densitySlider);
            currentY += SidebarStyle.ROW_HEIGHT + SidebarStyle.ROW_GAP;
        }

        // Height restriction checkboxes (adapt to side-by-side or stacked depending on label widths)
        boolean heightRestrictionsAvailable = config.getEffectiveHeightMode() != PushdozerConfig.HeightMode.NO_LIMIT;
        TextRenderer textRenderer = host.resolveTextRenderer();
        Text aboveLabel = Text.translatable("pushdozer.config.shoreline_height_above");
        Text belowLabel = Text.translatable("pushdozer.config.shoreline_height_below");
        int halfWidth = (width - SidebarStyle.ROW_GAP) / 2;
        boolean fitSideBySide = textRenderer != null
            && (24 + textRenderer.getWidth(aboveLabel) <= halfWidth)
            && (24 + textRenderer.getWidth(belowLabel) <= (width - halfWidth - SidebarStyle.ROW_GAP));

        CheckboxWidget heightAboveCheckbox = CheckboxWidget.builder(aboveLabel, textRenderer)
            .pos(x, currentY)
            .checked(heightRestrictionsAvailable && config.isShorelineHeightAboveEnabled())
            .callback((widget, checked) -> {
                if (!heightRestrictionsAvailable) {
                    return;
                }
                if (checked) {
                    config.setShorelineHeightBelowEnabled(false);
                }
                config.setShorelineHeightAboveEnabled(checked);
                PushdozerMod.saveConfig();
                host.requestRelayout();
            })
            .build();
        heightAboveCheckbox.active = heightRestrictionsAvailable;
        heightAboveCheckbox.setTooltip(Tooltip.of(Text.translatable(
            heightRestrictionsAvailable
                ? "pushdozer.config.shoreline_height_above.tooltip"
                : "pushdozer.config.shoreline_height_requires_reference.tooltip"
        )));
        widgets.add(heightAboveCheckbox);

        int belowX = fitSideBySide ? (x + halfWidth + SidebarStyle.ROW_GAP) : x;
        int belowY = fitSideBySide ? currentY : (currentY + SidebarStyle.ROW_HEIGHT + SidebarStyle.ROW_GAP);

        CheckboxWidget heightBelowCheckbox = CheckboxWidget.builder(belowLabel, textRenderer)
            .pos(belowX, belowY)
            .checked(heightRestrictionsAvailable && config.isShorelineHeightBelowEnabled())
            .callback((widget, checked) -> {
                if (!heightRestrictionsAvailable) {
                    return;
                }
                if (checked) {
                    config.setShorelineHeightAboveEnabled(false);
                }
                config.setShorelineHeightBelowEnabled(checked);
                PushdozerMod.saveConfig();
                host.requestRelayout();
            })
            .build();
        heightBelowCheckbox.active = heightRestrictionsAvailable;
        heightBelowCheckbox.setTooltip(Tooltip.of(Text.translatable(
            heightRestrictionsAvailable
                ? "pushdozer.config.shoreline_height_below.tooltip"
                : "pushdozer.config.shoreline_height_requires_reference.tooltip"
        )));
        widgets.add(heightBelowCheckbox);

        currentY = belowY + SidebarStyle.ROW_HEIGHT + SidebarStyle.ROW_GAP;
        currentY = addResetButton(x, currentY, width, () -> {
            config.setShorelineType(PushdozerConfig.ShorelineType.ADAPTIVE);
            config.setShorelineWidth(3);
            config.setPlantVegetationEnabled(true);
            config.setVegetationDensity(0.1f);
            config.setShorelineHeightAboveEnabled(false);
            config.setShorelineHeightBelowEnabled(false);
        });
        return currentY;
    }

    private void openShorelineBlockSelection() {
        MinecraftClient client = host.getClient();
        if (client != null) {
            List<Block> initial = config.getCustomShorelineBlockList();
            client.setScreen(new EntityBlockSelectionScreen(
                host.getScreen(),
                config,
                initial,
                selectedSet -> {
                    List<String> ids = selectedSet.stream()
                        .map(b -> Registries.BLOCK.getId(b).toString())
                        .distinct()
                        .collect(Collectors.toList());
                    config.setCustomShorelineBlocks(ids);
                    config.save();
                }
            ));
        }
    }

    private void openShorelinePlantSelection() {
        MinecraftClient client = host.getClient();
        if (client != null) {
            List<Block> currentPlants = config.getCustomShorelinePlantList();
            client.setScreen(new MultiSelectPlantSelectionScreen(
                host.getScreen(),
                selectedPlants -> {
                    Set<String> plantIds = selectedPlants.stream()
                        .map(plant -> Registries.BLOCK.getId(plant).toString())
                        .collect(Collectors.toSet());
                    config.setCustomShorelinePlants(plantIds);
                    config.save();
                },
                currentPlants
            ));
        }
    }

    // ==================== 9. Fluid Fill / Drain ====================

    private int layoutFluidFill(int x, int y, int width) {
        int currentY = y;
        int halfWidth = (width - SidebarStyle.ROW_GAP) / 2;
        int rightWidth = width - halfWidth - SidebarStyle.ROW_GAP;

        PushdozerConfig.FluidOperation op = config.getFluid().getOperation();
        boolean isFill = op == PushdozerConfig.FluidOperation.FILL;
        boolean isDrain = op == PushdozerConfig.FluidOperation.DRAIN;

        ButtonWidget fillButton = ButtonWidget.builder(
            withCheck(isFill, PushdozerConfig.FluidOperation.FILL.getDisplayText()),
            btn -> {
                config.getFluid().setOperation(PushdozerConfig.FluidOperation.FILL);
                PushdozerMod.saveConfig();
                host.requestRelayout();
            }
        )
            .dimensions(x, currentY, halfWidth, SidebarStyle.ROW_HEIGHT)
            .tooltip(Tooltip.of(Text.translatable("pushdozer.tooltip.fluid_fill")))
            .build();
        widgets.add(fillButton);
        if (isFill) {
            highlightedButtons.add(fillButton);
        }

        ButtonWidget drainButton = ButtonWidget.builder(
            withCheck(isDrain, PushdozerConfig.FluidOperation.DRAIN.getDisplayText()),
            btn -> {
                config.getFluid().setOperation(PushdozerConfig.FluidOperation.DRAIN);
                PushdozerMod.saveConfig();
                host.requestRelayout();
            }
        )
            .dimensions(x + halfWidth + SidebarStyle.ROW_GAP, currentY, rightWidth, SidebarStyle.ROW_HEIGHT)
            .tooltip(Tooltip.of(Text.translatable("pushdozer.tooltip.fluid_drain")))
            .build();
        widgets.add(drainButton);
        if (isDrain) {
            highlightedButtons.add(drainButton);
        }
        currentY += SidebarStyle.ROW_HEIGHT + SidebarStyle.ROW_GAP;

        PushdozerConfig.FluidType fluidType = config.getFluid().getFluidType();
        boolean isWater = fluidType == PushdozerConfig.FluidType.WATER;
        boolean isLava = fluidType == PushdozerConfig.FluidType.LAVA;

        ButtonWidget waterButton = ButtonWidget.builder(
            withCheck(isWater, PushdozerConfig.FluidType.WATER.getDisplayText()),
            btn -> {
                config.getFluid().setFluidType(PushdozerConfig.FluidType.WATER);
                PushdozerMod.saveConfig();
                host.requestRelayout();
            }
        )
            .dimensions(x, currentY, halfWidth, SidebarStyle.ROW_HEIGHT)
            .tooltip(Tooltip.of(Text.translatable("pushdozer.tooltip.fluid_type")))
            .build();
        widgets.add(waterButton);
        if (isWater) {
            highlightedButtons.add(waterButton);
        }

        ButtonWidget lavaButton = ButtonWidget.builder(
            withCheck(isLava, PushdozerConfig.FluidType.LAVA.getDisplayText()),
            btn -> {
                config.getFluid().setFluidType(PushdozerConfig.FluidType.LAVA);
                PushdozerMod.saveConfig();
                host.requestRelayout();
            }
        )
            .dimensions(x + halfWidth + SidebarStyle.ROW_GAP, currentY, rightWidth, SidebarStyle.ROW_HEIGHT)
            .tooltip(Tooltip.of(Text.translatable("pushdozer.tooltip.fluid_type")))
            .build();
        widgets.add(lavaButton);
        if (isLava) {
            highlightedButtons.add(lavaButton);
        }
        currentY += SidebarStyle.ROW_HEIGHT + SidebarStyle.ROW_GAP;

        mutedHintLine = new MutedHintLine(x, currentY, width, Text.translatable("pushdozer.info.fluid.surface_hint"), SidebarStyle.COLOR_MUTED_TEXT);
        return currentY + SidebarStyle.ROW_HEIGHT + SidebarStyle.ROW_GAP;
    }

    // ==================== 10. Two-Point Ramp / Path ====================

    private int layoutRampPath(int x, int y, int width) {
        int currentY = y;
        RampConfig ramp = config.getRamp();

        IntSlider widthSlider = new IntSlider(
            x, currentY, width, SidebarStyle.ROW_HEIGHT,
            "pushdozer.config.ramp_width",
            RampConfig.MIN_WIDTH, RampConfig.MAX_WIDTH,
            ramp.getWidth(),
            ramp::setWidth
        );
        widthSlider.setTooltip(Tooltip.of(Text.translatable("pushdozer.tooltip.ramp_width")));
        widgets.add(widthSlider);
        currentY += SidebarStyle.ROW_HEIGHT + SidebarStyle.ROW_GAP;

        IntSlider softEdgeSlider = new IntSlider(
            x, currentY, width, SidebarStyle.ROW_HEIGHT,
            "pushdozer.config.ramp_soft_edge",
            RampConfig.MIN_SOFT_EDGE, RampConfig.MAX_SOFT_EDGE,
            ramp.getSoftEdge(),
            ramp::setSoftEdge
        );
        softEdgeSlider.setTooltip(Tooltip.of(Text.translatable("pushdozer.tooltip.ramp_soft_edge")));
        widgets.add(softEdgeSlider);
        currentY += SidebarStyle.ROW_HEIGHT + SidebarStyle.ROW_GAP;

        IntSlider clearanceSlider = new IntSlider(
            x, currentY, width, SidebarStyle.ROW_HEIGHT,
            "pushdozer.config.ramp_clearance",
            RampConfig.MIN_CLEARANCE, RampConfig.MAX_CLEARANCE,
            ramp.getClearanceHeight(),
            ramp::setClearanceHeight
        );
        clearanceSlider.setTooltip(Tooltip.of(Text.translatable("pushdozer.tooltip.ramp_clearance")));
        widgets.add(clearanceSlider);
        currentY += SidebarStyle.ROW_HEIGHT + SidebarStyle.ROW_GAP;

        int halfWidth = (width - SidebarStyle.ROW_GAP) / 2;
        boolean isAdaptive = ramp.getSurfaceMode() == PushdozerConfig.PlaceMode.ADAPTIVE_BIOME;
        boolean isSpecific = ramp.getSurfaceMode() == PushdozerConfig.PlaceMode.NATURAL_BLOCK;

        ButtonWidget adaptiveButton = ButtonWidget.builder(
            withCheck(isAdaptive, PushdozerConfig.PlaceMode.ADAPTIVE_BIOME.getDisplayText()),
            btn -> {
                ramp.setSurfaceMode(PushdozerConfig.PlaceMode.ADAPTIVE_BIOME);
                PushdozerMod.saveConfig();
                host.requestRelayout();
            }
        )
            .dimensions(x, currentY, halfWidth, SidebarStyle.ROW_HEIGHT)
            .tooltip(Tooltip.of(Text.translatable("pushdozer.tooltip.ramp_surface")))
            .build();
        widgets.add(adaptiveButton);
        if (isAdaptive) {
            highlightedButtons.add(adaptiveButton);
        }

        ButtonWidget specificButton = ButtonWidget.builder(
            withCheck(isSpecific, PushdozerConfig.PlaceMode.NATURAL_BLOCK.getDisplayText()),
            btn -> {
                ramp.setSurfaceMode(PushdozerConfig.PlaceMode.NATURAL_BLOCK);
                PushdozerMod.saveConfig();
                host.requestRelayout();
            }
        )
            .dimensions(x + halfWidth + SidebarStyle.ROW_GAP, currentY, width - halfWidth - SidebarStyle.ROW_GAP, SidebarStyle.ROW_HEIGHT)
            .tooltip(Tooltip.of(Text.translatable("pushdozer.tooltip.ramp_surface")))
            .build();
        widgets.add(specificButton);
        if (isSpecific) {
            highlightedButtons.add(specificButton);
        }
        currentY += SidebarStyle.ROW_HEIGHT + SidebarStyle.ROW_GAP;

        if (isSpecific) {
            Block selectedBlock = ramp.getSurfaceBlock();
            String blockId = Registries.BLOCK.getId(selectedBlock).toString();
            blockIconSlots.add(new BlockIconSlot(x, currentY, blockId));

            int btnX = x + BLOCK_ICON_SIZE + SidebarStyle.ROW_GAP;
            int btnWidth = width - BLOCK_ICON_SIZE - SidebarStyle.ROW_GAP;
            ButtonWidget pickBlockButton = ButtonWidget.builder(
                selectedBlock.getName(),
                btn -> {
                    MinecraftClient client = host.getClient();
                    if (client != null) {
                        client.setScreen(new NaturalBlockSelectionScreen(host.getScreen(), block -> {
                            ramp.setSurfaceMode(PushdozerConfig.PlaceMode.NATURAL_BLOCK);
                            ramp.setSurfaceBlockId(Registries.BLOCK.getId(block).toString());
                            PushdozerMod.saveConfig();
                        }));
                    }
                }
            )
                .dimensions(btnX, currentY, btnWidth, SidebarStyle.ROW_HEIGHT)
                .tooltip(Tooltip.of(Text.translatable("pushdozer.tooltip.ramp_surface")))
                .build();
            widgets.add(pickBlockButton);
            currentY += SidebarStyle.ROW_HEIGHT + SidebarStyle.ROW_GAP;
        }

        mutedHintLine = new MutedHintLine(x, currentY, width, Text.translatable("pushdozer.info.ramp.usage_hint"), SidebarStyle.COLOR_MUTED_TEXT);
        currentY += SidebarStyle.ROW_HEIGHT + SidebarStyle.ROW_GAP;

        currentY = addResetButton(x, currentY, width, () -> {
            ramp.setWidth(5);
            ramp.setSoftEdge(2);
            ramp.setClearanceHeight(4);
            ramp.setSurfaceMode(PushdozerConfig.PlaceMode.ADAPTIVE_BIOME);
            ramp.setSurfaceBlockId("minecraft:cobblestone");
        });
        return currentY;
    }

    // ==================== 11. Flatten / Level ====================

    private int layoutFlatten(int x, int y, int width) {
        mutedHintLine = new MutedHintLine(
            x, y, width,
            Text.translatable("pushdozer.info.flatten.hint"),
            SidebarStyle.COLOR_MUTED_TEXT
        );
        return y + SidebarStyle.ROW_HEIGHT + SidebarStyle.ROW_GAP;
    }

    // ==================== Helpers & Custom Sliders ====================

    private int addResetButton(int x, int y, int width, Runnable resetAction) {
        ButtonWidget resetButton = ButtonWidget.builder(
            Text.translatable("pushdozer.button.reset"),
            btn -> {
                resetAction.run();
                PushdozerMod.saveConfig();
                host.requestRelayout();
            }
        )
            .dimensions(x, y, width, SidebarStyle.ROW_HEIGHT)
            .tooltip(Tooltip.of(Text.translatable("pushdozer.tooltip.reset")))
            .build();
        widgets.add(resetButton);
        return y + SidebarStyle.ROW_HEIGHT + SidebarStyle.ROW_GAP;
    }

    public static String formatPercent(float value) {
        return Math.round(value * 100.0f) + "%";
    }

    public static String formatShortSeed(long seed) {
        return String.format("%06X", seed & 0xFFFFFFL);
    }

    private static Text formatFrequencyLabel(float frequency) {
        int wavelength = Math.max(1, Math.round(1.0f / Math.max(0.001f, frequency)));
        return Text.translatable("pushdozer.config.noise_frequency_wavelength",
            String.format("%.3f", frequency), wavelength);
    }

    private static Text withCheck(boolean selected, Text label) {
        return selected ? Text.literal("☑ ").append(label) : label;
    }

    private static Text onOffLabel(String translationKey, boolean enabled) {
        String state = enabled
            ? Text.translatable("pushdozer.common.on").getString()
            : Text.translatable("pushdozer.common.off").getString();
        return Text.translatable(translationKey, state);
    }

    private record MutedHintLine(int x, int y, int width, Text text, int color) {
    }

    private record BlockIconSlot(int x, int y, String blockId) {
        boolean isMouseOver(int mouseX, int mouseY) {
            return mouseX >= x && mouseX < x + BLOCK_ICON_SIZE && mouseY >= y && mouseY < y + BLOCK_ICON_SIZE;
        }

        void render(DrawContext context) {
            Block blockType = RegistryBlocks.resolveOrAir(blockId);
            if (blockType == Blocks.AIR) {
                context.fill(x, y, x + BLOCK_ICON_SIZE, y + BLOCK_ICON_SIZE, 0xFFFF0000);
                return;
            }
            ItemStack itemStack = BlockDisplayIcons.getDisplayStack(blockType);
            context.fill(x, y, x + BLOCK_ICON_SIZE, y + BLOCK_ICON_SIZE, 0xFF373737);
            SidebarStyle.drawBorder(context, x, y, BLOCK_ICON_SIZE, BLOCK_ICON_SIZE, 0xFF8B8B8B);
            if (!itemStack.isEmpty()) {
                context.drawItem(itemStack, x + 2, y + 2);
            }
        }
    }

    private final class PercentageSlider extends SliderWidget {
        private final SurfaceConfig.SurfaceConvertBlock block;

        PercentageSlider(int x, int y, int width, int height, SurfaceConfig.SurfaceConvertBlock block) {
            super(
                x, y, width, height,
                Text.translatable("pushdozer.config.percentage", String.format("%.1f", block.getPercentage())),
                MathHelper.clamp(block.getPercentage() / 100.0, 0.0, 1.0)
            );
            this.block = block;
        }

        @Override
        protected void updateMessage() {
            float percentage = (float) (this.value * 100.0);
            setMessage(Text.translatable("pushdozer.config.percentage", String.format("%.1f", percentage)));
        }

        @Override
        protected void applyValue() {
            List<SurfaceConfig.SurfaceConvertBlock> surfaceBlocks = config.getSurfaceConvertBlocks();
            if (surfaceBlocks.size() == 1) {
                block.setPercentage(100.0f);
                this.value = 1.0;
                updateMessage();
                return;
            }

            float percentage = (float) (this.value * 100.0);
            block.setPercentage(percentage);
            adjustOtherPercentages(surfaceBlocks, block, percentage);
            for (PercentageSlider other : percentageSliders) {
                if (other != this) {
                    other.updateValueFromConfig();
                }
            }
        }

        @Override
        public boolean mouseClicked(Click click, boolean doubleClick) {
            if (config.getSurfaceConvertBlocks().size() == 1) {
                return false;
            }
            return super.mouseClicked(click, doubleClick);
        }

        @Override
        public boolean mouseDragged(Click click, double deltaX, double deltaY) {
            if (config.getSurfaceConvertBlocks().size() == 1) {
                return false;
            }
            return super.mouseDragged(click, deltaX, deltaY);
        }

        @Override
        public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
            if (config.getSurfaceConvertBlocks().size() == 1) {
                return false;
            }
            return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
        }

        void updateValueFromConfig() {
            List<SurfaceConfig.SurfaceConvertBlock> surfaceBlocks = config.getSurfaceConvertBlocks();
            if (surfaceBlocks.size() == 1) {
                this.value = 1.0;
                block.setPercentage(100.0f);
            } else {
                this.value = MathHelper.clamp(block.getPercentage() / 100.0, 0.0, 1.0);
            }
            updateMessage();
        }

        private void adjustOtherPercentages(List<SurfaceConfig.SurfaceConvertBlock> surfaceBlocks,
                                            SurfaceConfig.SurfaceConvertBlock currentBlock,
                                            float currentPercentage) {
            float otherTotal = 0f;
            int otherCount = 0;
            for (SurfaceConfig.SurfaceConvertBlock b : surfaceBlocks) {
                if (b != currentBlock) {
                    otherTotal += b.getPercentage();
                    otherCount++;
                }
            }

            float remaining = 100.0f - currentPercentage;
            if (otherCount > 0 && remaining >= 0) {
                for (SurfaceConfig.SurfaceConvertBlock b : surfaceBlocks) {
                    if (b != currentBlock) {
                        if (otherTotal > 0) {
                            b.setPercentage(remaining * (b.getPercentage() / otherTotal));
                        } else {
                            b.setPercentage(remaining / otherCount);
                        }
                    }
                }
            }

            float total = 0f;
            SurfaceConfig.SurfaceConvertBlock largest = null;
            float maxPct = -1f;
            for (SurfaceConfig.SurfaceConvertBlock b : surfaceBlocks) {
                total += b.getPercentage();
                if (b != currentBlock && b.getPercentage() > maxPct) {
                    maxPct = b.getPercentage();
                    largest = b;
                }
            }
            if (largest != null) {
                largest.setPercentage(largest.getPercentage() + (100.0f - total));
            }
        }
    }

    private static final class FloatPercentSlider extends SliderWidget {
        private final String key;
        private final Consumer<Float> onValueChanged;

        FloatPercentSlider(int x, int y, int width, int height, String key, float value, Consumer<Float> onValueChanged) {
            super(x, y, width, height, Text.translatable(key), MathHelper.clamp(value, 0.0f, 1.0f));
            this.key = key;
            this.onValueChanged = onValueChanged;
            updateMessage();
        }

        @Override
        protected void updateMessage() {
            setMessage(Text.translatable(key + ".value", String.format("%d", (int) (this.value * 100))));
        }

        @Override
        protected void applyValue() {
            onValueChanged.accept((float) this.value);
        }
    }

    private static final class ShorelineWidthSlider extends SliderWidget {
        private static final int MIN_WIDTH = 1;
        private static final int MAX_WIDTH = ShorelineConfig.MAX_SHORELINE_WIDTH;
        private final Consumer<Integer> onValueChanged;

        ShorelineWidthSlider(int x, int y, int width, int height, int value, Consumer<Integer> onValueChanged) {
            super(x, y, width, height, Text.translatable("pushdozer.config.shoreline_width"), normalize(value));
            this.onValueChanged = onValueChanged;
            updateMessage();
        }

        private static double normalize(int width) {
            int clamped = MathHelper.clamp(width, MIN_WIDTH, MAX_WIDTH);
            return (clamped - MIN_WIDTH) / (double) (MAX_WIDTH - MIN_WIDTH);
        }

        private int currentWidth() {
            return MathHelper.clamp(
                (int) Math.round(this.value * (MAX_WIDTH - MIN_WIDTH)) + MIN_WIDTH,
                MIN_WIDTH,
                MAX_WIDTH
            );
        }

        @Override
        protected void updateMessage() {
            setMessage(Text.translatable("pushdozer.config.shoreline_width.value", String.valueOf(currentWidth())));
        }

        @Override
        protected void applyValue() {
            onValueChanged.accept(currentWidth());
        }
    }

    private static final class IntSlider extends SliderWidget {
        private final String translationKey;
        private final int min;
        private final int max;
        private final Consumer<Integer> onValueChanged;

        IntSlider(int x, int y, int width, int height, String translationKey, int min, int max, int initial, Consumer<Integer> onValueChanged) {
            super(x, y, width, height, Text.empty(), normalize(initial, min, max));
            this.translationKey = translationKey;
            this.min = min;
            this.max = max;
            this.onValueChanged = onValueChanged;
            updateMessage();
        }

        private static double normalize(int value, int min, int max) {
            if (max <= min) {
                return 0.0;
            }
            return MathHelper.clamp((value - min) / (double) (max - min), 0.0, 1.0);
        }

        private int currentValue() {
            return MathHelper.clamp((int) Math.round(this.value * (max - min)) + min, min, max);
        }

        @Override
        protected void updateMessage() {
            setMessage(Text.translatable(translationKey, String.valueOf(currentValue())));
        }

        @Override
        protected void applyValue() {
            onValueChanged.accept(currentValue());
        }
    }

    private static final class VegetationDensitySlider extends SliderWidget {
        private final Consumer<Float> onValueChanged;

        VegetationDensitySlider(int x, int y, int width, int height, float value, Consumer<Float> onValueChanged) {
            super(x, y, width, height, Text.translatable("pushdozer.config.vegetation_density"), MathHelper.clamp(value, 0.0f, 1.0f));
            this.onValueChanged = onValueChanged;
            updateMessage();
        }

        @Override
        protected void updateMessage() {
            setMessage(Text.translatable("pushdozer.config.vegetation_density.value", String.format("%.1f", this.value * 100.0)));
        }

        @Override
        protected void applyValue() {
            onValueChanged.accept((float) this.value);
        }
    }
}
