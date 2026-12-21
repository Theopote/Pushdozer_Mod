package com.pushdozer;

import com.pushdozer.config.PushdozerConfig;
import com.pushdozer.config.PushdozerConfig.WorkMode;
import com.pushdozer.config.PushdozerServerConfig;
import com.pushdozer.items.ModItems;
import com.pushdozer.items.handlers.*;
import com.pushdozer.operations.UndoAction;
import com.pushdozer.registry.HandlerRegistry;
import com.pushdozer.ui.PushdozerConfigScreenHandler;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemGroups;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.resource.featuretoggle.FeatureFlags;
import net.minecraft.screen.ScreenHandlerType;
import net.minecraft.server.command.CommandManager;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.world.World;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.pushdozer.services.UndoRedoService;
import com.pushdozer.network.NetworkManager;
import com.pushdozer.operations.MainThreadScheduler;
import com.pushdozer.util.OperationPermissions;

public class PushdozerMod implements ModInitializer {
    public static final Logger LOGGER = LoggerFactory.getLogger("pushdozer");
    public static final String MOD_ID = "pushdozer";

    public static ScreenHandlerType<PushdozerConfigScreenHandler> CONFIG_SCREEN_HANDLER;
    private static PushdozerConfig config;
    private static HandlerRegistry handlerRegistry;
    private static SmoothingHandler standardSmoothHandler;
    private static AdaptiveSmoothHandler adaptiveSmoothHandler;
    private static SmoothRaiseHandler smoothRaiseHandler;
    private static SmoothLowerHandler smoothLowerHandler;

    @Override
    public void onInitialize() {
        LOGGER.info("Initializing Pushdozer mod...");

        ModItems.registerItems();
        PushdozerMod.LOGGER.info("Successfully registered item: {}", Registries.ITEM.getId(ModItems.PUSHDOZER_ITEM));

        // Client config singleton is only for local UI/preview. Dedicated servers use
        // per-player ConfigService copies and must not load/rewrite pushdozer_config.json (PD-37).
        if (FabricLoader.getInstance().getEnvironmentType() == EnvType.CLIENT) {
            config = PushdozerConfig.getInstance();
        }
        PushdozerServerConfig.getInstance();

        ItemGroupEvents.modifyEntriesEvent(ItemGroups.TOOLS).register(content -> {
            content.add(ModItems.PUSHDOZER_ITEM);
            PushdozerMod.LOGGER.info("Added Pushdozer item to tools item group");
        });

        CONFIG_SCREEN_HANDLER = Registry.register(
                Registries.SCREEN_HANDLER,
                Identifier.of(MOD_ID, "config_screen"),
                new ScreenHandlerType<>((syncId, inventory) ->
                        new PushdozerConfigScreenHandler(syncId, inventory, null), FeatureFlags.VANILLA_FEATURES)
        );

        // Initialize handler registry and register all handlers
        handlerRegistry = new HandlerRegistry();
        registerHandlers();

        NetworkManager.registerNetworking();
        MainThreadScheduler.register();
        registerCommands();

        LOGGER.info("Pushdozer mod has been initialized！");
    }

    private void registerCommands() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
            dispatcher.register(CommandManager.literal("pushdozer")
                .requires(source -> source.hasPermissionLevel(2))
                .then(CommandManager.literal("reload")
                    .executes(ctx -> {
                        var reloaded = PushdozerServerConfig.reload();
                        if (reloaded.isEmpty()) {
                            ctx.getSource().sendError(
                                Text.translatable("pushdozer.command.server_config_reload_failed"));
                            return 0;
                        }
                        PushdozerServerConfig cfg = reloaded.get();
                        ctx.getSource().sendFeedback(
                            () -> Text.translatable("pushdozer.command.server_config_reloaded",
                                cfg.getMaxBrushRadius(),
                                cfg.getMaxBlocksPerOperation(),
                                cfg.getMinPermissionLevel(),
                                cfg.getOperationCooldownMs(),
                                cfg.isAllowExcavateUnbreakable()),
                            true
                        );
                        return 1;
                    })))
        );
    }

    /**
     * Register all terrain tool handlers with the registry.
     */
    private void registerHandlers() {
        standardSmoothHandler = new SmoothingHandler();
        adaptiveSmoothHandler = new AdaptiveSmoothHandler();
        smoothRaiseHandler = new SmoothRaiseHandler();
        smoothLowerHandler = new SmoothLowerHandler();

        handlerRegistry.register(WorkMode.PLACE, new PlacementHandler());
        handlerRegistry.register(WorkMode.SMOOTH, standardSmoothHandler);
        handlerRegistry.register(WorkMode.EXCAVATE, new ExcavationHandler());
        handlerRegistry.register(WorkMode.SURFACE_ROUGHEN, new SurfaceRoughenHandler());
        handlerRegistry.register(WorkMode.SURFACE_CONVERT, new SurfaceConvertHandler());
        handlerRegistry.register(WorkMode.BONE_MEAL, new BoneMealHandler());
        handlerRegistry.register(WorkMode.BATCH_PLANT, new BatchPlantHandler());
        handlerRegistry.register(WorkMode.SHORELINE_PROCESS, new ShorelineProcessHandler());
        handlerRegistry.register(WorkMode.FLUID_FILL, new FluidFillHandler());
        handlerRegistry.register(WorkMode.RAMP_PATH, new RampPathHandler());
        handlerRegistry.register(WorkMode.FLATTEN, new FlattenHandler());

        LOGGER.info("Registered {} terrain tool handlers", handlerRegistry.size());
    }

    public static void executeSmooth(PlayerEntity player, World world, PushdozerConfig config) {
        PushdozerConfig.SmoothVariant variant = config.getSmoothVariant();
        if (variant == null) {
            variant = PushdozerConfig.SmoothVariant.ADAPTIVE;
        }
        switch (variant) {
            case STANDARD -> standardSmoothHandler.handleOperation(player, world, UndoAction.ActionType.SMOOTH, config);
            case RAISE -> smoothRaiseHandler.handleSmoothRaise(player, world, config);
            case LOWER -> smoothLowerHandler.handleSmoothLower(player, world, config);
            case ADAPTIVE -> adaptiveSmoothHandler.handleOperation(player, world, UndoAction.ActionType.SMOOTH, config);
        }
    }

    /**
     * Get a handler for a specific work mode.
     * For backward compatibility with existing code.
     *
     * @param mode the work mode
     * @return the handler, or null if not registered
     */
    public static TerrainToolHandler getHandler(WorkMode mode) {
        return handlerRegistry != null ? handlerRegistry.get(mode) : null;
    }



    public static PushdozerConfig getConfig() {
        return PushdozerConfig.getInstance();
    }

    public static void pushUndoAction(PlayerEntity player, UndoAction action) {
        UndoRedoService.getInstance().pushUndoAction(player, action);
        OperationPermissions.recordSuccessfulOperation(player);
    }

    /**
     * Debug method: Check player's undo stack status
     */
    public static void debugUndoStacks(PlayerEntity player) {
        UndoRedoService.getInstance().debugPlayerStacks(player);
    }

    /**
     * Get player's undo stack size
     */
    public static int getUndoStackSize(PlayerEntity player) {
        return UndoRedoService.getInstance().getUndoStackSize(player);
    }

    public static void saveConfig() {
        if (config != null) {
            config.save();
        }
    }
}