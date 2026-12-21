package com.pushdozer.ui.sidebar;

import com.pushdozer.PushdozerMod;
import com.pushdozer.config.PushdozerConfig;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.SliderWidget;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;

import java.util.List;

/**
 * Elevation / height limit mode selector (with right flyout) and inline height slider or re-lock action.
 */
public class HeightSection extends SidebarSection {
    private static final String FLYOUT_ID = "height_mode";
    private static final int MIN_Y = -64;
    private static final int Y_RANGE = 384;

    private final SidebarHost host;
    private final PushdozerConfig config;
    private ButtonWidget triggerButton;
    private int semanticHintX;
    private int semanticHintY;
    private int semanticHintWidth;

    public HeightSection(SidebarHost host, PushdozerConfig config) {
        this.host = host;
        this.config = config;
    }

    @Override
    protected Text getTitle() {
        return Text.translatable("pushdozer.config.height_config");
    }

    @Override
    protected int layoutContent(int contentX, int contentY, int contentWidth) {
        int currentY = contentY;
        PushdozerConfig.HeightMode activeDisplayMode = getEffectiveHeightMode();

        var triggerLabel = getModeLabel(activeDisplayMode).copy();
        if (activeDisplayMode == PushdozerConfig.HeightMode.LOCKED_ONCE) {
            triggerLabel.append(Text.literal(" (Y=" + config.getLockedHeight() + ")"));
        }

        final int triggerAnchorY = currentY;
        triggerButton = ButtonWidget.builder(triggerLabel, btn -> openFlyout(triggerAnchorY))
            .dimensions(contentX, currentY, contentWidth, SidebarStyle.ROW_HEIGHT)
            .tooltip(Tooltip.of(Text.translatable("pushdozer.tooltip.height_config")))
            .build();
        widgets.add(triggerButton);
        currentY += SidebarStyle.ROW_HEIGHT + SidebarStyle.ROW_GAP;

        if (activeDisplayMode == PushdozerConfig.HeightMode.CUSTOM) {
            int currentHeight = config.getLockedHeight();
            double normalized = MathHelper.clamp((currentHeight - MIN_Y) / (double) Y_RANGE, 0.0, 1.0);
            HeightSlider slider = new HeightSlider(
                contentX,
                currentY,
                contentWidth,
                SidebarStyle.ROW_HEIGHT,
                Text.translatable("pushdozer.config.height_value", currentHeight),
                normalized
            );
            slider.setTooltip(Tooltip.of(Text.translatable("pushdozer.tooltip.height_custom")));
            widgets.add(slider);
            currentY += SidebarStyle.ROW_HEIGHT + SidebarStyle.ROW_GAP;
        } else if (activeDisplayMode == PushdozerConfig.HeightMode.LOCKED_ONCE) {
            ButtonWidget relockButton = ButtonWidget.builder(
                Text.translatable("pushdozer.config.height_locked_once"),
                btn -> lockToPlayerFeet()
            )
                .dimensions(contentX, currentY, contentWidth, SidebarStyle.ROW_HEIGHT)
                .tooltip(Tooltip.of(Text.translatable("pushdozer.tooltip.height_locked_once")))
                .build();
            widgets.add(relockButton);
            currentY += SidebarStyle.ROW_HEIGHT + SidebarStyle.ROW_GAP;
        }

        if (activeDisplayMode != PushdozerConfig.HeightMode.NO_LIMIT) {
            ButtonWidget gridToggleButton = ButtonWidget.builder(
                getElevationGridLabel(config.isShowElevationPlane()),
                btn -> {
                    config.setShowElevationPlane(!config.isShowElevationPlane());
                    btn.setMessage(getElevationGridLabel(config.isShowElevationPlane()));
                    PushdozerMod.saveConfig();
                }
            )
                .dimensions(contentX, currentY, contentWidth, SidebarStyle.ROW_HEIGHT)
                .tooltip(Tooltip.of(Text.translatable("pushdozer.tooltip.elevation_grid")))
                .build();
            widgets.add(gridToggleButton);
            currentY += SidebarStyle.ROW_HEIGHT + SidebarStyle.ROW_GAP;
        }

        // Dynamic per-mode height semantics hint line (rendered live in renderAfterWidgets)
        this.semanticHintX = contentX;
        this.semanticHintY = currentY;
        this.semanticHintWidth = contentWidth;
        currentY += 12 + SidebarStyle.ROW_GAP;

        return currentY - SidebarStyle.ROW_GAP;
    }

    private static Text getElevationGridLabel(boolean enabled) {
        String state = enabled
            ? Text.translatable("pushdozer.common.on").getString()
            : Text.translatable("pushdozer.common.off").getString();
        return Text.translatable("pushdozer.config.elevation_grid", state);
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
        if (textRenderer != null && semanticHintWidth > 0) {
            Text hint = buildModeSemanticHint(config);
            int color = isHeightActiveForCurrentMode(config) ? SidebarStyle.COLOR_SECTION_TITLE : SidebarStyle.COLOR_MUTED_TEXT;
            String trimmed = textRenderer.trimToWidth(hint.getString(), semanticHintWidth);
            context.drawText(textRenderer, trimmed, semanticHintX, semanticHintY + 2, color, false);
        }
    }

    static boolean isHeightActiveForCurrentMode(PushdozerConfig config) {
        if (config == null) {
            return false;
        }
        PushdozerConfig.WorkMode mode = config.getWorkMode();
        if (mode == null) {
            return false;
        }
        return switch (mode) {
            case EXCAVATE, PLACE, FLATTEN, SHORELINE_PROCESS -> true;
            case FLUID_FILL -> config.getFluid().getOperation() == PushdozerConfig.FluidOperation.FILL;
            default -> false;
        };
    }

    static Text buildModeSemanticHint(PushdozerConfig config) {
        PushdozerConfig.WorkMode mode = config.getWorkMode();
        if (mode == null) {
            mode = PushdozerConfig.WorkMode.EXCAVATE;
        }
        PushdozerConfig.HeightMode hm = config.getEffectiveHeightMode();
        int lockedY = config.getLockedHeight();

        return switch (mode) {
            case EXCAVATE -> switch (hm) {
                case NO_LIMIT -> Text.translatable("pushdozer.height.semantic.unlimited");
                case FOLLOW_PLAYER -> Text.translatable("pushdozer.height.semantic.excavate_follow");
                case LOCKED_ONCE, CUSTOM -> Text.translatable("pushdozer.height.semantic.excavate_fixed", lockedY + 1);
            };
            case PLACE -> switch (hm) {
                case NO_LIMIT -> Text.translatable("pushdozer.height.semantic.unlimited");
                case FOLLOW_PLAYER -> Text.translatable("pushdozer.height.semantic.place_follow");
                case LOCKED_ONCE, CUSTOM -> Text.translatable("pushdozer.height.semantic.place_fixed", lockedY);
            };
            case FLATTEN -> switch (hm) {
                case NO_LIMIT -> Text.translatable("pushdozer.height.semantic.flatten_aim");
                case FOLLOW_PLAYER -> Text.translatable("pushdozer.height.semantic.flatten_follow");
                case LOCKED_ONCE, CUSTOM -> Text.translatable("pushdozer.height.semantic.flatten_fixed", lockedY);
            };
            case FLUID_FILL -> {
                if (config.getFluid().getOperation() == PushdozerConfig.FluidOperation.DRAIN) {
                    yield Text.translatable("pushdozer.height.semantic.fluid_drain");
                }
                yield switch (hm) {
                    case NO_LIMIT -> Text.translatable("pushdozer.height.semantic.fluid_fill_aim");
                    case FOLLOW_PLAYER -> Text.translatable("pushdozer.height.semantic.fluid_fill_follow");
                    case LOCKED_ONCE, CUSTOM -> Text.translatable("pushdozer.height.semantic.fluid_fill_fixed", lockedY);
                };
            }
            case SHORELINE_PROCESS -> {
                if (hm == PushdozerConfig.HeightMode.NO_LIMIT) {
                    yield Text.translatable("pushdozer.height.semantic.shoreline_need_ref");
                }
                if (config.isShorelineHeightAboveEnabled()) {
                    yield Text.translatable("pushdozer.height.semantic.shoreline_above");
                }
                if (config.isShorelineHeightBelowEnabled()) {
                    yield Text.translatable("pushdozer.height.semantic.shoreline_below");
                }
                yield Text.translatable("pushdozer.height.semantic.shoreline_none");
            }
            default -> Text.translatable("pushdozer.height.semantic.unused");
        };
    }

    private PushdozerConfig.HeightMode getEffectiveHeightMode() {
        return config.getEffectiveHeightMode();
    }

    private static Text getModeLabel(PushdozerConfig.HeightMode mode) {
        return switch (mode) {
            case FOLLOW_PLAYER -> Text.translatable("pushdozer.config.height_follow_player");
            case LOCKED_ONCE -> Text.translatable("pushdozer.config.height_locked_once");
            case NO_LIMIT -> Text.translatable("pushdozer.config.height_no_limit");
            case CUSTOM -> Text.translatable("pushdozer.config.height_custom");
        };
    }

    private void openFlyout(int anchorY) {
        List<FlyoutSelectionPopup.Option<PushdozerConfig.HeightMode>> options = List.of(
            new FlyoutSelectionPopup.Option<>(
                PushdozerConfig.HeightMode.FOLLOW_PLAYER,
                getModeLabel(PushdozerConfig.HeightMode.FOLLOW_PLAYER),
                Tooltip.of(Text.translatable("pushdozer.tooltip.height_follow_player"))
            ),
            new FlyoutSelectionPopup.Option<>(
                PushdozerConfig.HeightMode.LOCKED_ONCE,
                getModeLabel(PushdozerConfig.HeightMode.LOCKED_ONCE),
                Tooltip.of(Text.translatable("pushdozer.tooltip.height_locked_once"))
            ),
            new FlyoutSelectionPopup.Option<>(
                PushdozerConfig.HeightMode.NO_LIMIT,
                getModeLabel(PushdozerConfig.HeightMode.NO_LIMIT),
                Tooltip.of(Text.translatable("pushdozer.tooltip.height_no_limit"))
            ),
            new FlyoutSelectionPopup.Option<>(
                PushdozerConfig.HeightMode.CUSTOM,
                getModeLabel(PushdozerConfig.HeightMode.CUSTOM),
                Tooltip.of(Text.translatable("pushdozer.tooltip.height_custom"))
            )
        );

        FlyoutSelectionPopup<PushdozerConfig.HeightMode> popup = new FlyoutSelectionPopup<>(
            FLYOUT_ID,
            Text.translatable("pushdozer.panel.height_config.title"),
            options,
            this::getEffectiveHeightMode,
            this::selectHeightMode,
            2
        );
        host.toggleFlyout(popup, anchorY);
    }

    private void selectHeightMode(PushdozerConfig.HeightMode mode) {
        if (mode == PushdozerConfig.HeightMode.LOCKED_ONCE) {
            lockToPlayerFeet();
            host.closeFlyout();
            return;
        }

        config.setHeightMode(mode);
        config.setLockedOnceMode(false);
        PushdozerMod.saveConfig();
        host.closeFlyout();
        host.requestRelayout();

        Text message = switch (mode) {
            case FOLLOW_PLAYER -> Text.translatable("pushdozer.message.height_mode_follow_player");
            case NO_LIMIT -> Text.translatable("pushdozer.message.height_mode_no_limit");
            case CUSTOM -> Text.translatable("pushdozer.message.height_mode_custom", config.getLockedHeight());
            default -> Text.empty();
        };
        if (!message.getString().isEmpty()) {
            host.showActionBarMessage(message);
        }
    }

    private void lockToPlayerFeet() {
        MinecraftClient client = host.getClient();
        if (client != null && client.player != null) {
            int y = client.player.getBlockY() - 1;
            config.setLockedHeight(y);
            config.setHeightMode(PushdozerConfig.HeightMode.LOCKED_ONCE);
            PushdozerMod.saveConfig();
            host.requestRelayout();
            host.showActionBarMessage(Text.translatable("pushdozer.message.height_mode_locked_once", y));
        }
    }

    private final class HeightSlider extends SliderWidget {
        HeightSlider(int x, int y, int width, int height, Text text, double value) {
            super(x, y, width, height, text, value);
        }

        @Override
        protected void updateMessage() {
            int height = (int) Math.round(this.value * Y_RANGE) + MIN_Y;
            setMessage(Text.translatable("pushdozer.config.height_value", height));
        }

        @Override
        protected void applyValue() {
            int height = (int) Math.round(this.value * Y_RANGE) + MIN_Y;
            config.setLockedHeight(height);
        }
    }
}
