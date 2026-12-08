package dev.anti.architecture;

import dev.anti.config.BuildingSpec;
import dev.anti.config.RoofPitch;
import dev.anti.config.RoofShape;
import dev.anti.config.Variability;
import dev.anti.core.BlockOp;
import dev.anti.core.BuildingPlan;
import dev.anti.core.Facing;
import dev.anti.core.Pos;
import dev.anti.core.Role;
import dev.anti.core.Variant;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

/**
 * Средиземноморская вилла: широкий дом из центрального корпуса и боковых крыльев. В половине случаев
 * композиция строго симметрична (крылья одинаковы), в остальных крылья разной ширины, высоты и выноса.
 * На первом этаже центрального корпуса — аркада: колонны через четыре блока, арочные проёмы и вход в глубине
 * галереи; на втором — балкон с ограждением. Крыши вальмовые, пологие, окна в акцентных рамках.
 *
 * Координаты корпуса: x вдоль ширины, z вдоль глубины, вход на стороне +z.
 */
final class MediterraneanVilla {
    private static final int MARGIN = 3;
    static final int MIN_WIDTH = 16;
    static final int MIN_DEPTH = 10;

    /** Объём: прямоугольник корпуса и число этажей. */
    private record Vol(int x0, int x1, int z0, int z1, int floors) {
        boolean has(int x, int z) {
            return x >= x0 && x <= x1 && z >= z0 && z <= z1;
        }
    }

    private final BuildingSpec s;
    private final int w, d, fh, t, f, floors;
    private final PlanGrid g;
    private final SplittableRandom rnd;
    private final List<Vol> vols = new ArrayList<>();
    private final boolean symmetric;
    private Vol center;
    private int ccx;
    private boolean arcade;
    private int cL, cR, zr;   // крайние колонны аркады и линия отодвинутой стены
    private final List<Integer> columns = new ArrayList<>();

    private MediterraneanVilla(BuildingSpec spec) {
        s = spec;
        d = spec.depth();
        fh = spec.floorHeight();
        t = Math.min(3, spec.wallThickness());
        f = spec.foundationDepth();
        floors = spec.floors();
        rnd = new SplittableRandom(spec.seed() * 0x9E3779B1L ^ 0x56494C4CL);
        symmetric = spec.variability() == Variability.STRICT || rnd.nextBoolean();
        // симметрия требует нечётной ширины: лишний столбец остаётся пустым
        w = symmetric && spec.width() % 2 == 0 ? spec.width() - 1 : spec.width();
        g = new PlanGrid(spec.width(), d, MARGIN);
    }

    static boolean suits(BuildingSpec spec) {
        return spec.width() >= MIN_WIDTH && spec.depth() >= MIN_DEPTH && spec.floorHeight() >= 4;
    }

    static BuildingPlan plan(BuildingSpec spec) {
        return new MediterraneanVilla(spec).build();
    }

    // ------------------------------------------------------------------ композиция

    private void compose() {
        int wf = floors >= 2 ? floors - 1 : 1;
        // задняя стена не плоская: либо крылья выступают назад за центр, либо не доходят до его задней стены
        int back = d >= 14 ? 3 : 2;
        boolean wingsBack = rnd.nextBoolean();
        int cz0 = wingsBack ? back : 0;
        int wz0 = wingsBack ? 0 : back;
        if (w < 19) {
            vols.add(new Vol(0, w - 1, 0, d - 1, floors));
            center = vols.get(0);
        } else if (symmetric) {
            int cw = Math.max(9, (w / 2) | 1);
            int lw = (w - cw) / 2 + 1;
            int pull = 2;
            center = new Vol(lw - 1, w - lw, cz0, d - 1, floors);
            vols.add(new Vol(0, lw - 1, wz0, d - 1 - pull, wf));
            vols.add(new Vol(w - lw, w - 1, wz0, d - 1 - pull, wf));
            vols.add(center);
        } else {
            int cw = Math.max(9, w / 2 - 1 + rnd.nextInt(3));
            int spare = w - cw;
            int left = Math.max(5, Math.min(spare - 5, spare / 2 + rnd.nextInt(5) - 2));
            int right = spare - left;
            boolean dropRight = right >= 5 && rnd.nextInt(4) == 0;
            center = new Vol(left - 1, w - right, cz0, d - 1, floors);
            if (dropRight) {
                center = new Vol(left - 1, w - 1, cz0, d - 1, floors);
            }
            vols.add(new Vol(0, left - 1, wz0, d - 1 - rnd.nextInt(4), rnd.nextInt(3) == 0 ? floors : wf));
            if (!dropRight) {
                vols.add(new Vol(w - right, w - 1, wz0, d - 1 - rnd.nextInt(4), rnd.nextInt(3) == 0 ? floors : wf));
            }
            vols.add(center);
        }
        ccx = (center.x0 + center.x1) / 2;
        arcade = center.x1 - center.x0 >= 8 && d >= 10;
        if (arcade) {
            int j = 0;
            while (ccx + 2 + 4 * (j + 1) <= center.x1 - 1) {
                j++;
            }
            for (int c = -j; c <= j; c++) {
                columns.add(ccx + 4 * c - 2);
            }
            columns.add(ccx + 4 * j + 2);
            cL = ccx - 4 * j - 2;
            cR = ccx + 4 * j + 2;
            zr = d - 3;
        }
    }

    private boolean gallery(int x, int z) {
        return arcade && x > cL && x < cR && z > zr && z < d;
    }

    private boolean inside(int k, int x, int z) {
        if (x < 0 || z < 0 || x >= w || z >= d) {
            return false;
        }
        if (k == 0 && gallery(x, z)) {
            return false;
        }
        for (Vol v : vols) {
            if (k < v.floors && v.has(x, z)) {
                return true;
            }
        }
        return false;
    }

    private boolean wall(int k, int x, int z) {
        if (!inside(k, x, z)) {
            return false;
        }
        for (Facing dir : Facing.values()) {
            for (int i = 1; i <= t; i++) {
                if (!inside(k, x + dir.dx * i, z + dir.dz * i)) {
                    return true;
                }
            }
        }
        return false;
    }

    private int outCount(int k, int x, int z) {
        int n = 0;
        for (Facing dir : Facing.values()) {
            if (!inside(k, x + dir.dx, z + dir.dz)) {
                n++;
            }
        }
        return n;
    }

    private boolean cornerCell(int k, int x, int z) {
        if (outCount(k, x, z) >= 2) {
            return true;
        }
        for (int dx = -1; dx <= 1; dx += 2) {
            for (int dz = -1; dz <= 1; dz += 2) {
                // внутренний угол: диагональ снаружи, а обе соседние клетки внутри
                if (!inside(k, x + dx, z + dz) && inside(k, x + dx, z) && inside(k, x, z + dz)) {
                    return true;
                }
            }
        }
        return false;
    }

    private Facing outDir(int k, int x, int z) {
        for (Facing dir : Facing.values()) {
            if (!inside(k, x + dir.dx, z + dir.dz)) {
                return dir;
            }
        }
        return null;
    }

    private int maxFloors() {
        int m = 0;
        for (Vol v : vols) {
            m = Math.max(m, v.floors);
        }
        return m;
    }

    // ------------------------------------------------------------------ построение

    private BuildingPlan build() {
        compose();
        roofs(true);
        foundation();
        storeys();
        roofs(false);
        openings();
        WallDepth.carve(g, t, floors, k -> f + k * fh, (x, z, k) -> inside(k, x, z), w, d);
        arcadeDetails();
        balcony();
        clearInterior();
        stairs();
        g.connectRailings();
        int maxY = g.maxY();
        Pos entrance = new Pos(MARGIN + ccx, f + 1, MARGIN + d);
        return new BuildingPlan(g.sizeX, maxY + 1, g.sizeZ, List.copyOf(g.sortedOps()), entrance, Facing.SOUTH, MARGIN);
    }

    private void foundation() {
        for (int y = 0; y < f; y++) {
            for (int x = 0; x < w; x++) {
                for (int z = 0; z < d; z++) {
                    if (wall(0, x, z)) {
                        g.put(x, y, z, Role.FOUNDATION);
                    }
                }
            }
        }
    }

    private void storeys() {
        int levels = maxFloors();
        for (int k = 0; k <= levels; k++) {
            int y = f + k * fh;
            for (int x = 0; x < w; x++) {
                for (int z = 0; z < d; z++) {
                    boolean here = inside(k, x, z);
                    boolean below = k > 0 && inside(k - 1, x, z);
                    if (here || below) {
                        boolean ring = here ? wall(k, x, z) : wall(k - 1, x, z);
                        Role r = ring ? (k == 0 ? Role.FOUNDATION : Role.FACADE_PRIMARY) : Role.FLOOR;
                        g.put(x, y, z, r);
                    } else if (k == 0 && gallery(x, z)) {
                        g.put(x, y, z, Role.FLOOR);
                    }
                }
            }
            if (k == levels) {
                continue;
            }
            for (int dy = 1; dy < fh; dy++) {
                for (int x = 0; x < w; x++) {
                    for (int z = 0; z < d; z++) {
                        if (!wall(k, x, z)) {
                            continue;
                        }
                        Role r = cornerCell(k, x, z) ? Role.STRUCTURE : Role.FACADE_PRIMARY;
                        if (k == 0 && dy <= 1 && f > 0) {
                            r = Role.FOUNDATION;
                        }
                        g.put(x, y + dy, z, r);
                    }
                }
            }
        }
    }

    /** Крыши: сначала крылья (стены центра потом перекроют их кромку), затем центральный корпус. */
    private void roofs(boolean wings) {
        RoofShape shape = s.roofShape();
        int run = s.roofPitch() == RoofPitch.STEEP ? 1 : 2;
        for (Vol v : vols) {
            if ((v == center) == wings) {
                continue;
            }
            int deck = f + v.floors * fh;
            UrbanRoofs.Rect r = new UrbanRoofs.Rect(v.x0, v.x1, v.z0, v.z1);
            UrbanRoofs.Eaves eaves = eavesOf(v);
            if (shape == RoofShape.FLAT) {
                UrbanRoofs.flat(g, r, deck, (x, z) -> r.contains(x, z), UrbanRoofs.Parapet.SOLID);
                UrbanRoofs.eaves(g, r, deck, eaves);
            } else {
                // выбранная форма — у главного корпуса, крылья всегда обычные вальмовые
                RoofShape main = switch (shape) {
                    case HALF_HIP_GABLE, MULTI_GABLE -> RoofShape.GABLE;
                    case HALF_HIP_FOUR, STEPPED -> RoofShape.HIP;
                    default -> shape;
                };
                RoofShape use = v == center ? main : RoofShape.HIP;
                UrbanRoofs.pitched(g, use, r, deck, run, eaves);
            }
        }
    }

    /** Свес кровли объёма по сторонам: там, где вплотную стоит другой объём, его нет — кровли не врезаются друг в друга. */
    private UrbanRoofs.Eaves eavesOf(Vol v) {
        int o = s.roofOverhang();
        return new UrbanRoofs.Eaves(clearance(v, Facing.WEST, o), clearance(v, Facing.EAST, o), clearance(v, Facing.NORTH, o),
                clearance(v, Facing.SOUTH, o));
    }

    /**
     * Сколько блоков из o свес объёма v может выступить в сторону dir: полоса снаружи стены не должна касаться других
     * объёмов (угловые колонки полосы не в счёт: общий край объёмов перекрывается при сборке стен).
     */
    private int clearance(Vol v, Facing dir, int o) {
        boolean alongX = dir == Facing.NORTH || dir == Facing.SOUTH;
        int lo = (alongX ? v.x0 : v.z0) + 1, hi = (alongX ? v.x1 : v.z1) - 1;
        for (int i = 1; i <= o; i++) {
            int line = switch (dir) {
                case WEST -> v.x0 - i;
                case EAST -> v.x1 + i;
                case NORTH -> v.z0 - i;
                case SOUTH -> v.z1 + i;
            };
            for (int a = lo; a <= hi; a++) {
                int x = alongX ? a : line, z = alongX ? line : a;
                for (Vol u : vols) {
                    if (u != v && u.has(x, z)) {
                        return i - 1;
                    }
                }
            }
        }
        return o;
    }

    private void openings() {
        int rowLo = fh >= 5 ? 2 : 1;
        int rowHi = Math.min(fh - 2, rowLo + 2);
        int phase = Math.floorMod(ccx, 4);
        int levels = maxFloors();
        for (int k = 0; k < levels; k++) {
            int y = f + k * fh;
            for (int x = 0; x < w; x++) {
                for (int z = 0; z < d; z++) {
                    if (!wall(k, x, z) || cornerCell(k, x, z) || outCount(k, x, z) != 1) {
                        continue;
                    }
                    Facing out = outDir(k, x, z);
                    boolean ns = out == Facing.NORTH || out == Facing.SOUTH;
                    int a = ns ? x : z;
                    if (Math.floorMod(a - (ns ? phase : 0), 4) != 0) {
                        continue;
                    }
                    if (arcade && k == 0 && z > zr && (x == cL || x == cR)) {
                        continue;
                    }
                    if (!flatNeighbour(k, x, z, out, ns ? 1 : 0, ns ? 0 : 1)
                            || !flatNeighbour(k, x, z, out, ns ? -1 : 0, ns ? 0 : -1)) {
                        continue;
                    }
                    // окно проходит сквозь всю толщину стены; рамка — по бокам и сверху
                    for (int q = 0; q < t; q++) {
                        int px = x - out.dx * q, pz = z - out.dz * q;
                        for (int dy = rowLo; dy <= rowHi; dy++) {
                            g.put(px, y + dy, pz, Role.WINDOW);
                            g.put(px + (ns ? 1 : 0), y + dy, pz + (ns ? 0 : 1), Role.FACADE_SECONDARY);
                            g.put(px - (ns ? 1 : 0), y + dy, pz - (ns ? 0 : 1), Role.FACADE_SECONDARY);
                        }
                        for (int i = -1; i <= 1; i++) {
                            g.put(px + (ns ? i : 0), y + rowHi + 1, pz + (ns ? 0 : i), Role.FACADE_SECONDARY);
                        }
                    }
                    // ставни (по образцу игрока): открытые люки снаружи перед рамкой по обе стороны окна
                    for (int s = -1; s <= 1; s += 2) {
                        for (int dy = rowLo; dy <= rowHi; dy++) {
                            g.putIfFree(x + out.dx + (ns ? s : 0), y + dy, z + out.dz + (ns ? 0 : s), Role.SHUTTER, out,
                                    Variant.TRAPDOOR_OPEN, 0);
                        }
                    }
                }
            }
        }
        // вход: в глубине аркады или прямо в плоскости фасада; снаружи проём пустой, дверь у внутренней грани
        int dz = arcade ? zr : d - 1;
        doorway(ccx, dz, f + 1, Role.DOOR);
        g.put(ccx, f + 3, dz - t + 1, Role.WINDOW);
        for (int q = 0; q < t; q++) {
            for (int dy = 1; dy <= 2; dy++) {
                g.put(ccx - 1, f + dy, dz - q, Role.FACADE_SECONDARY);
                g.put(ccx + 1, f + dy, dz - q, Role.FACADE_SECONDARY);
            }
        }
    }

    /** Дверной проём высотой 2 через всю толщину стены: наружные слои пустые, дверь в самом внутреннем. */
    private void doorway(int x, int zOuter, int y, Role door) {
        for (int q = 0; q < t; q++) {
            int z = zOuter - q;
            if (q < t - 1) {
                g.put(x, y, z, Role.AIR);
                g.put(x, y + 1, z, Role.AIR);
            } else {
                g.put(x, y, z, door, Facing.NORTH, Variant.DOOR_LOWER);
                g.put(x, y + 1, z, door, Facing.NORTH, Variant.DOOR_UPPER);
            }
        }
    }

    private boolean flatNeighbour(int k, int x, int z, Facing out, int dx, int dz) {
        return wall(k, x + dx, z + dz) && outDir(k, x + dx, z + dz) == out && !cornerCell(k, x + dx, z + dz);
    }

    private void arcadeDetails() {
        if (!arcade) {
            return;
        }
        // круглые колонны (по образцу игрока): ствол из блоков-стен, капитель — полный блок под аркой
        for (int c : columns) {
            for (int dy = 1; dy < fh; dy++) {
                g.put(c, f + dy, d - 1, dy == fh - 1 ? Role.STRUCTURE : Role.WALL_POST);
            }
        }
        // арки: у колонн перевёрнутые ступени скругляют углы проёма, в середине — люк-замок
        for (int i = 0; i + 1 < columns.size(); i++) {
            int a = columns.get(i), b = columns.get(i + 1);
            int top = f + fh - 1;
            g.put(a + 1, top, d - 1, Role.PORCH_STAIRS, Facing.WEST, Variant.STAIRS_TOP);
            g.put(b - 1, top, d - 1, Role.PORCH_STAIRS, Facing.EAST, Variant.STAIRS_TOP);
            for (int x = a + 2; x <= b - 2; x++) {
                g.put(x, top, d - 1, Role.SHUTTER, Facing.SOUTH, Variant.TRAPDOOR_TOP);
            }
        }
        eaveBand();
        // ступени крыльца у центрального проёма
        g.put(ccx, f, d, Role.FLOOR);
    }

    /**
     * Пояс под карнизом (по образцу игрока): по всему периметру каждого объёма под кровлей — закрытые люки в верхней
     * половине клетки перед стеной, тонкая тёмная полоса. Ставятся только в свободные клетки (свес кровли главнее).
     */
    private void eaveBand() {
        for (Vol v : vols) {
            int y = f + v.floors * fh - 1;
            int k = v.floors - 1;
            for (int x = v.x0; x <= v.x1; x++) {
                for (int z = v.z0; z <= v.z1; z++) {
                    if (!edge(k, x, z)) {
                        continue;
                    }
                    for (Facing dir : Facing.values()) {
                        int ox = x + dir.dx, oz = z + dir.dz;
                        if (!inside(k, ox, oz) && !inside(k + 1, ox, oz) && !gallery(ox, oz)) {
                            g.putIfFree(ox, y, oz, Role.SHUTTER, dir, Variant.TRAPDOOR_TOP, 0);
                        }
                    }
                }
            }
        }
    }

    /** Клетка лежит на наружной грани (сосед снаружи). */
    private boolean edge(int k, int x, int z) {
        return inside(k, x, z) && outCount(k, x, z) > 0;
    }

    private void balcony() {
        if (floors < 2 || center.floors < 2) {
            return;
        }
        int y = f + fh;
        int half = Math.min(5, (center.x1 - center.x0) / 2 - 2);
        if (half < 1) {
            return;
        }
        // плита выступает на два блока, ограждение по переднему краю и по торцам
        for (int x = ccx - half; x <= ccx + half; x++) {
            for (int z = d; z <= d + 1; z++) {
                g.put(x, y, z, Role.BALCONY_FLOOR, Facing.NORTH, Variant.SLAB_TOP);
            }
            g.put(x, y + 1, d + 1, Role.BALCONY_RAILING);
        }
        for (int z = d; z <= d + 1; z++) {
            g.put(ccx - half, y + 1, z, Role.BALCONY_RAILING);
            g.put(ccx + half, y + 1, z, Role.BALCONY_RAILING);
        }
        // балконные двери во всех окнах на плите (центральный и боковые проёмы)
        for (int bx = ccx - 4; bx <= ccx + 4; bx += 4) {
            if (Math.abs(bx - ccx) < half) {
                doorway(bx, d - 1, y + 1, Role.BALCONY_DOOR);
            }
        }
    }

    private void stairs() {
        if (center.floors < 2) {
            return;
        }
        java.util.function.BiPredicate<Integer, Integer> room = (x, z) -> {
            if (!center.has(x, z)) {
                return false;
            }
            for (int k = 0; k < center.floors; k++) {
                if (!inside(k, x, z) || wall(k, x, z)) {
                    return false;
                }
            }
            return true;
        };
        Stairwell.Spot spot = Stairwell.find(Stairwell.awayFromDoors(room, Stairwell.doorColumns(g.cells.values(), MARGIN)),
                w, d, fh, ccx, (arcade ? zr : d - 1) - t, Stairwell.seedOf(s));
        Stairwell.Sink sink = new Stairwell.Sink() {
            public void put(int x, int y, int z, Role role, Facing facing, Variant variant) {
                g.put(x, y, z, role, facing, variant);
            }

            public void remove(int x, int y, int z) {
                g.remove(x, y, z);
            }
        };
        if (spot != null) {
            Stairwell.build(sink, spot, k -> f + k * fh, fh, center.floors);
        } else {
            // марш негде поставить — вертикальная лестница у стены без окон
            Stairwell.ladderInstead(sink, (x, y, z) -> {
                BlockOp o = g.get(x, y, z);
                return o == null ? null : o.role();
            }, room, Stairwell.doorColumns(g.cells.values(), MARGIN), k -> f + k * fh, center.floors, w, d);
        }
    }

    private void clearInterior() {
        for (int x = 0; x < w; x++) {
            for (int z = 0; z < d; z++) {
                if (inside(0, x, z) && !wall(0, x, z)) {
                    for (int y = f + 1; y < f + fh; y++) {
                        if (g.free(x, y, z)) {
                            g.put(x, y, z, Role.AIR);
                        }
                    }
                }
            }
        }
    }
}
