package dev.anti.materials;

/**
 * Родственные блоки по идентификатору: ступени, стена или панель из того же материала, что и исходный блок. Нужны, чтобы
 * ступени крыльца были из материала площадки, а стеклянные панели — в цвет стекла, без отдельной настройки в палитре.
 * Существование блока здесь не проверяется: если родственного блока нет в игре, применение палитры подставит запасной.
 */
public final class BlockFamilies {
    private BlockFamilies() {}

    public static final String STAIRS = "_stairs";
    public static final String WALL = "_wall";
    public static final String PANE = "_pane";
    public static final String TRAPDOOR = "_trapdoor";
    public static final String SHELF = "_shelf";
    public static final String SLAB = "_slab";
    public static final String FENCE_GATE = "_fence_gate";
    public static final String BUTTON = "_button";

    /** Суффикс-маркер: подобрать вид кирпича под цвет исходного блока (см. {@link #brickFor}). */
    public static final String BRICKS = "#brick";

    /**
     * Кирпич, подходящий по цвету к блоку: красные и терракотовые — обычный кирпич, песчаные и белые — кварцевый, серые —
     * каменный, чёрные — из чёрного камня, коричневые — саманный, багровые — красный незерский, зелёные — замшелый,
     * голубые — призмарин, бледные — из камня Края, прочие — туфовый.
     */
    public static String brickFor(String blockId) {
        String n = blockId.substring(blockId.indexOf(':') + 1);
        if (n.contains("crimson") || n.contains("nether") && n.contains("red")) {
            return "minecraft:red_nether_bricks";
        }
        if (n.contains("warped") || n.contains("nether") || n.contains("soul")) {
            return "minecraft:nether_bricks";
        }
        if (n.contains("red") || n.contains("brick") && !n.contains("stone") || n.contains("terracotta") || n.contains("orange")
                || n.contains("copper") || n.contains("acacia") || n.contains("cherry") || n.contains("pink")) {
            return "minecraft:bricks";
        }
        if (n.contains("black") || n.contains("deepslate") || n.contains("blackstone") || n.contains("basalt") || n.contains("obsidian")) {
            return "minecraft:polished_blackstone_bricks";
        }
        if (n.contains("mud") || n.contains("dark_oak") || n.contains("spruce") || n.contains("brown") || n.contains("mangrove")) {
            return "minecraft:mud_bricks";
        }
        if (n.contains("moss") || n.contains("green") || n.contains("lime") || n.contains("jungle")) {
            return "minecraft:mossy_stone_bricks";
        }
        if (n.contains("prismarine") || n.contains("blue") || n.contains("ice") || n.contains("cyan") || n.contains("warped")) {
            return "minecraft:prismarine_bricks";
        }
        if (n.contains("end_stone") || n.contains("purpur") || n.contains("purple") || n.contains("magenta")) {
            return "minecraft:end_stone_bricks";
        }
        if (n.contains("sand") || n.contains("quartz") || n.contains("white") || n.contains("calcite") || n.contains("birch")
                || n.contains("yellow") || n.contains("bamboo") || n.contains("snow") || n.contains("pale")) {
            return "minecraft:quartz_bricks";
        }
        if (n.contains("tuff")) {
            return "minecraft:tuff_bricks";
        }
        return "minecraft:stone_bricks";
    }

    /**
     * Вощёные медные прутья под цвет облицовки дома (по пожеланию игрока прутья только медные, стадия окисления — по
     * цвету): тёплые красные, оранжевые и коричневые стены — свежая медь; песочные, жёлтые и светлое дерево —
     * потемневшая; серые, зелёные и чёрные — позеленевшая; голубые, бирюзовые, синие и белые — окисленная.
     */
    public static String waxedCopperBarsFor(String facadeId) {
        String n = facadeId.substring(facadeId.indexOf(':') + 1);
        String stage;
        if (n.contains("cyan") || n.contains("blue") || n.contains("prismarine") || n.contains("warped") || n.contains("ice")
                || n.contains("white") || n.contains("quartz") || n.contains("calcite") || n.contains("snow")
                || n.contains("diorite") || n.contains("pale")) {
            stage = "oxidized_";
        } else if (n.contains("yellow") || n.contains("sand") || n.contains("birch") || n.contains("bamboo") || n.contains("gold")
                || n.contains("oak") && !n.contains("dark_oak") || n.contains("jungle") || n.contains("end_stone")
                || n.contains("hay")) {
            stage = "exposed_"; // песочные проверяются раньше каменных: песчаник — не серый камень
        } else if (n.contains("gray") || n.contains("green") || n.contains("lime") || n.contains("moss") || n.contains("black")
                || n.contains("stone") || n.contains("andesite") || n.contains("deepslate") || n.contains("tuff")
                || n.contains("basalt") || n.contains("cobble") || n.contains("emerald")) {
            stage = "weathered_";
        } else {
            stage = ""; // красные, оранжевые, розовые, коричневые, кирпич, терракота — свежая медь
        }
        return "minecraft:waxed_" + stage + "copper_bars";
    }

    /** Блок того же материала с суффиксом (_stairs, _wall, _pane). */
    public static String derive(String blockId, String suffix) {
        int colon = blockId.indexOf(':');
        String ns = colon < 0 ? "minecraft" : blockId.substring(0, colon);
        String n = colon < 0 ? blockId : blockId.substring(colon + 1);
        if (suffix.equals(BRICKS)) {
            return brickFor(blockId);
        }
        if (suffix.equals(PANE)) {
            return ns + ":" + (n.endsWith("_pane") ? n : n + "_pane");
        }
        String base;
        if (n.endsWith("_door")) {
            base = n.substring(0, n.length() - "_door".length()); // люк из того же дерева, что и дверь
        } else if (n.equals("smooth_stone") || n.equals("stone")) {
            base = suffix.equals(STAIRS) ? "stone" : "stone_brick";
        } else if (n.endsWith("_planks")) {
            base = n.substring(0, n.length() - "_planks".length());
        } else if (n.endsWith("_bricks")) {
            base = n.substring(0, n.length() - 1);
        } else if (n.endsWith("_tiles")) {
            base = n.substring(0, n.length() - 1);
        } else if (n.equals("bricks")) {
            base = "brick";
        } else if (n.endsWith("_block")) {
            base = n.substring(0, n.length() - "_block".length());
        } else if (n.startsWith("stripped_") && (n.endsWith("_log") || n.endsWith("_wood"))) {
            base = n.substring("stripped_".length(), n.lastIndexOf('_'));
        } else if (n.endsWith("_log") || n.endsWith("_wood") || n.endsWith("_stem") || n.endsWith("_hyphae")) {
            base = n.substring(0, n.lastIndexOf('_'));
        } else {
            base = n;
        }
        return ns + ":" + base + suffix;
    }
}
