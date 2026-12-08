package dev.anti.architecture;

import dev.anti.core.BlockOp;
import dev.anti.core.Facing;
import dev.anti.core.Role;
import dev.anti.core.Variant;

import java.util.List;
import java.util.SplittableRandom;

/**
 * Лавочки по образцам игрока («лавочки.litematic»): все в один блок высотой, на земле. Шаблон описан для спинки
 * с севера (сидящий смотрит на юг): a — вдоль лавочки на восток, q = 0 — ряд сиденья, q = −1 — ряд спинки.
 * Материалы — роли палитры (люки и полки из дерева двери, ступени и плиты — дерево интерьера). На сиденьях —
 * подушки-сущности (minecraft:cushion), как в образце, на своей высоте для каждого вида; цвет у каждой лавочки свой.
 */
final class BenchTemplates {
    private BenchTemplates() {}

    record Cell(int a, int q, Role role, Facing facing, Variant variant) {}

    /**
     * @param seats    клетки сидений по a (на них подушки)
     * @param cushionY высота подушки над полом клетки сиденья в шестнадцатых блока, как в образце
     * @param buttons  сиденье без блока: под подушку кладутся кнопки (подушка тогда на 2/16 выше)
     */
    record Template(String name, int width, List<Cell> cells, int[] seats, int cushionY, boolean buttons) {}

    private static Cell c(int a, int q, Role role, Facing f, Variant v) {
        return new Cell(a, q, role, f, v);
    }

    private static final int[] TWO = {0, 1};

    static final List<Template> ALL = List.of(
            // сиденье из закрытых нижних люков
            new Template("люки", 2, List.of(c(0, 0, Role.SHUTTER, Facing.WEST, Variant.TRAPDOOR_BOTTOM),
                    c(1, 0, Role.SHUTTER, Facing.WEST, Variant.TRAPDOOR_BOTTOM)), TWO, 3, false),
            // ступени спинкой назад
            new Template("ступени", 2, List.of(c(0, 0, Role.STAIRS, Facing.NORTH, Variant.NONE),
                    c(1, 0, Role.STAIRS, Facing.NORTH, Variant.NONE)), TWO, 6, false),
            // ступени боками наружу: подлокотники по краям
            new Template("ступени-подлокотники", 2, List.of(c(0, 0, Role.STAIRS, Facing.WEST, Variant.NONE),
                    c(1, 0, Role.STAIRS, Facing.EAST, Variant.NONE)), TWO, 8, false),
            // плиты
            new Template("плиты", 2, List.of(c(0, 0, Role.FRAME_SLAB, Facing.NORTH, Variant.SLAB_BOTTOM),
                    c(1, 0, Role.FRAME_SLAB, Facing.NORTH, Variant.SLAB_BOTTOM)), TWO, 8, false),
            // перевёрнутые ступени: высокое сиденье
            new Template("высокие ступени", 2, List.of(c(0, 0, Role.STAIRS, Facing.WEST, Variant.STAIRS_TOP),
                    c(1, 0, Role.STAIRS, Facing.EAST, Variant.STAIRS_TOP)), TWO, 12, false),
            // потушенные костры: лавка-бревно
            new Template("костры", 2, List.of(c(0, 0, Role.CAMPFIRE_SEAT, Facing.NORTH, Variant.NONE),
                    c(1, 0, Role.CAMPFIRE_SEAT, Facing.NORTH, Variant.NONE)), TWO, 4, false),
            // кресло: спинка и подлокотники из открытых люков
            new Template("кресло", 3, List.of(c(1, -1, Role.SHUTTER, Facing.NORTH, Variant.TRAPDOOR_OPEN),
                    c(0, 0, Role.SHUTTER, Facing.WEST, Variant.TRAPDOOR_OPEN),
                    c(2, 0, Role.SHUTTER, Facing.EAST, Variant.TRAPDOOR_OPEN)), new int[] {1}, 0, true),
            // диван на двоих из люков
            new Template("диван", 4, List.of(c(1, -1, Role.SHUTTER, Facing.NORTH, Variant.TRAPDOOR_OPEN),
                    c(2, -1, Role.SHUTTER, Facing.NORTH, Variant.TRAPDOOR_OPEN),
                    c(0, 0, Role.SHUTTER, Facing.WEST, Variant.TRAPDOOR_OPEN),
                    c(3, 0, Role.SHUTTER, Facing.EAST, Variant.TRAPDOOR_OPEN)), new int[] {1, 2}, 0, true),
            // диван из полок
            new Template("диван из полок", 4, List.of(c(1, -1, Role.FRAME_SHELF, Facing.NORTH, Variant.NONE),
                    c(2, -1, Role.FRAME_SHELF, Facing.NORTH, Variant.NONE),
                    c(0, 0, Role.FRAME_SHELF, Facing.WEST, Variant.NONE),
                    c(3, 0, Role.FRAME_SHELF, Facing.EAST, Variant.NONE)), new int[] {1, 2}, 0, true));

    /**
     * Вид лавочек одного участка: в парке все лавочки одинаковые — один образец, один цвет подушек (по key),
     * одни и те же кнопки; рядом с лавочкой — котёл-урна (bins).
     */
    record Style(Template preferred, int key, boolean cushions, boolean buttons, boolean bins) {
        static Style random(SplittableRandom rnd) {
            return new Style(ALL.get(rnd.nextInt(ALL.size())), 1 + rnd.nextInt(1 << 20), rnd.nextInt(5) != 0, rnd.nextBoolean(), true);
        }

        /** Образец для отрезка длиной len: свой, если помещается, иначе самый широкий из помещающихся (тоже один на участок). */
        Template fitting(int len) {
            if (preferred.width() <= len) {
                return preferred;
            }
            Template best = null;
            for (Template t : ALL) {
                if (t.width() <= len && (best == null || t.width() > best.width())) {
                    best = t;
                }
            }
            return best;
        }
    }

    /** Случайная лавочка (каждый раз свой вид) — для мест, где лавочки не обязаны совпадать. */
    static void place(PlanGrid g, SplittableRandom rnd, int x, int z, int y, Facing back, Facing along, int len) {
        Style s = Style.random(rnd);
        place(g, new Style(s.preferred(), Math.floorMod((x * 73 + z) * 31 + y, 1 << 20) + 1, s.cushions(), s.buttons(), false),
                x, z, y, back, along, len);
    }

    /**
     * Лавочка вида style, помещающаяся в len клеток вдоль along (по центру отрезка). Спинка со стороны back,
     * сидящий смотрит в противоположную сторону. Короче двух клеток — одна ступень. За концом лавочки — котёл-урна,
     * если там газон и свободно.
     */
    static void place(PlanGrid g, Style style, int x, int z, int y, Facing back, Facing along, int len) {
        Template t = style.fitting(len);
        if (t == null) {
            for (int i = 0; i < len; i++) {
                g.put(x + along.dx * i, y, z + along.dz * i, Role.STAIRS, back, Variant.NONE);
            }
            return;
        }
        int turns = back.ordinal() - Facing.NORTH.ordinal();
        Facing tAlong = rot(Facing.EAST, turns);
        Facing forward = back.opposite();
        int off = (len - t.width()) / 2;
        int key = style.key();
        for (Cell cell : t.cells()) {
            put(g, cell.a(), cell.q(), t.width(), off, x, z, y, along, tAlong, forward, cell.role(), rot(cell.facing(), turns),
                    cell.variant(), key);
        }
        if (style.bins()) {
            // урна сразу за краем лавочки (по направлению отрезка), если там пусто и под ней земля
            int i = off + t.width();
            int bx = x + along.dx * i, bz = z + along.dz * i;
            BlockOp cur = g.get(bx, y, bz), below = g.get(bx, y - 1, bz);
            if ((cur == null || cur.role() == Role.AIR) && below != null && below.role() != Role.AIR) {
                g.put(bx, y, bz, Role.TRASH_BIN, back, Variant.NONE);
            }
        }
        // подушки (сущности, как в образце); у кресел и диванов под подушкой бывают кнопки
        boolean cushions = style.cushions();
        boolean buttons = t.buttons() && style.buttons();
        for (int a : t.seats()) {
            if (buttons) {
                put(g, a, 0, t.width(), off, x, z, y, along, tAlong, forward, Role.BENCH_BUTTON, back, Variant.NONE, key, 0);
            }
            if (cushions) {
                // отметка подушки — клетка над сиденьем; маска — высота подушки над полом сиденья (1/16 блока)
                put(g, a, 0, t.width(), off, x, z, y + 1, along, tAlong, forward, Role.CUSHION, back, Variant.NONE, key,
                        t.cushionY() + (buttons ? 2 : 0));
            }
        }
    }

    private static void put(PlanGrid g, int a, int q, int width, int off, int x, int z, int y, Facing along, Facing tAlong,
                            Facing forward, Role role, Facing facing, Variant variant, int key) {
        put(g, a, q, width, off, x, z, y, along, tAlong, forward, role, facing, variant, key, 0);
    }

    private static void put(PlanGrid g, int a, int q, int width, int off, int x, int z, int y, Facing along, Facing tAlong,
                            Facing forward, Role role, Facing facing, Variant variant, int key, int mask) {
        // клетка шаблона a вдоль лавочки; если отрезок задан в обратную сторону, шаблон читается с конца
        int i = off + (along == tAlong ? a : width - 1 - a);
        int px = x + along.dx * i + forward.dx * q, pz = z + along.dz * i + forward.dz * q;
        g.put(px, y, pz, role, facing, variant, key);
        if (mask != 0) {
            g.cells.put(g.at(px, y, pz), g.get(px, y, pz).withMask(mask));
        }
    }

    private static Facing rot(Facing f, int turns) {
        return Facing.values()[Math.floorMod(f.ordinal() + turns, 4)];
    }
}
