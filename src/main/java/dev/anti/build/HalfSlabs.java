package dev.anti.build;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;

/**
 * Плита для полублочной ступени дороги поверх блока покрытия: родня блока под ней, а у бетона и прочих блоков без своей
 * плиты — тёмная или светлая каменная плита по цвету. Общее для мира «Город» и для дорог, поставленных на рельеф.
 */
public final class HalfSlabs {
    private HalfSlabs() {}

    public static Block of(Block surface) {
        String id = BuiltInRegistries.BLOCK.getKey(surface).getPath();
        for (String candidate : new String[] {id + "_slab", id.replace("_block", "") + "_slab", id.replace("bricks", "brick") + "_slab",
                id.replace("planks", "slab")}) {
            Block block = BuiltInRegistries.BLOCK.getOptional(Identifier.fromNamespaceAndPath("minecraft", candidate)).orElse(null);
            if (block instanceof SlabBlock) {
                return block;
            }
        }
        int rgb = surface.defaultMapColor().col;
        int luma = ((rgb >> 16 & 255) * 3 + (rgb >> 8 & 255) * 6 + (rgb & 255)) / 10;
        return luma < 90 ? Blocks.POLISHED_BLACKSTONE_SLAB : Blocks.SMOOTH_STONE_SLAB;
    }
}
