package dev.anti.architecture;

import java.util.List;
import java.util.Map;

/**
 * Материалы автобусных остановок: готовые наборы замен блоков образца (стекло, плиты крыши и скамей, стойки). Номер 0 — как в
 * образце игрока без замен. Меняется только название блока, состояние (стороны, половины, направления) сохраняется.
 */
final class StopMaterials {
    private StopMaterials() {}

    static final int COUNT = 6;

    private static final List<Map<String, String>> PRESETS = List.of(
            // 1 светлое дерево
            Map.of("oak_slab", "birch_slab", "spruce_slab", "birch_slab", "stripped_oak_log", "stripped_birch_log",
                    "dark_oak_fence", "birch_fence", "oak_planks", "birch_planks"),
            // 2 тёмное
            Map.ofEntries(Map.entry("white_concrete_slab", "black_concrete_slab"), Map.entry("smooth_stone_slab", "polished_deepslate_slab"),
                    Map.entry("oak_slab", "dark_oak_slab"), Map.entry("spruce_slab", "dark_oak_slab"), Map.entry("birch_slab", "dark_oak_slab"),
                    Map.entry("stone_brick_wall", "blackstone_wall"), Map.entry("stone_brick_slab", "polished_blackstone_brick_slab"),
                    Map.entry("stripped_oak_log", "stripped_dark_oak_log"), Map.entry("glass_pane", "black_stained_glass_pane"),
                    Map.entry("oak_planks", "dark_oak_planks")),
            // 3 синее
            Map.ofEntries(Map.entry("black_stained_glass_pane", "blue_stained_glass_pane"), Map.entry("glass_pane", "light_blue_stained_glass_pane"),
                    Map.entry("white_concrete_slab", "blue_concrete_slab"), Map.entry("oak_slab", "spruce_slab"), Map.entry("birch_slab", "spruce_slab"),
                    Map.entry("oak_planks", "spruce_planks")),
            // 4 красное
            Map.ofEntries(Map.entry("black_stained_glass_pane", "red_stained_glass_pane"), Map.entry("glass_pane", "red_stained_glass_pane"),
                    Map.entry("white_concrete_slab", "red_concrete_slab"), Map.entry("smooth_stone_slab", "red_nether_brick_slab"),
                    Map.entry("stone_brick_slab", "red_nether_brick_slab"), Map.entry("stone_brick_wall", "red_nether_brick_wall"),
                    Map.entry("oak_slab", "dark_oak_slab"), Map.entry("birch_slab", "dark_oak_slab"), Map.entry("oak_planks", "dark_oak_planks")),
            // 5 кирпичное
            Map.ofEntries(Map.entry("black_stained_glass_pane", "light_gray_stained_glass_pane"), Map.entry("glass_pane", "light_gray_stained_glass_pane"),
                    Map.entry("white_concrete_slab", "brick_slab"), Map.entry("smooth_stone_slab", "brick_slab"),
                    Map.entry("stone_brick_slab", "brick_slab"), Map.entry("stone_brick_wall", "brick_wall"),
                    Map.entry("oak_slab", "acacia_slab"), Map.entry("birch_slab", "acacia_slab"), Map.entry("spruce_slab", "acacia_slab"),
                    Map.entry("stripped_oak_log", "stripped_acacia_log"), Map.entry("dark_oak_fence", "acacia_fence"),
                    Map.entry("oak_planks", "acacia_planks")),
            // 6 зелёное
            Map.ofEntries(Map.entry("black_stained_glass_pane", "green_stained_glass_pane"), Map.entry("glass_pane", "green_stained_glass_pane"),
                    Map.entry("white_concrete_slab", "green_concrete_slab"), Map.entry("smooth_stone_slab", "mossy_stone_brick_slab"),
                    Map.entry("stone_brick_slab", "mossy_stone_brick_slab"), Map.entry("stone_brick_wall", "mossy_stone_brick_wall"),
                    Map.entry("oak_slab", "jungle_slab"), Map.entry("birch_slab", "jungle_slab"), Map.entry("spruce_slab", "jungle_slab"),
                    Map.entry("stripped_oak_log", "stripped_jungle_log"), Map.entry("dark_oak_fence", "jungle_fence"),
                    Map.entry("oak_planks", "jungle_planks")));

    /** Состояние блока остановки с заменой по набору preset (0 — без замен). */
    static String apply(int preset, String state) {
        if (preset <= 0 || preset > PRESETS.size()) {
            return state;
        }
        int open = state.indexOf('[');
        String id = open < 0 ? state : state.substring(0, open);
        String name = id.startsWith("minecraft:") ? id.substring(10) : id;
        String swap = PRESETS.get(preset - 1).get(name);
        return swap == null ? state : "minecraft:" + swap + (open < 0 ? "" : state.substring(open));
    }
}
