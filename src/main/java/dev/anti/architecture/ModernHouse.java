package dev.anti.architecture;

import dev.anti.config.BuildingSpec;
import dev.anti.config.RoofShape;
import dev.anti.config.Variability;
import dev.anti.core.BlockOp;
import dev.anti.core.BuildingPlan;
import dev.anti.core.Facing;
import dev.anti.core.Pos;
import dev.anti.core.Role;
import dev.anti.core.Variant;

import java.util.Arrays;
import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

/**
 * Современный частный дом: не коробка, а композиция объёмов, зависящая от seed. Объёмы сдвигаются и нависают
 * друг над другом (консоль), нижние крыши становятся террасами с ограждением, верхние — плоскими кровлями с
 * тонким выступающим карнизом. Стены глухие (штукатурка, дерево, тёмная облицовка) с панорамным остеклением в
 * тёмных рамах или отдельными окнами в рамке; вход — деревянная панель с козырьком.
 *
 * Координаты корпуса: x вдоль ширины, z вдоль глубины, вход на стороне +z. Уровни k — этажи; объём занимает
 * этажи [k0, k1). Занятость клетки на этаже даёт сразу и наружные стены, и перекрытия, и консоли.
 */
final class ModernHouse {
    /** Запас плана: свесы, наружные лестницы и кроны деревьев по краям участка (до 4 блоков от ствола). */
    private static final int MARGIN = 7;

    /** Объём здания: прямоугольник и диапазон этажей; clad: 0 — штукатурка, 1 — дерево, 2 — тёмная облицовка. */
    private record Box(int x0, int x1, int z0, int z1, int k0, int k1, int clad) {
        boolean has(int x, int z, int k) {
            return k >= k0 && k < k1 && x >= x0 && x <= x1 && z >= z0 && z <= z1;
        }
    }

    private final BuildingSpec s;
    private final int w, d, floors, fh, t, f;
    private final SplittableRandom rnd;
    private final PlanGrid g;
    private final List<Box> boxes = new ArrayList<>();
    private int doorX, doorLine;
    private int coreCenter = -1;   // центр каменного входного ядра по x или -1, если ядра нет
    private final boolean[][] court;   // клетки внутреннего дворика большого дома
    private boolean hasCourt;
    private int tunX0 = -1, tunX1 = -1, tunZ0 = -1, tunZ1 = -1;   // проход со двора наружу (клетки первого этажа)
    private int seedMix;
    private final List<Box> pitchedBoxes = new ArrayList<>();
    private final List<Run> frameRuns = new ArrayList<>();
    private final List<Integer> frameDepth = new ArrayList<>();

    /** Снимок клеток по уровням (индекс k·(w·d) + z·w + x): занятость корпуса и облицовка первой накрывшей клетки. */
    private byte[] occMask = new byte[0];
    private byte[] cladMask = new byte[0];

    private ModernHouse(BuildingSpec spec) {
        s = spec;
        w = spec.width();
        d = spec.depth();
        floors = spec.floors();
        fh = spec.floorHeight();
        t = spec.wallThickness();
        f = spec.foundationDepth();
        rnd = new SplittableRandom((spec.variability() == Variability.STRICT ? 0 : spec.seed()) ^ 0x6D6F6465726EL);
        g = new PlanGrid(w, d, MARGIN);
        court = new boolean[w][d];
    }

    static BuildingPlan plan(BuildingSpec spec) {
        return new ModernHouse(spec).build();
    }

    // ------------------------------------------------------------------ композиция

    private void compose() {
        boolean wide = w >= 12 && d >= 9;
        if (wide && (w > 20 || d > 20)) {
            composeModules();
            return;
        }
        int type = rnd.nextInt(4);
        boolean mirror = rnd.nextBoolean();
        int c = Math.max(3, w / 4 + rnd.nextInt(2));
        int sh = Math.max(3, w / 5 + rnd.nextInt(2));
        int e = Math.max(4, d / 3);
        List<Box> raw = new ArrayList<>();
        if (!wide) {
            raw.add(new Box(0, w - 1, 0, d - 1, 0, floors, 0));
        } else if (floors == 1) {
            if (type % 2 == 0) {
                raw.add(new Box(0, w - 1 - c, 0, d - 1, 0, 1, 0));
            } else {
                raw.add(new Box(0, w - 1, 0, d - 1 - e, 0, 1, 0));
                raw.add(new Box(0, w / 2, d - e, d - 1, 0, 1, 1));
            }
        } else {
            switch (type) {
                case 0 -> { // консоль: нижний этаж отступает слева, верхний нависает над ним
                    raw.add(new Box(c, w - 1, 0, d - 1, 0, 1, 0));
                    raw.add(new Box(0, w - 1 - sh, 0, d - 1, 1, floors, 1));
                }
                case 1 -> { // два крыла разной высоты, правое отступает от фасада
                    int wl = w / 2 + rnd.nextInt(2);
                    raw.add(new Box(0, wl, 0, d - 1, 0, floors, 0));
                    raw.add(new Box(wl, w - 1, 0, d - 3, 0, floors - 1, 1));
                }
                case 2 -> { // верх сдвинут вглубь: над передней частью цоколя — терраса
                    raw.add(new Box(0, w - 1, 0, d - 1, 0, 1, 1));
                    raw.add(new Box(sh / 2, w - 1, 0, d - 1 - e, 1, floors, 0));
                }
                default -> { // ступенчатая шахматка этажей
                    raw.add(new Box(0, w - 1 - sh, 0, d - 1, 0, 1, 0));
                    raw.add(new Box(c, w - 1, 0, d - 1, 1, 2, 2));
                    if (floors > 2) {
                        raw.add(new Box(c, w - 1 - sh, 0, d - 1, 2, floors, 1));
                    }
                }
            }
        }
        // каменное входное ядро: выступает вперёд из отодвинутых объёмов и несёт дверь
        if (wide && d >= 10 && rnd.nextInt(2) == 0 && raw.size() >= 1) {
            int ux0 = Integer.MAX_VALUE, ux1 = 0;
            for (Box b : raw) {
                if (b.k0 == 0) {
                    ux0 = Math.min(ux0, b.x0);
                    ux1 = Math.max(ux1, b.x1);
                }
            }
            if (ux1 - ux0 >= 9) {
                int cc = ux0 + 1 + rnd.nextInt(ux1 - ux0 - 6);
                List<Box> pulled = new ArrayList<>();
                for (Box b : raw) {
                    pulled.add(new Box(b.x0, b.x1, b.z0, Math.min(b.z1, d - 3), b.k0, b.k1, b.clad));
                }
                raw.clear();
                raw.addAll(pulled);
                raw.add(new Box(cc, cc + 5, 0, d - 1, 0, floors, 3));
                coreCenter = mirror ? w - 1 - (cc + 2) : cc + 2;
            }
        }
        for (Box b : raw) {
            boxes.add(mirror ? new Box(w - 1 - b.x1, w - 1 - b.x0, b.z0, b.z1, b.k0, b.k1, b.clad) : b);
        }
    }

    /** Границы n равных частей длины len: edges[i]..edges[i+1]-1. */
    private static int[] edges(int len, int n) {
        int[] e = new int[n + 1];
        for (int i = 0; i <= n; i++) {
            e[i] = Math.round(i * (float) len / n);
        }
        return e;
    }

    /**
     * Большой дом собирается из множества небольших коробок: сетка модулей по 7–9 блоков, у каждого своя высота,
     * облицовка и выступ/отступ от линии фасада; верхняя часть модуля шире нижней и нависает над ней.
     * Очень большой дом получает внутренний дворик на месте центральных модулей.
     */
    private void composeModules() {
        int cs = 7 + rnd.nextInt(3);
        int cols = Math.max(w > 20 ? 3 : 2, Math.round(w / (float) cs)), rows = Math.max(d > 20 ? 3 : 2, Math.round(d / (float) cs));
        int[] xs = edges(w, cols), zs = edges(d, rows);
        boolean[][] hole = new boolean[cols][rows];
        int ci0 = 1, ci1 = cols - 2, cj0 = 1, cj1 = rows - 2;
        boolean closed = cols >= 3 && rows >= 3;
        if (closed) {
            // замкнутый дворик на месте всех центральных модулей
            for (int i = ci0; i <= ci1; i++) {
                for (int j = cj0; j <= cj1; j++) {
                    hole[i][j] = true;
                }
            }
            hasCourt = true;
        } else if (cols >= 3 || rows >= 3) {
            // П-образный дом: модуль в середине края вырезан, дворик открыт наружу
            int i = cols >= 3 ? cols / 2 : (rnd.nextBoolean() ? 0 : cols - 1);
            int j = rows >= 3 ? rows / 2 : (rnd.nextBoolean() ? 0 : rows - 1);
            if (cols >= 3) {
                j = rnd.nextBoolean() ? 0 : rows - 1;
            }
            hole[i][j] = true;
            hasCourt = true;
        }
        int tallI = rnd.nextInt(cols), tallJ = rnd.nextInt(rows);
        while (hole[tallI][tallJ]) {
            tallI = (tallI + 1) % cols;
        }
        for (int i = 0; i < cols; i++) {
            for (int j = 0; j < rows; j++) {
                int x0 = xs[i], x1 = xs[i + 1] - 1, z0 = zs[j], z1 = zs[j + 1] - 1;
                if (hole[i][j]) {
                    for (int x = x0; x <= x1; x++) {
                        for (int z = z0; z <= z1; z++) {
                            court[x][z] = true;
                        }
                    }
                    continue;
                }
                int kc = i == tallI && j == tallJ ? floors : 1 + rnd.nextInt(floors);
                int clad = rnd.nextInt(4);
                // ground floor retreats from the border of the footprint, the upper part stays flush and overhangs
                int insL = i == 0 ? rnd.nextInt(3) : 0, insR = i == cols - 1 ? rnd.nextInt(3) : 0;
                int insB = j == 0 ? rnd.nextInt(3) : 0, insF = j == rows - 1 ? rnd.nextInt(3) : 0;
                if (x1 - x0 + 1 - insL - insR < 5) {
                    insL = 0;
                    insR = 0;
                }
                if (z1 - z0 + 1 - insB - insF < 5) {
                    insB = 0;
                    insF = 0;
                }
                if (kc == 1) {
                    boxes.add(new Box(x0 + insL, x1 - insR, z0 + insB, z1 - insF, 0, 1, clad));
                } else {
                    boxes.add(new Box(x0 + insL, x1 - insR, z0 + insB, z1 - insF, 0, 1, rnd.nextInt(4)));
                    boxes.add(new Box(x0, x1, z0, z1, 1, kc, clad));
                }
            }
        }
        if (closed) {
            // проход со двора наружу: ширина 5, через переднее или заднее кольцо, этаж над ним остаётся мостом
            int ic = (ci0 + ci1) / 2;
            boolean front = rnd.nextBoolean();
            int jr = front ? rows - 1 : 0;
            int xc = (xs[ic] + xs[ic + 1] - 1) / 2;
            tunX0 = xc - 2;
            tunX1 = xc + 2;
            tunZ0 = zs[jr];
            tunZ1 = zs[jr + 1] - 1;
        }
    }

    /**
     * Снимок клеток по уровням: занятость корпуса и номер облицовки первой накрывшей клетку. occ, isWall и cladAt
     * вызываются на каждую клетку сетки фасада (миллионы раз на большой коробке), а раньше каждый заново перебирал
     * все объёмы здания. Объёмы после compose() не меняются, поэтому снимок строится один раз на постройку.
     */
    private void cellMasks() {
        int levels = floors + 2;   // запросы заглядывают на уровень кровли; занятости выше floors нет ни у одного объёма
        int area = w * d;
        occMask = new byte[levels * area];
        cladMask = new byte[levels * area];
        // Обход объёмов с конца: клетку задаёт первый накрывший её объём (так же читает cladAt), значит поздние пишут раньше.
        for (int i = boxes.size() - 1; i >= 0; i--) {
            Box b = boxes.get(i);
            int x0 = Math.max(b.x0, 0), x1 = Math.min(b.x1, w - 1);
            int z0 = Math.max(b.z0, 0), z1 = Math.min(b.z1, d - 1);
            if (x0 > x1 || z0 > z1) {
                continue; // вырожденный объём, как в Box.has, не накрывает ничего
            }
            for (int k = Math.max(b.k0, 0); k < Math.min(b.k1, levels); k++) {
                for (int z = z0; z <= z1; z++) {
                    int row = k * area + z * w;
                    Arrays.fill(occMask, row + x0, row + x1 + 1, (byte) 1);
                    Arrays.fill(cladMask, row + x0, row + x1 + 1, (byte) b.clad);
                }
            }
        }
        if (tunX0 >= 0 && tunX0 <= w - 1) {
            // под проходом со двора на первом этаже корпуса нет — как в прежнем occ
            int to = Math.min(tunX1, w - 1);
            for (int z = Math.max(tunZ0, 0); z <= Math.min(tunZ1, d - 1); z++) {
                Arrays.fill(occMask, z * w + tunX0, z * w + to + 1, (byte) 0);
            }
        }
    }

    private boolean occ(int x, int z, int k) {
        if (k < 0 || k > floors + 1 || x < 0 || z < 0 || x >= w || z >= d) {
            return false;
        }
        return occMask[k * w * d + z * w + x] != 0;
    }

    private boolean inTunnel(int x, int z) {
        return tunX0 >= 0 && x >= tunX0 && x <= tunX1 && z >= tunZ0 && z <= tunZ1;
    }

    private int cladAt(int x, int z, int k) {
        if (k < 0 || k > floors + 1 || x < 0 || z < 0 || x >= w || z >= d) {
            return 0;
        }
        return cladMask[k * w * d + z * w + x];
    }

    private boolean exposed(int x, int z, int k, Facing dir) {
        return occ(x, z, k) && !occ(x + dir.dx, z + dir.dz, k);
    }

    private boolean isWall(int x, int z, int k) {
        if (!occ(x, z, k)) {
            return false;
        }
        for (int n = 1; n <= t; n++) {
            if (!occ(x - n, z, k) || !occ(x + n, z, k) || !occ(x, z - n, k) || !occ(x, z + n, k)) {
                return true;
            }
        }
        return false;
    }

    private boolean corner(int x, int z, int k) {
        return (exposed(x, z, k, Facing.EAST) || exposed(x, z, k, Facing.WEST))
                && (exposed(x, z, k, Facing.NORTH) || exposed(x, z, k, Facing.SOUTH));
    }

    private void stairs() {
        if (floors < 2) {
            return;
        }
        java.util.function.BiPredicate<Integer, Integer> inside = (x, z) -> {
            for (int k = 0; k < floors; k++) {
                if (!occ(x, z, k) || isWall(x, z, k)) {
                    return false;
                }
            }
            return true;
        };
        Stairwell.Spot spot = Stairwell.find(Stairwell.awayFromDoors(inside, Stairwell.doorColumns(g.cells.values(), MARGIN)),
                w, d, fh, doorX, doorLine - t, Stairwell.seedOf(s));
        Stairwell.Sink sink = new Stairwell.Sink() {
            public void put(int x, int y, int z, Role role, Facing facing, Variant variant) {
                g.put(x, y, z, role, facing, variant);
            }

            public void remove(int x, int y, int z) {
                g.remove(x, y, z);
            }
        };
        Stairwell.Walls walls = (x, y, z) -> {
            BlockOp o = g.get(x, y, z);
            return o == null ? null : o.role();
        };
        if (spot != null) {
            Stairwell.build(sink, spot, k -> y(k), fh, floors);
        } else {
            // марш негде поставить — вертикальная лестница у стены без окон
            Stairwell.ladderInstead(sink, walls, inside, Stairwell.doorColumns(g.cells.values(), MARGIN), k -> y(k), floors, w, d);
        }
        // большой дом из модулей разной высоты: в каждом объёме выше этажа, где своей лестницы нет, — своя (иначе его верхние
        // этажи недостижимы и остаются пустыми)
        for (Box b : boxes) {
            if (b.k1 < 2 || hasStairs(b) || w <= 20 && d <= 20) {
                continue;
            }
            java.util.function.BiPredicate<Integer, Integer> inBox = (x, z) -> {
                if (x < b.x0 || x > b.x1 || z < b.z0 || z > b.z1) {
                    return false;
                }
                for (int k = 0; k < b.k1; k++) {
                    if (!occ(x, z, k) || isWall(x, z, k)) {
                        return false;
                    }
                }
                return true;
            };
            java.util.List<int[]> doors = Stairwell.doorColumns(g.cells.values(), MARGIN);
            Stairwell.Spot own = Stairwell.find(Stairwell.awayFromDoors(inBox, doors), w, d, fh, doorX, doorLine - t, Stairwell.seedOf(s));
            if (own != null) {
                Stairwell.build(sink, own, k -> y(k), fh, b.k1);
            } else {
                Stairwell.ladderInstead(sink, walls, inBox, doors, k -> y(k), b.k1, w, d);
            }
        }
    }

    /** В колонках объёма уже есть ступени или скоба выше первого этажа. */
    private boolean hasStairs(Box b) {
        for (BlockOp o : g.cells.values()) {
            if ((o.role() == Role.STAIRS || o.role() == Role.LADDER) && o.pos().y() > f) {
                int x = o.pos().x() - MARGIN, z = o.pos().z() - MARGIN;
                if (x >= b.x0 && x <= b.x1 && z >= b.z0 && z <= b.z1) {
                    return true;
                }
            }
        }
        return false;
    }

    private int y(int k) {
        return f + k * fh;
    }

    // ------------------------------------------------------------------ построение

    private BuildingPlan build() {
        compose();
        cellMasks();
        foundation();
        slabs();
        walls();
        openings();
        entrance();
        rearExit();
        tunnelPath();
        WallDepth.carve(g, t, floors, this::y, this::occ, w, d);
        balconies();
        louvers();
        frames();
        pitchedRoofs();
        roofs();
        exteriorStair();
        accentTower();
        pillars();
        courtyardDoor();
        greenery();
        clearInterior();
        stairs();
        g.connectRailings();
        List<BlockOp> ops = g.sortedOps();
        Pos entrance = new Pos(MARGIN + doorX, f + 1, MARGIN + doorLine + 1);
        return new BuildingPlan(g.sizeX, g.maxY() + 1, g.sizeZ, List.copyOf(ops), entrance, Facing.SOUTH, MARGIN);
    }

    private void foundation() {
        for (int x = 0; x < w; x++) {
            for (int z = 0; z < d; z++) {
                if (isWall(x, z, 0)) {
                    for (int yy = 0; yy < f; yy++) {
                        g.put(x, yy, z, Role.FOUNDATION);
                    }
                }
            }
        }
    }

    /** Перекрытия: пол над занятой клеткой этажа и кровля над клеткой, над которой этажа нет. */
    private void slabs() {
        for (int k = 0; k <= floors; k++) {
            for (int x = 0; x < w; x++) {
                for (int z = 0; z < d; z++) {
                    boolean above = k < floors && occ(x, z, k);
                    boolean below = k > 0 && occ(x, z, k - 1);
                    if (above) {
                        Role r = isWall(x, z, k) ? (k == 0 ? Role.FOUNDATION : Role.ROOF_TRIM) : Role.FLOOR;
                        g.put(x, y(k), z, r);
                    } else if (below) {
                        g.put(x, y(k), z, isWall(x, z, k - 1) ? Role.ROOF_TRIM : Role.ROOF_BLOCK);
                    }
                }
            }
        }
    }

    private Role claddingRole(int clad) {
        return switch (clad) {
            case 1 -> Role.FACADE_SECONDARY;
            case 2 -> Role.STRUCTURE;
            case 3 -> Role.FOUNDATION;
            default -> Role.FACADE_PRIMARY;
        };
    }

    private void walls() {
        for (int k = 0; k < floors; k++) {
            for (int dy = 1; dy < fh; dy++) {
                for (int x = 0; x < w; x++) {
                    for (int z = 0; z < d; z++) {
                        if (!isWall(x, z, k)) {
                            continue;
                        }
                        Role r = corner(x, z, k) ? Role.STRUCTURE : claddingRole(cladAt(x, z, k));
                        g.put(x, y(k) + dy, z, r);
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------------ остекление

    private static int cx(Facing out, int line, int a, int q) {
        return switch (out) {
            case NORTH, SOUTH -> a;
            case EAST -> line + q;
            case WEST -> line - q;
        };
    }

    private static int cz(Facing out, int line, int a, int q) {
        return switch (out) {
            case SOUTH -> line + q;
            case NORTH -> line - q;
            case EAST, WEST -> a;
        };
    }

    private int hash(int a, int b, int c, int dd) {
        int h = a * 73856093 ^ b * 19349663 ^ c * 83492791 ^ dd * 2654435;
        h ^= h >>> 13;
        h *= 0x5bd1e995;
        h ^= h >>> 15;
        return h & 0x7fffffff;
    }

    /** Все участки наружных стен этажа: направление, линия, диапазон вдоль стены. */
    private record Run(Facing out, int line, int a0, int a1, int k) {
        int len() {
            return a1 - a0 + 1;
        }
    }

    private List<Run> runs(int k) {
        List<Run> list = new ArrayList<>();
        for (Facing out : Facing.SIDES) {
            boolean alongX = out == Facing.NORTH || out == Facing.SOUTH;
            int lines = alongX ? d : w;
            int len = alongX ? w : d;
            for (int line = 0; line < lines; line++) {
                int start = -1;
                for (int a = 0; a <= len; a++) {
                    boolean exp = a < len && (alongX ? exposed(a, line, k, out) : exposed(line, a, k, out));
                    if (exp && start < 0) {
                        start = a;
                    } else if (!exp && start >= 0) {
                        list.add(new Run(out, line, start, a - 1, k));
                        start = -1;
                    }
                }
            }
        }
        return list;
    }

    private void openings() {
        seedMix = rnd.nextInt(1 << 20);
        // вход выбирается заранее: самая длинная передняя стена первого этажа
        Run front = null;
        for (Run r : runs(0)) {
            if (r.out() != Facing.SOUTH) {
                continue;
            }
            if (coreCenter >= 0) {
                if (r.line() == d - 1 && r.a0() <= coreCenter && coreCenter <= r.a1()) {
                    front = r;
                }
            } else if (front == null || r.len() > front.len()
                    || r.len() == front.len() && r.line() > front.line()) {
                front = r;
            }
        }
        doorLine = front.line();
        doorX = coreCenter >= 0 ? coreCenter
                : front.a0() + front.len() / 2 + (front.len() > 8 ? rnd.nextInt(3) - 1 : 0);
        chooseFrames();
        for (int k = 0; k < floors; k++) {
            for (Run r : runs(k)) {
                glaze(r, seedMix, front);
            }
        }
    }

    private void put(Run r, int a, int q, int yy, Role role) {
        g.put(cx(r.out(), r.line(), a, q), yy, cz(r.out(), r.line(), a, q), role, r.out(), Variant.NONE);
    }

    /** Панорамное остекление или одно окно в рамке на участке стены; у входа — глухая панель. */
    private void glaze(Run r, int seedMix, Run front) {
        int pier = t + 1;
        int from = r.a0() + pier, to = r.a1() - pier;
        int span = to - from + 1;
        if (span < 3) {
            return;
        }
        int sY = y(r.k());
        boolean entryRun = r.equals(front);
        int roll = hash(r.k(), r.out().ordinal(), r.line() * 31 + r.a0(), seedMix) % 100;
        boolean glassy = (roll < 58 || frameRuns.contains(r)) && span >= 5;
        int inner = t - 1;
        if (entryRun) {
            // глухая стена с деревянной панелью у двери; остекление только сбоку от неё
            int doorFrom = doorX - 1, doorTo = doorX + 1;
            if (r.k() == 0) {
                for (int a = doorFrom; a <= doorTo; a++) {
                    for (int dy = 1; dy < fh; dy++) {
                        for (int p = 0; p <= inner; p++) {
                            put(r, a, -p, sY + dy, Role.FACADE_SECONDARY);
                        }
                    }
                }
            }
            if (!glassy || span < 12) {
                return;
            }
            // остекление на длинной части, не доходя до двери
            int side = doorX - 2 - from >= to - (doorX + 2) ? 0 : 1;
            if (side == 0) {
                frameGlass(r, from, doorX - 4, sY, inner);
            } else {
                frameGlass(r, doorX + 4, to, sY, inner);
            }
            return;
        }
        if (glassy) {
            frameGlass(r, from, to, sY, inner);
        } else {
            int ww = Math.min(span, 3 + hash(r.k(), r.line(), r.a0(), seedMix) % 2);
            int a0 = from + (span - ww) / 2;
            int lo = fh >= 4 ? 2 : 1;
            frameGlassRows(r, a0, a0 + ww - 1, sY, inner, lo, fh - 2);
        }
    }

    private void frameGlass(Run r, int from, int to, int sY, int inner) {
        if (to - from < 2) {
            return;
        }
        frameGlassRows(r, from, to, sY, inner, 1, fh - 2);
    }

    /** Проём a0..a1 по рядам lo..hi: тёмная рама по периметру, импосты через 3–4 блока, стекло у внутренней грани. */
    private void frameGlassRows(Run r, int a0, int a1, int sY, int inner, int lo, int hi) {
        if (hi < lo) {
            return;
        }
        int step = 3 + (a1 - a0 + r.k()) % 2;
        for (int a = a0 - 1; a <= a1 + 1; a++) {
            boolean side = a < a0 || a > a1;
            for (int dy = lo - 1; dy <= hi + 1; dy++) {
                boolean frame = side || dy == lo - 1 || dy == hi + 1;
                for (int p = 0; p <= inner; p++) {
                    if (frame) {
                        put(r, a, -p, sY + dy, Role.STRUCTURE);
                    } else if (p < inner) {
                        put(r, a, -p, sY + dy, Role.AIR);
                    } else {
                        boolean mullion = (a - a0) % step == step - 1 && a != a1
                                || (hi - lo >= 3 && dy == (lo + hi + 1) / 2);
                        put(r, a, -p, sY + dy, mullion ? Role.STRUCTURE : Role.WINDOW);
                    }
                }
            }
        }
    }

    /**
     * Балконы современного дома по образцам игрока («золотой» набор: стекло с люком-поручнем, высокое стекло, ступени со
     * стеклом и крышей, пол из люков): шириной 3 с дверью по центру, на верхних этажах примерно у каждой третьей стены,
     * перед которой свободно и под которой нет кровли другого объёма (там уже терраса). Вид один на дом.
     */
    private void balconies() {
        BalconyKit.Style style = BalconyKit.Style.pick(s.variability() == Variability.STRICT ? 0 : s.seed(), true);
        int dep = style == BalconyKit.Style.GLASS_TALL ? 1 : 2;
        for (int k = 1; k < floors; k++) {
            int sY = y(k);
            for (Run r : runs(k)) {
                if (r.len() < 2 * t + 5 || hash(r.k() * 13 + 5, r.out().ordinal(), r.line() * 31 + r.a0(), seedMix) % 3 != 0) {
                    continue;
                }
                int c = (r.a0() + r.a1()) / 2;
                if (!balconyFits(r, c - 1, c + 1, dep + 1, sY)) {
                    continue;
                }
                int key = 50_000 + k * 1_000 + r.out().ordinal() * 200 + c;
                BalconyKit.build(new BalconyKit.Sink() {
                    public BlockOp get(int x, int yy, int z) {
                        return g.get(x, yy, z);
                    }

                    public void put(int x, int yy, int z, Role role, Facing facing, Variant variant, int kk) {
                        g.put(x, yy, z, role, facing, variant, kk);
                    }

                    public void remove(int x, int yy, int z) {
                        g.remove(x, yy, z);
                    }
                }, new BalconyKit.Axes() {
                    public int x(int a, int q) {
                        return cx(r.out(), r.line(), a, q);
                    }

                    public int z(int a, int q) {
                        return cz(r.out(), r.line(), a, q);
                    }

                    public Facing out() {
                        return r.out();
                    }
                }, style, c - 1, c + 1, dep, sY, fh, key);
                // дверь у внутренней грани стены, перед ней в толще стены пусто
                int inner = t - 1;
                for (int p = 0; p < inner; p++) {
                    for (int dy = 1; dy <= 2; dy++) {
                        g.put(cx(r.out(), r.line(), c, -p), sY + dy, cz(r.out(), r.line(), c, -p), Role.AIR);
                    }
                }
                Facing inward = r.out().opposite();
                g.put(cx(r.out(), r.line(), c, -inner), sY + 1, cz(r.out(), r.line(), c, -inner), Role.BALCONY_DOOR, inward,
                        Variant.DOOR_LOWER, key);
                g.put(cx(r.out(), r.line(), c, -inner), sY + 2, cz(r.out(), r.line(), c, -inner), Role.BALCONY_DOOR, inward,
                        Variant.DOOR_UPPER, key);
            }
        }
    }

    /** Перед стеной в колонках a0..a1 на глубину depth и высоту этажа пусто, ниже нет кровли объёма, за дверью — комната. */
    private boolean balconyFits(Run r, int a0, int a1, int depth, int sY) {
        int inner = t - 1;
        int bx = cx(r.out(), r.line(), (a0 + a1) / 2, -inner - 1), bz = cz(r.out(), r.line(), (a0 + a1) / 2, -inner - 1);
        if (!occ(bx, bz, r.k()) || isWall(bx, bz, r.k())) {
            return false; // за дверью не комната, а угол или другая стена
        }
        for (int a = a0; a <= a1; a++) {
            for (int q = 1; q <= depth; q++) {
                int x = cx(r.out(), r.line(), a, q), z = cz(r.out(), r.line(), a, q);
                if (x < -MARGIN + 1 || z < -MARGIN + 1 || x > w + MARGIN - 2 || z > d + MARGIN - 2
                        || occ(x, z, r.k()) || occ(x, z, r.k() - 1) || inTunnel(x, z)) {
                    return false;
                }
                for (int yy = sY; yy < sY + fh; yy++) {
                    if (!g.free(x, yy, z)) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    /**
     * Солнцезащита из люков по образцам игрока (на этажах выше первого): у каждой полосы остекления свой вид —
     * нет; козырёк из закрытых люков над стеклом; ламельный экран из открытых люков вплотную к стеклу на части окна.
     * Люки ставятся только в свободные клетки перед стеной.
     */
    private void louvers() {
        for (int k = 1; k < floors; k++) {
            int sY = y(k);
            for (Run r : runs(k)) {
                int kind = hash(r.k() * 7 + 3, r.out().ordinal(), r.line() * 31 + r.a0(), seedMix) % 4;
                if (kind == 0) {
                    continue;
                }
                int run0 = -1;
                for (int a = r.a0(); a <= r.a1() + 1; a++) {
                    boolean glass = a <= r.a1() && glassColumn(r, a, sY);
                    if (glass && run0 < 0) {
                        run0 = a;
                    } else if (!glass && run0 >= 0) {
                        if (a - run0 >= 3) {
                            louverRun(r, run0, a - 1, sY, kind);
                        }
                        run0 = -1;
                    }
                }
            }
        }
    }

    /** В столбце a стены есть стекло на середине высоты этажа. */
    private boolean glassColumn(Run r, int a, int sY) {
        for (int p = 0; p < t; p++) {
            BlockOp o = g.get(cx(r.out(), r.line(), a, -p), sY + fh / 2, cz(r.out(), r.line(), a, -p));
            if (o != null && o.role() == Role.WINDOW) {
                return true;
            }
        }
        return false;
    }

    private void louverRun(Run r, int a0, int a1, int sY, int kind) {
        if (kind == 1) {
            // козырёк: закрытые люки в верхней половине клетки над верхним рядом стекла
            for (int a = a0 - 1; a <= a1 + 1; a++) {
                louver(r, a, sY + fh - 1, r.out(), Variant.TRAPDOOR_TOP);
            }
            return;
        }
        // ламельный экран на половине окна (со стороны, выбранной по хешу): открытые люки прижаты к стеклу и закрывают
        // только остекление — ни выше, ни ниже окна люков нет
        int half = (a1 - a0 + 1) / 2;
        boolean left = hash(a0, a1, r.line(), r.k()) % 2 == 0;
        int from = left ? a0 : a1 - half + 1, to = left ? a0 + half - 1 : a1;
        for (int a = from; a <= to; a++) {
            for (int dy = 1; dy < fh; dy++) {
                if (!glassAt(r, a, sY + dy)) {
                    continue;
                }
                if (t == 1) {
                    louver(r, a, sY + dy, r.out(), Variant.TRAPDOOR_OPEN);
                } else {
                    // толстая стена: стекло утоплено, экран встаёт в нишу прямо перед ним
                    int q = 2 - t;
                    int x = cx(r.out(), r.line(), a, q), z = cz(r.out(), r.line(), a, q);
                    BlockOp cur = g.get(x, sY + dy, z);
                    if (cur == null || cur.role() == Role.AIR) {
                        g.put(x, sY + dy, z, Role.SHUTTER, r.out(), Variant.TRAPDOOR_OPEN);
                    }
                }
            }
        }
    }

    private boolean glassAt(Run r, int a, int yy) {
        for (int p = 0; p < t; p++) {
            BlockOp o = g.get(cx(r.out(), r.line(), a, -p), yy, cz(r.out(), r.line(), a, -p));
            if (o != null && o.role() == Role.WINDOW) {
                return true;
            }
        }
        return false;
    }

    private void louver(Run r, int a, int yy, Facing facing, Variant variant) {
        int x = cx(r.out(), r.line(), a, 1), z = cz(r.out(), r.line(), a, 1);
        if (occ(x, z, r.k())) {
            return; // перед стеной другой объём дома
        }
        g.putIfFree(x, yy, z, Role.SHUTTER, facing, variant, 0);
    }

    // ------------------------------------------------------------------ вход

    /**
     * Выбор участков для «загибулей»: у домов выше двух этажей широкое остекление обрамляется толстой рамой —
     * боковые стенки-плавники и плита перекрытия выносятся вперёд на 2–3 блока, на нижней плите растёт зелёная лента.
     */
    private void chooseFrames() {
        if (floors < 3) {
            return;
        }
        List<Run> candidates = new ArrayList<>();
        for (int k = 1; k < floors; k++) {
            for (Run r : runs(k)) {
                if (r.len() >= 8 && frameRoom(r, 3)) {
                    candidates.add(r);
                }
            }
        }
        int want = Math.min(candidates.size(), Math.min(floors, 2 + rnd.nextInt(2)));
        for (int i = 0; i < want && !candidates.isEmpty(); i++) {
            Run pick = candidates.remove(rnd.nextInt(candidates.size()));
            boolean clash = false;
            for (Run other : frameRuns) {
                if (other.out() == pick.out() && other.line() == pick.line() && other.a0() <= pick.a1()
                        && pick.a0() <= other.a1() && Math.abs(other.k() - pick.k()) < 1) {
                    clash = true;
                }
            }
            if (!clash) {
                frameRuns.add(pick);
                frameDepth.add(2 + rnd.nextInt(2));
            }
        }
    }

    /** Перед стеной на depth блоков нет объёмов дома на уровне этажа. */
    private boolean frameRoom(Run r, int depth) {
        for (int a = r.a0(); a <= r.a1(); a++) {
            for (int q = 1; q <= depth; q++) {
                if (occ(cx(r.out(), r.line(), a, q), cz(r.out(), r.line(), a, q), r.k())) {
                    return false;
                }
            }
        }
        return true;
    }

    private void frames() {
        for (int i = 0; i < frameRuns.size(); i++) {
            Run r = frameRuns.get(i);
            int p = frameDepth.get(i);
            int sY = y(r.k());
            int from = r.a0() + t, to = r.a1() - t;
            for (int q = 1; q <= p; q++) {
                for (int dy = 1; dy < fh; dy++) {
                    frameCell(r, from, q, sY + dy, Role.FACADE_PRIMARY, Variant.NONE);
                    frameCell(r, to, q, sY + dy, Role.FACADE_PRIMARY, Variant.NONE);
                }
                for (int a = from; a <= to; a++) {
                    frameCell(r, a, q, sY + fh, Role.FACADE_PRIMARY, Variant.NONE);
                    if (a > from && a < to) {
                        frameCell(r, a, q, sY, Role.BALCONY_FLOOR, Variant.SLAB_TOP);
                    }
                }
            }
            for (int a = from + 1; a < to; a++) {
                frameCell(r, a, p, sY + 1, Role.YARD_LEAVES, Variant.NONE); // зелёная лента на краю нижней плиты
            }
        }
    }

    private void frameCell(Run r, int a, int q, int yy, Role role, Variant variant) {
        g.putIfFree(cx(r.out(), r.line(), a, q), yy, cz(r.out(), r.line(), a, q), role, Facing.NORTH, variant, 0);
    }

    /** Дорожка из плит через проход и дальше во дворик, чтобы вход со двора читался как вход. */
    private void tunnelPath() {
        if (tunX0 < 0) {
            return;
        }
        int xc = (tunX0 + tunX1) / 2;
        boolean frontSide = tunZ1 >= d / 2;
        int zStart = frontSide ? tunZ1 + 2 : tunZ0 - 2;
        int dir = frontSide ? -1 : 1;
        for (int i = 0; i <= tunZ1 - tunZ0 + 8; i++) {
            int z = zStart + dir * i;
            for (int x = xc - 1; x <= xc + 1; x++) {
                if (z >= -MARGIN + 1 && z < d + MARGIN - 1) {
                    g.putIfFree(x, f - 1, z, Role.SILL, Facing.NORTH, Variant.SLAB_TOP, 0); // дорожка на блок ниже порога
                }
            }
        }
    }

    /** Запасной выход с противоположной стороны: дверь на самой длинной задней стене первого этажа. */
    private void rearExit() {
        Run best = null;
        for (Run r : runs(0)) {
            if (r.out() == Facing.NORTH && r.len() >= 6 && (best == null || r.len() > best.len())) {
                best = r;
            }
        }
        if (best == null) {
            return;
        }
        int mid = (best.a0() + best.a1()) / 2;
        int inner = t - 1;
        for (int dy = 1; dy <= 2; dy++) {
            for (int a = mid - 1; a <= mid + 1; a++) {
                for (int p = 0; p <= inner; p++) {
                    put(best, a, -p, y(0) + dy, a == mid ? Role.AIR : Role.FACADE_SECONDARY);
                }
            }
        }
        int dx = cx(best.out(), best.line(), mid, -inner), dz = cz(best.out(), best.line(), mid, -inner);
        g.put(dx, y(0) + 1, dz, Role.DOOR, best.out().opposite(), Variant.DOOR_LOWER);
        g.put(dx, y(0) + 2, dz, Role.DOOR, best.out().opposite(), Variant.DOOR_UPPER);
        for (int a = mid - 1; a <= mid + 1; a++) {
            for (int q = 1; q <= 2; q++) {
                int px = cx(best.out(), best.line(), a, q), pz = cz(best.out(), best.line(), a, q);
                g.putIfFree(px, f, pz, Role.SILL, Facing.NORTH, Variant.SLAB_TOP, 0);
            }
        }
    }

    /** Форма кровли: при плоской по умолчанию в 90% случаев остаётся плоской, иначе выбирается скатная; явный выбор игрока соблюдается. */
    private RoofShape chooseRoof() {
        RoofShape wanted = s.roofShape();
        SplittableRandom r = new SplittableRandom(
                (s.variability() == Variability.STRICT ? 0 : s.seed()) ^ 0x524F4F46L);
        if (wanted == RoofShape.FLAT) {
            if (r.nextInt(100) < 90) {
                return RoofShape.FLAT;
            }
            RoofShape[] other = {RoofShape.SHED, RoofShape.GABLE, RoofShape.HIP, RoofShape.MANSARD};
            wanted = other[r.nextInt(other.length)];
        }
        return switch (wanted) {
            case HALF_HIP_GABLE, HALF_HIP_FOUR -> RoofShape.HIP;
            case MULTI_GABLE -> RoofShape.GABLE;
            default -> wanted;
        };
    }

    /** Скатные кровли над объёмами, над которыми нет других этажей. */
    private void pitchedRoofs() {
        RoofShape shape = chooseRoof();
        if (shape == RoofShape.FLAT) {
            return;
        }
        for (Box b : boxes) {
            if (b.x1 - b.x0 < 3 || b.z1 - b.z0 < 3) {
                continue;
            }
            boolean free = true;
            for (int x = b.x0; x <= b.x1 && free; x++) {
                for (int z = b.z0; z <= b.z1; z++) {
                    if (occ(x, z, b.k1) || !occ(x, z, b.k1 - 1)) {
                        free = false;
                        break;
                    }
                }
            }
            if (!free) {
                continue;
            }
            pitchedBoxes.add(b);
            UrbanRoofs.Eaves eaves = new UrbanRoofs.Eaves(clearance(b, Facing.WEST), clearance(b, Facing.EAST),
                    clearance(b, Facing.NORTH), clearance(b, Facing.SOUTH));
            UrbanRoofs.pitched(g, shape, new UrbanRoofs.Rect(b.x0, b.x1, b.z0, b.z1), y(b.k1), 1, eaves);
        }
    }

    /**
     * Свес скатной кровли объёма в сторону dir: по настройке игрока, но не дальше свободного места — рядом стоящий объём
     * на уровне кровли (того же этажа или выше) свес на этой стороне отменяет, чтобы кровли не врезались в стены.
     */
    private int clearance(Box b, Facing dir) {
        int o = s.roofOverhang();
        boolean alongX = dir == Facing.NORTH || dir == Facing.SOUTH;
        int lo = alongX ? b.x0 : b.z0, hi = alongX ? b.x1 : b.z1;
        for (int i = 1; i <= o; i++) {
            int line = switch (dir) {
                case WEST -> b.x0 - i;
                case EAST -> b.x1 + i;
                case NORTH -> b.z0 - i;
                case SOUTH -> b.z1 + i;
            };
            for (int a = lo; a <= hi; a++) {
                int x = alongX ? a : line, z = alongX ? line : a;
                for (int k = Math.max(0, b.k1 - 1); k <= floors; k++) {
                    if (occ(x, z, k)) {
                        return i - 1;
                    }
                }
            }
        }
        return o;
    }

    private boolean underPitched(int x, int z, int k) {
        for (Box b : pitchedBoxes) {
            if (b.k1 == k && x >= b.x0 && x <= b.x1 && z >= b.z0 && z <= b.z1) {
                return true;
            }
        }
        return false;
    }

    private void entrance() {
        int sY = y(0);
        int inner = t - 1;
        Facing out = Facing.SOUTH;
        for (int p = 0; p < inner; p++) {
            g.put(doorX, sY + 1, doorLine - p, Role.AIR);
            g.put(doorX, sY + 2, doorLine - p, Role.AIR);
        }
        g.put(doorX, sY + 1, doorLine - inner, Role.DOOR, Facing.NORTH, Variant.DOOR_LOWER);
        g.put(doorX, sY + 2, doorLine - inner, Role.DOOR, Facing.NORTH, Variant.DOOR_UPPER);
        for (int a = doorX - 1; a <= doorX + 1; a++) {
            for (int q = 1; q <= 2; q++) {
                g.put(a, f, doorLine + q, Role.SILL, Facing.NORTH, Variant.SLAB_TOP);
                for (int yy = 0; yy < f; yy++) {
                    g.put(a, yy, doorLine + q, Role.FOUNDATION);
                }
            }
        }
        // козырёк: тонкая плита над входом, если над ним нет нависающего этажа
        if (!occ(doorX, doorLine + 1, 1) && floors >= 1) {
            for (int a = doorX - 1; a <= doorX + 1; a++) {
                for (int q = 0; q <= 2; q++) {
                    g.putIfFree(a, y(1), doorLine + q, Role.ROOF_TRIM, Facing.NORTH, Variant.NONE, 0);
                }
            }
        }
        if (out == null) {
            throw new IllegalStateException();
        }
    }

    // ------------------------------------------------------------------ кровли и террасы

    private boolean terrace(int x, int z, int kRoof) {
        for (int dx = -4; dx <= 4; dx++) {
            for (int dz = -4; dz <= 4; dz++) {
                if (occ(x + dx, z + dz, kRoof)) {
                    return true;
                }
            }
        }
        return false;
    }

    private void roofs() {
        for (int k = 1; k <= floors; k++) {
            int yy = y(k);
            for (int x = 0; x < w; x++) {
                for (int z = 0; z < d; z++) {
                    if (underPitched(x, z, k)) {
                        continue;
                    }
                    if (!occ(x, z, k - 1) || occ(x, z, k)) {
                        continue;
                    }
                    boolean terr = terrace(x, z, k);
                    boolean edge = false;
                    for (Facing dir : Facing.SIDES) {
                        int nx = x + dir.dx, nz = z + dir.dz;
                        if (occ(nx, nz, k - 1) || occ(nx, nz, k)) {
                            continue;
                        }
                        edge = true;
                        if (terr) {
                            g.putIfFree(x, yy + 1, z, Role.BALCONY_RAILING, Facing.NORTH, Variant.NONE, 0);
                        } else {
                            g.put(x, yy + 1, z, Role.ROOF_TRIM); // парапет
                            g.putIfFree(nx, yy, nz, Role.ROOF_TRIM, Facing.NORTH, Variant.NONE, 0); // карниз
                        }
                    }
                    // свес настройки: плита выступает сверх карниза (с углами), не залезая в соседние объёмы
                    int over = s.roofOverhang();
                    if (edge && !terr && over > 0) {
                        for (int dx = -over - 1; dx <= over + 1; dx++) {
                            for (int dz = -over - 1; dz <= over + 1; dz++) {
                                int nx = x + dx, nz = z + dz;
                                if (!occ(nx, nz, k - 1) && !occ(nx, nz, k)) {
                                    g.putIfFree(nx, yy, nz, Role.ROOF_TRIM, Facing.NORTH, Variant.NONE, 0);
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    /**
     * Наружная лестница на террасу (по образцу игрока): прямой марш вдоль глухой стены одноэтажного объёма от земли до
     * его кровли-террасы, ступени без подступенков с подбоем снизу, ограждение по внешнему краю. Наверху парапет над
     * последней ступенью снят — с неё шаг вбок на террасу. Ставится примерно в половине домов, если нашлась стена.
     */
    private void exteriorStair() {
        if (floors < 2 || hash(w, d, floors, seedMix) % 4 == 0) {
            return;
        }
        for (Run r : runs(0)) {
            if (r.k() != 0 || r.len() < fh + 2 * t + 2) {
                continue;
            }
            for (int dir = 1; dir >= -1; dir -= 2) {
                for (int i = 0; i + fh <= r.len() - 2 * t; i++) {
                    int start = dir > 0 ? r.a0() + t + i : r.a1() - t - i;
                    if (stairFits(r, start, dir)) {
                        buildStair(r, start, dir);
                        return;
                    }
                }
            }
        }
    }

    /** Ступени a = start + dir·j (j = 0..fh−1) перед стеной: глухая стена за ними, кровля террасы над стеной, места хватает. */
    private boolean stairFits(Run r, int start, int dir) {
        int top = y(1);
        for (int j = 0; j < fh; j++) {
            int a = start + dir * j;
            if (a < r.a0() + t || a > r.a1() - t) {
                return false;
            }
            if (r.out() == Facing.SOUTH && Math.abs(a - doorX) <= 3) {
                return false;
            }
            for (int q = 1; q <= 2; q++) {
                int x = cx(r.out(), r.line(), a, q), z = cz(r.out(), r.line(), a, q);
                if (x < -3 || z < -3 || x > w + 2 || z > d + 2 || occ(x, z, 0) || occ(x, z, 1) || inTunnel(x, z)) {
                    return false;
                }
                for (int yy = f; yy <= top + 2; yy++) {
                    BlockOp o = g.get(x, yy, z);
                    // карниз кровли на уровне плиты верхняя ступень заменяет
                    if (o != null && !(yy == top && o.role() == Role.ROOF_TRIM)) {
                        return false;
                    }
                }
            }
            // за маршем нет двери, а стекло закрыто не больше чем в нижнем ряду (марш идёт по диагонали перед окном)
            for (int p = 0; p < t; p++) {
                for (int yy = f + 1; yy < top; yy++) {
                    BlockOp o = g.get(cx(r.out(), r.line(), a, -p), yy, cz(r.out(), r.line(), a, -p));
                    if (o != null && (o.role() == Role.DOOR || o.role() == Role.WINDOW && yy <= f + 2 + j)) {
                        return false;
                    }
                }
            }
        }
        // наверху — открытая кровля одноэтажного объёма (терраса), а не стена второго этажа
        int last = start + dir * (fh - 1);
        int wx = cx(r.out(), r.line(), last, -t), wz = cz(r.out(), r.line(), last, -t);
        return occ(wx, wz, 0) && !occ(wx, wz, 1) && !occ(cx(r.out(), r.line(), last, 0), cz(r.out(), r.line(), last, 0), 1);
    }

    private void buildStair(Run r, int start, int dir) {
        Facing up = r.out() == Facing.NORTH || r.out() == Facing.SOUTH
                ? (dir > 0 ? Facing.EAST : Facing.WEST) : (dir > 0 ? Facing.SOUTH : Facing.NORTH);
        for (int j = 0; j < fh; j++) {
            int a = start + dir * j;
            int x = cx(r.out(), r.line(), a, 1), z = cz(r.out(), r.line(), a, 1);
            int yy = f + 1 + j;
            g.remove(x, y(1), z); // карниз над маршем снят: голова не упирается в плиту
            g.put(x, yy, z, Role.MODERN_STAIRS, up, Variant.NONE);
            if (j >= 1) {
                g.put(x, yy - 1, z, Role.MODERN_STAIRS, up.opposite(), Variant.STAIRS_TOP); // подбой
            }
            int rx = cx(r.out(), r.line(), a, 2), rz = cz(r.out(), r.line(), a, 2);
            g.put(rx, yy + 1, rz, Role.BALCONY_RAILING);
        }
        // площадка-выход: парапет кровли над последней ступенью снят, рядом с ним ограждение продолжается вверх
        int last = start + dir * (fh - 1);
        for (int p = 0; p <= t; p++) {
            int x = cx(r.out(), r.line(), last, -p), z = cz(r.out(), r.line(), last, -p);
            for (int yy = y(1) + 1; yy <= y(1) + 2; yy++) {
                BlockOp o = g.get(x, yy, z);
                if (o != null && o.role() != Role.AIR) {
                    g.remove(x, yy, z);
                }
            }
        }
        int ex = cx(r.out(), r.line(), last + dir, 1), ez = cz(r.out(), r.line(), last + dir, 1);
        g.putIfFree(ex, y(1) + 1, ez, Role.BALCONY_RAILING, Facing.NORTH, Variant.NONE, 0);
    }

    /**
     * Башенка-акцент (по образцам игрока): узкий объём 3×3 в углу самой высокой кровли, поднятый на 3–4 блока над ней,
     * в тёмной облицовке с полосой стекла на наружных гранях и тонкой плитой-козырьком сверху. Внутри пусто, это
     * силуэт, а не помещение. Ставится примерно в половине домов.
     */
    private void accentTower() {
        if (hash(seedMix, w, d, 11) % 2 == 0) {
            return;
        }
        Box top = null;
        for (Box b : boxes) {
            if (b.k1 == floors && b.x1 - b.x0 >= 6 && b.z1 - b.z0 >= 6 && (top == null || b.x1 - b.x0 > top.x1 - top.x0)) {
                top = b;
            }
        }
        if (top == null) {
            return;
        }
        boolean east = hash(top.x0, top.z0, seedMix, 3) % 2 == 0;
        boolean north = hash(top.x1, top.z1, seedMix, 5) % 2 == 0;
        int x0 = east ? top.x1 - 3 : top.x0 + 1, z0 = north ? top.z0 + 1 : top.z1 - 3;
        int base = y(floors);
        int h = 3 + hash(x0, z0, seedMix, 7) % 2;
        for (int x = x0; x <= x0 + 2; x++) {
            for (int z = z0; z <= z0 + 2; z++) {
                if (!occ(x, z, floors - 1)) {
                    return; // угол кровли занят вырезом или двориком
                }
            }
        }
        for (int x = x0; x <= x0 + 2; x++) {
            for (int z = z0; z <= z0 + 2; z++) {
                boolean rim = x == x0 || x == x0 + 2 || z == z0 || z == z0 + 2;
                for (int yy = base + 1; yy <= base + h; yy++) {
                    if (!rim) {
                        g.put(x, yy, z, Role.AIR);
                        continue;
                    }
                    boolean edgeCol = (x == x0 || x == x0 + 2) && (z == z0 || z == z0 + 2);
                    boolean glass = !edgeCol && yy == base + h - 1;
                    g.put(x, yy, z, glass ? Role.WINDOW : Role.STRUCTURE);
                }
            }
        }
        // козырёк: плита на блок шире башенки
        for (int x = x0 - 1; x <= x0 + 3; x++) {
            for (int z = z0 - 1; z <= z0 + 3; z++) {
                g.put(x, base + h + 1, z, Role.ROOF_TRIM);
            }
        }
    }

    /**
     * Опоры под нависающими этажами: столбы по углам и через каждые 4 блока вдоль свободного края консоли.
     * Проход к двери остаётся свободным. Под краем консоли свисают плети зелени.
     */
    private void pillars() {
        for (Box b : boxes) {
            if (b.k0 == 0) {
                continue;
            }
            for (int x = b.x0; x <= b.x1; x++) {
                for (int z = b.z0; z <= b.z1; z++) {
                    if (occ(x, z, b.k0 - 1) || inTunnel(x, z)) {
                        continue;
                    }
                    int open = 0;
                    boolean nsOpen = false, ewOpen = false;
                    for (Facing dir : Facing.SIDES) {
                        if (!occ(x + dir.dx, z + dir.dz, b.k0)) {
                            open++;
                            if (dir == Facing.NORTH || dir == Facing.SOUTH) {
                                nsOpen = true;
                            } else {
                                ewOpen = true;
                            }
                        }
                    }
                    if (open == 0) {
                        continue;
                    }
                    boolean cornerCell = nsOpen && ewOpen;
                    boolean spaced = ((x + z) & 3) == 0 && occ(x, z, b.k0);
                    boolean path = Math.abs(x - doorX) <= 2 && z >= doorLine;
                    if ((cornerCell || spaced) && !path) {
                        for (int yy = f; yy < y(b.k0); yy++) {
                            g.putIfFree(x, yy, z, Role.STRUCTURE, Facing.NORTH, Variant.NONE, 0);
                        }
                    } else if (!path && hash(x, z, b.k0, seedMix) % 3 == 0) {
                        // плети зелени, свисающие с края плиты
                        int len = 1 + hash(z, x, b.k0, seedMix) % 2;
                        for (int i = 1; i <= len; i++) {
                            g.putIfFree(x, y(b.k0) - i, z, Role.YARD_MOSS, Facing.NORTH, Variant.NONE, 0);
                        }
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------------ зелень

    private void bush(int x, int z) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                g.putIfFree(x + dx, f, z + dz, Role.YARD_LEAVES, Facing.NORTH, Variant.NONE, 0);
            }
        }
        for (int[] c : new int[][] {{0, 0}, {1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            g.putIfFree(x + c[0], f + 1, z + c[1], Role.YARD_LEAVES, Facing.NORTH, Variant.NONE, 0);
        }
        g.putIfFree(x, f + 2, z, Role.YARD_LEAVES, Facing.NORTH, Variant.NONE, 0);
    }

    /**
     * Дерево из библиотеки образцов ({@link TreeLibrary}) с кроной не шире maxR от ствола и не выше maxH;
     * если подходящего образца нет — простое дерево высотой height.
     */
    private void tree(int x, int z, int height, int maxR, int maxH) {
        java.util.SplittableRandom rnd = new java.util.SplittableRandom(hash(x, z, 11, seedMix) * 0x9E3779B97F4A7C15L + seedMix);
        TreeLibrary.Tree t = TreeLibrary.pick(rnd, maxR, maxH, TreeLibrary.climateOf(s.paletteId()));
        if (t != null) {
            TreeLibrary.place(g, t, x, f + 1, z, rnd.nextInt(4)); // на земле: блок f — грунт, ходят по f + 1
        } else {
            tree(x, z, height);
        }
    }

    /** Простое дерево: ствол из брёвен или заборчика, крона из листвы с вкраплениями мха. */
    private void tree(int x, int z, int height) {
        boolean fence = hash(x, z, 5, seedMix) % 3 == 0;
        for (int yy = f; yy < f + height; yy++) {
            g.putIfFree(x, yy, z, fence ? Role.YARD_FENCE : Role.YARD_LOG, Facing.NORTH, Variant.NONE, 0);
        }
        int top = f + height;
        for (int layer = -1; layer <= 2; layer++) {
            int r = layer <= 0 ? 2 : (layer == 1 ? 1 : 0);
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.abs(dx) == 2 && Math.abs(dz) == 2) {
                        continue; // срезанные углы кроны
                    }
                    Role crown = hash(x + dx, z + dz, top + layer, seedMix) % 5 == 0 ? Role.YARD_MOSS : Role.YARD_LEAVES;
                    g.putIfFree(x + dx, top + layer, z + dz, crown, Facing.NORTH, Variant.NONE, 0);
                }
            }
        }
    }

    /** Живые изгороди у стекла, кусты, деревья по краям участка, газон и деревья внутреннего дворика. */
    private void greenery() {
        // изгородь у подножия фасадов первого этажа
        for (Run r : runs(0)) {
            if (r.len() < 5) {
                continue;
            }
            for (int a = r.a0() + t; a <= r.a1() - t; a++) {
                boolean entry = r.out() == Facing.SOUTH && Math.abs(a - doorX) <= 1 && r.line() >= doorLine - 1;
                if (!entry && hash(a, r.line(), r.out().ordinal(), seedMix) % 4 != 0) {
                    g.putIfFree(cx(r.out(), r.line(), a, 1), f, cz(r.out(), r.line(), a, 1), Role.YARD_LEAVES,
                            r.out(), Variant.NONE, 0);
                }
            }
        }
        // деревья по краям участка перед фасадом
        tree(-3, d + 2, 4, 4, 14);
        tree(w + 2, d + 2, 4, 4, 14);
        bush(-2, 2 + hash(1, 2, 3, seedMix) % Math.max(1, d - 4));
        bush(w + 1, 2 + hash(4, 5, 6, seedMix) % Math.max(1, d - 4));
        if (!hasCourt) {
            return;
        }
        int x0 = w, x1 = 0, z0 = d, z1 = 0;
        for (int x = 0; x < w; x++) {
            for (int z = 0; z < d; z++) {
                if (court[x][z]) {
                    x0 = Math.min(x0, x);
                    x1 = Math.max(x1, x);
                    z0 = Math.min(z0, z);
                    z1 = Math.max(z1, z);
                    // трава на уровне земли постройки: посадка на рельеф срезает и подсыпает колонки с покрытием именно на этой
                    // отметке, иначе двор остаётся в блоках ландшафта
                    g.put(x, f, z, Role.YARD_GRASS);
                    if (f >= 1) {
                        g.put(x, f - 1, z, Role.YARD_GRASS);
                    }
                }
            }
        }
        // дерево дворика: крона не шире двора
        tree((x0 + x1) / 2, (z0 + z1) / 2, 5, Math.max(1, Math.min(x1 - x0, z1 - z0) / 2), 14);
        for (int i = 0; i < 6; i++) {
            int bx = x0 + 2 + hash(i, 7, 8, seedMix) % Math.max(1, x1 - x0 - 3);
            int bz = z0 + 2 + hash(i, 9, 10, seedMix) % Math.max(1, z1 - z0 - 3);
            if (Math.abs(bx - (x0 + x1) / 2) > 2 || Math.abs(bz - (z0 + z1) / 2) > 2) {
                bush(bx, bz);
            }
        }
    }

    /** Дверь во внутренний дворик: самая длинная стена первого этажа, обращённая к дворику. */
    private void courtyardDoor() {
        if (!hasCourt) {
            return;
        }
        int inner = t - 1;
        Run best = null;
        int bestMid = 0;
        for (Run r : runs(0)) {
            if (r.len() < 4) {
                continue;
            }
            int mid = -1;
            for (int a = r.a0() + t + 1; a <= r.a1() - t - 1; a++) {
                int nx = cx(r.out(), r.line(), (r.a0() + r.a1()) / 2 + (a - (r.a0() + r.a1()) / 2), 1);
                int nz = cz(r.out(), r.line(), a, 1);
                nx = cx(r.out(), r.line(), a, 1);
                if (nx >= 0 && nz >= 0 && nx < w && nz < d && court[nx][nz]) {
                    mid = a;
                    if (a >= (r.a0() + r.a1()) / 2) {
                        break;
                    }
                }
            }
            if (mid >= 0 && (best == null || r.len() > best.len())) {
                best = r;
                bestMid = mid;
            }
        }
        if (best == null) {
            return;
        }
        Run r = best;
        int mid = bestMid;
        for (int dy = 1; dy <= 2; dy++) {
            for (int a = mid - 1; a <= mid + 1; a++) {
                for (int p = 0; p <= inner; p++) {
                    put(r, a, -p, y(0) + dy, a == mid ? Role.AIR : Role.FACADE_SECONDARY);
                }
            }
        }
        g.put(cx(r.out(), r.line(), mid, -inner), y(0) + 1, cz(r.out(), r.line(), mid, -inner), Role.DOOR,
                r.out().opposite(), Variant.DOOR_LOWER);
        g.put(cx(r.out(), r.line(), mid, -inner), y(0) + 2, cz(r.out(), r.line(), mid, -inner), Role.DOOR,
                r.out().opposite(), Variant.DOOR_UPPER);
    }

    private void clearInterior() {
        for (int k = 0; k < floors; k++) {
            for (int yy = y(k) + 1; yy < y(k) + fh; yy++) {
                for (int x = 0; x < w; x++) {
                    for (int z = 0; z < d; z++) {
                        if (occ(x, z, k) && !isWall(x, z, k) && g.free(x, yy, z)) {
                            g.put(x, yy, z, Role.AIR);
                        }
                    }
                }
            }
        }
    }
}
