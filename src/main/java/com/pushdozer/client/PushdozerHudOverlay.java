package com.pushdozer.client;

import com.pushdozer.PushdozerMod;
import com.pushdozer.config.PushdozerConfig;
import com.pushdozer.items.PushdozerItem;
import com.pushdozer.items.handlers.RampPathHandler;
import com.pushdozer.ui.sidebar.SidebarStyle;
import com.pushdozer.util.ShapeUtil;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;

/**
 * Minimalist persistent HUD shown in the bottom-left corner while holding the Pushdozer tool.
 */
public final class PushdozerHudOverlay {
    private static final Identifier HUD_ELEMENT_ID = Identifier.of(PushdozerMod.MOD_ID, "status_hud");
    private static final int MARGIN = 6;
    private static final int PAD_X = 6;
    private static final int PAD_Y = 5;
    private static final int LINE_GAP = 2;

    private PushdozerHudOverlay() {
    }

    public static void register() {
        HudElementRegistry.attachElementAfter(
            VanillaHudElements.HOTBAR,
            HUD_ELEMENT_ID,
            PushdozerHudOverlay::render
        );
    }

    private static void render(DrawContext context, RenderTickCounter tickCounter) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.player == null || client.world == null) {
            return;
        }
        if (client.options.hudHidden || client.currentScreen != null) {
            return;
        }

        PushdozerConfig config = PushdozerConfig.getInstance();
        if (config == null || !config.isHudEnabled()) {
            return;
        }
        if (!isHoldingPushdozer(client.player)) {
            return;
        }

        TextRenderer textRenderer = client.textRenderer;
        if (textRenderer == null) {
            return;
        }

        Text line1 = buildModeLine(config, client.player);
        Text line2 = buildBrushLine(config);
        Text line3 = buildStatusLine(config, client.player);

        int maxTextWidth = Math.max(
            textRenderer.getWidth(line1),
            Math.max(textRenderer.getWidth(line2), textRenderer.getWidth(line3))
        );
        int lineHeight = textRenderer.fontHeight;
        int boxWidth = maxTextWidth + PAD_X * 2 + 2;
        int boxHeight = PAD_Y * 2 + lineHeight * 3 + LINE_GAP * 2;

        int x = MARGIN;
        int y = context.getScaledWindowHeight() - boxHeight - MARGIN;

        // Semi-transparent dark card with gold left accent bar
        context.fill(x, y, x + boxWidth, y + boxHeight, 0xB8121216);
        SidebarStyle.drawBorder(context, x, y, boxWidth, boxHeight, SidebarStyle.COLOR_SIDEBAR_BORDER);
        int accentColor = StrokeSessionController.isStrokeActive() ? 0xFF55FF88 : SidebarStyle.COLOR_CARD_ACCENT;
        context.fill(x, y + 1, x + 2, y + boxHeight - 1, accentColor);

        int textX = x + PAD_X + 2;
        int textY = y + PAD_Y;
        context.drawText(textRenderer, line1, textX, textY, 0xFFFFFFFF, true);
        context.drawText(textRenderer, line2, textX, textY + lineHeight + LINE_GAP, 0xFFE6E6EC, false);
        context.drawText(textRenderer, line3, textX, textY + (lineHeight + LINE_GAP) * 2, 0xFFB8B8C6, false);
    }

    private static boolean isHoldingPushdozer(PlayerEntity player) {
        return player.getMainHandStack().getItem() instanceof PushdozerItem
            || player.getOffHandStack().getItem() instanceof PushdozerItem;
    }

    private static Text buildModeLine(PushdozerConfig config, PlayerEntity player) {
        PushdozerConfig.WorkMode mode = config.getWorkMode();
        if (mode == null) {
            mode = PushdozerConfig.WorkMode.EXCAVATE;
        }

        var line = mode.getDisplayText().copy().formatted(Formatting.BOLD, Formatting.GOLD);
        if (mode == PushdozerConfig.WorkMode.SMOOTH && config.getSmoothVariant() != null) {
            line.append(Text.literal(" · ").formatted(Formatting.DARK_GRAY))
                .append(config.getSmoothVariant().getDisplayText().copy().formatted(Formatting.YELLOW));
        } else if (mode == PushdozerConfig.WorkMode.FLUID_FILL) {
            line.append(Text.literal(" · ").formatted(Formatting.DARK_GRAY))
                .append(config.getFluid().getOperation().getDisplayText().copy().formatted(Formatting.YELLOW))
                .append(Text.literal(" "))
                .append(config.getFluid().getFluidType().getDisplayText().copy().formatted(Formatting.AQUA));
        } else if (mode == PushdozerConfig.WorkMode.RAMP_PATH) {
            line.append(Text.literal(" · W=" + config.getRamp().getWidth()).formatted(Formatting.YELLOW));
            if (RampAnchorClientState.hasAnchor()) {
                BlockPos anchor = RampAnchorClientState.getAnchor();
                BlockPos target = player != null ? ShapeUtil.getRawTargetBlockPos(player, config) : null;
                RampSlopeMetrics metrics = computeRampSlopeMetrics(anchor, target);
                if (metrics != null) {
                    Formatting color = metrics.tooLong() ? Formatting.RED : Formatting.GREEN;
                    line.append(Text.literal(" · " + formatRampSlopeMetrics(metrics)).formatted(color));
                } else {
                    line.append(Text.literal(" · A=" + anchor.getX() + "," + anchor.getY() + "," + anchor.getZ())
                        .formatted(Formatting.GREEN));
                }
            } else {
                line.append(Text.literal(" · ").formatted(Formatting.DARK_GRAY))
                    .append(Text.translatable("pushdozer.hud.ramp_need_start").formatted(Formatting.GRAY));
            }
        }
        if (StrokeSessionController.isStrokeActive()) {
            line.append(Text.literal(" ●").formatted(Formatting.GREEN));
        }
        return line;
    }

    public record RampSlopeMetrics(double horizontalDistance, int deltaY, double gradePercent, boolean tooLong) {
    }

    public static RampSlopeMetrics computeRampSlopeMetrics(BlockPos anchor, BlockPos target) {
        if (anchor == null || target == null) {
            return null;
        }
        double horiz = Math.hypot(target.getX() - anchor.getX(), target.getZ() - anchor.getZ());
        int dy = target.getY() - anchor.getY();
        double grade = horiz > 0.01 ? (Math.abs(dy) / horiz) * 100.0 : 0.0;
        boolean tooLong = horiz > RampPathHandler.MAX_RAMP_LENGTH;
        return new RampSlopeMetrics(horiz, dy, grade, tooLong);
    }

    public static String formatRampSlopeMetrics(RampSlopeMetrics m) {
        int distInt = (int) Math.round(m.horizontalDistance());
        String dySign = m.deltaY() > 0 ? "+" : "";
        if (m.tooLong()) {
            return String.format("L=%d (>%d!) ΔY=%s%d", distInt, RampPathHandler.MAX_RAMP_LENGTH, dySign, m.deltaY());
        }
        int gradeInt = (int) Math.round(m.gradePercent());
        return String.format("L=%d ΔY=%s%d %d%%", distInt, dySign, m.deltaY(), gradeInt);
    }

    private static Text buildBrushLine(PushdozerConfig config) {
        PushdozerConfig.GeometryType type = config.getGeometryType();
        if (type == null) {
            type = PushdozerConfig.GeometryType.SPHERE;
        }

        String dims = formatBrushDimensions(config, type);
        var line = type.getDisplayText().copy()
            .append(Text.literal("  " + dims).formatted(Formatting.AQUA));
        PushdozerConfig.BrushAnchor anchor = config.getBrushAnchor();
        if (anchor != null && anchor != PushdozerConfig.BrushAnchor.CENTER) {
            line.append(Text.literal(" [").formatted(Formatting.DARK_GRAY))
                .append(anchor.getDisplayText().copy().formatted(Formatting.LIGHT_PURPLE))
                .append(Text.literal("]").formatted(Formatting.DARK_GRAY));
        }
        return line;
    }

    public static String formatBrushDimensions(PushdozerConfig config, PushdozerConfig.GeometryType type) {
        return switch (type) {
            case SPHERE -> "R=" + config.getSphereRadius();
            case BOX -> config.getLength() + "×" + config.getWidth() + "×" + config.getBoxHeight();
            case OCTAHEDRON -> "R=" + config.getOctahedronRadius();
            case CYLINDER -> "R=" + config.getCylinderRadius() + " H=" + config.getCylinderHeight();
            case CONE -> "R=" + config.getConeRadius() + " H=" + config.getConeHeight();
            case ELLIPSOID -> "R " + config.getLength() + "×" + config.getWidth() + "×" + config.getEllipsoidHeight();
            case TETRAHEDRON -> "L=" + config.getTetrahedronEdgeLength();
            case TRIANGULAR_PRISM -> "L=" + config.getTriangularPrismSideLength() + " H=" + config.getTriangularPrismHeight();
        };
    }

    private static Text buildStatusLine(PushdozerConfig config, PlayerEntity player) {
        Text heightPart = switch (config.getEffectiveHeightMode()) {
            case FOLLOW_PLAYER -> Text.literal("Y=" + (player.getBlockY() - 1) + " ↕").formatted(Formatting.GREEN);
            case CUSTOM, LOCKED_ONCE -> Text.literal("Y=" + config.getLockedHeight()).formatted(Formatting.YELLOW);
            case NO_LIMIT -> Text.translatable("pushdozer.hud.height_free").formatted(Formatting.GRAY);
        };

        return Text.translatable("pushdozer.hud.height_prefix").copy()
            .append(heightPart)
            .append(Text.literal("  |  ").formatted(Formatting.DARK_GRAY))
            .append(Text.translatable("pushdozer.hud.distance_short", config.getMaxOperationDistance()));
    }
}
