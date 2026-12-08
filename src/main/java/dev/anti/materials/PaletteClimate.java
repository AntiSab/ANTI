package dev.anti.materials;

import dev.anti.core.Role;

import java.util.List;

/** Климат палитры по цвету её фасада и кровли: от него зависят породы деревьев вокруг дома. */
public enum PaletteClimate {
    /** Тёплая палитра (терракота, кирпич, песок, оранжевый): пальмы и тропические деревья. */
    WARM,
    /** Холодная палитра (синий, голубой, лёд, ель): ели. */
    COLD,
    /** Нейтральная: дуб, берёза и тёмный дуб. */
    NEUTRAL;

    private static final List<String> WARM_WORDS = List.of("red", "orange", "yellow", "brown", "pink", "sand", "brick", "nether",
            "acacia", "mangrove", "copper", "gold", "honey", "jungle", "bamboo", "terracotta", "mud", "cherry");
    private static final List<String> COLD_WORDS = List.of("blue", "cyan", "ice", "snow", "spruce", "prismarine", "warped",
            "purple", "lapis", "powder", "tuff", "calcite");
    /** Нейтральные цвета «терракоты» не греют. */
    private static final List<String> NEUTRAL_TERRACOTTA = List.of("white_terracotta", "gray_terracotta", "black_terracotta",
            "light_gray_terracotta", "light_blue_terracotta", "blue_terracotta", "cyan_terracotta", "purple_terracotta");

    /** Климат палитры: считаются тёплые и холодные блоки фасада, кровли, цоколя и угловых столбов. */
    public static PaletteClimate of(Palette palette) {
        if (palette == null) {
            return NEUTRAL;
        }
        int score = 0;
        for (Role role : new Role[] {Role.FACADE_PRIMARY, Role.FACADE_SECONDARY, Role.ROOF_BLOCK, Role.ROOF_STAIRS, Role.FOUNDATION,
                Role.STRUCTURE}) {
            for (String id : palette.candidateBlocks(role)) {
                score += mark(id);
            }
        }
        return score >= 2 ? WARM : score <= -2 ? COLD : NEUTRAL;
    }

    /** +1 тёплый блок, −1 холодный, 0 нейтральный. */
    static int mark(String id) {
        String name = id.startsWith("minecraft:") ? id.substring(10) : id;
        for (String w : COLD_WORDS) {
            if (name.contains(w)) {
                return -1;
            }
        }
        if (NEUTRAL_TERRACOTTA.stream().anyMatch(name::contains)) {
            return 0;
        }
        for (String w : WARM_WORDS) {
            if (name.contains(w)) {
                return 1;
            }
        }
        return 0;
    }
}
