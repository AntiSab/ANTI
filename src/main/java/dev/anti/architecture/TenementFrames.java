package dev.anti.architecture;

import dev.anti.core.BlockOp;
import dev.anti.core.Facing;
import dev.anti.core.Role;
import dev.anti.core.Variant;

import java.util.SplittableRandom;
import java.util.function.IntUnaryOperator;

/**
 * Деревянные рамки окон доходного дома по образцам игрока (схема «Окна»): боковины из полок, повёрнутых к проёму;
 * арка из перевёрнутых ступеней в углах проёма с плитой-замком над ним; маленький фронтон из плит; плоская перемычка
 * из люков; подоконник из двух ступеней, смотрящих наружу, и люка между ними. Рисунок свой у каждого этажа (как на
 * фасадах доходных домов), набор этажей зависит от seed.
 *
 * Рамка ставится на клетку наружу от стекла: при тонкой стене — перед фасадом, при толстой — в нише проёма (там,
 * где после WallDepth стоят стойки). Перед дверями и на балконных площадках рамок нет.
 */
final class TenementFrames {
    private TenementFrames() {}

    private enum Design { ARCH, GABLET, FLAT, PEDIMENT }

    static void apply(PlanGrid g, int t, int floors, IntUnaryOperator slabY, WallDepth.Inside inside, int w, int d, long seed) {
        SplittableRandom rnd = new SplittableRandom(seed * 0x9E3779B97F4A7C15L + 0xF4A3E5L);
        Design[] byFloor = new Design[floors];
        Design[] all = Design.values();
        int shift = rnd.nextInt(all.length);
        for (int k = 0; k < floors; k++) {
            // нижний этаж (рустованный) без рамок; выше рисунки чередуются, верхний этаж — всегда арки
            byFloor[k] = k == floors - 1 ? Design.ARCH : all[(k + shift) % all.length];
        }
        boolean sills = rnd.nextBoolean();
        for (WindowTrim.Group grp : WindowTrim.groups(g, t, floors, slabY, inside, w, d)) {
            if (grp.k() == 0) {
                continue;
            }
            int floorY = slabY.applyAsInt(grp.k()), ceilY = slabY.applyAsInt(grp.k() + 1);
            if (doorway(g, grp, t, floorY, ceilY)) {
                continue; // стекло у балконной двери (фрамуга, лоджия, балкон) рамку не получает: она легла бы на дверь
            }
            place(g, grp, byFloor[grp.k()], sills, floorY, ceilY, t >= 2);
        }
    }

    /**
     * Рядом с группой (в её колонках и на три колонки по сторонам, по всей толщине стены и на клетку перед ней) есть
     * дверь, балконная плита или ограждение — это проём балкона или лоджии, а не окно.
     */
    private static boolean doorway(PlanGrid g, WindowTrim.Group grp, int t, int floorY, int ceilY) {
        for (int da = -3; da <= grp.width() + 2; da++) {
            for (int q = -1; q <= t; q++) {
                int x = grp.px() + grp.ux() * da + grp.out().dx * q;
                int z = grp.pz() + grp.uz() * da + grp.out().dz * q;
                for (int y = floorY; y < ceilY; y++) {
                    BlockOp o = g.get(x, y, z);
                    if (o != null && (o.role() == Role.DOOR || o.role() == Role.BALCONY_DOOR || o.role() == Role.BALCONY_FLOOR
                            || o.role() == Role.BALCONY_RAILING)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static void place(PlanGrid g, WindowTrim.Group grp, Design design, boolean sills, int floorY, int ceilY,
                              boolean thick) {
        int wd = grp.width();
        int lo = grp.lo(), hi = grp.hi();
        Facing toRight = along(grp, 1), toLeft = along(grp, -1);
        // боковины: полки лицом к проёму
        int jambTop = design == Design.FLAT ? hi : hi - 1;
        for (int y = lo; y <= jambTop; y++) {
            put(g, grp, -1, y, Role.FRAME_SHELF, toRight, Variant.NONE, floorY, ceilY, thick);
            put(g, grp, wd, y, Role.FRAME_SHELF, toLeft, Variant.NONE, floorY, ceilY, thick);
        }
        switch (design) {
            case ARCH, GABLET, PEDIMENT -> {
                // углы арки: перевёрнутые ступени, скосом к проёму
                put(g, grp, -1, hi, Role.FRAME_STAIRS, toLeft, Variant.STAIRS_TOP, floorY, ceilY, thick);
                put(g, grp, wd, hi, Role.FRAME_STAIRS, toRight, Variant.STAIRS_TOP, floorY, ceilY, thick);
                int top = hi + 1;
                if (design == Design.ARCH) {
                    // замок: плита над серединой проёма (у широкого окна — над средними колонками)
                    for (int da = (wd - 1) / 2; da <= wd / 2; da++) {
                        put(g, grp, da, top, Role.FRAME_SLAB, Facing.NORTH, Variant.SLAB_BOTTOM, floorY, ceilY, thick);
                    }
                } else if (design == Design.GABLET) {
                    // маленький фронтон: нижние плиты над боковинами, верхние над проёмом
                    put(g, grp, -1, top, Role.FRAME_SLAB, Facing.NORTH, Variant.SLAB_BOTTOM, floorY, ceilY, thick);
                    put(g, grp, wd, top, Role.FRAME_SLAB, Facing.NORTH, Variant.SLAB_BOTTOM, floorY, ceilY, thick);
                    for (int da = 0; da < wd; da++) {
                        put(g, grp, da, top, Role.FRAME_SLAB, Facing.NORTH, Variant.SLAB_TOP, floorY, ceilY, thick);
                    }
                } else {
                    // фронтон над широким окном: к краям нижние плиты, к середине верхние, в вершине люк
                    for (int da = 0; da < wd; da++) {
                        int edge = Math.min(da, wd - 1 - da);
                        if (wd >= 3 && 2 * da == wd - 1) {
                            put(g, grp, da, top + 1, Role.SHUTTER, Facing.NORTH, Variant.TRAPDOOR_BOTTOM, floorY, ceilY, thick);
                        } else {
                            put(g, grp, da, top, Role.FRAME_SLAB, Facing.NORTH, edge == 0 ? Variant.SLAB_BOTTOM : Variant.SLAB_TOP,
                                    floorY, ceilY, thick);
                        }
                    }
                }
            }
            case FLAT -> {
                // плоская перемычка: ступени над боковинами и люки в верхней половине клетки над проёмом
                put(g, grp, -1, hi + 1, Role.FRAME_STAIRS, toLeft, Variant.STAIRS_TOP, floorY, ceilY, thick);
                put(g, grp, wd, hi + 1, Role.FRAME_STAIRS, toRight, Variant.STAIRS_TOP, floorY, ceilY, thick);
                for (int da = 0; da < wd; da++) {
                    put(g, grp, da, hi + 1, Role.SHUTTER, grp.out(), Variant.TRAPDOOR_TOP, floorY, ceilY, thick);
                }
            }
        }
        if (sills) {
            // подоконник: ступени наружу по краям, люк под проёмом
            put(g, grp, -1, lo - 1, Role.FRAME_STAIRS, toLeft, Variant.NONE, floorY, ceilY, thick);
            put(g, grp, wd, lo - 1, Role.FRAME_STAIRS, toRight, Variant.NONE, floorY, ceilY, thick);
            for (int da = 0; da < wd; da++) {
                put(g, grp, da, lo - 1, Role.SHUTTER, grp.out(), Variant.TRAPDOOR_BOTTOM, floorY, ceilY, thick);
            }
        }
        // подпорки (по образцу игрока): если под нижним элементом рамки в колонке пусто, под него встаёт верхняя полуплита
        for (int da = -1; da <= wd; da++) {
            int x = grp.px() + grp.ux() * da + grp.out().dx, z = grp.pz() + grp.uz() * da + grp.out().dz;
            for (int y = floorY; y <= ceilY; y++) {
                BlockOp o = g.get(x, y, z);
                if (o != null && frame(o.role())) {
                    BlockOp below = g.get(x, y - 1, z);
                    if (below == null || below.role() == Role.AIR) {
                        put(g, grp, da, y - 1, Role.FRAME_SLAB, Facing.NORTH, Variant.SLAB_TOP, floorY, ceilY, thick);
                    }
                    break;
                }
            }
        }
    }

    private static boolean frame(Role r) {
        return r == Role.FRAME_SHELF || r == Role.FRAME_STAIRS || r == Role.FRAME_SLAB || r == Role.SHUTTER;
    }

    private static Facing along(WindowTrim.Group grp, int dir) {
        if (grp.ux() == 1) {
            return dir > 0 ? Facing.EAST : Facing.WEST;
        }
        return dir > 0 ? Facing.SOUTH : Facing.NORTH;
    }

    /**
     * Клетка на один шаг наружу от стекла, da — смещение вдоль стены от начала группы. Свободная клетка или стойка
     * рельефа толстой стены заменяется; перед дверями и на площадках балконов ничего не ставится.
     */
    private static void put(PlanGrid g, WindowTrim.Group grp, int da, int y, Role role, Facing facing, Variant variant,
                            int floorY, int ceilY, boolean thick) {
        if (y < floorY || y > ceilY) {
            return; // рамка не выходит за плиты своего этажа
        }
        int x = grp.px() + grp.ux() * da + grp.out().dx;
        int z = grp.pz() + grp.uz() * da + grp.out().dz;
        BlockOp behind = g.get(x - grp.out().dx, y, z - grp.out().dz);
        if (behind != null && (behind.role() == Role.DOOR || behind.role() == Role.BALCONY_DOOR)) {
            return;
        }
        BlockOp ground = g.get(x, floorY, z);
        if (ground != null && ground.role() == Role.BALCONY_FLOOR) {
            return;
        }
        // боковина и углы арки не встают перед стеклом соседней группы (окна без простенка между ними)
        boolean side = da < 0 || da >= grp.width();
        if (side && behind != null && behind.role() == Role.WINDOW) {
            return;
        }
        BlockOp cur = g.get(x, y, z);
        if (cur != null && frame(cur.role())) {
            return; // рамка соседнего окна уже стоит: рамки не наслаиваются
        }
        boolean free = cur == null || cur.role() == Role.AIR;
        // стойку рельефа или подоконник в нише заменить можно, но не плиту перекрытия и не стену без стекла за ней
        boolean relief = thick && cur != null && behind != null && y != floorY && y != ceilY
                && (cur.role() == Role.FACADE_PRIMARY || cur.role() == Role.FACADE_SECONDARY || cur.role() == Role.SILL);
        if (free || relief || !thick && cur.role() == Role.SILL) {
            g.put(x, y, z, role, facing, variant);
        }
    }
}
