package dev.anti.architecture;

import dev.anti.core.BlockOp;
import dev.anti.core.Facing;
import dev.anti.core.Role;
import dev.anti.core.Variant;

/**
 * Балконы по образцам игрока (схема «Балконы»). Плита пола на ширину проёма и глубину dep, ограждение по переднему
 * краю и бокам — у каждого стиля своё: прутья, забор, каменные столбики по углам с прутьями или калиткой, открытые
 * люки по кромке плиты, стекло с люком-поручнем, полки, камень с плитой или люком сверху; у части стилей — крыша.
 * Материалы — роли палитры дома: стекло — стеклянные панели (в цвет окон), плиты — плиты балкона, люки, ступени,
 * полки и калитки — из дерева двери, прутья, забор и каменные столбики — свои роли.
 *
 * Координаты задаёт {@link Axes}: a — вдоль стены, q — наружу от её плоскости (q = 1 — первая клетка перед стеной).
 * Блоки ставятся только в свободные клетки (кроме пола и ограждения на самой площадке, место под которые проверяет
 * вызывающий). Стили с «золотым» маркером образца — для современных домов, с «алмазным» — для частных и панелек.
 */
final class BalconyKit {
    private BalconyKit() {}

    enum Style {
        // алмазные (частные дома и панельки)
        BARS, FENCE, WALL_BARS, WALL_GATE, PANELS, WALL_GLASS, SHELF_GLASS_ROOF, SHELVES, WALL_SLAB, WALL_TRAPDOOR,
        // золотые (современные дома)
        GLASS, GLASS_TALL, STAIR_GLASS_ROOF, TRAPDOOR_GLASS;

        static final Style[] DIAMOND = {BARS, FENCE, WALL_BARS, WALL_GATE, PANELS, WALL_GLASS, SHELF_GLASS_ROOF, SHELVES,
                WALL_SLAB, WALL_TRAPDOOR};
        static final Style[] GOLD = {GLASS, GLASS_TALL, STAIR_GLASS_ROOF, TRAPDOOR_GLASS};

        /** Стиль на всё здание: одинаковые балконы по фасаду, вид зависит от seed. */
        static Style pick(long seed, boolean modern) {
            Style[] set = modern ? GOLD : DIAMOND;
            long h = seed * 0x9E3779B97F4A7C15L + 0xBA1C0L;
            h ^= h >>> 29;
            return set[(int) Math.floorMod(h, (long) set.length)];
        }
    }

    /** Куда писать блоки (сетка здания). */
    interface Sink {
        BlockOp get(int x, int y, int z);

        void put(int x, int y, int z, Role role, Facing facing, Variant variant, int key);

        void remove(int x, int y, int z);
    }

    /** Оси стены: клетка (a, q) → мировые x, z; out — наружу от стены. */
    interface Axes {
        int x(int a, int q);

        int z(int a, int q);

        Facing out();
    }

    /**
     * Пол на q = 1..dep и ограждение по стилю. Пол у стиля «люки и стекло» — закрытые люки в верхней половине клетки,
     * у остальных — плиты балкона. Высота ограждения и крыши ограничена этажом: всё ниже следующего перекрытия.
     */
    static void build(Sink s, Axes ax, Style st, int aL, int aR, int dep, int sY, int fh, int key) {
        Facing out = ax.out();
        Facing right = along(ax, aL), left = right.opposite();
        int top = sY + fh - 1; // последний ряд этажа
        // соседний балкон вплотную: одна общая площадка, без боковых ограждений и угловых столбиков на стыке
        boolean edge = st == Style.PANELS || st == Style.SHELVES || st == Style.SHELF_GLASS_ROOF;
        // перекрытие (простенок в блок): крайняя колонка уже площадка соседа — её ограждение тоже снимается
        boolean overL = deck(s, ax, aL, sY), overR = deck(s, ax, aR, sY);
        boolean joinL = overL || deck(s, ax, aL - 1, sY), joinR = overR || deck(s, ax, aR + 1, sY);
        if (joinL) {
            unjoin(s, ax, st, overL ? aL : aL - 1, dep, sY, top, edge, key, left, right);
        }
        if (joinR) {
            unjoin(s, ax, st, overR ? aR : aR + 1, dep, sY, top, edge, key, left, right);
        }
        for (int a = aL; a <= aR; a++) {
            for (int q = 1; q <= dep; q++) {
                if (st == Style.TRAPDOOR_GLASS) {
                    put(s, ax, a, q, sY, Role.SHUTTER, out, Variant.TRAPDOOR_TOP, key, true);
                } else {
                    put(s, ax, a, q, sY, Role.BALCONY_FLOOR, Facing.NORTH, Variant.SLAB_TOP, key, true);
                }
            }
        }
        // ограждение на площадке: передний ряд q = dep и боковые колонки q < dep
        switch (st) {
            case PANELS, SHELVES, SHELF_GLASS_ROOF -> edgeRail(s, ax, st, aL, aR, dep, sY, top, key, out, left, right, joinL, joinR);
            default -> {
                for (int a = aL; a <= aR; a++) {
                    boolean corner = a == aL && !joinL || a == aR && !joinR;
                    rail(s, ax, st, a, dep, corner, true, a == aL && !joinL ? left : a == aR && !joinR ? right : out, sY, top, key);
                }
                for (int q = 1; q < dep; q++) {
                    if (!joinL) {
                        rail(s, ax, st, aL, q, false, false, left, sY, top, key);
                    }
                    if (!joinR) {
                        rail(s, ax, st, aR, q, false, false, right, sY, top, key);
                    }
                }
                if (st == Style.STAIR_GLASS_ROOF) {
                    roof(s, ax, aL, aR, dep, sY + 4, top, key, out, left, right, true);
                }
            }
        }
    }

    /** Клетка ограждения на площадке: front — передний ряд, corner — его угол, side — куда смотрит наружу. */
    private static void rail(Sink s, Axes ax, Style st, int a, int q, boolean corner, boolean front, Facing side, int sY,
                             int top, int key) {
        Facing gateFacing = front ? ax.out().opposite() : side; // калитка поперёк линии ограждения
        switch (st) {
            case BARS -> put(s, ax, a, q, sY + 1, Role.BALCONY_RAILING, Facing.NORTH, Variant.NONE, key, true);
            case FENCE -> put(s, ax, a, q, sY + 1, Role.INTERIOR_RAILING, Facing.NORTH, Variant.NONE, key, true);
            case WALL_BARS -> put(s, ax, a, q, sY + 1, corner ? Role.WALL_POST : Role.BALCONY_RAILING, Facing.NORTH,
                    Variant.NONE, key, true);
            case WALL_GATE -> {
                if (corner) {
                    put(s, ax, a, q, sY + 1, Role.WALL_POST, Facing.NORTH, Variant.NONE, key, true);
                } else {
                    put(s, ax, a, q, sY + 1, Role.BALCONY_GATE, gateFacing, Variant.NONE, key, true);
                }
            }
            case WALL_SLAB -> {
                put(s, ax, a, q, sY + 1, Role.WALL_POST, Facing.NORTH, Variant.NONE, key, true);
                put(s, ax, a, q, sY + 2, Role.SILL, Facing.NORTH, Variant.SLAB_BOTTOM, key, false);
            }
            case WALL_TRAPDOOR -> {
                put(s, ax, a, q, sY + 1, Role.WALL_POST, Facing.NORTH, Variant.NONE, key, true);
                put(s, ax, a, q, sY + 2, Role.SHUTTER, ax.out(), Variant.TRAPDOOR_BOTTOM, key, false);
            }
            case WALL_GLASS -> {
                put(s, ax, a, q, sY + 1, Role.WALL_POST, Facing.NORTH, Variant.NONE, key, true);
                glass(s, ax, a, q, sY + 2, Math.min(sY + 2, top - 1), top, key);
            }
            case GLASS -> glass(s, ax, a, q, sY + 1, Math.min(sY + 2, top - 1), top, key);
            case GLASS_TALL, TRAPDOOR_GLASS -> glass(s, ax, a, q, sY + 1, Math.min(sY + 3, top - 1), top, key);
            case STAIR_GLASS_ROOF -> {
                put(s, ax, a, q, sY + 1, Role.FRAME_STAIRS, side, Variant.NONE, key, true);
                for (int y = sY + 2; y <= Math.min(sY + 3, top - 1); y++) {
                    put(s, ax, a, q, y, Role.WINDOW_PANE, Facing.NORTH, Variant.NONE, key, false);
                }
            }
            default -> { }
        }
    }

    /** Стеклянное ограждение y0..y1 и люк-поручень над ним (у высокого стекла — плита). */
    private static void glass(Sink s, Axes ax, int a, int q, int y0, int y1, int top, int key) {
        for (int y = y0; y <= y1; y++) {
            put(s, ax, a, q, y, Role.WINDOW_PANE, Facing.NORTH, Variant.NONE, key, y == y0);
        }
        if (y1 + 1 <= top) {
            put(s, ax, a, q, y1 + 1, Role.SHUTTER, ax.out(), Variant.TRAPDOOR_BOTTOM, key, false);
        }
    }

    /**
     * Ограждение по кромке плиты (люки, полки): передний ряд стоит в клетках q = dep + 1 полотном к плите, боковые —
     * на крайних клетках площадки полотном наружу. У полок со стеклом сверху два ряда стекла и крыша.
     */
    private static void edgeRail(Sink s, Axes ax, Style st, int aL, int aR, int dep, int sY, int top, int key, Facing out,
                                 Facing left, Facing right, boolean joinL, boolean joinR) {
        int fq = dep + 1;
        for (int a = aL; a <= aR; a++) {
            boolean corner = a == aL && !joinL || a == aR && !joinR;
            switch (st) {
                case PANELS -> put(s, ax, a, fq, sY + 1, Role.SHUTTER, out, Variant.TRAPDOOR_OPEN, key, false);
                case SHELVES -> {
                    if (corner) {
                        put(s, ax, a, fq, sY + 1, Role.SHUTTER, out, Variant.TRAPDOOR_OPEN, key, false);
                    } else {
                        put(s, ax, a, fq, sY + 1, Role.FRAME_SHELF, out, Variant.NONE, key, false);
                    }
                }
                default -> { // SHELF_GLASS_ROOF
                    put(s, ax, a, fq, sY + 1, Role.FRAME_SHELF, out, Variant.NONE, key, false);
                    for (int y = sY + 2; y <= Math.min(sY + 3, top - 1); y++) {
                        put(s, ax, a, fq, y, Role.WINDOW_PANE, Facing.NORTH, Variant.NONE, key, false);
                    }
                }
            }
        }
        for (int q = 1; q <= dep; q++) {
            for (int side = 0; side < 2; side++) {
                if (side == 0 && joinL || side == 1 && joinR) {
                    continue; // на стыке с соседним балконом боковины нет
                }
                int a = side == 0 ? aL : aR;
                Facing inward = side == 0 ? right : left, outward = side == 0 ? left : right;
                switch (st) {
                    // открытый люк с полотном у внешней грани клетки: facing — внутрь площадки
                    case PANELS -> put(s, ax, a, q, sY + 1, Role.SHUTTER, inward, Variant.TRAPDOOR_OPEN, key, true);
                    case SHELVES -> put(s, ax, a, q, sY + 1, Role.FRAME_SHELF, inward, Variant.NONE, key, true);
                    default -> {
                        put(s, ax, a, q, sY + 1, Role.FRAME_STAIRS, outward, Variant.NONE, key, true);
                        for (int y = sY + 2; y <= Math.min(sY + 3, top - 1); y++) {
                            put(s, ax, a, q, y, Role.WINDOW_PANE, Facing.NORTH, Variant.NONE, key, false);
                        }
                    }
                }
            }
        }
        if (st == Style.SHELF_GLASS_ROOF) {
            roof(s, ax, aL, aR, fq, sY + 4, top, key, out, left, right, false);
        }
    }

    /** Крыша балкона на высоте y (если помещается в этаж): люки, у ступенчатого стиля — перевёрнутые ступени по краю. */
    private static void roof(Sink s, Axes ax, int aL, int aR, int depth, int y, int top, int key, Facing out, Facing left,
                             Facing right, boolean stairEdge) {
        if (y > top) {
            return;
        }
        for (int a = aL; a <= aR; a++) {
            for (int q = 1; q <= depth; q++) {
                if (stairEdge && (q == depth || a == aL || a == aR)) {
                    Facing f = q == depth ? out : a == aL ? left : right;
                    put(s, ax, a, q, y, Role.FRAME_STAIRS, f, Variant.STAIRS_TOP, key, false);
                } else {
                    // люки крыши балкона — в нижнем положении (по образцу игрока), плитой на ограждении
                    put(s, ax, a, q, y, Role.SHUTTER, out, Variant.TRAPDOOR_BOTTOM, key, false);
                }
            }
        }
    }

    /** Колонка a — площадка балкона (плита или пол из люков у первой клетки перед стеной). */
    private static boolean deck(Sink s, Axes ax, int a, int sY) {
        BlockOp o = s.get(ax.x(a, 1), sY, ax.z(a, 1));
        return o != null && (o.role() == Role.BALCONY_FLOOR || o.role() == Role.SHUTTER && o.variant() == Variant.TRAPDOOR_TOP);
    }

    /** Элемент ограждения балкона (не пол и не дверь). */
    private static boolean railRole(Role r) {
        return r == Role.BALCONY_RAILING || r == Role.INTERIOR_RAILING || r == Role.WALL_POST || r == Role.BALCONY_GATE
                || r == Role.WINDOW_PANE || r == Role.SHUTTER || r == Role.FRAME_SHELF || r == Role.FRAME_STAIRS || r == Role.SILL;
    }

    /**
     * Снимает боковое ограждение соседнего балкона в его крайней колонке a (она теперь середина общей площадки), а его
     * угловой столбик переднего ряда заменяет обычным передним ограждением.
     */
    private static void unjoin(Sink s, Axes ax, Style st, int a, int dep, int sY, int top, boolean edge, int key, Facing left,
                               Facing right) {
        int last = edge ? dep : dep - 1;
        for (int q = 1; q <= last; q++) {
            for (int y = sY + 1; y <= Math.min(top, sY + 3); y++) { // ряды ограждения, не крыша
                BlockOp o = s.get(ax.x(a, q), y, ax.z(a, q));
                if (o != null && railRole(o.role())) {
                    s.remove(ax.x(a, q), y, ax.z(a, q));
                }
            }
        }
        if (edge) {
            // передний ряд люков/полок за кромкой: угловой люк соседа становится серединой ряда
            if (st == Style.SHELVES) {
                BlockOp o = s.get(ax.x(a, dep + 1), sY + 1, ax.z(a, dep + 1));
                if (o != null && o.role() == Role.SHUTTER) {
                    s.put(ax.x(a, dep + 1), sY + 1, ax.z(a, dep + 1), Role.FRAME_SHELF, ax.out(), Variant.NONE, key);
                }
            }
            return;
        }
        for (int y = sY + 1; y <= Math.min(top, sY + 3); y++) {
            BlockOp o = s.get(ax.x(a, dep), y, ax.z(a, dep));
            if (o != null && railRole(o.role())) {
                s.remove(ax.x(a, dep), y, ax.z(a, dep));
            }
        }
        rail(s, ax, st, a, dep, false, true, ax.out(), sY, top, key);
    }

    /** Направление вдоль стены (рост a). */
    private static Facing along(Axes ax, int a) {
        int dx = ax.x(a + 1, 0) - ax.x(a, 0), dz = ax.z(a + 1, 0) - ax.z(a, 0);
        if (dx != 0) {
            return dx > 0 ? Facing.EAST : Facing.WEST;
        }
        return dz > 0 ? Facing.SOUTH : Facing.NORTH;
    }

    /** onDeck — клетка площадки или её ограждения на высоте пола/перил (место проверено вызывающим); иначе только в свободную. */
    private static void put(Sink s, Axes ax, int a, int q, int y, Role role, Facing facing, Variant variant, int key,
                            boolean onDeck) {
        int x = ax.x(a, q), z = ax.z(a, q);
        BlockOp cur = s.get(x, y, z);
        if (!onDeck && cur != null && cur.role() != Role.AIR) {
            return;
        }
        s.put(x, y, z, role, facing, variant, key);
    }
}
