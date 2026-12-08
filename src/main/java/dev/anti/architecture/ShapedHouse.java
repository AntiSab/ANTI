package dev.anti.architecture;

import dev.anti.config.BalconyPattern;
import dev.anti.config.BuildingSpec;
import dev.anti.config.DecorStyle;
import dev.anti.config.FacadeMode;
import dev.anti.config.HouseStyle;
import dev.anti.config.RoofPitch;
import dev.anti.config.RoofShape;
import dev.anti.config.Variability;
import dev.anti.core.BlockOp;
import dev.anti.core.BuildingPlan;
import dev.anti.core.Facing;
import dev.anti.core.Pos;
import dev.anti.core.Role;
import dev.anti.core.SeedStreams;
import dev.anti.core.StreamId;
import dev.anti.core.Variant;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;
import java.util.function.IntBinaryOperator;

/**
 * Частный дом с планом в виде буквы (П, С, Н, Т, Г, Б, Ч, Х, Ш, кольцо, зигзаг, уступы). Стены, окна и вход строятся
 * по маске плана, кровля — по карте уровней над маской (вальма и конёк у каждой руки, шатёр, свод, купол и другие).
 * Координаты корпуса: x вдоль ширины, z вдоль глубины, фасад на стороне +z.
 */
final class ShapedHouse {
    private static final int MARGIN = 6;

    private final BuildingSpec s;
    private final int w, d, floors, fh, t, f, top;
    private final HouseStyle hs;
    private final boolean[][] mask;
    private final List<Footprints.Arm> arms;
    private final PlanGrid g;
    private int doorX, doorZ;
    private final boolean[][] arch;   // проезд-арка первого этажа (кольцо с двором) или null
    private final List<int[]> windows = new ArrayList<>(); // x, z, этаж, направление наружу: центры оконных пролётов
    private int level;               // этаж, по которому сейчас считаются стены: арка есть только на нулевом

    private ShapedHouse(BuildingSpec spec) {
        s = spec;
        w = spec.width();
        d = spec.depth();
        floors = spec.floors();
        fh = spec.floorHeight();
        t = spec.wallThickness();
        f = spec.foundationDepth();
        top = f + floors * fh;
        hs = spec.houseStyle();
        int a = Footprints.armFor(w, d, t, spec.inset());
        mask = Footprints.mask(spec.shape(), w, d, a);
        arms = Footprints.arms(spec.shape(), w, d, a);
        arch = floors >= 2 ? Footprints.archCells(spec.shape(), w, d, a) : null;
        g = new PlanGrid(w, d, MARGIN);
    }

    static BuildingPlan plan(BuildingSpec spec) {
        return new ShapedHouse(spec).build();
    }

    private boolean inside(int x, int z) {
        return x >= 0 && z >= 0 && x < w && z < d && mask[x][z] && !(level == 0 && arch != null && arch[x][z]);
    }

    private boolean wall(int x, int z) {
        if (!inside(x, z)) {
            return false;
        }
        for (Facing dir : Facing.values()) {
            for (int i = 1; i <= t; i++) {
                if (!inside(x + dir.dx * i, z + dir.dz * i)) {
                    return true;
                }
            }
        }
        return false;
    }

    private int outCount(int x, int z) {
        int n = 0;
        for (Facing dir : Facing.values()) {
            if (!inside(x + dir.dx, z + dir.dz)) {
                n++;
            }
        }
        return n;
    }

    private boolean cornerCell(int x, int z) {
        if (outCount(x, z) >= 2) {
            return true;
        }
        for (int dx = -1; dx <= 1; dx += 2) {
            for (int dz = -1; dz <= 1; dz += 2) {
                if (!inside(x + dx, z + dz) && inside(x + dx, z) && inside(x, z + dz)) {
                    return true;
                }
            }
        }
        return false;
    }

    private Facing outDir(int x, int z) {
        for (Facing dir : Facing.values()) {
            if (!inside(x + dir.dx, z + dir.dz)) {
                return dir;
            }
        }
        return null;
    }

    private boolean flat(int x, int z, Facing out) {
        return wall(x, z) && !cornerCell(x, z) && outCount(x, z) == 1 && outDir(x, z) == out;
    }

    // ------------------------------------------------------------------ построение

    private BuildingPlan build() {
        pickDoor();
        foundation();
        storeys();
        openings();
        WallDepth.carve(g, t, floors, k -> this.f + k * fh, (x, z, k) -> {
            level = k;
            return inside(x, z);
        }, w, d);
        if (s.decor() == DecorStyle.TRIM) {
            WindowTrim.apply(g, t, floors, k -> this.f + k * fh, (x, z, k) -> {
                level = k;
                return inside(x, z);
            }, w, d, s.variability() == Variability.STRICT ? 0 : s.seed());
            level = 0;
        }
        level = 0;
        facadeElements();
        porch();
        if (hs == HouseStyle.SCANDINAVIAN) {
            jetty();
        }
        roof();
        chimney();
        level = 0;
        clearInterior();
        stairs();
        g.connectRailings();
        Pos entrance = new Pos(MARGIN + doorX, f + 1, MARGIN + doorZ + 1);
        return new BuildingPlan(g.sizeX, g.maxY() + 1, g.sizeZ, List.copyOf(g.sortedOps()), entrance, Facing.SOUTH, MARGIN);
    }

    /** Дверь — в середине самого длинного участка южной стены, ближайшего к фасаду. */
    private void pickDoor() {
        int bestLen = -1, bestZ = -1, bestMid = 0;
        for (int z = d - 1; z >= 0; z--) {
            int x = 0;
            while (x < w) {
                if (!flat(x, z, Facing.SOUTH)) {
                    x++;
                    continue;
                }
                int x0 = x;
                while (x < w && flat(x, z, Facing.SOUTH)) {
                    x++;
                }
                int len = x - x0;
                // ближе к фасаду — лучше; при равной близости длиннее
                int score = len + (z * 3);
                if (len >= 3 && (bestLen < 0 || score > bestLen)) {
                    bestLen = score;
                    bestZ = z;
                    bestMid = (x0 + x - 1) / 2;
                }
            }
        }
        if (bestZ < 0) {
            throw new IllegalStateException("Не найден участок стены под вход");
        }
        doorX = bestMid;
        doorZ = bestZ;
    }

    private void foundation() {
        for (int y = 0; y < f; y++) {
            for (int x = 0; x < w; x++) {
                for (int z = 0; z < d; z++) {
                    if (wall(x, z)) {
                        g.put(x, y, z, Role.FOUNDATION);
                    }
                }
            }
        }
    }

    /** Материал стены по языку дома — те же правила, что у прямоугольного дома (PrivateHouseStrategy.wallRole). */
    private Role wallRole(int x, int z, int k, int dy) {
        boolean corner = cornerCell(x, z);
        Facing out = outDir(x, z);
        int along = out == Facing.NORTH || out == Facing.SOUTH ? x : z;
        Role r = switch (hs) {
            case SCANDINAVIAN -> k == 0 ? Role.FOUNDATION
                    : corner || along % 4 == 0 ? Role.STRUCTURE
                    : dy == 1 || dy == fh - 1 ? Role.FACADE_SECONDARY : Role.FACADE_PRIMARY;
            case BRICK -> corner ? (((dy + k) & 1) == 0 ? Role.STRUCTURE : Role.FACADE_PRIMARY)
                    : Math.floorMod((x >> 1) * 31 + (z >> 1) * 17 + ((dy + k * fh) >> 1) * 13, 10) < 3 ? Role.BRICK_WALL : Role.FACADE_PRIMARY;
            case IZBA -> corner ? (((dy + k) & 1) == 0 ? Role.STRUCTURE : Role.FACADE_SECONDARY)
                    : (dy % 2 == 0 ? Role.FACADE_SECONDARY : Role.FACADE_PRIMARY);
            case JAPANESE -> corner || along % 4 == 0 ? Role.STRUCTURE : dy == fh - 1 ? Role.FACADE_SECONDARY : Role.FACADE_PRIMARY;
            default -> corner ? Role.STRUCTURE : Role.FACADE_PRIMARY;
        };
        if (s.facadeMode() == FacadeMode.BELTS && dy == 1 && !corner) {
            r = Role.FACADE_SECONDARY;
        }
        int plinth = hs == HouseStyle.MEDITERRANEAN || hs == HouseStyle.RANCH ? 2 : 1;
        if (k == 0 && dy <= plinth && f > 0 && hs != HouseStyle.JAPANESE) {
            r = Role.FOUNDATION;
        }
        return r;
    }

    private boolean tallWindows() {
        return hs == HouseStyle.SCANDINAVIAN || hs == HouseStyle.JAPANESE;
    }

    private int rowLo(int k) {
        return tallWindows() ? (k == 0 ? 2 : 1) : fh >= 5 ? 2 : 1;
    }

    private int rowHi() {
        return tallWindows() ? fh - 1 : Math.min(fh - 2, (fh >= 5 ? 2 : 1) + 2);
    }

    /** Полуширина окна: у японского дома — широкие проёмы между стойками каркаса. */
    private int halfWidth() {
        return hs == HouseStyle.JAPANESE ? 1 : 0;
    }

    private void storeys() {
        for (int k = 0; k <= floors; k++) {
            level = k == floors ? floors - 1 : k;
            int y = f + k * fh;
            for (int x = 0; x < w; x++) {
                for (int z = 0; z < d; z++) {
                    if (k == 0 && arch != null && mask[x][z] && arch[x][z]) {
                        g.put(x, y, z, Role.FLOOR);
                    }
                    if (!inside(x, z)) {
                        continue;
                    }
                    Role r;
                    if (wall(x, z)) {
                        r = k == 0 ? Role.FOUNDATION : s.facadeMode() == FacadeMode.BELTS ? Role.FACADE_SECONDARY : Role.FACADE_PRIMARY;
                    } else {
                        r = Role.FLOOR;
                    }
                    g.put(x, y, z, r);
                }
            }
            if (k == floors) {
                continue;
            }
            for (int dy = 1; dy < fh; dy++) {
                for (int x = 0; x < w; x++) {
                    for (int z = 0; z < d; z++) {
                        if (!wall(x, z)) {
                            continue;
                        }
                        g.put(x, y + dy, z, wallRole(x, z, k, dy));
                    }
                }
            }
        }
    }

    private void openings() {
        level = 0;
        int rowHi = rowHi();
        int hw = halfWidth();
        for (int k = 0; k < floors; k++) {
            level = k;
            int y = f + k * fh;
            int rowLo = rowLo(k);
            for (int x = 0; x < w; x++) {
                for (int z = 0; z < d; z++) {
                    if (!wall(x, z) || cornerCell(x, z) || outCount(x, z) != 1) {
                        continue;
                    }
                    Facing out = outDir(x, z);
                    boolean ns = out == Facing.NORTH || out == Facing.SOUTH;
                    int a = ns ? x : z;
                    if (Math.floorMod(a, 4) != 2) {
                        continue;
                    }
                    if (!flat(x + (ns ? 1 : 0), z + (ns ? 0 : 1), out) || !flat(x - (ns ? 1 : 0), z - (ns ? 0 : 1), out)) {
                        continue;
                    }
                    if (k == 0 && out == Facing.SOUTH && z == doorZ && Math.abs(x - doorX) <= 2 + hw) {
                        continue;
                    }
                    windows.add(new int[] {x, z, k, out.ordinal()});
                    int ax = ns ? 1 : 0, az = ns ? 0 : 1;
                    for (int q = 0; q < t; q++) {
                        int px = x - out.dx * q, pz = z - out.dz * q;
                        for (int dy = rowLo; dy <= rowHi; dy++) {
                            for (int i = -hw; i <= hw; i++) {
                                g.put(px + ax * i, y + dy, pz + az * i, Role.WINDOW);
                            }
                            if (q > 0) { // откосы в толще стены; наружную обрамляет стиль (trimWindows)
                                g.put(px + ax * (hw + 1), y + dy, pz + az * (hw + 1), Role.FACADE_SECONDARY);
                                g.put(px - ax * (hw + 1), y + dy, pz - az * (hw + 1), Role.FACADE_SECONDARY);
                            }
                        }
                        if (q > 0 && rowHi + 1 < fh) {
                            for (int i = -hw - 1; i <= hw + 1; i++) {
                                g.put(px + ax * i, y + rowHi + 1, pz + az * i, Role.FACADE_SECONDARY);
                            }
                        }
                    }
                }
            }
        }
        trimWindows();
        for (int q = 0; q < t; q++) {
            int z = doorZ - q;
            if (q < t - 1) {
                g.put(doorX, f + 1, z, Role.AIR);
                g.put(doorX, f + 2, z, Role.AIR);
            } else {
                g.put(doorX, f + 1, z, Role.DOOR, Facing.NORTH, Variant.DOOR_LOWER);
                g.put(doorX, f + 2, z, Role.DOOR, Facing.NORTH, Variant.DOOR_UPPER);
            }
            if (q > 0 || trimSides()) {
                for (int dy = 1; dy <= 2; dy++) {
                    g.put(doorX - 1, f + dy, z, Role.FACADE_SECONDARY);
                    g.put(doorX + 1, f + dy, z, Role.FACADE_SECONDARY);
                }
            }
        }
    }

    /** Обрамление по бокам окна: наличники, белые откосы, ставни. */
    private boolean trimSides() {
        return hs == HouseStyle.SIDING || hs == HouseStyle.BRICK || hs == HouseStyle.IZBA || hs == HouseStyle.MEDITERRANEAN;
    }

    /** Обрамление окон по языку дома на наружной грани — как у прямоугольного дома. */
    private void trimWindows() {
        if (!trimSides()) {
            return;
        }
        boolean top = hs == HouseStyle.SIDING || hs == HouseStyle.BRICK;
        boolean sill = hs != HouseStyle.MEDITERRANEAN;
        int hi = rowHi(), hw = halfWidth();
        for (int[] win : windows) {
            Facing out = Facing.values()[win[3]];
            int ax = out == Facing.NORTH || out == Facing.SOUTH ? 1 : 0, az = 1 - ax;
            int k = win[2], y = f + k * fh, lo = rowLo(k);
            for (int dy = lo; dy <= hi; dy++) {
                trimCell(win[0] + ax * (hw + 1), y + dy, win[1] + az * (hw + 1));
                trimCell(win[0] - ax * (hw + 1), y + dy, win[1] - az * (hw + 1));
            }
            for (int i = -hw - 1; i <= hw + 1; i++) {
                if (sill && k > 0) {
                    trimCell(win[0] + ax * i, y + lo - 1, win[1] + az * i);
                }
                if (top && hi + 1 < fh) {
                    trimCell(win[0] + ax * i, y + hi + 1, win[1] + az * i);
                }
            }
        }
    }

    /** Заменяет простую стену акцентом; окна, двери и углы не трогает. */
    private void trimCell(int x, int y, int z) {
        BlockOp cur = g.get(x, y, z);
        if (cur != null && cur.role() == Role.FACADE_PRIMARY) {
            g.put(x, y, z, Role.FACADE_SECONDARY);
        }
    }

    /**
     * Навесной декор по оконным пролётам: подоконники и перемычки, кондиционеры, балконы с дверью вместо окна.
     * Те же настройки и вероятности, что у прямоугольного дома; пролёты нумеруются по порядку на каждом этаже.
     */
    private void facadeElements() {
        boolean strict = s.variability() == Variability.STRICT;
        SeedStreams streams = new SeedStreams(strict ? 0 : s.seed());
        SplittableRandom balconyRnd = streams.stream(StreamId.BALCONIES);
        SplittableRandom decorRnd = streams.stream(StreamId.DECOR);
        int rowHi = rowHi();
        int bd = Math.min(s.balconyDepth(), MARGIN - 1);
        int[] counter = new int[floors];
        List<int[]> sills = new ArrayList<>(), acs = new ArrayList<>(), balconies = new ArrayList<>();
        for (int[] win : windows) {
            int k = win[2];
            int idx = counter[k]++;
            double chance = balconyRnd.nextDouble();
            double side = balconyRnd.nextDouble();
            double rd = decorRnd.nextDouble();
            if (k == 0 && win[3] == Facing.SOUTH.ordinal() && win[1] == doorZ && Math.abs(win[0] - doorX) <= 3) {
                continue;
            }
            boolean balcony = balconyEligible(s.balconies(), k, idx) && chance < FacadeRates.balconyProbability(s.balconyChance());
            boolean ac = !balcony && rd < FacadeRates.acProbability(s.acDensity());
            if (balcony) {
                balconies.add(new int[] {win[0], win[1], k, win[3], idx, side < 0.5 ? 1 : 0});
            } else if (ac) {
                acs.add(win);
            } else if (s.decor() != DecorStyle.NONE) {
                sills.add(win);
            }
        }
        for (int[] win : sills) {
            Facing out = Facing.values()[win[3]];
            int y = f + win[2] * fh;
            int ox = win[0] + out.dx * (2 - t), oz = win[1] + out.dz * (2 - t);
            g.putIfFree(ox, y + Math.max(1, rowLo(win[2]) - 1), oz, Role.SILL, Facing.NORTH, Variant.SLAB_TOP, 0);
            if (s.decor() == DecorStyle.FRAMES && rowHi + 1 < fh) {
                g.putIfFree(ox, y + rowHi + 1, oz, Role.SILL, Facing.NORTH, Variant.SLAB_BOTTOM, 0);
            }
        }
        for (int[] win : acs) {
            Facing out = Facing.values()[win[3]];
            int y = f + win[2] * fh;
            int ox = win[0] + out.dx * (2 - t), oz = win[1] + out.dz * (2 - t);
            if (g.free(ox, y + 1, oz) && g.free(ox, y + 2, oz)) {
                g.put(ox, y + 1, oz, Role.AC_UNIT);
                g.put(ox, y + 2, oz, Role.AC_VENT, out, Variant.TRAPDOOR_BOTTOM);
            }
        }
        for (int[] b : balconies) {
            emitBalcony(b, bd);
        }
    }

    private static boolean balconyEligible(BalconyPattern pattern, int storey, int index) {
        if (storey < 1) {
            return false;
        }
        return switch (pattern) {
            case NONE -> false;
            case ALL, RANDOM -> true;
            case CHECKER -> ((storey + index) & 1) == 0;
            case COLUMNS -> (index & 1) == 0;
            case ROWS -> (storey & 1) == 1;
        };
    }

    /** Балкон: плита вровень с перекрытием на глубину bd, ограждение по краю и бокам, дверь у внутренней грани вместо окна. */
    private void emitBalcony(int[] b, int bd) {
        Facing out = Facing.values()[b[3]];
        boolean ns = out == Facing.NORTH || out == Facing.SOUTH;
        int y = f + b[2] * fh;
        int key = 1 + b[3] * 10_000 + b[2] * 100 + b[4];
        int ax = ns ? 1 : 0, az = ns ? 0 : 1;
        // вся площадка должна быть свободна и вне плана
        for (int i = -1; i <= 1; i++) {
            for (int q = 2 - t; q <= bd; q++) {
                int x = b[0] + out.dx * q + ax * i, z = b[1] + out.dz * q + az * i;
                if ((q > 0 && inside(x, z)) || !g.free(x, y, z) || !g.free(x, y + 1, z)) {
                    return;
                }
            }
        }
        for (int i = -1; i <= 1; i++) {
            for (int q = 2 - t; q <= 0; q++) {
                g.put(b[0] + out.dx * q + ax * i, y, b[1] + out.dz * q + az * i, Role.BALCONY_FLOOR, Facing.NORTH, Variant.SLAB_TOP, key);
            }
        }
        // площадка и ограждение по образцам игрока, один вид на дом
        BalconyKit.build(new BalconyKit.Sink() {
            public BlockOp get(int x, int yy, int z) {
                return g.get(x, yy, z);
            }

            public void put(int x, int yy, int z, Role role, Facing facing, Variant variant, int k) {
                g.put(x, yy, z, role, facing, variant, k);
            }

            public void remove(int x, int yy, int z) {
                g.remove(x, yy, z);
            }
        }, new BalconyKit.Axes() {
            public int x(int a, int q) {
                return b[0] + out.dx * q + ax * a;
            }

            public int z(int a, int q) {
                return b[1] + out.dz * q + az * a;
            }

            public Facing out() {
                return out;
            }
        }, BalconyKit.Style.pick(s.variability() == Variability.STRICT ? 0 : s.seed(), false), -1, 1, bd, y, fh, key);
        Facing inward = out.opposite();
        for (int q = 0; q < t; q++) {
            int x = b[0] - out.dx * q, z = b[1] - out.dz * q;
            if (q == t - 1) {
                g.put(x, y + 1, z, Role.BALCONY_DOOR, inward, Variant.DOOR_LOWER, key);
                g.put(x, y + 2, z, Role.BALCONY_DOOR, inward, Variant.DOOR_UPPER, key);
            } else {
                g.put(x, y + 1, z, Role.AIR);
                g.put(x, y + 2, z, Role.AIR);
            }
        }
    }

    private void roof() {
        level = floors - 1;
        RoofShape shape = s.roofShape();
        UrbanRoofs.Rect bounds = new UrbanRoofs.Rect(0, w - 1, 0, d - 1);
        if (shape == RoofShape.FLAT || shape == RoofShape.STEPPED) {
            UrbanRoofs.flat(g, bounds, top, this::inside, UrbanRoofs.Parapet.SOLID);
            // свес плоской кровли: плита за парапетом по всему контуру буквы
            UrbanRoofs.eaves(g, bounds, top, this::inside, s.roofOverhang());
            return;
        }
        RoofShape use = switch (shape) {
            case HALF_HIP_GABLE, MULTI_GABLE -> RoofShape.GABLE;
            case HALF_HIP_FOUR -> RoofShape.HIP;
            default -> shape;
        };
        int run = s.roofPitch() == RoofPitch.GENTLE ? 2 : 1;
        // свес как у обычного частного дома: по настройке, у японского не меньше трёх, у части сайдинговых — козырьки
        int o = eaves();
        List<Footprints.Arm> wide = new ArrayList<>();
        for (Footprints.Arm a : arms) {
            wide.add(new Footprints.Arm(a.x0() - o, a.x1() + o, a.z0() - o, a.z1() + o));
        }
        IntBinaryOperator level = RoofLevels.of(use, (x, z) -> inside(x, z) || o > 0 && UrbanRoofs.near(x, z, o, this::inMask),
                -o, w - 1 + o, -o, d - 1 + o, wide, run);
        UrbanRoofs.leveled(g, bounds, top, o, level, this::wall);
        this.level = 0;
    }

    /** Свес скатной кровли, как в PrivateHouseStrategy: настройка игрока плюс черта стиля сверх неё. */
    private int eaves() {
        return PrivateHouseStrategy.eaves(s);
    }

    // ------------------------------------------------------------------ входная группа и навесы по стилю

    private boolean inMask(int x, int z) {
        return x >= 0 && z >= 0 && x < w && z < d && mask[x][z];
    }

    /** Расстояние (по Чебышёву) до ближайшей клетки плана; дальше трёх не считается. */
    private int dist(int x, int z) {
        int best = 4;
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                if (inMask(x + dx, z + dz)) {
                    best = Math.min(best, Math.max(Math.abs(dx), Math.abs(dz)));
                }
            }
        }
        return best;
    }

    /** Направление от клетки снаружи к плану (на соседа, который ближе к стене), или null. */
    private Facing towardPlan(int x, int z) {
        int here = dist(x, z);
        for (Facing dir : Facing.values()) {
            if (dist(x + dir.dx, z + dir.dz) < here) {
                return dir;
            }
        }
        return null;
    }

    /** Сколько блоков перед дверью свободно от плана в полосе x0..x1 (во дворе буквы место ограничено крыльями). */
    private int frontDepth(int x0, int x1) {
        for (int q = 1; q < MARGIN; q++) {
            for (int x = x0; x <= x1; x++) {
                if (inMask(x, doorZ + q)) {
                    return q - 1;
                }
            }
        }
        return MARGIN - 1;
    }

    /** Крыльцо по языку дома — те же входные группы, что у прямоугольного дома. */
    private void porch() {
        switch (hs) {
            case SIDING, SCANDINAVIAN, BRICK -> {
                int depth = frontDepth(doorX - 3, doorX + 3);
                if (depth >= 2) {
                    EntrancePorches.place(g, false, s.variability() == Variability.STRICT ? 0 : s.seed(), 0,
                            doorX, doorZ, Facing.SOUTH, f + 1, depth);
                }
            }
            case RANCH -> veranda();
            case JAPANESE -> engawa();
            case IZBA -> {
                int depth = Math.min(3, frontDepth(doorX - 1, doorX + 1));
                stoop(doorX - 1, doorX + 1, depth);
                if (depth >= 3) {
                    for (int x : new int[] {doorX - 1, doorX + 1}) {
                        for (int y = f + 1; y <= f + 3; y++) {
                            g.putIfFree(x, y, doorZ + 3, Role.INTERIOR_RAILING, Facing.NORTH, Variant.NONE, 0);
                        }
                    }
                    canopy(f + 4, 3);
                }
            }
            case MEDITERRANEAN -> {
                int depth = Math.min(2, frontDepth(doorX - 1, doorX + 1));
                stoop(doorX - 1, doorX + 1, depth);
                if (depth >= 2) {
                    for (int x : new int[] {doorX - 1, doorX + 1}) {
                        for (int y = f + 1; y <= f + 3; y++) {
                            g.putIfFree(x, y, doorZ + 2, Role.STRUCTURE, Facing.NORTH, Variant.NONE, 0);
                        }
                    }
                    canopy(f + 4, 2);
                }
            }
            default -> {
            }
        }
    }

    private void stoop(int x0, int x1, int depth) {
        for (int x = x0; x <= x1; x++) {
            for (int q = 1; q <= depth; q++) {
                g.putIfFree(x, f, doorZ + q, Role.SILL, Facing.NORTH, Variant.SLAB_TOP, 0);
            }
        }
    }

    private void canopy(int y, int depth) {
        for (int x = doorX - 1; x <= doorX + 1; x++) {
            for (int q = 1; q <= depth; q++) {
                g.putIfFree(x, y, doorZ + q, Role.ROOF_TRIM, Facing.NORTH, Variant.NONE, 0);
            }
        }
    }

    /** Веранда ранчо вдоль ровного участка стены со входом: помост, стойки через четыре блока, односкатный навес. */
    private void veranda() {
        int x0 = doorX, x1 = doorX;
        while (flat(x0 - 1, doorZ, Facing.SOUTH)) {
            x0--;
        }
        while (flat(x1 + 1, doorZ, Facing.SOUTH)) {
            x1++;
        }
        int depth = Math.min(3, frontDepth(x0, x1));
        if (depth < 2) {
            stoop(doorX - 1, doorX + 1, Math.max(depth, 1));
            return;
        }
        int eave = f + fh;
        for (int x = x0; x <= x1; x++) {
            stoop(x, x, depth);
            if (x == x0 || x == x1 || ((x - x0) % 4 == 0 && Math.abs(x - doorX) > 1)) {
                for (int y = f + 1; y < eave; y++) {
                    g.putIfFree(x, y, doorZ + depth, Role.STRUCTURE, Facing.NORTH, Variant.NONE, 0);
                }
            }
            for (int q = 1; q <= depth; q++) {
                int z = doorZ + q;
                if (q == depth) {
                    g.putIfFree(x, eave, z, Role.ROOF_STAIRS, Facing.NORTH, Variant.NONE, 0);
                } else {
                    g.putIfFree(x, eave, z, Role.ROOF_TRIM, Facing.NORTH, Variant.NONE, 0);
                    g.putIfFree(x, eave + 1, z, q == depth - 1 ? Role.ROOF_STAIRS : Role.ROOF_BLOCK, Facing.NORTH, Variant.NONE, 0);
                }
            }
        }
    }

    /**
     * Японский дом: энгава — помост в два блока вокруг всего плана с перилами по краю и ступенями перед входом,
     * кадки с зеленью у двери, у верхних этажей — козырьки мокоси по периметру.
     */
    private void engawa() {
        for (int x = -3; x < w + 3; x++) {
            for (int z = -3; z < d + 3; z++) {
                int dd = dist(x, z);
                boolean front = z > doorZ && Math.abs(x - doorX) <= 1;
                if (dd == 1 || dd == 2) {
                    g.putIfFree(x, f, z, Role.SILL, Facing.NORTH, Variant.SLAB_TOP, 0);
                }
                if (dd == 2 && !front) {
                    g.putIfFree(x, f + 1, z, Role.INTERIOR_RAILING, Facing.NORTH, Variant.NONE, 0);
                }
                if (dd == 3 && front && z == doorZ + 3) {
                    g.putIfFree(x, f, z, Role.PORCH_STAIRS, Facing.NORTH, Variant.NONE, 0);
                }
            }
        }
        for (int x : new int[] {doorX - 2, doorX + 2}) {
            if (!inMask(x, doorZ + 1)) {
                g.putIfFree(x, f + 1, doorZ + 1, Role.YARD_LEAVES, Facing.NORTH, Variant.NONE, 0);
            }
        }
        for (int k = 1; k < floors; k++) {
            int y = f + k * fh;
            for (int x = -2; x < w + 2; x++) {
                for (int z = -2; z < d + 2; z++) {
                    int dd = dist(x, z);
                    Facing toward = dd == 1 || dd == 2 ? towardPlan(x, z) : null;
                    if (toward != null) {
                        g.putIfFree(x, y - (dd - 1), z, Role.ROOF_STAIRS, toward, Variant.NONE, 0);
                    }
                }
            }
        }
    }

    /** Свес верхних этажей скандинавского дома: балка по периметру на уровне перекрытия, под ней кронштейны через четыре блока. */
    private void jetty() {
        for (int k = 1; k < floors; k++) {
            int y = f + k * fh;
            for (int x = -1; x <= w; x++) {
                for (int z = -1; z <= d; z++) {
                    if (inMask(x, z) || dist(x, z) != 1) {
                        continue;
                    }
                    g.putIfFree(x, y, z, Role.FACADE_SECONDARY, Facing.NORTH, Variant.NONE, 0);
                    Facing toward = null;
                    for (Facing dir : Facing.values()) {
                        if (inMask(x + dir.dx, z + dir.dz)) {
                            toward = dir;
                        }
                    }
                    if (toward == null) {
                        continue; // внешний угол
                    }
                    int along = toward.dx != 0 ? z : x;
                    if (along % 4 == 0) {
                        g.putIfFree(x, y - 1, z, Role.ROOF_STAIRS, toward, Variant.STAIRS_TOP, 0);
                    }
                }
            }
        }
    }

    /** У избы и скандинавского дома — один дымоход над центром первой руки плана. */
    private void chimney() {
        if (hs != HouseStyle.IZBA && hs != HouseStyle.SCANDINAVIAN) {
            return;
        }
        Footprints.Arm a = arms.get(0);
        int cx = (a.x0() + a.x1()) / 2, cz = (a.z0() + a.z1()) / 2;
        int highest = top + 1;
        for (var op : g.cells.values()) {
            if (op.pos().x() == MARGIN + cx && op.pos().z() == MARGIN + cz && op.role() != Role.AIR) {
                highest = Math.max(highest, op.pos().y());
            }
        }
        for (int y = top + 1; y <= highest + 2; y++) {
            g.put(cx, y, cz, y == highest + 2 && hs == HouseStyle.SCANDINAVIAN ? Role.FACADE_SECONDARY : Role.FOUNDATION);
        }
    }

    private void stairs() {
        if (floors < 2) {
            return;
        }
        Stairwell.Spot spot = Stairwell.find(Stairwell.awayFromDoors((x, z) -> inside(x, z) && !wall(x, z),
                Stairwell.doorColumns(g.cells.values(), MARGIN)), w, d, fh, doorX, doorZ - t, Stairwell.seedOf(s));
        Stairwell.Sink sink = new Stairwell.Sink() {
            public void put(int x, int y, int z, Role role, Facing facing, Variant variant) {
                g.put(x, y, z, role, facing, variant);
            }

            public void remove(int x, int y, int z) {
                g.remove(x, y, z);
            }
        };
        if (spot != null) {
            Stairwell.build(sink, spot, k -> f + k * fh, fh, floors);
        } else {
            // марш негде поставить — вертикальная лестница у стены без окон
            Stairwell.ladderInstead(sink, (x, y, z) -> {
                BlockOp o = g.get(x, y, z);
                return o == null ? null : o.role();
            }, (x, z) -> inside(x, z) && !wall(x, z), Stairwell.doorColumns(g.cells.values(), MARGIN), k -> f + k * fh, floors, w, d);
        }
    }

    private void clearInterior() {
        for (int x = 0; x < w; x++) {
            for (int z = 0; z < d; z++) {
                if (inside(x, z) && !wall(x, z)) {
                    for (int y = f + 1; y < top; y++) {
                        if (g.free(x, y, z)) {
                            g.put(x, y, z, Role.AIR);
                        }
                    }
                }
            }
        }
    }
}
