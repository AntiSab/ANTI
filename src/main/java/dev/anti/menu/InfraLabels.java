package dev.anti.menu;

/** Названия образцов инфраструктуры для меню: покрытия тротуара (1…18) и фонари (1…7); 0 — выбор по seed. */
public final class InfraLabels {
    private InfraLabels() {}

    private static final String[] PAVINGS = {"по seed", "гладкий камень", "резной туф", "тёмный призмарин", "роговой коралл",
            "пузырчатый коралл", "мозговой коралл", "глина", "каменный кирпич и камень", "каменный кирпич и андезит",
            "смоляной кирпич", "серный кирпич", "призмарин", "гравий", "песок", "грязевой кирпич", "камень",
            "корневая земля и гравий", "смешанное"};

    private static final String[] LAMPS = {"по seed", "дубовый, подвесные фонари", "дубовый, воронки и лампы",
            "тополь, морской фонарь", "акация, медная лампа", "тополь, красная лампа", "искажённый, морской фонарь",
            "высокая мачта"};

    /** Блок-значок ограды для списка выбора; пусто — без ограды. */
    public static java.util.List<String> fenceBlocks(dev.anti.config.InfraOptions.Fence fence) {
        return switch (fence) {
            case NONE -> java.util.List.of();
            case BARS -> java.util.List.of("minecraft:iron_bars");
            case WALL -> java.util.List.of("minecraft:stone_brick_wall");
            case MUD_WALL -> java.util.List.of("minecraft:mud_brick_wall");
            case PRISMARINE_WALL -> java.util.List.of("minecraft:prismarine_wall");
            case BLACKSTONE_WALL -> java.util.List.of("minecraft:blackstone_wall");
            case OAK_FENCE -> java.util.List.of("minecraft:oak_fence");
            case ACACIA_FENCE -> java.util.List.of("minecraft:acacia_fence");
            case WARPED_FENCE -> java.util.List.of("minecraft:warped_fence");
            case HEDGE, HEDGE_TALL -> java.util.List.of("minecraft:flowering_azalea_leaves");
        };
    }

    private static final String[] STOPS = {"по seed", "современная, стекло", "современная, полки", "советская",
            "лёгкий навес", "деревянная", "стеклянный павильон"};

    private static final String[] STOP_MATERIALS = {"как в образце", "светлое дерево", "тёмное", "синее", "красное", "кирпичное",
            "зелёное"};

    public static String stop(int number) {
        return STOPS[Math.max(0, Math.min(STOPS.length - 1, number))];
    }

    public static String stopMaterial(int number) {
        return dev.anti.lang.Lang.tr(STOP_MATERIALS[Math.max(0, Math.min(STOP_MATERIALS.length - 1, number))]);
    }

    public static String paving(int number) {
        return dev.anti.lang.Lang.tr(PAVINGS[Math.max(0, Math.min(PAVINGS.length - 1, number))]);
    }

    public static String lamp(int number) {
        return dev.anti.lang.Lang.tr(LAMPS[Math.max(0, Math.min(LAMPS.length - 1, number))]);
    }
}
