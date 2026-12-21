package com.pushdozer.util;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.biome.Biome;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * 地形方块选择器
 * 根据给定位置的地形和生物群系，获取最合适的自然填充方块
 */
public final class TerrainBlockSelector {
    private static final Logger LOGGER = LogManager.getLogger(TerrainBlockSelector.class);

    // 私有构造函数，防止工具类被实例化
    private TerrainBlockSelector() {}

    /** Cap downward ground probes so floating fills do not scan the full world column (PD-22). */
    public static final int MAX_GROUND_SEARCH_DEPTH = 64;

    /**
     * Surface + subsurface materials for one XZ column fill (PD-22).
     */
    public record ColumnFillMaterials(Block surface, Block filler) {
    }

    /**
     * 根据给定位置的地形和生物群系，获取一个自然的填充方块。
     * Prefer {@link #resolveColumnFillMaterials} when filling multiple Y levels in one column.
     */
    public static Block getNaturalTerrainBlock(BlockPos pos, World world) {
        BlockPos groundPos = findSolidGroundBelow(pos, world, MAX_GROUND_SEARCH_DEPTH);
        if (groundPos == null) {
            LOGGER.debug("在位置 {} 找不到坚实地面，使用默认方块 STONE", pos);
            return Blocks.STONE;
        }
        ColumnFillMaterials materials = resolveColumnFillMaterials(world, groundPos, pos);
        // Single-cell callers: grass only when this cell is the exposed top.
        boolean exposedTop = world.getBlockState(pos.up()).isAir();
        return exposedTop ? materials.surface() : materials.filler();
    }

    /**
     * Resolve top/filler blocks once per column from a known ground sample (PD-22).
     */
    public static ColumnFillMaterials resolveColumnFillMaterials(World world, BlockPos groundPos, BlockPos columnHint) {
        if (groundPos == null) {
            Block biomeTop = getBiomeTopBlock(columnHint, world);
            return columnMaterialsForTop(biomeTop);
        }

        BlockState groundState = world.getBlockState(groundPos);
        Block groundBlock = groundState.getBlock();

        if (groundState.isIn(BlockTags.DIRT)) {
            Block surface = groundBlock == Blocks.PODZOL ? Blocks.PODZOL
                : groundBlock == Blocks.MYCELIUM ? Blocks.MYCELIUM
                : Blocks.GRASS_BLOCK;
            return new ColumnFillMaterials(surface, Blocks.DIRT);
        }
        if (groundState.isIn(BlockTags.SAND) || groundState.isIn(BlockTags.BASE_STONE_OVERWORLD)) {
            return new ColumnFillMaterials(groundBlock, groundBlock);
        }
        if (groundState.isIn(BlockTags.NYLIUM) || groundBlock == Blocks.NETHERRACK) {
            return new ColumnFillMaterials(Blocks.NETHERRACK, Blocks.NETHERRACK);
        }

        return columnMaterialsForTop(getBiomeTopBlock(columnHint != null ? columnHint : groundPos, world));
    }

    private static ColumnFillMaterials columnMaterialsForTop(Block top) {
        if (top == Blocks.GRASS_BLOCK || top == Blocks.PODZOL || top == Blocks.MYCELIUM) {
            return new ColumnFillMaterials(top, Blocks.DIRT);
        }
        if (top == null) {
            return new ColumnFillMaterials(Blocks.STONE, Blocks.STONE);
        }
        return new ColumnFillMaterials(top, top);
    }

    /**
     * Walk downward from {@code startPos} (exclusive of start) up to {@code maxDepth} blocks.
     */
    public static BlockPos findSolidGroundBelow(BlockPos startPos, World world, int maxDepth) {
        if (startPos == null || world == null || maxDepth <= 0) {
            return null;
        }
        BlockPos.Mutable mutablePos = new BlockPos.Mutable(startPos.getX(), startPos.getY(), startPos.getZ());
        int minY = Math.max(world.getBottomY(), startPos.getY() - maxDepth);

        while (mutablePos.getY() > minY) {
            mutablePos.move(0, -1, 0);
            BlockState state = world.getBlockState(mutablePos);
            if (!state.isAir() && state.getFluidState().isEmpty()) {
                return mutablePos.toImmutable();
            }
        }
        return null;
    }

    /**
     * 获取指定位置所在生物群系的默认地表方块。
     * 这种方法比硬编码的Map更健壮且具有更好的兼容性。
     * 
     * @param pos 目标位置
     * @param world 所在世界
     * @return 生物群系的顶层方块
     */
    private static Block getBiomeTopBlock(BlockPos pos, World world) {
        Biome biome = world.getBiome(pos).value();
        var biomeId = world.getRegistryManager()
                .getOrThrow(RegistryKeys.BIOME)
                .getId(biome);

        if (biomeId != null) {
            return getBlockForBiome(biomeId.toString());
        }
        return Blocks.GRASS_BLOCK;
    }
    
    /**
     * 根据生物群系名称返回合适的表面方块
     * 
     * @param biomeName 生物群系名称
     * @return 合适的表面方块
     */
    private static Block getBlockForBiome(String biomeName) {
        // 使用 switch 表达式，更现代和高效
        return switch (biomeName) {
            case "minecraft:ocean", "minecraft:deep_ocean", "minecraft:frozen_ocean", "minecraft:deep_frozen_ocean" -> 
                // 海洋生物群系：返回海底的固体方块，而不是水
                getOceanFloorBlock(biomeName);
            case "minecraft:plains", "minecraft:sunflower_plains", "minecraft:savanna", "minecraft:savanna_plateau" -> Blocks.GRASS_BLOCK;
            case "minecraft:desert", "minecraft:desert_hills", "minecraft:beach" -> Blocks.SAND;
            case "minecraft:mountains", "minecraft:mountain_edge", "minecraft:wooded_mountains", "minecraft:stone_shore" -> Blocks.STONE;
            case "minecraft:forest", "minecraft:wooded_hills", "minecraft:birch_forest", "minecraft:birch_forest_hills" -> Blocks.DIRT;
            case "minecraft:taiga", "minecraft:taiga_hills", "minecraft:snowy_taiga", "minecraft:snowy_taiga_hills" -> Blocks.PODZOL;
            case "minecraft:swamp", "minecraft:swamp_hills" -> Blocks.MUD;
            case "minecraft:badlands", "minecraft:wooded_badlands_plateau", "minecraft:badlands_plateau" -> Blocks.RED_SAND;
            case "minecraft:snowy_tundra", "minecraft:snowy_mountains" -> Blocks.SNOW_BLOCK;
            case "minecraft:mushroom_fields", "minecraft:mushroom_field_shore" -> Blocks.MYCELIUM;
            case "minecraft:nether_wastes" -> Blocks.NETHERRACK;
            case "minecraft:the_end" -> Blocks.END_STONE;
            default -> {
                // 对于未知的生物群系，根据名称模式推断
                if (biomeName.contains("ocean") || biomeName.contains("sea")) {
                    // 未知的海洋生物群系：返回海底方块
                    yield getOceanFloorBlock(biomeName);
                } else if (biomeName.contains("snowy") || biomeName.contains("ice")) {
                    yield Blocks.SNOW_BLOCK;
                } else if (biomeName.contains("desert") || biomeName.contains("badlands")) {
                    yield Blocks.SAND;
                } else if (biomeName.contains("mountains") || biomeName.contains("hills")) {
                    yield Blocks.STONE;
                } else if (biomeName.contains("forest") || biomeName.contains("taiga")) {
                    yield Blocks.DIRT;
                } else if (biomeName.contains("swamp")) {
                    yield Blocks.MUD;
                } else if (biomeName.contains("nether")) {
                    yield Blocks.NETHERRACK;
                } else if (biomeName.contains("end")) {
                    yield Blocks.END_STONE;
                } else {
                    // 默认返回草方块
                    yield Blocks.GRASS_BLOCK;
                }
            }
        };
    }
    
    /**
     * 获取海洋生物群系的海底方块
     * 根据不同的海洋类型返回合适的海底固体方块
     * 
     * @param biomeName 生物群系名称
     * @return 海底的固体方块
     */
    private static Block getOceanFloorBlock(String biomeName) {
        return switch (biomeName) {
            case "minecraft:ocean" -> Blocks.STONE; // 普通海洋：石头
            case "minecraft:deep_ocean" -> Blocks.STONE; // 深海：石头
            case "minecraft:frozen_ocean" -> Blocks.STONE; // 冰冻海洋：石头
            case "minecraft:deep_frozen_ocean" -> Blocks.STONE; // 深冰冻海洋：石头
            case "minecraft:warm_ocean" -> Blocks.SAND; // 暖水海洋：沙子
            case "minecraft:lukewarm_ocean" -> Blocks.SAND; // 温水海洋：沙子
            case "minecraft:cold_ocean" -> Blocks.GRAVEL; // 冷水海洋：沙砾
            case "minecraft:deep_cold_ocean" -> Blocks.GRAVEL; // 深冷水海洋：沙砾
            case "minecraft:deep_lukewarm_ocean" -> Blocks.SAND; // 深温水海洋：沙子
            case "minecraft:deep_warm_ocean" -> Blocks.SAND; // 深暖水海洋：沙子
            default -> {
                // 对于未知的海洋生物群系，根据名称推断
                if (biomeName.contains("warm") || biomeName.contains("lukewarm")) {
                    yield Blocks.SAND; // 暖水/温水：沙子
                } else if (biomeName.contains("cold")) {
                    yield Blocks.GRAVEL; // 冷水：沙砾
                } else if (biomeName.contains("frozen")) {
                    yield Blocks.STONE; // 冰冻：石头
                } else {
                    yield Blocks.STONE; // 默认：石头
                }
            }
        };
    }
}