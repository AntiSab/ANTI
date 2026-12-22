package dev.anti.build;

import dev.anti.core.BlockOp;
import dev.anti.core.Pos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.tags.BlockTags;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * Проверка места строительства до изменения мира. Строгий режим: перезаписываются только
 * воздух, заменяемые растения, снег и вода, листва, деревья и весь природный рельеф (трава, земля, глина, камень, песок, гравий, руды).
 * Любой другой блок (в том числе постройки игрока) считается столкновением.
 */
public final class PlacementCheck {

    /** ok — можно строить: чанки загружены и всё в пределах мира; collisions — сколько чужих блоков постройка снесёт. */
    public record Result(int totalOps, int unloaded, int outOfWorld, int collisions, List<String> samples) {
        public boolean ok() {
            return unloaded == 0 && outOfWorld == 0;
        }
    }

    private PlacementCheck() {}

    public static Result run(ServerLevel world, List<BlockOp> ops) {
        return run(world, ops, p -> false);
    }

    /** То же, но клетки host (постройка, внутри которой встаёт эта, — благоустройство участка) столкновением не считаются. */
    public static Result run(ServerLevel world, List<BlockOp> ops, Predicate<Pos> host) {
        // чанк проверяется один раз на смену чанка: кеш по boxed-ключу — это лямбда и Long на каждую операцию,
        // а операции отсортированы по Y, так что чанк меняется редко
        long cachedKey = 0L;
        boolean cached = false;
        boolean cachedLoaded = false;
        List<String> samples = new ArrayList<>();
        int unloaded = 0;
        int outOfWorld = 0;
        int collisions = 0;
        for (BlockOp op : ops) {
            int x = op.pos().x();
            int y = op.pos().y();
            int z = op.pos().z();
            if (world.isOutsideBuildHeight(y)) {
                outOfWorld++;
                continue;
            }
            long key = ChunkPos.asLong(x >> 4, z >> 4);
            if (!cached || key != cachedKey) {
                cached = true;
                cachedKey = key;
                cachedLoaded = world.hasChunk(x >> 4, z >> 4);
            }
            if (!cachedLoaded) {
                unloaded++;
                continue;
            }
            BlockState existing = world.getBlockState(new BlockPos(x, y, z));
            if (!overwritable(existing) && !host.test(op.pos())) {
                collisions++;
                if (samples.size() < 5) {
                    samples.add(existing.getBlock().getName().getString() + " на " + x + " " + y + " " + z);
                }
            }
        }
        return new Result(ops.size(), unloaded, outOfWorld, collisions, samples);
    }

    /** Растения, которые не должны мешать постройке: цветы, тростник, бамбук, кактус, лианы, водоросли, грибы, посевы, саженцы. */
    static boolean vegetation(BlockState state) {
        return state.is(BlockTags.FLOWERS) || state.is(BlockTags.CROPS) || state.is(BlockTags.SAPLINGS) || state.is(BlockTags.REPLACEABLE)
                || state.is(Blocks.SUGAR_CANE) || state.is(Blocks.BAMBOO) || state.is(Blocks.BAMBOO_SAPLING) || state.is(Blocks.CACTUS)
                || state.is(Blocks.VINE) || state.is(Blocks.KELP) || state.is(Blocks.KELP_PLANT) || state.is(Blocks.LILY_PAD)
                || state.is(Blocks.BROWN_MUSHROOM) || state.is(Blocks.RED_MUSHROOM) || state.is(Blocks.PUMPKIN) || state.is(Blocks.MELON)
                || state.is(Blocks.DEAD_BUSH) || state.is(Blocks.SWEET_BERRY_BUSH) || state.is(Blocks.COCOA);
    }

    public static boolean overwritable(BlockState state) {
        return state.isAir()
                || state.canBeReplaced()
                || state.is(BlockTags.LEAVES)
                || state.is(BlockTags.DIRT)
                || state.is(BlockTags.BASE_STONE_OVERWORLD)
                || state.is(BlockTags.SAND)
                || state.is(Blocks.GRAVEL)
                // весь природный рельеф: всё, что копается лопатой (трава, земля, глина, снег, ил, мох и т. д.),
                // руды и деревья; постройка спокойно размещается поверх них
                || state.is(BlockTags.MINEABLE_WITH_SHOVEL)
                || state.is(BlockTags.SNOW)
                || state.is(BlockTags.ICE)
                || state.is(BlockTags.TERRACOTTA)
                || state.is(BlockTags.LOGS)
                || state.is(BlockTags.STONE_ORE_REPLACEABLES)
                || state.is(BlockTags.DEEPSLATE_ORE_REPLACEABLES)
                // руды (уголь, медь, железо… и глубинносланцевые) и сырые блоки рудных жил: без них в срезе холма торчат руды
                || state.is(BlockTags.COAL_ORES) || state.is(BlockTags.COPPER_ORES)
                || state.is(BlockTags.IRON_ORES) || state.is(BlockTags.GOLD_ORES)
                || state.is(BlockTags.REDSTONE_ORES) || state.is(BlockTags.LAPIS_ORES)
                || state.is(BlockTags.DIAMOND_ORES) || state.is(BlockTags.EMERALD_ORES)
                || state.is(Blocks.NETHER_QUARTZ_ORE) || state.is(Blocks.ANCIENT_DEBRIS)
                || state.is(Blocks.RAW_IRON_BLOCK) || state.is(Blocks.RAW_COPPER_BLOCK)
                || state.is(Blocks.MOSS_BLOCK) || state.is(Blocks.CLAY)
                || vegetation(state);
    }
}
