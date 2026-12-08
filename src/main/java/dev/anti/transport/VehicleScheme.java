package dev.anti.transport;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Перекраска машины: цвет кузова и тон нейтральных материалов. Образцы игрока выходят парами «тёмная — светлая» (глубинный
 * сланец, чёрный бетон, тёмный дуб — против диорита, кварца, белой шерсти, берёзы), а цвет задаёт яркий бетон, шерсть и ковёр;
 * схема воспроизводит обе оси. Работает по строкам состояний блока, поэтому не знает про Minecraft; каждая замена —
 * существующий блок (в таблицах только пары, у которых есть и плита, и ступени, и стена там, где они нужны).
 *
 * @param tone точное состояние материалов: как в образце, тёмное или светлое
 * @param dye  цвет кузова вместо яркого цвета образца (имя красителя без префикса: «red», «light_blue»); null — как в образце
 */
public record VehicleScheme(Tone tone, String dye) {
    public enum Tone { ORIGINAL, DARK, LIGHT }

    public static final VehicleScheme ORIGINAL = new VehicleScheme(Tone.ORIGINAL, null);

    /** Красители по порядку блоков Minecraft. */
    public static final List<String> DYES = List.of("white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray",
            "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black");

    /** Вещи, которые красятся красителем: суффикс имени блока после цвета. */
    private static final List<String> DYED = List.of("concrete_powder", "concrete", "wool", "carpet", "terracotta",
            "glazed_terracotta", "shulker_box", "stained_glass_pane", "stained_glass");

    /** Тёмные материалы → светлые; каждое имя — полное имя блока без «minecraft:». */
    private static final String[][] DARK_TO_LIGHT = {
            {"black_concrete", "white_concrete"}, {"black_concrete_powder", "white_concrete_powder"},
            {"black_wool", "white_wool"}, {"black_carpet", "white_carpet"},
            {"gray_concrete", "light_gray_concrete"}, {"gray_concrete_powder", "light_gray_concrete_powder"},
            {"gray_wool", "light_gray_wool"}, {"gray_carpet", "light_gray_carpet"},
            {"dark_oak_wall_sign", "birch_wall_sign"}, {"dark_oak_trapdoor", "iron_trapdoor"}, {"dark_oak_button", "birch_button"},
            {"dark_oak_fence_gate", "birch_fence_gate"}, {"dark_oak_pressure_plate", "birch_pressure_plate"},
            {"dark_oak_slab", "birch_slab"}, {"dark_oak_stairs", "birch_stairs"}, {"dark_oak_door", "birch_door"},
            {"polished_deepslate", "polished_diorite"}, {"polished_deepslate_slab", "polished_diorite_slab"},
            {"polished_deepslate_stairs", "polished_diorite_stairs"}, {"polished_deepslate_wall", "diorite_wall"},
            {"deepslate_tiles", "polished_andesite"}, {"deepslate_tile_slab", "polished_andesite_slab"},
            {"deepslate_tile_stairs", "polished_andesite_stairs"}, {"deepslate_tile_wall", "andesite_wall"},
            {"cobbled_deepslate", "andesite"}, {"cobbled_deepslate_slab", "andesite_slab"},
            {"cobbled_deepslate_stairs", "andesite_stairs"}, {"cobbled_deepslate_wall", "andesite_wall"},
            {"deepslate_bricks", "stone_bricks"}, {"deepslate_brick_slab", "stone_brick_slab"},
            {"deepslate_brick_stairs", "stone_brick_stairs"}, {"deepslate_brick_wall", "stone_brick_wall"},
            {"blackstone", "andesite"}, {"blackstone_slab", "andesite_slab"}, {"blackstone_stairs", "andesite_stairs"},
            {"blackstone_wall", "andesite_wall"},
            {"polished_blackstone", "polished_andesite"}, {"polished_blackstone_slab", "polished_andesite_slab"},
            {"polished_blackstone_stairs", "polished_andesite_stairs"}, {"polished_blackstone_wall", "andesite_wall"},
            {"polished_blackstone_button", "birch_button"}, {"chiseled_polished_blackstone", "chiseled_stone_bricks"},
            {"polished_basalt", "quartz_pillar"}, {"wither_skeleton_skull", "skeleton_skull"},
            {"wither_skeleton_wall_skull", "skeleton_wall_skull"},
    };

    private static final Map<String, String> TO_LIGHT = new HashMap<>();
    private static final Map<String, String> TO_DARK = new HashMap<>();

    static {
        for (String[] pair : DARK_TO_LIGHT) {
            TO_LIGHT.put(pair[0], pair[1]);
            TO_DARK.putIfAbsent(pair[1], pair[0]); // у светлого материала несколько тёмных — берётся первый в таблице
        }
    }

    /** Краситель блока («red» у red_concrete_powder) или null, если блок не красится. */
    public static String dyeOf(String state) {
        String name = baseName(state);
        for (String suffix : DYED) {
            if (name.endsWith("_" + suffix)) {
                String dye = name.substring(0, name.length() - suffix.length() - 1);
                if (DYES.contains(dye)) {
                    return dye;
                }
            }
        }
        return null;
    }

    /** Яркий ли краситель: не белый, не серые и не чёрный — именно они задают «цвет машины». */
    public static boolean isChromatic(String dye) {
        return !dye.equals("white") && !dye.equals("gray") && !dye.equals("light_gray") && !dye.equals("black");
    }

    static String baseName(String state) {
        int bracket = state.indexOf('[');
        String name = bracket < 0 ? state : state.substring(0, bracket);
        return name.startsWith("minecraft:") ? name.substring("minecraft:".length()) : name;
    }

    /**
     * Состояние блока после перекраски. accent — яркий цвет образца (см. {@link VehicleModel#accentDye()}); если он null, цвет
     * кузова менять нечего.
     */
    public String apply(String state, String accent) {
        return applyAll(state, accent == null ? Set.of() : Set.of(accent));
    }

    /** То же для моделей, у которых перекрашивается несколько красителей сразу (см. {@link VehicleModel#accentDyes()}). */
    public String applyAll(String state, Set<String> accents) {
        return solid(recolor(state, accents));
    }

    /**
     * Сухой бетон в машине заменяется обычным того же цвета: порошок — падающий блок, и в воздухе (над колёсами, в кузове
     * без опоры) он осыпается на землю, а у образцов игрока он стоит именно так.
     */
    private static String solid(String state) {
        String name = baseName(state);
        if (!name.endsWith("_concrete_powder")) {
            return state;
        }
        String props = state.indexOf('[') < 0 ? "" : state.substring(state.indexOf('['));
        return "minecraft:" + name.substring(0, name.length() - "_powder".length()) + props;
    }

    /** Белые цельные блоки, что идут под выбранный цвет вместе с белым красителем: кварц и снег — основной материал белых самолётов и поездов. */
    private static final Set<String> WHITE_FULL = Set.of("smooth_quartz", "quartz_block", "quartz_bricks", "snow_block");

    private String recolor(String state, Set<String> accents) {
        String name = baseName(state);
        String props = state.indexOf('[') < 0 ? "" : state.substring(state.indexOf('['));
        if (dye != null && !accents.isEmpty()) {
            String own = dyeOf(state);
            // у нейтрального кузова (чёрный, белый, серый) стёкла не перекрашиваются: тонировка остаётся
            boolean tint = accents.stream().noneMatch(VehicleScheme::isChromatic) && name.contains("stained_glass");
            if (own != null && accents.contains(own) && !tint) {
                String suffix = name.substring(own.length() + 1);
                return "minecraft:" + dye + "_" + suffix + props;
            }
            if (accents.contains("white") && WHITE_FULL.contains(name)) {
                return "minecraft:" + dye + "_concrete";
            }
        }
        if (tone == Tone.LIGHT && TO_LIGHT.containsKey(name)) {
            return "minecraft:" + TO_LIGHT.get(name) + props;
        }
        if (tone == Tone.DARK && TO_DARK.containsKey(name)) {
            return "minecraft:" + TO_DARK.get(name) + props;
        }
        return state;
    }
}
