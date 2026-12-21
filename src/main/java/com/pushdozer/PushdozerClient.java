package com.pushdozer;

import com.pushdozer.client.KeyBindings;
import com.pushdozer.client.PushdozerHudOverlay;
import com.pushdozer.client.QuickScrollAdjuster;
import com.pushdozer.client.RampAnchorClientState;
import com.pushdozer.client.StrokeSessionController;
import com.pushdozer.client.UndoStatusClientState;
import com.pushdozer.config.PushdozerConfig;
import com.pushdozer.items.PushdozerItem;
import com.pushdozer.network.ClientNetworkHandler;
import com.pushdozer.render.ElevationPlaneRenderer;
import com.pushdozer.render.GeometryRenderer;
import com.pushdozer.render.TargetBlockHighlightRenderer;
import com.pushdozer.shapes.GeometryShape;
import com.pushdozer.util.ShapeUtil;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

public class PushdozerClient implements ClientModInitializer {
    private PushdozerConfig config;

    @Override
    public void onInitializeClient() {
        // Initialize configuration
        this.config = PushdozerMod.getConfig();

        // Register key bindings
        KeyBindings.register();

        // Register minimalist persistent status HUD
        PushdozerHudOverlay.register();

        // Register client tick hooks for quick scroll save debounce and continuous stroke tracking
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            QuickScrollAdjuster.tick();
            StrokeSessionController.tick(client);
        });

        // Register world render event (END_MAIN replaces the removed AFTER_TRANSLUCENT)
        WorldRenderEvents.END_MAIN.register(this::onWorldRenderEndMain);

        // Register client network handler
        ClientNetworkHandler.registerClientNetworking();

        // Immediately sync local config when joining multiplayer server
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) ->
            ClientNetworkHandler.sendConfigSync(PushdozerConfig.getInstance())
        );

        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            StrokeSessionController.reset();
            RampAnchorClientState.clear();
            UndoStatusClientState.clear();
        });
    }

    private void onWorldRenderEndMain(WorldRenderContext context) {
        MinecraftClient client = MinecraftClient.getInstance();
        PlayerEntity player = client.player;
        if (player == null) {
            return;
        }
        boolean holding = player.getMainHandStack().getItem() instanceof PushdozerItem
            || player.getOffHandStack().getItem() instanceof PushdozerItem;
        if (!holding) {
            return;
        }

        BlockPos basePos = ShapeUtil.getTargetBlockPos(player, config);
        GeometryShape shape = ShapeUtil.createShape(player, config, basePos);
        boolean renderBrush = shape != null
            && config.getWorkMode() != PushdozerConfig.WorkMode.RAMP_PATH
            && config.getDisplayMode() != null
            && config.getDisplayMode() != PushdozerConfig.DisplayMode.NONE;
        boolean renderElevation = renderBrush && ElevationPlaneRenderer.shouldRender(config);

        MatrixStack matrices = context.matrices();
        VertexConsumerProvider vertexConsumers = context.consumers();
        Vec3d cameraPos = context.worldState().cameraRenderState.pos;

        if (matrices != null) {
            matrices.push();
            matrices.translate(-cameraPos.x, -cameraPos.y, -cameraPos.z);
        }

        if (renderBrush) {
            GeometryRenderer.renderGeometryShape(matrices, vertexConsumers, shape, config.getDisplayMode(), basePos);
        }
        if (renderElevation) {
            ElevationPlaneRenderer.render(matrices, vertexConsumers, player, config, basePos);
        }
        TargetBlockHighlightRenderer.render(matrices, vertexConsumers, player, config);

        if (vertexConsumers instanceof VertexConsumerProvider.Immediate immediate) {
            immediate.draw();
        }

        if (matrices != null) {
            matrices.pop();
        }
    }
}
