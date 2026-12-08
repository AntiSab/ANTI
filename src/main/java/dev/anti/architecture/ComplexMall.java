package dev.anti.architecture;

import dev.anti.architecture.ComplexSite.Box;
import dev.anti.architecture.ComplexSite.Wall;
import dev.anti.core.BlockOp;
import dev.anti.core.Facing;
import dev.anti.core.Role;
import dev.anti.core.Variant;

/**
 * Внутреннее устройство торгового центра: эскалаторы и лифт, ряды магазинов по сторонам зала, общественные туалеты, офис
 * администрации, фонтан, киоски, зоны отдыха, фудкорт на верхнем этаже и освещение зала. Всё считается от оси здания: стены
 * магазинов — в {@link #HALL} блоках от неё, эскалаторы — в трёх блоках от дверей магазинов, чтобы к каждой двери можно было подойти.
 * <p>
 * Эскалатор — пара полос рядом: чётные марши идут вперёд по левой, нечётные назад по правой (верхний не нависает над проёмом
 * нижнего). Ступени — полублочная лесенка: светлый блок, чёрная плита, … (через полблока можно идти без прыжка), под ступенями
 * пусто. По бокам борт — тонкая серая юбка по профилю ступеней (две клетки толщиной, под ней видно насквозь), над ней
 * стеклянное ограждение и поручень из чёрной плиты; у начала и конца ленты жёлтые гребёнки. Потолок над лентой убран с
 * запасом, чтобы голова не упиралась в его край, а потолочные фонари зал здесь не вешает.
 */
final class ComplexMall {
    private ComplexMall() {}

    /** Ширина полосы эскалатора, блоков. */
    static final int LANE = 2;
    /** Расстояние от оси здания до стены магазинов. */
    static final int HALL = 14;

    private static final int BLACK = RoomTemplates.intern("minecraft:black_concrete");
    private static final int BLACK_SLAB_BOTTOM = RoomTemplates.intern("minecraft:black_concrete_slab[type=bottom,waterlogged=false]");
    /** Ступени: светлый блок и тёмная плита через одну — гребни хорошо видны и сверху, и сбоку. */
    private static final int STEP_BLOCK = RoomTemplates.intern("minecraft:light_gray_concrete");
    private static final int STEP_SLAB = BLACK_SLAB_BOTTOM;
    /** Борт (юбка) эскалатора: тонкая полоса под ступенями, серая. */
    private static final int SKIRT = RoomTemplates.intern("minecraft:gray_concrete");
    private static final int LIFT_RAIL = RoomTemplates.intern("minecraft:iron_bars[east=false,north=false,south=false,waterlogged=false,west=false]");
    private static final int SEA_LANTERN = RoomTemplates.intern("minecraft:sea_lantern");

    /** Крайний левый столбец полос эскалаторов стороны side (−1 — слева от оси, 1 — справа). */
    static int bankX(int mid, int side) {
        return side < 0 ? mid - 9 : mid + 5;
    }

    /** Первая ступень эскалатора по z (перед ней — клетка входа). */
    static int zf(Box b) {
        return b.z0() + 7;
    }

    static int run(ComplexSite c) {
        return 2 * c.fh;
    }

    private static void lit(ComplexSite c, int x, int y, int z, int key) {
        c.g.put(x, y, z, Role.FURNITURE, Facing.NORTH, Variant.NONE, key);
    }

    /** Заполняет клетку стеной, только если она пуста (окна, двери и мебель не трогаем). */
    private static void wall(ComplexSite c, int x, int y, int z) {
        BlockOp cur = c.g.get(x, y, z);
        if (cur != null && cur.role() == Role.AIR) {
            c.g.put(x, y, z, Role.FACADE_SECONDARY);
        }
    }

    /**
     * Строит всё внутреннее устройство зала.
     *
     * @return false, если зал слишком мал для эскалаторов (остаются обычные марши и галерея)
     */
    static boolean build(ComplexSite c, Box b) {
        if (!escalators(c, b)) {
            return false;
        }
        lights(c, b);
        return true;
    }

    // ---------------------------------------------------------------- эскалаторы

    /** Две пары полос эскалаторов слева и справа от центрального прохода на все этажи. */
    static boolean escalators(ComplexSite c, Box b) {
        int run = run(c);
        int zf = zf(b);
        if (c.floors < 2 || b.width() < 32 || zf + run + 3 > b.z1() - 4) {
            return false;
        }
        int mid = b.cx();
        for (int side : new int[] {-1, 1}) {
            int bx = bankX(mid, side);
            for (int k = 0; k + 1 < c.floors; k++) {
                flight(c, k % 2 == 0 ? bx : bx + LANE + 1, zf, run, c.f + k * c.fh, k % 2 == 0);
            }
            if (c.floors == 2) { // в двухэтажном зале вторая полоса пары — параллельная лента в ту же сторону
                flight(c, bx + LANE + 1, zf, run, c.f, true);
            }
        }
        return true;
    }

    /** Одна лента: lx — первый столбец её полосы, forward — идёт вперёд (к фасаду) или назад. */
    private static void flight(ComplexSite c, int lx, int zf, int run, int y0, boolean forward) {
        int slab = y0 + c.fh; // перекрытие верхнего этажа
        int hole = Math.max(0, 2 * c.fh - 8); // с этого шага над головой нет перекрытия (с запасом в шаг: голова не упирается в край)
        for (int i = 0; i < run; i++) {
            int z = forward ? zf + i : zf + run - 1 - i;
            int full = (i + 1) / 2;
            boolean half = i % 2 == 0;
            for (int x = lx; x < lx + LANE; x++) {
                if (i >= hole) {
                    c.g.put(x, slab, z, Role.AIR);
                }
                // ступень: плита (полблока) или блок, под ней пусто
                if (half) {
                    lit(c, x, y0 + full + 1, z, STEP_SLAB);
                } else {
                    lit(c, x, y0 + full, z, STEP_BLOCK);
                }
            }
            for (int x : new int[] {lx - 1, lx + LANE}) {
                // борт: тонкая юбка по профилю ступеней (две клетки, ниже пусто), над ней стекло и поручень из чёрной плиты
                for (int dy = Math.max(1, full - 1); dy <= full; dy++) {
                    lit(c, x, y0 + dy, z, SKIRT);
                }
                int g = y0 + full + 1;
                if (g < slab) {
                    c.g.put(x, g, z, Role.WINDOW);
                    if (g + 1 < slab) {
                        lit(c, x, g + 1, z, BLACK_SLAB_BOTTOM);
                    }
                }
                if (i >= hole) { // ограждение проёма на верхнем этаже
                    c.g.put(x, slab + 1, z, Role.WINDOW);
                    lit(c, x, slab + 2, z, BLACK_SLAB_BOTTOM);
                }
            }
        }
        // перекрытие проёма с дальнего конца: сюда с верхнего этажа не упасть
        int zb = forward ? zf + hole - 1 : zf + run - hole;
        for (int x = lx - 1; x <= lx + LANE; x++) {
            c.g.put(x, slab + 1, zb, Role.WINDOW);
            lit(c, x, slab + 2, zb, BLACK_SLAB_BOTTOM);
        }
        // жёлтые гребёнки у начала и конца ленты
        int zin = forward ? zf - 1 : zf + run, zout = forward ? zf + run : zf - 1;
        for (int x = lx; x < lx + LANE; x++) {
            comb(c, x, y0, zin);
            comb(c, x, slab, zout);
        }
    }

    private static void comb(ComplexSite c, int x, int y, int z) {
        BlockOp cur = c.g.get(x, y, z);
        if (cur != null && cur.role() == Role.FLOOR) {
            c.g.put(x, y, z, Role.MURAL_SUN);
        }
    }

    // ---------------------------------------------------------------- лифт

    /**
     * Лифт у задней стены по центру: шахта 3×3 в стеклянных стенах на каркасе, на каждом этаже дверь в холл со светящимся
     * табло над ней, стальной пол кабины и направляющие у задней стены. Посередине шахты — столб строительных лесов через все
     * этажи: это и есть подъёмник — встав в него, поднимаются прыжком и спускаются приседанием, а выходят шагом к двери.
     */
    static boolean lift(ComplexSite c, Box b) {
        if (c.floors < 2 || b.width() < 32 || b.depth() < 14) {
            return false;
        }
        int mid = b.cx(), z0 = b.z0();
        Wall south = new Wall(Facing.SOUTH, z0 + 4, mid - 2, mid + 2);
        int top = c.f + c.floors * c.fh;
        for (int k = 0; k < c.floors; k++) {
            int y0 = c.f + k * c.fh;
            for (int dy = 1; dy < c.fh; dy++) {
                boolean glass = dy >= 2 && dy <= c.fh - 2;
                for (int z = z0 + 1; z <= z0 + 4; z++) {
                    for (int x : new int[] {mid - 2, mid + 2}) {
                        c.g.put(x, y0 + dy, z, glass && z < z0 + 4 ? Role.WINDOW : Role.STRUCTURE);
                    }
                }
                for (int x = mid - 1; x <= mid + 1; x++) {
                    c.g.put(x, y0 + dy, z0 + 4, glass && x != mid ? Role.WINDOW : Role.STRUCTURE);
                }
                for (int x : new int[] {mid - 1, mid + 1}) {
                    c.g.put(x, y0 + dy, z0 + 1, Role.FURNITURE, Facing.NORTH, Variant.NONE, LIFT_RAIL);
                }
            }
            for (int x = mid - 1; x <= mid + 1; x++) {
                for (int z = z0 + 1; z <= z0 + 3; z++) {
                    c.g.put(x, y0, z, Role.APPLIANCE);
                }
            }
            c.door(south, mid, y0 + 1);
            if (c.fh >= 5) {
                lit(c, mid, y0 + 3, z0 + 4, SEA_LANTERN);
            }
        }
        for (int y = c.f + 1; y < top; y++) {
            lit(c, mid, y, z0 + 2, ComplexStyle.SCAFFOLD);
        }
        return true;
    }

    // ---------------------------------------------------------------- магазины

    private static void ceilingLantern(ComplexSite c, int x, int y0, int z) {
        int y = y0 + c.fh - 1;
        BlockOp above = c.g.get(x, y + 1, z);
        if (above != null && above.role() != Role.AIR && ComplexStyle.free(c, x, y, z) && ComplexStyle.free(c, x, y - 1, z)) {
            ComplexStyle.lit(c, x, y, z, ComplexStyle.HANGING_LANTERN);
        }
    }

    // ---------------------------------------------------------------- общественные туалеты и администрация

    /**
     * Общественные туалеты по сторонам лифта на каждом этаже (женский слева, мужской справа): кабинки с перегородками вдоль
     * задней стены, умывальники по краям, дверь с цветной полосой над ней — розовой или синей; справа от них — офис
     * администрации с компьютерами. Проход в угол с лестницей остаётся свободным.
     */
    private static boolean overBank(ComplexSite c, Box b, int x, int z) {
        int zf = zf(b), run = run(c);
        if (z < zf - 2 || z > zf + run + 1) {
            return false;
        }
        for (int side : new int[] {-1, 1}) {
            int bx = bankX(b.cx(), side);
            if (x >= bx - 2 && x <= bx + 2 * LANE + 2) {
                return true;
            }
        }
        return false;
    }

    /** Подвесные фонари сеткой через четыре блока по залу на каждом этаже — там, где над головой есть перекрытие. */
    static void lights(ComplexSite c, Box b) {
        int mid = b.cx();
        for (int k = 0; k < c.floors; k++) {
            int y0 = c.f + k * c.fh;
            for (int x = mid - 12; x <= mid + 12; x += 4) {
                for (int z = b.z0() + 6; z <= b.z1() - 2; z += 4) {
                    if (!overBank(c, b, x, z)) {
                        ceilingLantern(c, x, y0, z);
                    }
                }
            }
        }
    }
}
