package dev.anti.architecture;

import dev.anti.core.BlockOp;
import dev.anti.core.Facing;
import dev.anti.core.Role;
import dev.anti.core.Variant;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;
import java.util.function.IntUnaryOperator;

/**
 * Наличники оконных проёмов по образцам игрока: рамка из откосов, перемычка (плоская, с замковым камнем, фронтон или
 * арка из перевёрнутых ступеней), подоконник с выступающими углами или балюстрадой. Набор один на здание и зависит
 * от seed; на отдельные окна меняются только мелочи. Материалы — роли палитры: акцент фасада, ступени крыльца, плиты, забор.
 */
final class WindowTrim {
    private WindowTrim() {}

    private enum Lintel { FLAT, KEYSTONE, PEDIMENT, ARCH }

    private enum Sill { SLAB, CORNERS, BALUSTRADE }

    record Group(Facing out, int px, int pz, int ux, int uz, int width, int lo, int hi, int k) {}

    static void apply(PlanGrid g, int t, int floors, IntUnaryOperator slabY, WallDepth.Inside inside, int w, int d, long seed) {
        SplittableRandom rnd = new SplittableRandom(seed * 0x9E3779B97F4A7C15L + 0x7E57L);
        Lintel lintel = Lintel.values()[rnd.nextInt(Lintel.values().length)];
        Sill sill = Sill.values()[rnd.nextInt(Sill.values().length)];
        boolean jambs = rnd.nextInt(4) != 0 || lintel == Lintel.FLAT;
        for (Group grp : groups(g, t, floors, slabY, inside, w, d)) {
            place(g, grp, lintel, sill, jambs, slabY.applyAsInt(grp.k()), slabY.applyAsInt(grp.k() + 1));
        }
    }

    /** Оконные группы на плоскостях стен: подряд идущие колонки стекла с одинаковыми строками. */
    static List<Group> groups(PlanGrid g, int t, int floors, IntUnaryOperator slabY, WallDepth.Inside inside, int w, int d) {
        List<Group> out = new ArrayList<>();
        for (int k = 0; k < floors; k++) {
            int y0 = slabY.applyAsInt(k) + 1, y1 = slabY.applyAsInt(k + 1) - 1;
            for (Facing face : Facing.SIDES) {
                boolean alongX = face == Facing.NORTH || face == Facing.SOUTH;
                int lines = alongX ? d : w, len = alongX ? w : d;
                for (int line = 0; line < lines; line++) {
                    int ux = alongX ? 1 : 0, uz = alongX ? 0 : 1;
                    // Текущий проём: ряд, начало и ширина считаются на месте, объект Group заводится один раз
                    // на проём, а не на каждую колонку стекла (подряд идущие колонки всегда одного ряда).
                    boolean open = false;
                    int startX = 0, startZ = 0, lo0 = 0, hi0 = 0, width = 0;
                    for (int a = 0; a <= len; a++) {
                        int x = alongX ? a : line, z = alongX ? line : a;
                        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
                        boolean plane = a < len && inside.test(x, z, k) && planeLayer(inside, x, z, k, face, t);
                        if (plane) {
                            for (int y = y0; y <= y1; y++) {
                                BlockOp o = g.get(x, y, z);
                                if (o != null && o.role() == Role.WINDOW) {
                                    lo = Math.min(lo, y);
                                    hi = Math.max(hi, y);
                                }
                            }
                        }
                        boolean has = lo != Integer.MAX_VALUE;
                        if (open && has && lo0 == lo && hi0 == hi) {
                            width++;
                            continue;
                        }
                        if (open) {
                            out.add(new Group(face, startX, startZ, ux, uz, width, lo0, hi0, k));
                            open = false;
                        }
                        if (has) {
                            open = true;
                            startX = x;
                            startZ = z;
                            lo0 = lo;
                            hi0 = hi;
                            width = 1;
                        }
                    }
                }
            }
        }
        return out;
    }

    /** Клетка лежит на самом внутреннем слое стены у наружной грани face: до наружи ровно t клеток. */
    private static boolean planeLayer(WallDepth.Inside inside, int x, int z, int k, Facing face, int t) {
        for (int i = 1; i < t; i++) {
            if (!inside.test(x + face.dx * i, z + face.dz * i, k)) {
                return false;
            }
        }
        return !inside.test(x + face.dx * t, z + face.dz * t, k);
    }

    private static void place(PlanGrid g, Group grp, Lintel lintel, Sill sill, boolean jambs, int floorY, int ceilY) {
        Facing out = grp.out();
        int w = grp.width();
        int minY = floorY + 1, maxY = ceilY - 1;
        // клетка перед плоскостью окна: dx = смещение вдоль стены от начала группы (может быть −1..w), y — высота
        for (int da = -1; da <= w; da++) {
            boolean edge = da == -1 || da == w;
            if (jambs && edge) {
                for (int y = grp.lo(); y <= grp.hi(); y++) {
                    put(g, grp, da, y, Role.FACADE_SECONDARY, null, null, minY, maxY);
                }
            }
            // перемычка
            int top = grp.hi() + 1;
            switch (lintel) {
                case FLAT -> put(g, grp, da, top, Role.FACADE_SECONDARY, null, null, minY, maxY);
                case KEYSTONE -> put(g, grp, da, top, da == (w - 1) / 2 || (w % 2 == 0 && da == w / 2)
                        ? Role.STRUCTURE : Role.FACADE_SECONDARY, null, null, minY, maxY);
                case PEDIMENT -> {
                    put(g, grp, da, top, Role.FACADE_SECONDARY, null, null, minY, maxY);
                    if (edge) {
                        put(g, grp, da, top + 1, Role.PORCH_STAIRS, da == -1 ? faceAlong(grp, 1) : faceAlong(grp, -1),
                                null, minY, maxY);
                    } else {
                        put(g, grp, da, top + 1, Role.FACADE_SECONDARY, null, null, minY, maxY);
                    }
                }
                case ARCH -> {
                    if (edge) {
                        // верхние углы проёма скруглены перевёрнутыми ступенями
                        put(g, grp, da, grp.hi(), Role.PORCH_STAIRS, da == -1 ? faceAlong(grp, 1) : faceAlong(grp, -1),
                                Variant.STAIRS_TOP, minY, maxY);
                        put(g, grp, da, top, Role.FACADE_SECONDARY, null, null, minY, maxY);
                    } else {
                        put(g, grp, da, top, Role.FACADE_SECONDARY, null, null, minY, maxY);
                    }
                }
            }
            // подоконник
            int low = grp.lo() - 1;
            switch (sill) {
                case SLAB -> put(g, grp, da, low, Role.SILL, null, Variant.SLAB_TOP, minY, maxY);
                case CORNERS -> {
                    if (edge) {
                        put(g, grp, da, low, Role.FACADE_SECONDARY, null, null, minY, maxY);
                    } else {
                        put(g, grp, da, low, Role.SILL, null, Variant.SLAB_TOP, minY, maxY);
                    }
                }
                case BALUSTRADE -> {
                    put(g, grp, da, low, Role.SILL, null, Variant.SLAB_TOP, minY, maxY);
                    if (!edge) {
                        put(g, grp, da, low - 1, Role.INTERIOR_RAILING, null, null, minY, maxY);
                    }
                }
            }
        }
    }

    /** Сторона вдоль стены в сторону da: +1 — по росту смещения, −1 — против. */
    private static Facing faceAlong(Group grp, int dir) {
        if (grp.ux() == 1) {
            return dir > 0 ? Facing.EAST : Facing.WEST;
        }
        return dir > 0 ? Facing.SOUTH : Facing.NORTH;
    }

    private static void put(PlanGrid g, Group grp, int da, int y, Role role, Facing facing, Variant variant, int minY, int maxY) {
        if (y < minY || y > maxY + 2) {
            return;
        }
        int x = grp.px() + grp.ux() * da + grp.out().dx;
        int z = grp.pz() + grp.uz() * da + grp.out().dz;
        // перед проёмом (окно соседней группы, входная или балконная дверь) наличник не ставится: он закрыл бы стекло или проход
        BlockOp behind = g.get(x - grp.out().dx, y, z - grp.out().dz);
        if (behind != null && opening(behind.role())) {
            return;
        }
        // над балконной площадкой наличников нет вовсе: ни на высоте человека, ни под плитой следующего этажа
        BlockOp ground = g.get(x, y > maxY ? maxY + 1 : minY - 1, z);
        if (ground != null && ground.role() == Role.BALCONY_FLOOR) {
            return;
        }
        g.putIfFree(x, y, z, role, facing == null ? Facing.NORTH : facing, variant == null ? Variant.NONE : variant, 0);
    }

    private static boolean opening(Role r) {
        return r == Role.WINDOW || r == Role.DOOR || r == Role.BALCONY_DOOR;
    }
}
