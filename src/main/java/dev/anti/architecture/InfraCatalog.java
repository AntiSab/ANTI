package dev.anti.architecture;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Доступ меню к образцам инфраструктуры: блоки покрытий и фонарей для значков в списках выбора. */
public final class InfraCatalog {
    private InfraCatalog() {}

    /** Различные блоки покрытия тротуара 1…18 (без свойств состояния), не больше {@code limit}. */
    public static List<String> pavingBlocks(int number, int limit) {
        String[][] tile = InfraSamples.paving(number);
        Set<String> out = new LinkedHashSet<>();
        if (tile != null) {
            for (String[] row : tile) {
                for (String state : row) {
                    out.add(block(state));
                }
            }
        }
        return limited(out, limit);
    }

    /** Характерные блоки фонаря 1…7: головки и лампы вперёд, затем стойка; не больше {@code limit}. */
    public static List<String> lampBlocks(int number, int limit) {
        InfraSamples.Lamp lamp = InfraSamples.lamp(number);
        Set<String> out = new LinkedHashSet<>();
        if (lamp != null) {
            for (String key : new String[] {"lantern", "lamp", "bulb", "end_rod", "daylight", "hopper", "anvil"}) {
                lamp.cells().stream().map(c -> block(c.state())).filter(b -> b.contains(key)).findFirst().ifPresent(out::add);
            }
            lamp.cells().stream().map(c -> block(c.state())).filter(b -> b.endsWith("_fence") || b.endsWith("_wall")).forEach(out::add);
        }
        return limited(out, limit);
    }

    /** Глубина остановки 1…6 от задней стенки до дороги, блоков: на столько нужен тротуар справа. */
    public static int stopDepth(int number) {
        InfraSamples.Stop stop = InfraSamples.stop(number);
        return stop == null ? 0 : stop.depth();
    }

    /** Характерные блоки остановки для значков списка. */
    public static List<String> stopBlocks(int number) {
        return switch (number) {
            case 1 -> List.of("minecraft:black_stained_glass_pane", "minecraft:white_concrete_slab", "minecraft:oak_slab");
            case 2 -> List.of("minecraft:pale_oak_shelf", "minecraft:black_stained_glass_pane", "minecraft:white_concrete_slab");
            case 3 -> List.of("minecraft:stone_brick_wall", "minecraft:smooth_stone_slab", "minecraft:oak_slab");
            case 4 -> List.of("minecraft:dark_oak_fence", "minecraft:smooth_stone_slab", "minecraft:lantern");
            case 5 -> List.of("minecraft:stripped_oak_log", "minecraft:oak_slab", "minecraft:lantern");
            case 6 -> List.of("minecraft:glass_pane", "minecraft:stone_brick_slab", "minecraft:birch_slab");
            default -> List.of();
        };
    }

    /** Значки материала остановки: стекло, крыша, скамья. */
    public static List<String> stopMaterialBlocks(int number) {
        return switch (number) {
            case 0 -> List.of("minecraft:black_stained_glass_pane", "minecraft:white_concrete_slab", "minecraft:oak_slab");
            case 1 -> List.of("minecraft:black_stained_glass_pane", "minecraft:white_concrete_slab", "minecraft:birch_slab");
            case 2 -> List.of("minecraft:black_stained_glass_pane", "minecraft:black_concrete_slab", "minecraft:dark_oak_slab");
            case 3 -> List.of("minecraft:blue_stained_glass_pane", "minecraft:blue_concrete_slab", "minecraft:spruce_slab");
            case 4 -> List.of("minecraft:red_stained_glass_pane", "minecraft:red_concrete_slab", "minecraft:dark_oak_slab");
            case 5 -> List.of("minecraft:light_gray_stained_glass_pane", "minecraft:brick_slab", "minecraft:acacia_slab");
            case 6 -> List.of("minecraft:green_stained_glass_pane", "minecraft:green_concrete_slab", "minecraft:jungle_slab");
            default -> List.of();
        };
    }

    private static List<String> limited(Set<String> blocks, int limit) {
        List<String> list = new ArrayList<>(blocks);
        return list.subList(0, Math.min(limit, list.size()));
    }

    private static String block(String state) {
        int open = state.indexOf('[');
        return open < 0 ? state : state.substring(0, open);
    }
}
