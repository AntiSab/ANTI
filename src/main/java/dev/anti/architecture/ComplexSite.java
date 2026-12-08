package dev.anti.architecture;

import dev.anti.config.BuildingSpec;
import dev.anti.config.ElementDensity;
import dev.anti.config.FacadeMode;
import dev.anti.config.FootprintShape;
import dev.anti.config.RoofPitch;
import dev.anti.config.RoofShape;
import dev.anti.config.Variability;
import dev.anti.core.BlockOp;
import dev.anti.core.BuildingPlan;
import dev.anti.core.Facing;
import dev.anti.core.Pos;
import dev.anti.core.Role;
import dev.anti.core.Variant;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.SplittableRandom;

/**
 * Участок комплекса и общие приёмы построения: коробка здания, окна, двери, марши, крыши, деревья, фонари,
 * скамейки, фонтан, навесы и вывески. Координаты участка: x вдоль ширины, z вдоль глубины, фасад со входом —
 * сторона z = d - 1 (юг). Уровень земли — y = f: там лежат покрытие участка и пол первого этажа, дверь — на f + 1.
 */
final class ComplexSite {
    /** Запас плана вокруг участка: свесы крыш, навесы, козырьки. */
    static final int MARGIN = 4;

    final BuildingSpec s;
    final PlanGrid g;
    final int w, d, f, fh, floors;
    final SplittableRandom rnd;
    /** Клетка входа на фасаде (x) и клетка снаружи перед ним (z): точка привязки здания к игроку. */
    int entranceX, entranceZ;
    /** Основной корпус: к нему применяется форма плана; null — у построек без формы. */
    Box body;

    ComplexSite(BuildingSpec s) {
        this.s = s;
        w = s.width();
        d = s.depth();
        f = s.foundationDepth();
        fh = s.floorHeight();
        floors = s.floors();
        g = new PlanGrid(w, d, MARGIN + s.roofOverhang());
        long seed = s.variability() == Variability.STRICT ? 0 : s.seed();
        rnd = new SplittableRandom(seed * 0x9E3779B97F4A7C15L + s.complexKind().ordinal() * 0xBF58476D1CE4E5B9L + 1);
        entranceX = w / 2;
        entranceZ = d;
    }

    BuildingPlan finish() {
        g.connectRailings();
        List<BlockOp> ops = g.sortedOps();
        Pos entrance = new Pos(g.margin + entranceX, f + 1, g.margin + entranceZ);
        return new BuildingPlan(g.sizeX, g.maxY() + 1, g.sizeZ, List.copyOf(ops), entrance, Facing.SOUTH, g.margin, g.entities);
    }

    // ---------------------------------------------------------------- форма плана

    /**
     * Форма плана (Г, П, Т, О…): из готового корпуса вырезаются клетки вне маски буквы — там двор с газоном.
     * Открывшиеся грани становятся стенами с окнами (углы — столбы), по краю плоской кровли — парапет;
     * навесы, вывески и козырьки перед вырезанными клетками убираются. Если вход попал во двор,
     * дверь ставится в ближайшую к фасаду стену, обращённую на юг.
     */
    void applyShape() {
        FootprintShape shape = s.shape();
        if (body == null || !shape.isLetter()) {
            return;
        }
        Box b = body;
        if (Math.min(b.width(), b.depth()) < Footprints.minSide(shape, 5)) {
            return;
        }
        boolean[][] m = Footprints.mask(shape, b.width(), b.depth(), Footprints.armFor(b.width(), b.depth(), 1, s.inset()));
        java.util.function.BiPredicate<Integer, Integer> in = (x, z) -> b.contains(x, z) && m[x - b.x0()][z - b.z0()];
        int maxY = g.maxY();
        int top = f + floors * fh;
        for (int x = b.x0() - 5; x <= b.x1() + 5; x++) {
            for (int z = b.z0() - 5; z <= b.z1() + 5; z++) {
                int px = Math.max(b.x0(), Math.min(b.x1(), x)), pz = Math.max(b.z0(), Math.min(b.z1(), z));
                if (in.test(px, pz)) {
                    continue;
                }
                if (b.contains(x, z)) {
                    for (int y = 0; y <= maxY; y++) {
                        g.remove(x, y, z);
                    }
                    g.put(x, f, z, Role.YARD_GRASS);
                    g.put(x, f + 1, z, Role.AIR);
                    g.put(x, f + 2, z, Role.AIR);
                } else {
                    for (int y = f + 1; y <= maxY; y++) {
                        g.remove(x, y, z);
                    }
                }
            }
        }
        boolean flat = s.roofShape() == RoofShape.FLAT;
        for (int x = b.x0(); x <= b.x1(); x++) {
            for (int z = b.z0(); z <= b.z1(); z++) {
                if (!in.test(x, z)) {
                    continue;
                }
                boolean openX = b.contains(x - 1, z) && !in.test(x - 1, z) || b.contains(x + 1, z) && !in.test(x + 1, z);
                boolean openZ = b.contains(x, z - 1) && !in.test(x, z - 1) || b.contains(x, z + 1) && !in.test(x, z + 1);
                if (!openX && !openZ) {
                    continue;
                }
                boolean corner = openX && openZ || openX && (z == b.z0() || z == b.z1()) || openZ && (x == b.x0() || x == b.x1());
                int along = openZ ? x : z;
                for (int k = 0; k < floors; k++) {
                    int slab = f + k * fh;
                    g.put(x, slab, z, k == 0 ? Role.FOUNDATION : Role.FACADE_PRIMARY);
                    for (int dy = 1; dy < fh; dy++) {
                        boolean win = !corner && Math.floorMod(along, 3) != 0 && dy >= 2 && dy <= Math.max(2, fh - 2);
                        g.put(x, slab + dy, z, corner ? Role.STRUCTURE : win ? Role.WINDOW : Role.FACADE_PRIMARY);
                    }
                }
                if (flat) {
                    g.put(x, top, z, Role.ROOF_BLOCK);
                    g.put(x, top + 1, z, Role.ROOF_TRIM);
                }
            }
        }
        // вход: если двери у точки входа не осталось — новая в ближайшей к фасаду южной стене
        for (int y = f + 1, z = 0; z < d; z++) {
            BlockOp op = g.get(entranceX, y, z);
            if (op != null && op.role() == Role.DOOR) {
                return;
            }
        }
        int bestX = -1, bestZ = -1;
        for (int z = b.z1(); z >= b.z0() && bestX < 0; z--) {
            int bestDist = Integer.MAX_VALUE;
            for (int x = b.x0() + 1; x < b.x1(); x++) {
                boolean southOpen = in.test(x, z) && !in.test(x, z + 1);
                boolean wall = southOpen && in.test(x - 1, z) && !in.test(x - 1, z + 1) && in.test(x + 1, z) && !in.test(x + 1, z + 1);
                if (wall && in.test(x, z - 1) && Math.abs(x - b.cx()) < bestDist) {
                    bestDist = Math.abs(x - b.cx());
                    bestX = x;
                    bestZ = z;
                }
            }
        }
        if (bestX >= 0) {
            door(new Wall(Facing.SOUTH, bestZ, b.x0(), b.x1()), bestX, f + 1);
            entranceX = bestX;
            entranceZ = bestZ + 1;
        }
    }

    // ---------------------------------------------------------------- геометрия

    /** Прямоугольник на участке, границы включительно. */
    record Box(int x0, int x1, int z0, int z1) {
        int width() { return x1 - x0 + 1; }
        int depth() { return z1 - z0 + 1; }
        int cx() { return (x0 + x1) / 2; }
        int cz() { return (z0 + z1) / 2; }
        boolean contains(int x, int z) { return x >= x0 && x <= x1 && z >= z0 && z <= z1; }
        boolean edge(int x, int z) { return contains(x, z) && (x == x0 || x == x1 || z == z0 || z == z1); }
        boolean corner(int x, int z) { return (x == x0 || x == x1) && (z == z0 || z == z1); }
        UrbanRoofs.Rect rect() { return new UrbanRoofs.Rect(x0, x1, z0, z1); }
        Wall front() { return new Wall(Facing.SOUTH, z1, x0, x1); }
        Wall back() { return new Wall(Facing.NORTH, z0, x0, x1); }
        Wall left() { return new Wall(Facing.WEST, x0, z0, z1); }
        Wall right() { return new Wall(Facing.EAST, x1, z0, z1); }
        List<Wall> walls() { return List.of(front(), back(), left(), right()); }
    }

    /** Наружная стена: сторона наружу, линия стены, диапазон вдоль неё; q — от стены наружу (q &lt; 0 — внутрь). */
    record Wall(Facing out, int line, int a0, int a1) {
        boolean alongX() { return out == Facing.NORTH || out == Facing.SOUTH; }
        int x(int a, int q) { return alongX() ? a : line + q * out.dx; }
        int z(int a, int q) { return alongX() ? line + q * out.dz : a; }
        int mid() { return (a0 + a1) / 2; }
        int len() { return a1 - a0 + 1; }
    }

    /** Материалы стены, в которых можно прорезать окно. */
    private static final Set<Role> WALLISH = EnumSet.of(Role.FACADE_PRIMARY, Role.FACADE_SECONDARY, Role.BRICK_WALL,
            Role.YARD_LOG, Role.STRUCTURE);

    void put(Wall wl, int a, int q, int y, Role role) {
        g.put(wl.x(a, q), y, wl.z(a, q), role);
    }

    void put(Wall wl, int a, int q, int y, Role role, Facing facing, Variant variant) {
        g.put(wl.x(a, q), y, wl.z(a, q), role, facing, variant);
    }

    void putIfFree(Wall wl, int a, int q, int y, Role role) {
        g.putIfFree(wl.x(a, q), y, wl.z(a, q), role, Facing.NORTH, Variant.NONE, 0);
    }

    boolean isWall(Wall wl, int a, int y) {
        BlockOp c = g.get(wl.x(a, 0), y, wl.z(a, 0));
        return c != null && WALLISH.contains(c.role()) && !(a == wl.a0() || a == wl.a1());
    }

    /** Покрытие участка на уровне земли и воздух на два блока над ним (срезает траву и кусты). */
    void ground(Box b, Role role) {
        for (int x = b.x0(); x <= b.x1(); x++) {
            for (int z = b.z0(); z <= b.z1(); z++) {
                g.put(x, f, z, role);
                g.put(x, f + 1, z, Role.AIR);
                g.put(x, f + 2, z, Role.AIR);
            }
        }
    }

    /**
     * Коробка здания: фундамент, перекрытия, стены по периметру (углы — столбы STRUCTURE), воздух внутри.
     * При облицовке «пояса» перекрытия выходят на фасад поясами другого материала.
     *
     * @return высота верхнего перекрытия (настил под крышу)
     */
    int box(Box b, int floors, int fh, Role wall) {
        boolean belts = s.facadeMode() == FacadeMode.BELTS;
        int top = f + floors * fh;
        for (int x = b.x0(); x <= b.x1(); x++) {
            for (int z = b.z0(); z <= b.z1(); z++) {
                boolean edge = b.edge(x, z);
                for (int y = 0; y < f; y++) {
                    g.put(x, y, z, Role.FOUNDATION);
                }
                for (int k = 0; k < floors; k++) {
                    int y = f + k * fh;
                    g.put(x, y, z, !edge ? Role.FLOOR : k == 0 ? Role.FOUNDATION : belts ? Role.FACADE_SECONDARY : wall);
                    for (int dy = 1; dy < fh; dy++) {
                        g.put(x, y + dy, z, !edge ? Role.AIR : b.corner(x, z) ? Role.STRUCTURE : wall);
                    }
                }
                g.put(x, top, z, edge && belts ? Role.FACADE_SECONDARY : edge ? wall : Role.FLOOR);
            }
        }
        return top;
    }

    /**
     * Окна по стене на одном этаже: группы по win окон через pier простенка, симметрично от середины стены;
     * ряды lo..hi считаются от перекрытия этажа. Окно прорезается только в стене (двери и колонны не трогаются).
     */
    void windows(Wall wl, int slabY, int lo, int hi, int win, int pier) {
        int a0 = wl.a0() + 2, a1 = wl.a1() - 2;
        int usable = a1 - a0 + 1;
        int n = (usable + pier) / (win + pier);
        if (n <= 0) {
            return;
        }
        int span = n * win + (n - 1) * pier;
        int start = a0 + (usable - span) / 2;
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < win; j++) {
                int a = start + i * (win + pier) + j;
                for (int y = slabY + lo; y <= slabY + hi; y++) {
                    if (isWall(wl, a, y)) {
                        put(wl, a, 0, y, Role.WINDOW);
                    }
                }
            }
        }
    }

    /** Окна на всех этажах всех стен коробки (ряды 2..fh-2 от перекрытия, у низкого этажа — 2..2). */
    void windowsAll(Box b, int floors, int fh, int win, int pier) {
        for (Wall wl : b.walls()) {
            for (int k = 0; k < floors; k++) {
                windows(wl, f + k * fh, 2, Math.max(2, fh - 2), win, pier);
            }
        }
    }

    /** Дверь в стене (нижняя половина на высоте y), проход перед ней и за ней свободен. */
    void door(Wall wl, int a, int y) {
        Facing in = wl.out().opposite();
        put(wl, a, 0, y, Role.DOOR, in, Variant.DOOR_LOWER);
        put(wl, a, 0, y + 1, Role.DOOR, in, Variant.DOOR_UPPER);
        for (int q : new int[] {1, -1}) {
            put(wl, a, q, y, Role.AIR);
            put(wl, a, q, y + 1, Role.AIR);
        }
    }

    /** Видов ворот: каждые ворота целиком из одного материала люков, открытых вертикально. */
    static final int GATE_STYLES = 2;

    /** Роль люков ворот вида style. */
    static Role gateRole(int style) {
        return style == 1 ? Role.SHUTTER : Role.GATE_PANEL;
    }

    /** Ворота во всю ширину a0..a1 высотой h: люки в проёме, материал у каждых ворот свой (гаражи, склады, пожарные депо). */
    void gate(Wall wl, int a0, int a1, int y, int h) {
        int style = rnd.nextInt(GATE_STYLES);
        for (int a = a0; a <= a1; a++) {
            for (int dy = 0; dy < h; dy++) {
                put(wl, a, 0, y + dy, gateRole(style), wl.out(), Variant.TRAPDOOR_OPEN);
            }
        }
    }

    /**
     * Прямой марш на следующий этаж: ступени от клетки (x, z) в сторону dir, над маршем проём в перекрытии,
     * наверху вдоль проёма перила со стороны inward. Нужно fh + 2 свободных клеток вдоль стены.
     */
    void flight(int x, int z, int slabY, int fh, Facing dir, Facing inward) {
        for (int i = 0; i < fh; i++) {
            int px = x + dir.dx * i, pz = z + dir.dz * i;
            g.put(px, slabY + 1 + i, pz, Role.STAIRS, dir, Variant.NONE);
            for (int y = slabY + 1; y < slabY + 1 + i; y++) {
                g.put(px, y, pz, Role.FLOOR);
            }
            for (int y = slabY + 2 + i; y < slabY + fh; y++) {
                g.put(px, y, pz, Role.AIR);
            }
        }
        for (int i = -1; i <= fh - 2; i++) {
            int px = x + dir.dx * i, pz = z + dir.dz * i;
            if (i >= 0) {
                g.put(px, slabY + fh, pz, Role.AIR);
                g.put(px + inward.dx, slabY + fh + 1, pz + inward.dz, Role.INTERIOR_RAILING);
            } else {
                g.put(px, slabY + fh + 1, pz, Role.INTERIOR_RAILING);
            }
        }
    }

    /**
     * Марши между всеми этажами коробки у задней стены: чётные идут на восток у самой стены, нечётные — обратно
     * на запад рядом через проход, чтобы верхний марш не нависал над проёмом нижнего.
     */
    void flights(Box b, int floors, int fh) {
        if (floors < 2 || b.width() < fh + 6 || b.depth() < 7) {
            return;
        }
        for (int k = 0; k + 1 < floors; k++) {
            int slab = f + k * fh;
            if (k % 2 == 0) {
                flight(b.x0() + 2, b.z0() + 1, slab, fh, Facing.EAST, Facing.SOUTH);
            } else {
                flight(b.x0() + fh + 2, b.z0() + 3, slab, fh, Facing.WEST, Facing.SOUTH);
            }
        }
    }

    // ---------------------------------------------------------------- интерьер

    /** Мебель только в пустую клетку внутри здания: марши, перила и двери не трогаем. */
    void putIfAir(int x, int y, int z, Role role, Facing facing, Variant variant, int key) {
        BlockOp cur = g.get(x, y, z);
        if (cur != null && cur.role() == Role.AIR) {
            g.put(x, y, z, role, facing, variant, key);
        }
    }

    // ---------------------------------------------------------------- крыши

    /** Крыша над коробкой: формы из меню, плоская — с парапетом. */
    void roof(Box b, int deckY, RoofShape shape, UrbanRoofs.Parapet parapet) {
        if (shape == RoofShape.FLAT) {
            UrbanRoofs.flat(g, b.rect(), deckY, b::contains, parapet);
            UrbanRoofs.eaves(g, b.rect(), deckY, b::contains, s.roofOverhang());
        } else {
            UrbanRoofs.pitched(g, shape, b.rect(), deckY, s.roofPitch() == RoofPitch.GENTLE ? 2 : 1, s.roofOverhang());
        }
    }

    /** Кондиционеры и вентиляция на плоской кровле по плотности из меню. */
    void roofTech(Box b, int deckY) {
        if (s.roofShape() == RoofShape.FLAT && s.acDensity() != ElementDensity.NONE && b.width() >= 8 && b.depth() >= 6) {
            UrbanRoofs.roofTech(g, b.rect(), deckY, deckY + 8, false, rnd);
        }
    }

    // ---------------------------------------------------------------- благоустройство

    /**
     * Дерево из библиотеки образцов ({@link TreeLibrary}) не выше maxH и с кроной не шире maxR от ствола, в случайном
     * повороте; если подходящего образца нет — простое дерево: ствол и шапка листвы.
     */
    void tree(int x, int z, int maxH, int maxR) {
        TreeLibrary.Tree t = TreeLibrary.pick(rnd, maxR, maxH, TreeLibrary.climateOf(s.paletteId()));
        if (t != null) {
            TreeLibrary.place(g, t, x, f + 1, z, rnd.nextInt(4));
        } else {
            simpleTree(x, z, Math.min(6, maxH - 2), Math.min(2, maxR));
        }
    }

    /** Простое дерево: ствол высотой h и шапка листвы радиусом r. */
    void simpleTree(int x, int z, int h, int r) {
        for (int y = f + 1; y <= f + h; y++) {
            g.put(x, y, z, Role.YARD_LOG);
        }
        for (int dy = -1; dy <= 1; dy++) {
            int rr = dy == 1 ? r - 1 : r;
            for (int dx = -rr; dx <= rr; dx++) {
                for (int dz = -rr; dz <= rr; dz++) {
                    if (dx * dx + dz * dz <= rr * rr + 1) {
                        g.putIfFree(x + dx, f + h + dy, z + dz, Role.YARD_LEAVES, Facing.NORTH, Variant.NONE, 0);
                    }
                }
            }
        }
        g.putIfFree(x, f + h + 2, z, Role.YARD_LEAVES, Facing.NORTH, Variant.NONE, 0);
    }

    /** Фонарь на столбе высотой h (фонарь — верхний блок). */
    void lamp(int x, int z, int h) {
        for (int y = f + 1; y < f + h; y++) {
            g.put(x, y, z, Role.WALL_POST);
        }
        g.put(x, f + h, z, Role.LAMP);
    }

    /**
     * Лавочка по образцам игрока (см. {@link BenchTemplates}) на отрезке длиной len вдоль along; спинка со стороны back
     * (у кресел и диванов спинка стоит клеткой дальше), сидящий смотрит в противоположную сторону.
     */
    void bench(int x, int z, Facing back, Facing along, int len) {
        if (benchStyle == null) {
            benchStyle = BenchTemplates.Style.random(rnd);
        }
        BenchTemplates.place(g, benchStyle, x, z, f + 1, back, along, len);
    }

    /** Лавочки участка одного вида (выбирается при первой лавочке). */
    private BenchTemplates.Style benchStyle;

    /** Вид фонтана: форма чаши и высота струи. Струя у всех одна — источник на колонне, что стекает в воду чаши. */
    enum FountainStyle {
        /** Круглая чаша, струя в три блока над водой. */
        ROUND(false, 2, false),
        /** Квадратная чаша. */
        SQUARE(true, 2, false),
        /** Круглая чаша и высокая струя: вода падает с четырёх блоков. */
        TALL(false, 4, false),
        /** Квадратная чаша с фонарём на каждом углу. */
        SQUARE_LAMPS(true, 2, true);

        final boolean square;
        /** Высота колонны над водой чаши: струя начинается на блок выше. */
        final int column;
        final boolean cornerLamps;

        FountainStyle(boolean square, int column, boolean cornerLamps) {
            this.square = square;
            this.column = column;
            this.cornerLamps = cornerLamps;
        }
    }

    /**
     * Фонтан под открытым небом: вид выбирается по месту, а не по {@link #rnd}, чтобы не сдвигать случайные числа остальных
     * построек комплекса. Высокая струя и фонари над чашей требуют простора, поэтому для помещений есть {@link #fountain}.
     */
    void fountainOpen(int cx, int cz, int r) {
        FountainStyle[] styles = FountainStyle.values();
        fountain(cx, cz, r, styles[Math.floorMod(cx * 7919 + cz * 104729 + r, styles.length)]);
    }

    /** Круглый фонтан радиусом r: каменная чаша с водой и струя на колонне в центре. */
    void fountain(int cx, int cz, int r) {
        fountain(cx, cz, r, FountainStyle.ROUND);
    }

    /**
     * Фонтан радиусом r (для квадратной чаши — половина стороны): каменная чаша с водой и струя на колонне. Источник воды на
     * вершине колонны растекается по четырём соседним клеткам и падает в воду чаши, поэтому клетки над чашей до самой струи
     * воздух, а радиус от 2: у меньшего чаши нет воды рядом с колонной.
     */
    void fountain(int cx, int cz, int r, FountainStyle style) {
        int top = style.column; // последний блок колонны над уровнем чаши
        // чаша врезана в землю на блок: дно — под землёй, кромка и вода вровень с газоном (если фундамента нет — как есть)
        int f = Math.max(0, this.f - 1);
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                boolean rim;
                if (style.square) {
                    rim = Math.max(Math.abs(dx), Math.abs(dz)) == r;
                } else {
                    int q = dx * dx + dz * dz;
                    if (q > r * r + r) {
                        continue;
                    }
                    rim = q > (r - 1) * (r - 1) + (r - 1);
                }
                g.put(cx + dx, f, cz + dz, Role.FOUNDATION);
                g.put(cx + dx, f + 1, cz + dz, rim ? Role.FOUNDATION : Role.WATER);
                for (int y = f + 2; y <= f + top + 1; y++) {
                    g.put(cx + dx, y, cz + dz, Role.AIR);
                }
            }
        }
        for (int y = f + 1; y <= f + top; y++) {
            g.put(cx, y, cz, Role.WALL_POST);
        }
        g.put(cx, f + top + 1, cz, Role.WATER);
        if (style.cornerLamps) {
            for (int sx : new int[] {-r, r}) {
                for (int sz : new int[] {-r, r}) {
                    g.put(cx + sx, f + 2, cz + sz, Role.WALL_POST);
                    g.put(cx + sx, f + 3, cz + sz, Role.LAMP);
                }
            }
        }
    }

    /** Клумба: цветы на траве в прямоугольнике. */
    void flowers(Box b) {
        for (int x = b.x0(); x <= b.x1(); x++) {
            for (int z = b.z0(); z <= b.z1(); z++) {
                g.put(x, f, z, Role.YARD_GRASS);
                g.put(x, f + 1, z, Role.PLANT);
            }
        }
    }

    /** Полосатый навес над стеной на высоте y, на depth блоков наружу (при глубине от 3 — с уклоном). */
    void awning(Wall wl, int a0, int a1, int y, int depth) {
        for (int a = a0; a <= a1; a++) {
            Role cloth = Math.floorMod(a - a0, 2) == 0 ? Role.AWNING : Role.AWNING_ALT;
            for (int q = 1; q <= depth; q++) {
                int yy = depth >= 3 ? y - (q - 1) / 2 : y;
                putIfFree(wl, a, q, yy, cloth);
            }
        }
    }

    /** Цвета вывесок и брендов. */
    static final Role[] SIGN_COLORS = {Role.MURAL_RED, Role.MURAL_BLUE, Role.MURAL_CREEPER, Role.MURAL_PURPLE, Role.MURAL_RAY,
            Role.MURAL_CYAN, Role.MURAL_DARK, Role.MURAL_PINK};

    Role signColor() {
        return SIGN_COLORS[rnd.nextInt(SIGN_COLORS.length)];
    }

    /** Вывеска на стене: полоса цвета color на высоте y, «буквы» белыми блоками через один. */
    void sign(Wall wl, int a0, int a1, int y, Role color) {
        for (int a = a0; a <= a1; a++) {
            boolean letter = a > a0 && a < a1 && Math.floorMod(a - a0, 2) == 1 && rnd.nextInt(5) != 0;
            put(wl, a, 0, y, letter ? Role.MURAL_WHITE : color);
        }
    }

    /** Ограда по периметру прямоугольника с проходами шириной gap посередине выбранных сторон. */
    void fence(Box b, Role role, int gap, Set<Facing> openSides) {
        for (Wall wl : b.walls()) {
            int mid = wl.mid();
            for (int a = wl.a0(); a <= wl.a1(); a++) {
                boolean opening = openSides.contains(wl.out()) && Math.abs(a - mid) <= gap / 2;
                if (!opening) {
                    put(wl, a, 0, f + 1, role);
                }
            }
        }
    }
}
