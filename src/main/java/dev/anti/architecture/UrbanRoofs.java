package dev.anti.architecture;

import dev.anti.config.RoofShape;
import dev.anti.core.BlockOp;
import dev.anti.core.Facing;
import dev.anti.core.Role;
import dev.anti.core.Variant;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;
import java.util.function.IntBinaryOperator;

/**
 * Кровли городских зданий. Все построения работают на прямоугольнике корпуса (Rect, координаты корпуса)
 * поверх готового перекрытия на высоте deckY.
 *
 * Скаты строятся ступенями: на каждый уровень приходится run колонок; первая колонка уровня — ступень
 * (подъём к коньку), остальные — полные блоки. run = 1 даёт 45°, run = 2 — пологий скат 1:2.
 * Каждая ступень смотрит (facing) в сторону подъёма, то есть к коньку.
 */
final class UrbanRoofs {
    private UrbanRoofs() {}

    /** Прямоугольник корпуса: границы включительно. */
    record Rect(int x0, int x1, int z0, int z1) {
        int width() { return x1 - x0 + 1; }
        int depth() { return z1 - z0 + 1; }
        boolean contains(int x, int z) { return x >= x0 && x <= x1 && z >= z0 && z <= z1; }
    }

    /** Предельная высота односкатной крыши в уровнях. */
    private static final int SHED_MAX_LEVELS = 5;

    /** Свес кровли по сторонам, блоков: запад (−x), восток (+x), север (−z), юг (+z). */
    record Eaves(int west, int east, int north, int south) {
        static Eaves all(int overhang) {
            return new Eaves(overhang, overhang, overhang, overhang);
        }
    }

    /**
     * Скатная крыша: двускатная, вальмовая, односкатная или мансардная (усечённая вальма).
     *
     * @param run       колонок на уровень (1 — крутой скат 45°, 2 — пологий)
     * @param overhang  свес карниза наружу за стены, блоков
     */
    static void pitched(PlanGrid g, RoofShape shape, Rect r, int deckY, int run, int overhang) {
        pitched(g, shape, r, deckY, run, Eaves.all(overhang));
    }

    /** Скатная крыша со своим свесом на каждой стороне (там, где рядом другой объём, свес нулевой). */
    static void pitched(PlanGrid g, RoofShape shape, Rect r, int deckY, int run, Eaves eaves) {
        if (RoofLevels.handles(shape)) {
            RoofLevels.apply(g, shape, r, deckY, run, eaves);
            return;
        }
        int y0 = deckY + 1;
        int ax0 = r.x0() - eaves.west(), ax1 = r.x1() + eaves.east(), az0 = r.z0() - eaves.north(), az1 = r.z1() + eaves.south();
        boolean ridgeX = r.width() >= r.depth();
        int cross = ridgeX ? r.depth() : r.width();
        int shedRun = Math.max(run, (cross + SHED_MAX_LEVELS - 1) / SHED_MAX_LEVELS);
        int capLevels = Math.max(2, Math.min(4, Math.min(r.width(), r.depth()) / 4));
        int effRun = shape == RoofShape.SHED ? shedRun : run;

        IntBinaryOperator dist = (x, z) -> {
            int dx = Math.min(x - ax0, ax1 - x);
            int dz = Math.min(z - az0, az1 - z);
            return switch (shape) {
                case GABLE -> ridgeX ? dz : dx;
                case SHED -> ridgeX ? az1 - z : ax1 - x;
                default -> Math.min(dx, dz);
            };
        };
        for (int x = ax0; x <= ax1; x++) {
            for (int z = az0; z <= az1; z++) {
                int dist0 = dist.applyAsInt(x, z);
                Facing up = upDirection(shape, ridgeX, x, z, ax0, ax1, az0, az1);
                int level = dist0 / effRun;
                boolean tread = dist0 % effRun != 0;
                // конёк: сосед в сторону подъёма не выше (у односкатной — самый верхний ряд)
                boolean crest = shape == RoofShape.SHED
                        ? !inside(x + up.dx, z + up.dz, ax0, ax1, az0, az1)
                        : dist.applyAsInt(x + up.dx, z + up.dz) <= dist0;
                int y;
                if (shape == RoofShape.MANSARD && level >= capLevels) {
                    y = y0 + capLevels - 1;
                    g.put(x, y, z, Role.ROOF_BLOCK);
                } else if (tread) {
                    y = y0 + level;
                    g.put(x, y, z, Role.ROOF_BLOCK);
                } else if (crest) {
                    y = y0 + Math.max(0, level - 1);
                    g.put(x, y, z, Role.ROOF_BLOCK);
                } else {
                    y = y0 + level;
                    g.put(x, y, z, Role.ROOF_STAIRS, up, Variant.NONE);
                }
                boolean perimeter = x == r.x0() || x == r.x1() || z == r.z0() || z == r.z1();
                if (r.contains(x, z) && (perimeter || needsFill(shape, ridgeX, x, z, r))) {
                    for (int fy = y0; fy < y; fy++) {
                        g.put(x, fy, z, Role.FACADE_PRIMARY);
                    }
                }
            }
        }
    }

    /**
     * Кровля по карте уровней: level(x, z) — высота ската в блоках над перекрытием (0 — карниз).
     * Клетка со ступенью смотрит в сторону более высокого соседа, конёк и долины получают полный блок.
     * Клетки стен корпуса (isWall) под скатом заполняются фасадным материалом до самой кровли.
     */
    static void leveled(PlanGrid g, Rect r, int deckY, int overhang, IntBinaryOperator level,
                        java.util.function.BiPredicate<Integer, Integer> isWall) {
        leveled(g, r, deckY, Eaves.all(overhang), level, isWall);
    }

    static void leveled(PlanGrid g, Rect r, int deckY, Eaves eaves, IntBinaryOperator level,
                        java.util.function.BiPredicate<Integer, Integer> isWall) {
        int y0 = deckY + 1;
        Facing[] dirs = {Facing.NORTH, Facing.SOUTH, Facing.EAST, Facing.WEST};
        for (int x = r.x0() - eaves.west(); x <= r.x1() + eaves.east(); x++) {
            for (int z = r.z0() - eaves.north(); z <= r.z1() + eaves.south(); z++) {
                int lv = level.applyAsInt(x, z);
                if (lv < 0) {
                    continue;
                }
                Facing up = null;
                boolean lower = false;
                for (Facing f : dirs) {
                    int n = level.applyAsInt(x + f.dx, z + f.dz);
                    if (n > lv && up == null) {
                        up = f;
                    } else if (n < lv) {
                        lower = true;
                    }
                }
                int y;
                if (up != null) {
                    y = y0 + lv;
                    g.put(x, y, z, Role.ROOF_STAIRS, up, Variant.NONE);
                } else {
                    y = lower ? y0 + lv - 1 : y0 + lv;
                    g.put(x, y, z, Role.ROOF_BLOCK);
                }
                if (r.contains(x, z) && isWall.test(x, z)) {
                    for (int fy = y0; fy < y; fy++) {
                        g.put(x, fy, z, Role.FACADE_PRIMARY);
                    }
                }
                // крутые склоны (свод, купол, конус): под клеткой, выше соседа более чем на блок, подкладываем кровлю,
                // чтобы между ступенями не оставалось щелей
                int lowestNeighbour = y;
                for (Facing f : dirs) {
                    int n = level.applyAsInt(x + f.dx, z + f.dz);
                    if (n >= 0) {
                        lowestNeighbour = Math.min(lowestNeighbour, y0 + n);
                    }
                }
                for (int fy = lowestNeighbour + 1; fy < y; fy++) {
                    g.putIfFree(x, fy, z, Role.ROOF_BLOCK, Facing.NORTH, Variant.NONE, 0);
                }
            }
        }
    }

    private static boolean inside(int x, int z, int ax0, int ax1, int az0, int az1) {
        return x >= ax0 && x <= ax1 && z >= az0 && z <= az1;
    }

    /** Направление подъёма ступени: у двускатной и односкатной — поперёк конька, у вальмы — по меньшему расстоянию до края. */
    private static Facing upDirection(RoofShape shape, boolean ridgeX, int x, int z, int ax0, int ax1, int az0, int az1) {
        int dx = Math.min(x - ax0, ax1 - x);
        int dz = Math.min(z - az0, az1 - z);
        boolean alongZ;
        switch (shape) {
            case GABLE -> alongZ = ridgeX;
            case SHED -> alongZ = ridgeX;
            default -> alongZ = dz <= dx;
        }
        if (shape == RoofShape.SHED) {
            return alongZ ? Facing.NORTH : Facing.WEST;
        }
        if (alongZ) {
            return (z - az0) <= (az1 - z) ? Facing.SOUTH : Facing.NORTH;
        }
        return (x - ax0) <= (ax1 - x) ? Facing.EAST : Facing.WEST;
    }

    /** Заполнение фронтонов (торцов) и высокой стенки односкатной крыши под скатом. */
    private static boolean needsFill(RoofShape shape, boolean ridgeX, int x, int z, Rect r) {
        switch (shape) {
            case GABLE -> {
                return ridgeX ? (x == r.x0() || x == r.x1()) : (z == r.z0() || z == r.z1());
            }
            case SHED -> {
                boolean end = ridgeX ? (x == r.x0() || x == r.x1()) : (z == r.z0() || z == r.z1());
                boolean high = ridgeX ? z == r.z0() : x == r.x0();
                return end || high;
            }
            default -> {
                return false;
            }
        }
    }

    /**
     * Плоская кровля: настил из ROOF_BLOCK и ограждение по краю.
     *
     * @param inRoof принадлежит ли клетка кровле
     */
    static void flat(PlanGrid g, Rect bounds, int deckY, java.util.function.BiPredicate<Integer, Integer> inRoof,
                     Parapet parapet) {
        for (int x = bounds.x0(); x <= bounds.x1(); x++) {
            for (int z = bounds.z0(); z <= bounds.z1(); z++) {
                if (!inRoof.test(x, z)) {
                    continue;
                }
                g.put(x, deckY, z, Role.ROOF_BLOCK);
            }
        }
        for (int x = bounds.x0(); x <= bounds.x1(); x++) {
            for (int z = bounds.z0(); z <= bounds.z1(); z++) {
                if (!inRoof.test(x, z) || !isEdge(x, z, inRoof)) {
                    continue;
                }
                switch (parapet) {
                    case SOLID -> g.put(x, deckY + 1, z, Role.ROOF_TRIM);
                    case RAILING -> g.put(x, deckY + 1, z, Role.INTERIOR_RAILING);
                    case THIN -> g.put(x, deckY + 1, z, Role.SILL, Facing.NORTH, Variant.SLAB_BOTTOM);
                    case BALUSTRADE -> g.put(x, deckY + 1, z,
                            (x + z) % 2 == 0 ? Role.ROOF_TRIM : Role.INTERIOR_RAILING);
                }
            }
        }
    }

    enum Parapet { SOLID, RAILING, THIN, BALUSTRADE }

    /**
     * Свес плоской кровли: плита на уровне перекрытия deckY выступает за кровлю на overhang блоков во все стороны
     * (по Чебышёву от клеток кровли — углы и внутренние уголки плана заполнены). Парапет остаётся на стене, плита
     * лежит за ним; чужие блоки не заменяются.
     *
     * @param bounds  прямоугольник, внутри которого лежат клетки кровли
     * @param inRoof  принадлежит ли клетка кровле (корпусу под ней)
     */
    static void eaves(PlanGrid g, Rect bounds, int deckY, java.util.function.BiPredicate<Integer, Integer> inRoof, int overhang) {
        if (overhang <= 0) {
            return;
        }
        for (int x = bounds.x0() - overhang; x <= bounds.x1() + overhang; x++) {
            for (int z = bounds.z0() - overhang; z <= bounds.z1() + overhang; z++) {
                if (!inRoof.test(x, z) && near(x, z, overhang, inRoof)) {
                    g.putIfFree(x, deckY, z, Role.ROOF_TRIM, Facing.NORTH, Variant.NONE, 0);
                }
            }
        }
    }

    /** То же для прямоугольной кровли со своим свесом на каждой стороне. */
    static void eaves(PlanGrid g, Rect r, int deckY, Eaves e) {
        for (int x = r.x0() - e.west(); x <= r.x1() + e.east(); x++) {
            for (int z = r.z0() - e.north(); z <= r.z1() + e.south(); z++) {
                if (!r.contains(x, z)) {
                    g.putIfFree(x, deckY, z, Role.ROOF_TRIM, Facing.NORTH, Variant.NONE, 0);
                }
            }
        }
    }

    /** Есть ли клетка кровли не дальше distance (по Чебышёву) от (x, z). */
    static boolean near(int x, int z, int distance, java.util.function.BiPredicate<Integer, Integer> inRoof) {
        for (int dx = -distance; dx <= distance; dx++) {
            for (int dz = -distance; dz <= distance; dz++) {
                if (inRoof.test(x + dx, z + dz)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean isEdge(int x, int z, java.util.function.BiPredicate<Integer, Integer> inRoof) {
        return !inRoof.test(x - 1, z) || !inRoof.test(x + 1, z) || !inRoof.test(x, z - 1) || !inRoof.test(x, z + 1);
    }

    /**
     * Ступенчатая крыша: поверх корпуса надстраиваются уступы, каждый сужается на два блока с каждой стороны.
     *
     * @param tower стены уступов остеклены (иначе — фасадный материал со сквозными окнами)
     * @return верхняя отметка кровли (перекрытие последнего уступа)
     */
    static int stepped(PlanGrid g, Rect r, int deckY, int fh, int tiers, boolean tower) {
        int y = deckY;
        Rect cur = r;
        for (int i = 1; i <= tiers; i++) {
            Rect next = new Rect(cur.x0() + 2, cur.x1() - 2, cur.z0() + 2, cur.z1() - 2);
            if (next.width() < 4 || next.depth() < 4) {
                break;
            }
            // нижний уступ превращается в террасу с ограждением, на ней стоят стены следующего
            for (int x = cur.x0(); x <= cur.x1(); x++) {
                for (int z = cur.z0(); z <= cur.z1(); z++) {
                    boolean edge = x == cur.x0() || x == cur.x1() || z == cur.z0() || z == cur.z1();
                    if (!next.contains(x, z)) {
                        g.put(x, y, z, Role.ROOF_BLOCK);
                        if (edge) {
                            g.put(x, y + 1, z, Role.ROOF_TRIM);
                        }
                    }
                }
            }
            for (int dy = 1; dy < fh; dy++) {
                for (int x = next.x0(); x <= next.x1(); x++) {
                    for (int z = next.z0(); z <= next.z1(); z++) {
                        boolean wall = x == next.x0() || x == next.x1() || z == next.z0() || z == next.z1();
                        if (!wall) {
                            continue;
                        }
                        boolean corner = (x == next.x0() || x == next.x1()) && (z == next.z0() || z == next.z1());
                        Role role;
                        if (tower) {
                            role = corner ? Role.STRUCTURE : Role.WINDOW;
                        } else {
                            role = (corner || (x + z) % 3 != 0 || dy != Math.min(2, fh - 1))
                                    ? Role.FACADE_PRIMARY : Role.WINDOW;
                        }
                        g.put(x, y + dy, z, role);
                    }
                }
            }
            y += fh;
            for (int x = next.x0(); x <= next.x1(); x++) {
                for (int z = next.z0(); z <= next.z1(); z++) {
                    g.put(x, y, z, Role.ROOF_BLOCK);
                }
            }
            cur = next;
        }
        // парапет верхнего уступа
        for (int x = cur.x0(); x <= cur.x1(); x++) {
            for (int z = cur.z0(); z <= cur.z1(); z++) {
                if (x == cur.x0() || x == cur.x1() || z == cur.z0() || z == cur.z1()) {
                    g.put(x, y + 1, z, Role.ROOF_TRIM);
                }
            }
        }
        if (y == deckY) { // уступы не поместились: обычная плоская кровля
            for (int x = r.x0(); x <= r.x1(); x++) {
                for (int z = r.z0(); z <= r.z1(); z++) {
                    g.put(x, deckY, z, Role.ROOF_BLOCK);
                }
            }
        }
        return y;
    }

    /** Высота верхней твёрдой клетки в колонке начиная с deckY (для установки оборудования на кровлю). */
    static int surfaceY(PlanGrid g, int x, int z, int deckY, int limit) {
        int y = deckY;
        for (int yy = deckY; yy <= deckY + limit; yy++) {
            BlockOp op = g.get(x, yy, z);
            if (op != null && op.role() != Role.AIR) {
                y = yy;
            }
        }
        return y;
    }

    /** Технические надстройки: вентиляционные шахты, короба с вентиляторами и (по профилю) водяной бак. */
    private static final int SOLAR = RoomTemplates.intern("minecraft:daylight_detector[inverted=false,power=0]");
    private static final int ROD = RoomTemplates.intern("minecraft:lightning_rod[facing=up,powered=false,waterlogged=false]");
    private static final int SPIKE = RoomTemplates.intern("minecraft:end_rod[facing=up]");
    private static final int MAST = RoomTemplates.intern("minecraft:iron_bars[east=false,north=false,south=false,waterlogged=false,west=false]");

    static void roofTech(PlanGrid g, Rect r, int deckY, int limit, boolean tank, SplittableRandom rnd) {
        roofTech(g, r, deckY, limit, tank, rnd, false);
    }

    /**
     * То же; extras — ещё солнечные панели (ряды датчиков дневного света) и антенны на мачтах, как на кровлях панельных домов
     * игрока.
     */
    static void roofTech(PlanGrid g, Rect r, int deckY, int limit, boolean tank, SplittableRandom rnd, boolean extras) {
        List<int[]> placed = new ArrayList<>();
        int area = r.width() * r.depth();
        int want = Math.max(2, Math.min(8, area / 70)) + (extras ? 2 : 0);
        for (int attempt = 0; attempt < 80 && placed.size() < want; attempt++) {
            int x = r.x0() + 2 + rnd.nextInt(Math.max(1, r.width() - 4));
            int z = r.z0() + 2 + rnd.nextInt(Math.max(1, r.depth() - 4));
            int kind = tank && placed.isEmpty() ? 2 : rnd.nextInt(extras ? 5 : 2);
            int sx = kind == 1 ? 2 : (kind == 2 ? 3 : kind == 3 ? 4 : 1);
            int sz = kind == 2 ? 3 : kind == 3 ? 2 : 1;
            if (!tooClose(placed, x, z) && fits(g, x, z, sx, sz, r, deckY, limit)) {
                placeTech(g, kind, x, z, deckY, limit, rnd);
                placed.add(new int[] {x, z});
            }
        }
    }

    private static boolean tooClose(List<int[]> placed, int x, int z) {
        for (int[] p : placed) {
            if (Math.abs(p[0] - x) < 5 && Math.abs(p[1] - z) < 5) {
                return true;
            }
        }
        return false;
    }

    /** Основание должно целиком лежать на ровной кровле из ROOF_BLOCK на одной высоте и внутри кровли. */
    private static boolean fits(PlanGrid g, int x, int z, int sx, int sz, Rect r, int deckY, int limit) {
        if (x + sx > r.x1() - 1 || z + sz > r.z1() - 1) {
            return false;
        }
        int baseY = -1;
        for (int dx = 0; dx < sx; dx++) {
            for (int dz = 0; dz < sz; dz++) {
                int y = surfaceY(g, x + dx, z + dz, deckY, limit);
                BlockOp top = g.get(x + dx, y, z + dz);
                if (top == null || top.role() != Role.ROOF_BLOCK) {
                    return false;
                }
                if (baseY >= 0 && baseY != y) {
                    return false;
                }
                baseY = y;
                if (!g.free(x + dx, y + 1, z + dz)) {
                    return false;
                }
            }
        }
        return true;
    }

    private static void placeTech(PlanGrid g, int kind, int x, int z, int deckY, int limit, SplittableRandom rnd) {
        int base = surfaceY(g, x, z, deckY, limit) + 1;
        switch (kind) {
            case 0 -> { // вентиляционная шахта: столб с крышкой-люком, лежащей на торце
                int h = 2 + rnd.nextInt(2);
                for (int dy = 0; dy < h; dy++) {
                    g.put(x, base + dy, z, Role.STRUCTURE);
                }
                g.put(x, base + h, z, Role.AC_VENT, Facing.NORTH, Variant.TRAPDOOR_BOTTOM);
            }
            case 1 -> { // короб вентиляторов: два железных блока с люками сверху
                for (int dx = 0; dx < 2; dx++) {
                    g.put(x + dx, base, z, Role.AC_UNIT);
                    g.put(x + dx, base + 1, z, Role.AC_VENT, Facing.NORTH, Variant.TRAPDOOR_BOTTOM);
                }
            }
            case 3 -> { // солнечные панели: два ряда по четыре датчика дневного света
                for (int dx = 0; dx < 4; dx++) {
                    for (int dz = 0; dz < 2; dz++) {
                        g.put(x + dx, base, z + dz, Role.FURNITURE, Facing.NORTH, Variant.NONE, SOLAR);
                    }
                }
            }
            case 4 -> { // антенна: мачта из железной решётки, громоотвод или штырь
                int h = 2 + rnd.nextInt(3);
                for (int dy = 0; dy < h; dy++) {
                    g.put(x, base + dy, z, Role.FURNITURE, Facing.NORTH, Variant.NONE, MAST);
                }
                g.put(x, base + h, z, Role.FURNITURE, Facing.NORTH, Variant.NONE, rnd.nextBoolean() ? ROD : SPIKE);
            }
            default -> { // водяной бак на четырёх опорах
                for (int dx : new int[] {0, 2}) {
                    for (int dz : new int[] {0, 2}) {
                        for (int dy = 0; dy < 2; dy++) {
                            g.put(x + dx, base + dy, z + dz, Role.STRUCTURE);
                        }
                    }
                }
                for (int dx = 0; dx < 3; dx++) {
                    for (int dz = 0; dz < 3; dz++) {
                        for (int dy = 2; dy < 4; dy++) {
                            g.put(x + dx, base + dy, z + dz, Role.FACADE_SECONDARY);
                        }
                    }
                }
            }
        }
    }

    /** Секции таунхаусов: каждая получает свою кровлю; высоты соседних секций различаются. */
    static void townhouseRoofs(PlanGrid g, RoofShape shape, int run, int[] unitEdges, int[] setback, int top, int d,
                               int overhang, SplittableRandom rnd) {
        int n = unitEdges.length - 1;
        int[] bump = new int[n];
        for (int i = 0; i < n; i++) {
            bump[i] = rnd.nextInt(3);
            if (i > 0 && bump[i] == bump[i - 1]) {
                bump[i] = (bump[i] + 1) % 3;
            }
        }
        for (int i = 0; i < n; i++) {
            int zFront = d - 1 - setback[i];
            Rect r = new Rect(unitEdges[i], unitEdges[i + 1], 0, zFront);
            int deck = top + bump[i];
            for (int y = top + 1; y <= deck; y++) {
                for (int x = r.x0(); x <= r.x1(); x++) {
                    for (int z = r.z0(); z <= r.z1(); z++) {
                        if (x == r.x0() || x == r.x1() || z == r.z0() || z == r.z1()) {
                            g.put(x, y, z, (x == r.x0() || x == r.x1()) && (z == 0 || z == zFront)
                                    ? Role.STRUCTURE : Role.FACADE_PRIMARY);
                        }
                    }
                }
            }
            for (int x = r.x0() + 1; x < r.x1(); x++) {
                for (int z = 1; z < zFront; z++) {
                    g.put(x, deck, z, Role.FLOOR);
                }
            }
            // свес настройки — у фасадов и торцов ряда; между соседними секциями его нет (кровли не врезаются друг в друга)
            int o = overhang;
            Eaves eaves = new Eaves(i == 0 ? o : 0, i == n - 1 ? o : 0, o, o);
            if (shape == RoofShape.FLAT || shape == RoofShape.STEPPED) {
                flat(g, r, deck, (x, z) -> r.contains(x, z), Parapet.SOLID);
                eaves(g, r, deck, eaves);
            } else {
                pitched(g, shape, r, deck, run, eaves);
            }
        }
    }
}
