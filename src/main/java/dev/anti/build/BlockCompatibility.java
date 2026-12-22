package dev.anti.build;

import java.util.Optional;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

/** Closest available vanilla equivalents for blocks referenced by newer ANTI templates. */
public final class BlockCompatibility {
    private BlockCompatibility() {}

    public static Optional<Block> find(String id) {
        Identifier identifier = Identifier.tryParse(id);
        if (identifier == null) {
            return Optional.empty();
        }
        Optional<Block> exact = BuiltInRegistries.BLOCK.getOptional(identifier);
        if (exact.isPresent() || !identifier.getNamespace().equals("minecraft")) {
            return exact;
        }
        String name = identifier.getPath();
        String replacement = switch (name) {
            case "black_concrete_slab" -> "polished_blackstone_slab";
            case "white_concrete_slab" -> "smooth_quartz_slab";
            case "blue_concrete_slab" -> "prismarine_brick_slab";
            case "green_concrete_slab" -> "prismarine_slab";
            case "red_concrete_slab" -> "red_sandstone_slab";
            case "white_concrete_wall" -> "diorite_wall";
            case "coral_block" -> "tube_coral_block";
            case "oxidized_copper_stairs" -> "oxidized_cut_copper_stairs";
            case "terracotta_stairs" -> "brick_stairs";
            case "sulfur_bricks" -> "sandstone";
            case "resin_bricks" -> "red_sandstone";
            case "iron_chain" -> "chain";
            case "exposed_lightning_rod", "weathered_lightning_rod", "oxidized_lightning_rod" -> "lightning_rod";
            case "oak_shelf" -> "oak_slab";
            case "spruce_shelf" -> "spruce_slab";
            case "pale_oak_shelf" -> "birch_slab";
            default -> name.startsWith("poplar_") ? "birch_" + name.substring(7)
                    : name.startsWith("pale_oak_") ? "birch_" + name.substring(9) : name;
        };
        return BuiltInRegistries.BLOCK.getOptional(Identifier.withDefaultNamespace(replacement));
    }
    /** Retain state properties supported by the replacement block. */
    public static BlockState fallbackState(String text) {
        int start = text.indexOf('[');
        String id = start < 0 ? text : text.substring(0, start);
        BlockState state = find(id).map(Block::defaultBlockState).orElse(null);
        if (state == null || start < 0 || !text.endsWith("]")) {
            return state;
        }
        for (String entry : text.substring(start + 1, text.length() - 1).split(",")) {
            String[] pair = entry.split("=", 2);
            if (pair.length != 2) {
                continue;
            }
            Property<?> property = state.getBlock().getStateDefinition().getProperty(pair[0]);
            if (property != null) {
                state = apply(state, property, pair[1]);
            }
        }
        return state;
    }

    private static <T extends Comparable<T>> BlockState apply(BlockState state, Property<T> property, String value) {
        return property.getValue(value).map(v -> state.setValue(property, v)).orElse(state);
    }
}
