package dev.anti.core;

/**
 * Архитектурная роль блока. Генератор оперирует ролями, а конкретный блок
 * назначается палитрой материалов на этапе применения к миру.
 */
public enum Role {
    FOUNDATION(BlockKind.FULL_BLOCK, "minecraft:stone_bricks"),
    STRUCTURE(BlockKind.FULL_BLOCK, "minecraft:light_gray_concrete"),
    FACADE_PRIMARY(BlockKind.FULL_BLOCK, "minecraft:white_concrete"),
    FACADE_SECONDARY(BlockKind.FULL_BLOCK, "minecraft:gray_concrete"),
    MURAL_SUN(BlockKind.FULL_BLOCK, "minecraft:yellow_concrete"),
    MURAL_RAY(BlockKind.FULL_BLOCK, "minecraft:orange_concrete"),
    MURAL_DARK(BlockKind.FULL_BLOCK, "minecraft:black_concrete"),
    MURAL_CREEPER(BlockKind.FULL_BLOCK, "minecraft:lime_concrete"),
    MURAL_ZOMBIE(BlockKind.FULL_BLOCK, "minecraft:green_concrete"),
    MURAL_BLUE(BlockKind.FULL_BLOCK, "minecraft:blue_concrete"),
    MURAL_RED(BlockKind.FULL_BLOCK, "minecraft:red_concrete"),
    MURAL_PINK(BlockKind.FULL_BLOCK, "minecraft:pink_concrete"),
    MURAL_PURPLE(BlockKind.FULL_BLOCK, "minecraft:purple_concrete"),
    MURAL_BROWN(BlockKind.FULL_BLOCK, "minecraft:brown_concrete"),
    MURAL_WHITE(BlockKind.FULL_BLOCK, "minecraft:white_concrete"),
    MURAL_CYAN(BlockKind.FULL_BLOCK, "minecraft:cyan_concrete"),
    MURAL_GRAY(BlockKind.FULL_BLOCK, "minecraft:gray_concrete"),
    MURAL_LBLUE(BlockKind.FULL_BLOCK, "minecraft:light_blue_concrete"),
    YARD_GRASS(BlockKind.FULL_BLOCK, "minecraft:grass_block"),
    YARD_LEAVES(BlockKind.FULL_BLOCK, "minecraft:oak_leaves"),
    YARD_MOSS(BlockKind.FULL_BLOCK, "minecraft:moss_block"),
    YARD_LOG(BlockKind.FULL_BLOCK, "minecraft:oak_log"),
    YARD_FENCE(BlockKind.CONNECTING, "minecraft:oak_fence"),
    WINDOW_PANE(BlockKind.CONNECTING, "minecraft:glass_pane"),
    WALL_POST(BlockKind.CONNECTING, "minecraft:stone_brick_wall"),
    PORCH_STAIRS(BlockKind.STAIRS, "minecraft:stone_brick_stairs"),
    MODERN_STAIRS(BlockKind.STAIRS, "minecraft:quartz_stairs"),
    BRICK_WALL(BlockKind.FULL_BLOCK, "minecraft:bricks"),
    STAIR_SNOW(BlockKind.FULL_BLOCK, "minecraft:powder_snow"),
    STAIR_CARPET(BlockKind.FULL_BLOCK, "minecraft:white_carpet"),
    /** Вертикальная лестница-скоба у стены (по образцу игрока «ЛЕсенка мини»): маленький дом, где марш не помещается. */
    LADDER(BlockKind.FACING, "minecraft:ladder"),
    FLOOR(BlockKind.FULL_BLOCK, "minecraft:smooth_stone"),
    WINDOW(BlockKind.FULL_BLOCK, "minecraft:glass"),
    DOOR(BlockKind.DOOR, "minecraft:spruce_door"),
    STAIRS(BlockKind.STAIRS, "minecraft:oak_stairs"),
    ROOF_STAIRS(BlockKind.STAIRS, "minecraft:deepslate_tile_stairs"),
    ROOF_BLOCK(BlockKind.FULL_BLOCK, "minecraft:deepslate_tiles"),
    ROOF_TRIM(BlockKind.FULL_BLOCK, "minecraft:polished_deepslate"),
    BALCONY_FLOOR(BlockKind.SLAB, "minecraft:smooth_stone_slab"),
    BALCONY_RAILING(BlockKind.CONNECTING, "minecraft:iron_bars"),
    BALCONY_DOOR(BlockKind.DOOR, "minecraft:oak_door"),
    AC_UNIT(BlockKind.FULL_BLOCK, "minecraft:iron_block"),
    AC_VENT(BlockKind.TRAPDOOR, "minecraft:iron_trapdoor"),
    /** Люк на фасаде: ставни и рамки окон, ламели над остеклением, перегородки (по образцам игрока). */
    SHUTTER(BlockKind.TRAPDOOR, "minecraft:spruce_trapdoor"),
    /** Деревянные рамки окон доходного дома (по образцам игрока): боковины из полок, арки и подоконники из ступеней, плиты. */
    FRAME_SHELF(BlockKind.FACING, "minecraft:spruce_shelf"),
    FRAME_STAIRS(BlockKind.STAIRS, "minecraft:spruce_stairs"),
    FRAME_SLAB(BlockKind.SLAB, "minecraft:spruce_slab"),
    /** Калитка в ограждении балкона (по образцам игрока). */
    BALCONY_GATE(BlockKind.FACING, "minecraft:spruce_fence_gate"),
    SILL(BlockKind.SLAB, "minecraft:stone_brick_slab"),
    INTERIOR_RAILING(BlockKind.CONNECTING, "minecraft:oak_fence"),
    /** Комплексы: полосатые навесы магазинов, кафе и прилавков (две чередующиеся ткани). */
    AWNING(BlockKind.FULL_BLOCK, "minecraft:red_wool"),
    AWNING_ALT(BlockKind.FULL_BLOCK, "minecraft:white_wool"),
    /** Комплексы: вода фонтанов, прудов и бассейнов. */
    WATER(BlockKind.FULL_BLOCK, "minecraft:water"),
    /** Комплексы: фонари на столбах. */
    LAMP(BlockKind.FULL_BLOCK, "minecraft:lantern"),
    /** Комплексы: садовые дорожки. */
    PATH(BlockKind.FULL_BLOCK, "minecraft:dirt_path"),
    /** Комплексы: цветы на клумбах (без палитры — смесь цветов). */
    PLANT(BlockKind.FULL_BLOCK, "minecraft:poppy"),
    /** Комплексы: ворота гаражей, складов и пожарных частей (открытые люки во весь проём). */
    GATE_PANEL(BlockKind.TRAPDOOR, "minecraft:iron_trapdoor"),
    /** Лавочки (по образцам игрока): кнопки на сиденье, цветная подушка-ковёр, костёр-сиденье. */
    BENCH_BUTTON(BlockKind.FACING, "minecraft:oak_button"),
    CUSHION(BlockKind.FULL_BLOCK, "minecraft:red_carpet"),
    CAMPFIRE_SEAT(BlockKind.FACING, "minecraft:campfire"),
    /** Деревья по образцам (библиотека TreeLibrary): ствол и ветви, крона; конкретный блок задаёт ключ операции. */
    /** Интерьер: кровати (две клетки: изголовье и изножье); без своего цвета в палитре — у каждой квартиры свой. */
    BED(BlockKind.FACING, "minecraft:white_bed"),
    /** Интерьер квартир: книжные полки, плита, мойка и ванна, холодильник и стиральная машина, ковёр, цветок в горшке, столешница. */
    /** Интерьер квартир из дерева входной двери: межкомнатные двери, стулья, столы, шкафы и полки. */
    /** Мебель по образцам комнат игрока: блок в точном состоянии образца (ключ — RoomTemplates.state), поворот — facing. */
    FURNITURE(BlockKind.FULL_BLOCK, "minecraft:oak_planks"),
    INTERIOR_DOOR(BlockKind.DOOR, "minecraft:oak_door"),
    CHAIR(BlockKind.STAIRS, "minecraft:oak_stairs"),
    TABLE(BlockKind.SLAB, "minecraft:oak_slab"),
    CABINET(BlockKind.FACING, "minecraft:oak_shelf"),
    /** Интерьер квартир: телевизор, игрушки (цвет разный). */
    TV(BlockKind.FULL_BLOCK, "minecraft:black_concrete"),
    TOY(BlockKind.FULL_BLOCK, "minecraft:red_wool"),
    BOOKSHELF(BlockKind.FULL_BLOCK, "minecraft:bookshelf"),
    STOVE(BlockKind.FACING, "minecraft:smoker"),
    SINK(BlockKind.FULL_BLOCK, "minecraft:water_cauldron"),
    APPLIANCE(BlockKind.FULL_BLOCK, "minecraft:iron_block"),
    RUG(BlockKind.FULL_BLOCK, "minecraft:red_carpet"),
    POT_PLANT(BlockKind.FULL_BLOCK, "minecraft:potted_azalea_bush"),
    COUNTER(BlockKind.FULL_BLOCK, "minecraft:smooth_quartz"),
    /** Подсыпка под газоном и дорожками при посадке на рельеф. */
    TERRAIN_FILL(BlockKind.FULL_BLOCK, "minecraft:dirt"),
    /** Урна у лавочки (котёл). */
    TRASH_BIN(BlockKind.FULL_BLOCK, "minecraft:cauldron"),
    /** Изоляторы трансформаторов и подстанций (громоотвод торчит вверх). */
    INSULATOR(BlockKind.FULL_BLOCK, "minecraft:lightning_rod"),
    TREE_TRUNK(BlockKind.FULL_BLOCK, "minecraft:oak_log"),
    TREE_CROWN(BlockKind.FULL_BLOCK, "minecraft:oak_leaves"),
    AIR(BlockKind.AIR, "minecraft:air");

    private final BlockKind kind;
    private final String defaultBlockId;

    Role(BlockKind kind, String defaultBlockId) {
        this.kind = kind;
        this.defaultBlockId = defaultBlockId;
    }

    public BlockKind kind() {
        return kind;
    }

    /** Запасной блок, если назначенный отсутствует или несовместим. */
    public String defaultBlockId() {
        return defaultBlockId;
    }

    /** Имя роли в JSON-палитрах: нижний регистр. */
    public String jsonName() {
        return name().toLowerCase();
    }
}
