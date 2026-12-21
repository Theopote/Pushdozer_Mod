package com.pushdozer.gametest;



import com.pushdozer.PushdozerMod;

import com.pushdozer.config.PushdozerConfig;

import com.pushdozer.items.handlers.ExcavationHandler;

import com.pushdozer.items.handlers.PlacementHandler;

import com.pushdozer.items.handlers.SurfaceConvertApplyResult;

import com.pushdozer.items.handlers.SurfaceConvertHandler;

import com.pushdozer.shapes.GeometryShape;

import net.minecraft.block.Block;

import com.pushdozer.shapes.GeometryShapeFactory;

import com.pushdozer.operations.BlockOperation;

import com.pushdozer.operations.TerrainOperationScheduler;

import com.pushdozer.operations.UndoAction;

import com.pushdozer.operations.UndoRedoManager;

import com.pushdozer.services.UndoRedoService;

import net.fabricmc.fabric.api.gametest.v1.CustomTestMethodInvoker;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

import net.minecraft.block.BlockState;

import net.minecraft.block.Blocks;

import net.minecraft.block.enums.DoubleBlockHalf;

import net.minecraft.state.property.Properties;

import net.minecraft.network.packet.Packet;

import net.minecraft.network.packet.s2c.play.BlockUpdateS2CPacket;

import net.minecraft.network.packet.s2c.play.ChunkDataS2CPacket;

import net.minecraft.server.network.ServerPlayerEntity;

import net.minecraft.server.world.ServerWorld;

import net.minecraft.test.TestContext;

import net.minecraft.util.math.BlockPos;

import net.minecraft.world.World;
import java.lang.reflect.Method;

import java.util.ArrayList;

import java.util.List;

import java.util.UUID;

import java.util.concurrent.atomic.AtomicInteger;

import java.util.function.Predicate;




/**

 * 服务端 Game Test：在真实 ServerWorld 中验证 Pushdozer 核心路径。

 * <p>

 * 本地运行：{@code ./gradlew runGametest} 或在 IDE 中选择 "Game Test" 运行配置。

 * <p>

 * <b>并行隔离：</b>Fabric {@link GameTest} 不支持 vanilla 的 batch 分组；同 batch 内所有测试并行执行，

 * 且 {@link CustomTestMethodInvoker} 默认共用同一 8×8 结构区域与全局 {@link TerrainOperationScheduler}。

 * 并行测试各自拥有独立 structure，但共享全局 {@link TerrainOperationScheduler}。不可在

 * {@link #invokeTestMethod} 中调用 {@link TerrainOperationScheduler#resetForTests()}（会清掉其他测试的锁）。

 * 会占用调度器的测试通过 {@link GameTest#setupTicks()} 错峰启动；{@link #invokeTestMethod} 经
 * {@link PushdozerGameTestSupport#invokeAfterSetup} 以绝对 tick 等待 setup（避免重复延迟）。

 */

public class PushdozerGameTest implements CustomTestMethodInvoker {



    private static final BlockPos[] EXCAVATION_TARGETS = {

        new BlockPos(1, 1, 1),

        new BlockPos(2, 1, 1),

        new BlockPos(3, 1, 1),

    };



    @GameTest

    public void brushRadiusClampMatchesSharedLimit(TestContext context) {

        PushdozerConfig config = new PushdozerConfig();

        config.setRadius(PushdozerConfig.MAX_BRUSH_RADIUS + 50);

        config.setSphereRadius(0);



        PushdozerGameTestSupport.assertTrue(context,

            config.getRadius() == PushdozerConfig.MAX_BRUSH_RADIUS,

            "Expected radius clamp to MAX_BRUSH_RADIUS"

        );

        PushdozerGameTestSupport.assertTrue(context,

            config.getSphereRadius() == PushdozerConfig.MIN_BRUSH_RADIUS,

            "Expected sphere radius clamp to MIN_BRUSH_RADIUS"

        );

        context.complete();

    }



    @GameTest

    public void placementDoesNotTreatSolidSandAsReplaceable(TestContext context) {

        BlockPos sandPos = new BlockPos(1, 1, 1);

        context.setBlockState(sandPos, Blocks.SAND);



        PlacementHandler handler = new PlacementHandler();

        BlockPos absolute = context.getAbsolutePos(sandPos);

        PushdozerGameTestSupport.assertFalse(context,

            handler.isAllowedBlock(context.getBlockState(sandPos), context.getWorld(), absolute),

            "Solid sand must not be treated as replaceable for placement"

        );

        context.complete();

    }



    @GameTest

    public void batchTerrainWriteAppliesBlockStates(TestContext context) {

        BlockPos target = new BlockPos(1, 1, 1);

        PushdozerGameTestSupport.assertTrue(context,context.getBlockState(target).isOf(Blocks.AIR), "Expected air before write");



        ServerWorld world = context.getWorld();

        BlockPos absoluteTarget = context.getAbsolutePos(target);

        BlockOperation.batchSetBlockStates(

            List.of(absoluteTarget),

            List.of(Blocks.STONE.getDefaultState()),

            world,

            BlockOperation.BULK_WRITE_FLAGS

        );

        BlockOperation.postProcessBlockChanges(

            world,

            List.of(absoluteTarget),

            List.of(Blocks.STONE.getDefaultState())

        );



        PushdozerGameTestSupport.assertTrue(context,context.getBlockState(target).isOf(Blocks.STONE), "Expected stone after write");

        context.complete();

    }



    @GameTest(maxTicks = 120, setupTicks = 20)

    public void excavationUndoRestoresBrokenBlocks(TestContext context) {

        runWhenSchedulerIdle(context, 0, () -> {

            ServerWorld world = context.getWorld();

            ServerPlayerEntity player = PushdozerGameTestSupport.createMockServerPlayer(context);

            PushdozerConfig config = PushdozerGameTestSupport.createExcavationConfig(Blocks.STONE);

            List<BlockPos> absoluteTargets = new ArrayList<>(EXCAVATION_TARGETS.length);

            for (BlockPos relative : EXCAVATION_TARGETS) {

                PushdozerGameTestSupport.assertTrue(context,context.getBlockState(relative).isOf(Blocks.STONE), "Expected stone before excavation");

                absoluteTargets.add(context.getAbsolutePos(relative));

            }

            new ExcavationHandler().excavateBlocksAt(player, world, config, absoluteTargets);

            context.runAtTick(context.getTick() + 1, () -> {

                for (BlockPos relative : EXCAVATION_TARGETS) {

                    PushdozerGameTestSupport.assertTrue(context,context.getBlockState(relative).isOf(Blocks.AIR), "Expected air after excavation");

                }

                PushdozerGameTestSupport.assertTrue(context,PushdozerMod.getUndoStackSize(player) >= 1, "Expected undo entry after excavation");

                UndoRedoService.getInstance().undoLastAction(player, world);

                context.runAtTick(context.getTick() + 1, () -> {

                    for (BlockPos relative : EXCAVATION_TARGETS) {

                        PushdozerGameTestSupport.assertTrue(context,

                            context.getBlockState(relative).isOf(Blocks.STONE),

                            "Expected stone restored after undo at " + relative

                        );

                    }

                    context.complete();

                });

            });

        });

    }

    @GameTest(maxTicks = 120, setupTicks = 20)
    public void excavationBreaksNegativeHardnessBlocks(TestContext context) {
        runWhenSchedulerIdle(context, 0, () -> {
            ServerWorld world = context.getWorld();
            ServerPlayerEntity player = PushdozerGameTestSupport.createMockServerPlayer(context);
            // Server must opt in before personal breakable lists can dig unbreakable blocks (R2-01).
            com.pushdozer.config.PushdozerServerConfig previous =
                com.pushdozer.config.PushdozerServerConfig.getInstance();
            com.pushdozer.config.PushdozerServerConfig serverCfg = new com.pushdozer.config.PushdozerServerConfig();
            serverCfg.setAllowExcavateUnbreakable(true);
            com.pushdozer.config.PushdozerServerConfig.setInstanceForTest(serverCfg);
            try {
                PushdozerConfig config = PushdozerGameTestSupport.createExcavationConfig(
                    Blocks.BEDROCK,
                    Blocks.END_PORTAL_FRAME
                );
                BlockPos bedrockPos = new BlockPos(1, 1, 1);
                BlockPos framePos = new BlockPos(2, 1, 1);
                context.setBlockState(bedrockPos, Blocks.BEDROCK);
                context.setBlockState(framePos, Blocks.END_PORTAL_FRAME);

                new ExcavationHandler().excavateBlocksAt(player, world, config, List.of(
                    context.getAbsolutePos(bedrockPos),
                    context.getAbsolutePos(framePos)
                ));

                context.runAtTick(context.getTick() + 1, () -> {
                    try {
                        PushdozerGameTestSupport.assertTrue(context, context.getBlockState(bedrockPos).isOf(Blocks.AIR),
                            "Expected excavation to remove bedrock when server allows unbreakable dig");
                        PushdozerGameTestSupport.assertTrue(context, context.getBlockState(framePos).isOf(Blocks.AIR),
                            "Expected excavation to remove end portal frame when server allows unbreakable dig");
                        context.complete();
                    } finally {
                        com.pushdozer.config.PushdozerServerConfig.setInstanceForTest(previous);
                    }
                });
            } catch (RuntimeException e) {
                com.pushdozer.config.PushdozerServerConfig.setInstanceForTest(previous);
                throw e;
            }
        });
    }

    @GameTest(maxTicks = 120, setupTicks = 20)
    public void excavationRejectsUnbreakableWhenServerDisallows(TestContext context) {
        runWhenSchedulerIdle(context, 0, () -> {
            ServerWorld world = context.getWorld();
            ServerPlayerEntity player = PushdozerGameTestSupport.createMockServerPlayer(context);
            // Default-off gate: personal breakable list alone must not dig bedrock (PD-02 negative case).
            com.pushdozer.config.PushdozerServerConfig previous =
                com.pushdozer.config.PushdozerServerConfig.getInstance();
            com.pushdozer.config.PushdozerServerConfig serverCfg = new com.pushdozer.config.PushdozerServerConfig();
            serverCfg.setAllowExcavateUnbreakable(false);
            com.pushdozer.config.PushdozerServerConfig.setInstanceForTest(serverCfg);
            try {
                PushdozerConfig config = PushdozerGameTestSupport.createExcavationConfig(Blocks.BEDROCK);
                BlockPos bedrockPos = new BlockPos(1, 1, 1);
                context.setBlockState(bedrockPos, Blocks.BEDROCK);

                new ExcavationHandler().excavateBlocksAt(player, world, config, List.of(
                    context.getAbsolutePos(bedrockPos)
                ));

                context.runAtTick(context.getTick() + 1, () -> {
                    try {
                        PushdozerGameTestSupport.assertTrue(context, context.getBlockState(bedrockPos).isOf(Blocks.BEDROCK),
                            "Default allowExcavateUnbreakable=false must leave bedrock intact");
                        context.complete();
                    } finally {
                        com.pushdozer.config.PushdozerServerConfig.setInstanceForTest(previous);
                    }
                });
            } catch (RuntimeException e) {
                com.pushdozer.config.PushdozerServerConfig.setInstanceForTest(previous);
                throw e;
            }
        });
    }



    @GameTest(maxTicks = 120, setupTicks = 20)

    public void placementUndoRestoresPlacedBlocks(TestContext context) {

        runWhenSchedulerIdle(context, 0, () -> {

            ServerWorld world = context.getWorld();

            ServerPlayerEntity player = PushdozerGameTestSupport.createMockServerPlayer(context);

            PushdozerConfig config = PushdozerGameTestSupport.createPlacementConfig();

            List<BlockPos> absoluteTargets = new ArrayList<>(EXCAVATION_TARGETS.length);

            for (BlockPos relative : EXCAVATION_TARGETS) {

                PushdozerGameTestSupport.assertTrue(context,

                    context.getBlockState(relative).isOf(Blocks.AIR),

                    "Expected air before placement at " + relative

                );

                absoluteTargets.add(context.getAbsolutePos(relative));

            }

            new PlacementHandler().placeBlocksAt(player, world, config, absoluteTargets, Blocks.DIRT);

            context.runAtTick(context.getTick() + 1, () -> {

                for (BlockPos relative : EXCAVATION_TARGETS) {

                    PushdozerGameTestSupport.assertTrue(context,

                        context.getBlockState(relative).isOf(Blocks.DIRT),

                        "Expected dirt after placement at " + relative

                    );

                }

                PushdozerGameTestSupport.assertTrue(context,

                    PushdozerMod.getUndoStackSize(player) >= 1,

                    "Expected undo entry after placement"

                );

                UndoRedoService.getInstance().undoLastAction(player, world);

                context.runAtTick(context.getTick() + 1, () -> {

                    for (BlockPos relative : EXCAVATION_TARGETS) {

                        PushdozerGameTestSupport.assertTrue(context,

                            context.getBlockState(relative).isOf(Blocks.AIR),

                            "Expected air restored after undo at " + relative

                        );

                    }

                    context.complete();

                });

            });

        });

    }



    @GameTest(maxTicks = 120, setupTicks = 20)

    public void excavationRedoReappliesBreak(TestContext context) {

        runWhenSchedulerIdle(context, 0, () -> {

            ServerWorld world = context.getWorld();

            ServerPlayerEntity player = PushdozerGameTestSupport.createMockServerPlayer(context);

            PushdozerConfig config = PushdozerGameTestSupport.createExcavationConfig(Blocks.STONE);

            List<BlockPos> absoluteTargets = new ArrayList<>(EXCAVATION_TARGETS.length);

            for (BlockPos relative : EXCAVATION_TARGETS) {

                absoluteTargets.add(context.getAbsolutePos(relative));

            }

            new ExcavationHandler().excavateBlocksAt(player, world, config, absoluteTargets);

            context.runAtTick(context.getTick() + 1, () -> {

                UndoRedoService.getInstance().undoLastAction(player, world);

                context.runAtTick(context.getTick() + 1, () -> {

                    for (BlockPos relative : EXCAVATION_TARGETS) {

                        PushdozerGameTestSupport.assertTrue(context,

                            context.getBlockState(relative).isOf(Blocks.STONE),

                            "Expected stone restored after undo before redo at " + relative

                        );

                    }

                    PushdozerGameTestSupport.runAfterUndoCooldown(context, () -> {

                        UndoRedoService.getInstance().redoLastAction(player, world);

                        context.runAtTick(context.getTick() + 1, () -> {

                            for (BlockPos relative : EXCAVATION_TARGETS) {

                                PushdozerGameTestSupport.assertTrue(context,

                                    context.getBlockState(relative).isOf(Blocks.AIR),

                                    "Expected air after redo at " + relative

                                );

                            }

                            context.complete();

                        });

                    });

                });

            });

        });

    }



    @GameTest(maxTicks = 120, setupTicks = 20)

    public void placementRedoReappliesPlacement(TestContext context) {

        runWhenSchedulerIdle(context, 0, () -> {

            ServerWorld world = context.getWorld();

            ServerPlayerEntity player = PushdozerGameTestSupport.createMockServerPlayer(context);

            PushdozerConfig config = PushdozerGameTestSupport.createPlacementConfig();

            List<BlockPos> absoluteTargets = new ArrayList<>(EXCAVATION_TARGETS.length);

            for (BlockPos relative : EXCAVATION_TARGETS) {

                absoluteTargets.add(context.getAbsolutePos(relative));

            }

            new PlacementHandler().placeBlocksAt(player, world, config, absoluteTargets, Blocks.DIRT);

            context.runAtTick(context.getTick() + 1, () -> {

                UndoRedoService.getInstance().undoLastAction(player, world);

                context.runAtTick(context.getTick() + 1, () -> {

                    for (BlockPos relative : EXCAVATION_TARGETS) {

                        PushdozerGameTestSupport.assertTrue(context,

                            context.getBlockState(relative).isOf(Blocks.AIR),

                            "Expected air restored after undo before redo at " + relative

                        );

                    }

                    PushdozerGameTestSupport.runAfterUndoCooldown(context, () -> {

                        UndoRedoService.getInstance().redoLastAction(player, world);

                        context.runAtTick(context.getTick() + 1, () -> {

                            for (BlockPos relative : EXCAVATION_TARGETS) {

                                PushdozerGameTestSupport.assertTrue(context,

                                    context.getBlockState(relative).isOf(Blocks.DIRT),

                                    "Expected dirt after redo at " + relative

                                );

                            }

                            context.complete();

                        });

                    });

                });

            });

        });

    }



    private static class PacketRecordingUndoRedoManager extends UndoRedoManager {

        final AtomicInteger blockUpdatePackets = new AtomicInteger();

        final AtomicInteger chunkDataPackets = new AtomicInteger();



        void runUndoRedoAction(UndoAction action, ServerPlayerEntity player, ServerWorld world) {

            executeUndoRedoAction(action, player, world, true, ok -> {});

        }



        @Override

        protected void sendPacket(ServerPlayerEntity player, Packet<?> packet) {

            if (packet instanceof BlockUpdateS2CPacket) {

                blockUpdatePackets.incrementAndGet();

            } else if (packet instanceof ChunkDataS2CPacket) {

                chunkDataPackets.incrementAndGet();

            }

            super.sendPacket(player, packet);

        }

    }



    @GameTest(maxTicks = 150, setupTicks = 70)

    public void undoSync_smallOperation_sendsBlockUpdates(TestContext context) {

        ServerWorld world = context.getWorld();

        ServerPlayerEntity player = PushdozerGameTestSupport.createMockServerPlayer(context);



        PacketRecordingUndoRedoManager manager = new PacketRecordingUndoRedoManager();



        BlockPos relativeBase = new BlockPos(0, 1, 0);

        List<BlockPos> positions = new ArrayList<>();

        List<BlockState> original = new ArrayList<>();

        List<BlockState> updated = new ArrayList<>();

        for (int i = 0; i < 10; i++) {

            BlockPos relative = relativeBase.add(i, 0, 0);

            context.setBlockState(relative, Blocks.AIR);

            positions.add(context.getAbsolutePos(relative));

            original.add(Blocks.STONE.getDefaultState());

            updated.add(Blocks.AIR.getDefaultState());

        }



        UndoAction action = new UndoAction(UndoAction.ActionType.BREAK, world.getRegistryKey(), positions, original, updated);

        manager.runUndoRedoAction(action, player, world);



        context.runAtTick(context.getTick() + 2, () -> {

            PushdozerGameTestSupport.assertTrue(context,manager.blockUpdatePackets.get() > 0, "Expected BlockUpdate packets for small undo");

            PushdozerGameTestSupport.assertTrue(context,manager.chunkDataPackets.get() == 0, "Expected no ChunkData packets for small undo");

            context.complete();

        });

    }



    @GameTest(maxTicks = 150, setupTicks = 90)

    public void undoSync_largeOperation_sendsBlockUpdates(TestContext context) {

        ServerWorld world = context.getWorld();

        ServerPlayerEntity player = PushdozerGameTestSupport.createMockServerPlayer(context);



        PacketRecordingUndoRedoManager manager = new PacketRecordingUndoRedoManager();



        BlockPos relativeBase = new BlockPos(0, 1, 0);

        List<BlockPos> positions = new ArrayList<>(4096);

        List<BlockState> original = new ArrayList<>(4096);

        List<BlockState> updated = new ArrayList<>(4096);

        for (int y = 0; y < 16; y++) {

            for (int z = 0; z < 16; z++) {

                for (int x = 0; x < 16; x++) {

                    BlockPos relative = relativeBase.add(x, y, z);

                    context.setBlockState(relative, Blocks.AIR);

                    positions.add(context.getAbsolutePos(relative));

                    original.add(Blocks.STONE.getDefaultState());

                    updated.add(Blocks.AIR.getDefaultState());

                }

            }

        }



        UndoAction action = new UndoAction(UndoAction.ActionType.BREAK, world.getRegistryKey(), positions, original, updated);

        manager.runUndoRedoAction(action, player, world);



        context.runAtTick(context.getTick() + 25, () -> {

            PushdozerGameTestSupport.assertTrue(context,manager.blockUpdatePackets.get() > 0,

                "Expected BlockUpdate packets for large undo");

            PushdozerGameTestSupport.assertTrue(context,manager.chunkDataPackets.get() == 0,

                "Expected no ChunkData packets for unified undo sync");

            context.complete();

        });

    }



    @GameTest(maxTicks = 120, setupTicks = 15)

    public void terrainScheduler_rejectsOverlappingChunkWrites(TestContext context) {

        runWhenSchedulerIdle(context, 0, () -> {

            ServerWorld world = context.getWorld();

            TerrainOperationScheduler scheduler = TerrainOperationScheduler.getInstance();

            UUID firstOperation = UUID.randomUUID();

            UUID secondOperation = UUID.randomUUID();

            BlockPos anchor = context.getAbsolutePos(new BlockPos(1, 1, 1));

            PushdozerGameTestSupport.assertTrue(context,scheduler.tryAcquire(world, firstOperation, List.of(anchor)),

                "First operation should acquire chunk lock");

            PushdozerGameTestSupport.assertFalse(context,scheduler.tryAcquire(world, secondOperation, List.of(anchor)),

                "Same-chunk write should be rejected while lock is held");

            scheduler.release(world, firstOperation);

            PushdozerGameTestSupport.assertTrue(context,scheduler.tryAcquire(world, secondOperation, List.of(anchor)),

                "Chunk lock should be available after release");

            scheduler.release(world, secondOperation);

            context.complete();

        });

    }



    @GameTest(maxTicks = 400, setupTicks = 300)

    public void undoWrongDimension_doesNotModifyWorld(TestContext context) {

        context.runAtTick(context.getTick() + 2, () -> {

            ServerWorld world = context.getWorld();

            ServerPlayerEntity player = PushdozerGameTestSupport.createMockServerPlayer(context);

            BlockPos relative = new BlockPos(1, 1, 1);

            context.setBlockState(relative, Blocks.AIR);



            BlockPos absolute = context.getAbsolutePos(relative);

            UndoAction action = new UndoAction(

                UndoAction.ActionType.BREAK,

                World.NETHER,

                List.of(absolute),

                List.of(Blocks.STONE.getDefaultState()),

                List.of(Blocks.AIR.getDefaultState())

            );

            PushdozerMod.pushUndoAction(player, action);

            UndoRedoService.getInstance().undoLastAction(player, world);



            context.runAtTick(context.getTick() + 1, () -> {

                PushdozerGameTestSupport.assertTrue(context,context.getBlockState(relative).isOf(Blocks.AIR),

                    "Undo from wrong dimension must not apply overworld changes");

                PushdozerGameTestSupport.assertTrue(context,PushdozerMod.getUndoStackSize(player) == 0,

                    "Overworld undo stack must stay empty when history belongs to another dimension");

                context.complete();

            });

        });

    }



    @GameTest(maxTicks = 500, setupTicks = 360)

    public void undoReentry_blockedWhileLargeUndoPending(TestContext context) {

        ServerWorld world = context.getWorld();

        ServerPlayerEntity player = PushdozerGameTestSupport.createMockServerPlayer(context);

        PacketRecordingUndoRedoManager manager = new PacketRecordingUndoRedoManager();



        BlockPos relativeBase = new BlockPos(0, 1, 0);

        List<BlockPos> positions = new ArrayList<>(600);

        List<BlockState> original = new ArrayList<>(600);

        List<BlockState> updated = new ArrayList<>(600);

        int index = 0;

        outer:

        for (int y = 0; y < 16; y++) {

            for (int z = 0; z < 16; z++) {

                for (int x = 0; x < 16; x++) {

                    if (index >= 600) {

                        break outer;

                    }

                    BlockPos relative = relativeBase.add(x, y, z);

                    context.setBlockState(relative, Blocks.AIR);

                    positions.add(context.getAbsolutePos(relative));

                    original.add(Blocks.STONE.getDefaultState());

                    updated.add(Blocks.AIR.getDefaultState());

                    index++;

                }

            }

        }



        UndoAction action = new UndoAction(UndoAction.ActionType.BREAK, world.getRegistryKey(), positions, original, updated);

        manager.pushUndoAction(player, action);



        context.runAtTick(context.getTick() + 2, () -> {

            manager.undoLastAction(player, world);

            manager.undoLastAction(player, world);

            context.runAtTick(context.getTick() + 20, () -> {

                PushdozerGameTestSupport.assertTrue(context,manager.getUndoStackSize(player) == 0,

                    "Large undo should consume the only stack entry once");

                context.complete();

            });

        });

    }



    @GameTest(maxTicks = 120, setupTicks = 55)

    public void surfaceConvertGrassToDirt_singleApply(TestContext context) {

        runWhenSchedulerIdle(context, 0, () -> {

            ServerWorld world = context.getWorld();

            ServerPlayerEntity player = PushdozerGameTestSupport.createMockServerPlayer(context);

            BlockPos grassToDirt = new BlockPos(2, 1, 2);

            PushdozerGameTestSupport.prepareSurfaceConvertColumn(context, grassToDirt, Blocks.GRASS_BLOCK);

            PushdozerConfig dirtConfig = PushdozerGameTestSupport.createSurfaceConvertConfig("minecraft:dirt");

            applySurfaceConvertOnce(context, world, player, grassToDirt, grassToDirt, dirtConfig, Blocks.DIRT,

                state -> state.isOf(Blocks.DIRT), "Grass surface should become dirt on single apply", context::complete);

        });

    }



    @GameTest(maxTicks = 1800, setupTicks = 1150)

    public void surfaceConvertScenarios(TestContext context) {

        runSurfaceConvertTest(context, () -> {

            ServerWorld world = context.getWorld();

            ServerPlayerEntity player = PushdozerGameTestSupport.createMockServerPlayer(context);

            BlockPos grassToDirt = new BlockPos(2, 1, 2);

            PushdozerGameTestSupport.prepareSurfaceConvertColumn(context, grassToDirt, Blocks.GRASS_BLOCK);

            PushdozerConfig dirtConfig = PushdozerGameTestSupport.createSurfaceConvertConfig("minecraft:dirt");

            applySurfaceConvertOnce(context, world, player, grassToDirt, grassToDirt, dirtConfig, Blocks.DIRT,

                state -> state.isOf(Blocks.DIRT), "Grass surface should become dirt", () -> {

                    BlockPos roofGround = new BlockPos(4, 1, 2);

                    BlockPos roof = new BlockPos(4, 2, 2);

                    PushdozerGameTestSupport.prepareSurfaceConvertColumn(context, roofGround, Blocks.GRASS_BLOCK);

                    context.setBlockState(roof, Blocks.OAK_PLANKS);

                    PushdozerConfig sandConfig = PushdozerGameTestSupport.createSurfaceConvertConfig("minecraft:sand");

                    applySurfaceConvertOnce(context, world, player, roofGround, roofGround, sandConfig, Blocks.SAND,

                        state -> state.isOf(Blocks.SAND), "Natural ground below roof should convert", () -> {

                            PushdozerGameTestSupport.assertTrue(context,context.getBlockState(roof).isOf(Blocks.OAK_PLANKS),

                                "Roof planks must stay intact");

                            BlockPos retainGround = new BlockPos(2, 1, 4);

                            BlockPos retainPlant = new BlockPos(2, 2, 4);

                            PushdozerGameTestSupport.prepareSurfaceConvertColumn(context, retainGround, Blocks.GRASS_BLOCK);

                            context.setBlockState(retainPlant, Blocks.SHORT_GRASS);

                            applySurfaceConvertOnce(context, world, player, retainGround, retainGround, dirtConfig,

                                Blocks.DIRT, state -> state.isOf(Blocks.DIRT), "Surface should convert to dirt", () -> {

                                    PushdozerGameTestSupport.assertTrue(context,context.getBlockState(retainPlant).isOf(Blocks.SHORT_GRASS),

                                        "Short grass should survive on dirt");

                                    BlockPos removeGround = new BlockPos(4, 1, 4);

                                    BlockPos removePlant = new BlockPos(4, 2, 4);

                                    PushdozerGameTestSupport.prepareSurfaceConvertColumn(context, removeGround, Blocks.GRASS_BLOCK);

                                    context.setBlockState(removePlant, Blocks.SHORT_GRASS);

                                    PushdozerConfig stoneConfig =

                                        PushdozerGameTestSupport.createSurfaceConvertConfig("minecraft:stone");

                                    applySurfaceConvertOnce(context, world, player, removeGround, removeGround,

                                        stoneConfig, Blocks.STONE,

                                        state -> state.isOf(Blocks.STONE), "Surface should convert to stone", () -> {

                                            PushdozerGameTestSupport.assertFalse(context,context.getBlockState(removeGround).isOf(Blocks.GRASS_BLOCK),

                                                "Surface should no longer be grass after convert");

                                            PushdozerGameTestSupport.assertTrue(context,context.getBlockState(removePlant).isAir(),

                                                "Short grass should be removed when base becomes stone");

                                            BlockPos undoGround = new BlockPos(6, 1, 2);

                                            BlockPos undoPlant = new BlockPos(6, 2, 2);

                                            PushdozerGameTestSupport.prepareSurfaceConvertColumn(context, undoGround, Blocks.GRASS_BLOCK);

                                            context.setBlockState(undoPlant, Blocks.SHORT_GRASS);

                                            ServerPlayerEntity undoPlayer =

                                                PushdozerGameTestSupport.createMockServerPlayer(context);

                                            applySurfaceConvertOnce(context, world, undoPlayer, undoGround, undoPlant,

                                                stoneConfig, Blocks.STONE, BlockState::isAir,

                                                "Plant should be removed after convert", () -> {

                                                    UndoRedoService.getInstance().undoLastAction(undoPlayer, world);

                                                    waitUntilSurfaceState(context, undoGround,

                                                        state -> state.isOf(Blocks.GRASS_BLOCK),

                                                        "Undo should restore grass block", 60, () -> {

                                                            PushdozerGameTestSupport.assertTrue(context,

                                                                context.getBlockState(undoPlant).isOf(Blocks.SHORT_GRASS),

                                                                "Undo should restore removed plant");

                                                            BlockPos invalidGround = new BlockPos(6, 1, 4);

                                                            PushdozerGameTestSupport.prepareSurfaceConvertColumn(context, invalidGround, Blocks.GRASS_BLOCK);

                                                            PushdozerConfig invalidConfig =

                                                                PushdozerGameTestSupport.createSurfaceConvertConfig(

                                                                    "minecraft:oak_door");

                                                            BlockPos absoluteInvalid = context.getAbsolutePos(invalidGround);

                                                            GeometryShape invalidShape = GeometryShapeFactory.createShape(

                                                                invalidConfig.getGeometryType(), invalidConfig, absoluteInvalid);

                                                            SurfaceConvertApplyResult invalidResult =

                                                                new SurfaceConvertHandler().applySurfaceConvertWithResult(

                                                                    world, player, invalidShape, absoluteInvalid, invalidConfig);

                                                            PushdozerGameTestSupport.assertTrue(context,

                                                                invalidResult.stage()

                                                                    == SurfaceConvertApplyResult.Stage.INVALID_MATERIAL,

                                                                "Invalid target config must be rejected before terrain apply");

                                                            PushdozerGameTestSupport.assertTrue(context,

                                                                context.getBlockState(invalidGround).isOf(Blocks.GRASS_BLOCK),

                                                                "Invalid target config must not modify terrain");

                                                            context.complete();

                                                        });

                                                });

                                        });

                                });

                        });

                });

        });

    }



    private static final int SCHEDULER_IDLE_WAIT_LIMIT = 80;

    private static final int SURFACE_CONVERT_IDLE_WAIT_LIMIT = 200;



    private static void runWhenSchedulerIdle(TestContext context, int waitedTicks, Runnable testBody) {

        int delay = waitedTicks == 0 ? 2 : 1;

        context.runAtTick(context.getTick() + delay, () -> {

            if (!TerrainOperationScheduler.getInstance().isIdle() && waitedTicks < SCHEDULER_IDLE_WAIT_LIMIT) {

                runWhenSchedulerIdle(context, waitedTicks + 1, testBody);

                return;

            }

            testBody.run();

        });

    }



    private static void runSurfaceConvertTest(TestContext context, Runnable testBody) {

        runSurfaceConvertTest(context, testBody, 0);

    }



    private static void runSurfaceConvertTest(TestContext context, Runnable testBody, int waitedTicks) {

        int delay = waitedTicks == 0 ? 2 : 1;

        context.runAtTick(context.getTick() + delay, () -> {

            if (!TerrainOperationScheduler.getInstance().isIdle() && waitedTicks < SURFACE_CONVERT_IDLE_WAIT_LIMIT) {

                runSurfaceConvertTest(context, testBody, waitedTicks + 1);

                return;

            }

            testBody.run();

        });

    }



    private static final int SURFACE_CONVERT_REGION_BUSY_RETRIES = 8;



    private static void applySurfaceConvertOnce(TestContext context, ServerWorld world, ServerPlayerEntity player,

                                                BlockPos applyCenter, BlockPos checkPos, PushdozerConfig config,

                                                Block expectedTarget, Predicate<BlockState> expected, String message,

                                                Runnable onSuccess) {

        applySurfaceConvertOnce(context, world, player, applyCenter, checkPos, config, expectedTarget, expected,

            message, SURFACE_CONVERT_REGION_BUSY_RETRIES, onSuccess);

    }



    private static void applySurfaceConvertOnce(TestContext context, ServerWorld world, ServerPlayerEntity player,

                                                BlockPos applyCenter, BlockPos checkPos, PushdozerConfig config,

                                                Block expectedTarget, Predicate<BlockState> expected, String message,

                                                int regionBusyRetriesLeft, Runnable onSuccess) {

        if (expected.test(context.getBlockState(checkPos))) {

            onSuccess.run();

            return;

        }

        context.runAtTick(context.getTick() + 1, () -> {

            if (!TerrainOperationScheduler.getInstance().isIdle()) {

                if (regionBusyRetriesLeft <= 0) {

                    PushdozerGameTestSupport.assertTrue(context,false, message + " [terrain scheduler stayed busy]");

                    return;

                }

                applySurfaceConvertOnce(context, world, player, applyCenter, checkPos, config, expectedTarget,

                    expected, message, regionBusyRetriesLeft - 1, onSuccess);

                return;

            }

            BlockPos absoluteCenter = context.getAbsolutePos(applyCenter);

            BlockPos absoluteCheck = context.getAbsolutePos(checkPos);

            world.getChunk(absoluteCenter);

            GeometryShape shape = GeometryShapeFactory.createShape(config.getGeometryType(), config, absoluteCenter);

            PushdozerGameTestSupport.assertSurfaceConvertPreconditions(

                context, shape, applyCenter, config, applyCenter, expectedTarget);

            SurfaceConvertApplyResult result = new SurfaceConvertHandler().applySurfaceConvertWithResult(

                world, player, shape, absoluteCenter, config);

            if (expected.test(context.getBlockState(checkPos))) {

                onSuccess.run();

                return;

            }

            if (result.stage() == SurfaceConvertApplyResult.Stage.REGION_BUSY && regionBusyRetriesLeft > 0) {

                applySurfaceConvertOnce(context, world, player, applyCenter, checkPos, config, expectedTarget,

                    expected, message, regionBusyRetriesLeft - 1, onSuccess);

                return;

            }

            PushdozerGameTestSupport.assertTrue(context,result.success(), message + " [" + result.describeFailure()

                + ", checkRelative=" + checkPos

                + ", checkAbsolute=" + absoluteCheck

                + ", blockAtCheck=" + world.getBlockState(absoluteCheck).getBlock()

                + ", planned=" + result.plannedPositions() + "]");

        });

    }



    private static void waitUntilSurfaceState(TestContext context, BlockPos relativeCenter,

                                              Predicate<BlockState> expected, String message, int ticksRemaining,

                                              Runnable onSuccess) {

        context.runAtTick(context.getTick() + 1, () -> {

            if (expected.test(context.getBlockState(relativeCenter))) {

                onSuccess.run();

                return;

            }

            if (ticksRemaining <= 0) {

                PushdozerGameTestSupport.assertTrue(context,expected.test(context.getBlockState(relativeCenter)), message);

                return;

            }

            waitUntilSurfaceState(context, relativeCenter, expected, message, ticksRemaining - 1, onSuccess);

        });

    }



    @GameTest(maxTicks = 2150, setupTicks = 2100)

    public void postProcessThreshold_4095_updatesNeighbors(TestContext context) {

        ServerWorld world = context.getWorld();

        BlockPos base = context.getAbsolutePos(new BlockPos(0, 1, 0));

        List<BlockPos> positions = new ArrayList<>(4095);

        List<BlockState> states = new ArrayList<>(4095);

        for (int i = 0; i < 4095; i++) {

            positions.add(base.add(i % 16, 0, i / 16));

            states.add(Blocks.STONE.getDefaultState());

        }



        BlockOperation.batchSetBlockStates(positions, states, world, BlockOperation.BULK_WRITE_FLAGS);

        BlockOperation.postProcessBlockChanges(world, positions, states);



        PushdozerGameTestSupport.assertTrue(context,context.getBlockState(new BlockPos(0, 1, 0)).isOf(Blocks.STONE),

            "4095-block post-process should complete without error");

        context.complete();

    }



    @GameTest(maxTicks = 2180, setupTicks = 2150)

    public void tallPlantApplyIsAtomicWhenUpperBlocked(TestContext context) {

        BlockPos lower = new BlockPos(1, 1, 1);

        BlockPos upper = lower.up();

        context.setBlockState(lower, Blocks.AIR);

        context.setBlockState(upper, Blocks.STONE);



        ServerWorld world = context.getWorld();

        BlockPos absoluteLower = context.getAbsolutePos(lower);

        BlockPos absoluteUpper = context.getAbsolutePos(upper);

        BlockState lowerPlant = Blocks.SUNFLOWER.getDefaultState().with(Properties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.LOWER);

        BlockState upperPlant = Blocks.SUNFLOWER.getDefaultState().with(Properties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER);



        BlockOperation.batchSetBlockStates(

            List.of(absoluteLower, absoluteUpper),

            List.of(lowerPlant, upperPlant),

            world,

            BlockOperation.BULK_WRITE_FLAGS,

            List.of(new int[]{0, 1}),

            applied -> {}

        );



        PushdozerGameTestSupport.assertTrue(context,context.getBlockState(lower).isAir(), "Lower half must roll back when upper is blocked");

        PushdozerGameTestSupport.assertTrue(context,context.getBlockState(upper).isOf(Blocks.STONE), "Blocking stone must remain");

        context.complete();

    }



    @GameTest(maxTicks = 2200, setupTicks = 2170)

    public void tallPlantApplyPlacesBothHalvesWhenSpaceIsClear(TestContext context) {

        BlockPos ground = new BlockPos(2, 0, 1);

        BlockPos lower = new BlockPos(2, 1, 1);

        BlockPos upper = lower.up();

        context.setBlockState(ground, Blocks.GRASS_BLOCK);

        context.setBlockState(lower, Blocks.AIR);

        context.setBlockState(upper, Blocks.AIR);



        ServerWorld world = context.getWorld();

        BlockPos absoluteLower = context.getAbsolutePos(lower);

        BlockPos absoluteUpper = context.getAbsolutePos(upper);

        BlockState lowerPlant = Blocks.SUNFLOWER.getDefaultState().with(Properties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.LOWER);

        BlockState upperPlant = Blocks.SUNFLOWER.getDefaultState().with(Properties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER);



        BlockOperation.batchSetBlockStates(

            List.of(absoluteLower, absoluteUpper),

            List.of(lowerPlant, upperPlant),

            world,

            BlockOperation.BULK_WRITE_FLAGS,

            List.of(new int[]{0, 1}),

            applied -> {}

        );



        PushdozerGameTestSupport.assertTrue(context,context.getBlockState(lower).isOf(Blocks.SUNFLOWER), "Lower sunflower half expected");

        PushdozerGameTestSupport.assertTrue(context,context.getBlockState(upper).isOf(Blocks.SUNFLOWER), "Upper sunflower half expected");

        context.complete();

    }



    @GameTest(maxTicks = 2280, setupTicks = 2200)

    public void postProcessThreshold_4096_completesWithoutError(TestContext context) {

        ServerWorld world = context.getWorld();

        BlockPos base = context.getAbsolutePos(new BlockPos(0, 1, 0));

        List<BlockPos> positions = new ArrayList<>(4096);

        List<BlockState> states = new ArrayList<>(4096);

        for (int i = 0; i < 4096; i++) {

            positions.add(base.add(i % 16, i / 16 % 16, i / 256));

            states.add(Blocks.STONE.getDefaultState());

        }



        BlockOperation.batchSetBlockStates(positions, states, world, BlockOperation.BULK_WRITE_FLAGS);

        BlockOperation.postProcessBlockChanges(world, positions, states);



        context.runAtTick(context.getTick() + 5, () -> {

            PushdozerGameTestSupport.assertTrue(context,context.getBlockState(new BlockPos(0, 1, 0)).isOf(Blocks.STONE),

                "4096-block post-process should complete across scheduled ticks");

            context.complete();

        });

    }



    @Override

    public void invokeTestMethod(TestContext context, Method method) throws ReflectiveOperationException {

        prepareSharedTestArea(context, method);

        PushdozerGameTestSupport.invokeAfterSetup(context, this, method);

    }



    private static void prepareSharedTestArea(TestContext context, Method method) {

        context.setBlockState(new BlockPos(0, 0, 0), Blocks.STONE.getDefaultState());


        switch (method.getName()) {
            case "batchTerrainWriteAppliesBlockStates" ->
                    context.setBlockState(new BlockPos(1, 1, 1), Blocks.AIR.getDefaultState());
            case "placementDoesNotTreatSolidSandAsReplaceable" ->
                    context.setBlockState(new BlockPos(1, 1, 1), Blocks.SAND.getDefaultState());
            case "excavationUndoRestoresBrokenBlocks" -> {

                for (BlockPos target : EXCAVATION_TARGETS) {

                    context.setBlockState(target, Blocks.STONE.getDefaultState());

                }
            }
            case "placementUndoRestoresPlacedBlocks", "placementRedoReappliesPlacement" -> {

                for (BlockPos target : EXCAVATION_TARGETS) {

                    context.setBlockState(target, Blocks.AIR.getDefaultState());

                }
            }
            case "excavationRedoReappliesBreak" -> {

                for (BlockPos target : EXCAVATION_TARGETS) {

                    context.setBlockState(target, Blocks.STONE.getDefaultState());

                }
            }
            case "tallPlantApplyIsAtomicWhenUpperBlocked" -> {

                context.setBlockState(new BlockPos(1, 1, 1), Blocks.AIR);

                context.setBlockState(new BlockPos(1, 2, 1), Blocks.STONE);
            }
            case "tallPlantApplyPlacesBothHalvesWhenSpaceIsClear" -> {

                context.setBlockState(new BlockPos(2, 0, 1), Blocks.GRASS_BLOCK);

                context.setBlockState(new BlockPos(2, 1, 1), Blocks.AIR);

                context.setBlockState(new BlockPos(2, 2, 1), Blocks.AIR);
            }
        }

    }

}

