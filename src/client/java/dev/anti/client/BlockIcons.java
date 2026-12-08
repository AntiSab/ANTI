package dev.anti.client;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;

import java.util.Optional;

/** Значки блоков для списков: предмет блока, а если у блока предмета нет — квадрат цвета блока на карте. */
final class BlockIcons {
    private BlockIcons() {}

    static Optional<Block> find(String id) {
        Identifier identifier = Identifier.tryParse(id);
        return identifier == null ? Optional.empty() : BuiltInRegistries.BLOCK.getOptional(identifier);
    }

    static String idOf(Block block) {
        return BuiltInRegistries.BLOCK.getKey(block).toString();
    }

    static ItemStack stackOf(Block block) {
        return block == Blocks.AIR || block.asItem() == net.minecraft.world.item.Items.AIR
                ? ItemStack.EMPTY : new ItemStack(block.asItem());
    }

    static int mapColor(Block block) {
        return 0xFF000000 | block.defaultMapColor().col;
    }

    static void draw(GuiGraphicsExtractor ctx, ItemStack stack, int color, int x, int y) {
        if (!stack.isEmpty()) {
            ctx.item(stack, x, y);
        } else {
            ctx.fill(x, y, x + 16, y + 16, color);
        }
    }

    /** Блок из реестра с уже подготовленными данными для строки списка. */
    record Entry(Block block, String id, ItemStack stack, int color, String lowerName) {
        static Entry of(Block block) {
            return new Entry(block, idOf(block), stackOf(block), mapColor(block),
                    block.getName().getString().toLowerCase());
        }
    }
}
