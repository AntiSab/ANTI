package dev.anti.architecture;

import dev.anti.architecture.ComplexSite.Box;
import dev.anti.config.ComplexKind;
import dev.anti.config.FootprintShape;
import dev.anti.config.RoofShape;
import dev.anti.core.EntityOp;
import dev.anti.core.Facing;
import dev.anti.core.Role;
import dev.anti.core.Variant;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Здания комплексов по образцам игрока (магазин, кафе, склад, рынок; ресурс anti_complex.txt, делается
 * tools/ComplexSampleConverter.java). Образец — здание целиком: стены, окна, крыша, тротуар, навесы, мебель и подушки. Блоки
 * образца записаны ролями палитры (стены, окна, крыша, двери, ступени, заборы...), поэтому здание красится палитрой, как и
 * остальные; чёрный бетон и предметы без роли (сундуки, бочки, печи, улья) остаются точными блоками образца.
 *
 * Координаты образца: x вдоль фасада, z вглубь, вход на юге (+z), y = 0 — уровень земли. Участок образца — след здания на
 * земле (тротуар и кольцо фундамента): он ставится на участок комплекса, а свесы крыши и фонари за ним уходят в запас плана.
 */
final class ComplexSamples {
    private ComplexSamples() {}

    /** Блок образца: роль с направлением и вариантом; key > 0 — точное состояние (мебель-литерал), роль тогда FURNITURE. */
    record Cell(int x, int y, int z, Role role, Facing facing, Variant variant, int mask, int key) {}

    /** Подушка образца: клетка, доли внутри клетки, направление и цвет. */
    record Cushion(int x, int y, int z, double fx, double fy, double fz, Facing facing, String color) {}

    /**
     * Образец здания.
     *
     * @param body   кольцо стен (то, что обносится фундаментом), без тротуара
     * @param lot    участок образца: след на уровне земли
     * @param floors этажей в образце; storeyHeight — высота этажа (0 — любая); roof — крыша образца
     */
    record Sample(String name, ComplexKind kind, int width, int height, int depth, int doorX, Box body, int deck, Box lot,
                  int floors, int storeyHeight, RoofShape roof, List<Cell> cells, List<Cushion> cushions) {}

    private static final List<Sample> ALL = new ArrayList<>();

    /** Станки образца рынка без направления: при постановке заменяются случайными из набора рынка. */
    private static final Set<String> SWAPPABLE = Set.of("minecraft:crafting_table", "minecraft:cartography_table",
            "minecraft:fletching_table", "minecraft:smithing_table", "minecraft:cauldron", "minecraft:potted_pink_tulip");

    static {
        try (InputStream raw = ComplexSamples.class.getResourceAsStream("/anti_complex.txt")) {
            if (raw != null) {
                load(new BufferedReader(new InputStreamReader(raw, StandardCharsets.UTF_8)));
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Не читается anti_complex.txt", e);
        }
    }

    private static void load(BufferedReader in) throws IOException {
        String line;
        String[] head = null;
        List<Cell> cells = new ArrayList<>();
        List<Cushion> cushions = new ArrayList<>();
        while ((line = in.readLine()) != null) {
            if (line.isBlank() || line.startsWith("#")) {
                continue;
            }
            String[] p = line.split(" ");
            switch (p[0]) {
                case "S" -> {
                    if (head != null) {
                        ALL.add(sample(head, cells, cushions));
                    }
                    head = p;
                    cells = new ArrayList<>();
                    cushions = new ArrayList<>();
                }
                case "B" -> cells.add(new Cell(num(p[1]), num(p[2]), num(p[3]), Role.valueOf(p[4]), Facing.valueOf(p[5]),
                        Variant.valueOf(p[6]), num(p[7]), 0));
                case "L" -> cells.add(new Cell(num(p[1]), num(p[2]), num(p[3]), Role.FURNITURE, Facing.NORTH, Variant.NONE, 0,
                        RoomTemplates.intern(p[4])));
                case "A" -> cells.add(new Cell(num(p[1]), num(p[2]), num(p[3]), Role.AIR, Facing.NORTH, Variant.NONE, 0, 0));
                case "E" -> cushions.add(new Cushion(num(p[2]), num(p[3]), num(p[4]), Double.parseDouble(p[5]),
                        Double.parseDouble(p[6]), Double.parseDouble(p[7]), Facing.valueOf(p[8]), p[9]));
                default -> { }
            }
        }
        if (head != null) {
            ALL.add(sample(head, cells, cushions));
        }
    }

    private static int num(String s) {
        return Integer.parseInt(s);
    }

    private static Sample sample(String[] h, List<Cell> cells, List<Cushion> cushions) {
        // S имя ВИД ширина высота глубина входX телоX0 телоX1 телоZ0 телоZ1 крышаY участокX0 X1 Z0 Z1 этажи высотаЭтажа КРЫША
        return new Sample(h[1], ComplexKind.valueOf(h[2]), num(h[3]), num(h[4]), num(h[5]), num(h[6]),
                new Box(num(h[7]), num(h[8]), num(h[9]), num(h[10])), num(h[11]),
                new Box(num(h[12]), num(h[13]), num(h[14]), num(h[15])), num(h[16]), num(h[17]), RoofShape.valueOf(h[18]),
                List.copyOf(cells), List.copyOf(cushions));
    }

    static List<Sample> all() {
        return List.copyOf(ALL);
    }

    /**
     * Образец вида kind для участка w×d: этажей столько же, высота этажа и крыша те же, участок образца умещается в
     * участок комплекса; из подошедших берётся самый большой.
     */
    static Optional<Sample> pick(ComplexKind kind, int w, int d, int floors, int floorHeight, RoofShape roof) {
        Sample best = null;
        for (Sample s : ALL) {
            boolean fits = s.kind() == kind && s.lot().width() <= w && s.lot().depth() <= d && s.floors() == floors
                    && (s.storeyHeight() == 0 || s.storeyHeight() == floorHeight) && s.roof() == roof;
            if (fits && (best == null || s.lot().width() * s.lot().depth() > best.lot().width() * best.lot().depth())) {
                best = s;
            }
        }
        return Optional.ofNullable(best);
    }

    /** Образцы вида kind любого размера (для проверок). */
    static List<Sample> of(ComplexKind kind) {
        return ALL.stream().filter(s -> s.kind() == kind).toList();
    }

    private static final Set<Role> NOT_STRETCHABLE = Set.of(Role.DOOR, Role.INTERIOR_DOOR, Role.GATE_PANEL, Role.STAIRS, Role.LADDER, Role.BED);

    /**
     * Растягивает образец до участка w×d: в здание вставляются копии одного столбца (по ширине) и одного ряда (по глубине) —
     * самых «пустых» внутри тела, без дверей, ворот, ступеней и подушек; копии растут вместе с крышей и фундаментом. По ширине
     * копии ставятся по обе стороны от входа, чтобы он остался посередине; при скате крыши вдоль оси — в одном месте по центру
     * (в коньке). Если подходящего столбца нет, ось остаётся как в образце.
     */
    static Sample fit(Sample s, int w, int d) {
        int ew = Math.max(0, w - s.lot().width()), ed = Math.max(0, d - s.lot().depth());
        if (ew == 0 && ed == 0) {
            return s;
        }
        long across = s.cells().stream().filter(k -> k.role() == Role.ROOF_STAIRS
                && (k.facing() == Facing.EAST || k.facing() == Facing.WEST)).count();
        long along = s.cells().stream().filter(k -> k.role() == Role.ROOF_STAIRS
                && (k.facing() == Facing.NORTH || k.facing() == Facing.SOUTH)).count();
        int[] px = new int[0], ex = new int[0];
        if (ew > 0) {
            int cx = (s.body().x0() + s.body().x1()) / 2;
            int left = across > along ? -1 : pivot(s, true, s.body().x0() + 1, s.doorX() - 2, (s.body().x0() + s.doorX()) / 2);
            int right = across > along ? -1 : pivot(s, true, s.doorX() + 2, s.body().x1() - 1, (s.doorX() + s.body().x1()) / 2);
            if (left >= 0 && right >= 0) {
                px = new int[] {left, right};
                ex = new int[] {ew / 2, ew - ew / 2};
            } else {
                int one = pivot(s, true, s.body().x0() + 1, s.body().x1() - 1, cx);
                if (one >= 0) {
                    px = new int[] {one};
                    ex = new int[] {ew};
                }
            }
        }
        int[] pz = new int[0], ez = new int[0];
        if (ed > 0) {
            int one = pivot(s, false, s.body().z0() + 1, s.body().z1() - 1, (s.body().z0() + s.body().z1()) / 2);
            if (one >= 0) {
                pz = new int[] {one};
                ez = new int[] {ed};
            }
        }
        int sumX = java.util.Arrays.stream(ex).sum(), sumZ = java.util.Arrays.stream(ez).sum();
        List<Cell> cells = new ArrayList<>();
        for (Cell k : s.cells()) {
            for (int dx = 0; dx <= copies(k.x(), px, ex); dx++) {
                for (int dz = 0; dz <= copies(k.z(), pz, ez); dz++) {
                    cells.add(new Cell(shift(k.x(), px, ex) + dx, k.y(), shift(k.z(), pz, ez) + dz, k.role(), k.facing(),
                            k.variant(), k.mask(), k.key()));
                }
            }
        }
        List<Cushion> cushions = new ArrayList<>();
        for (Cushion e : s.cushions()) {
            cushions.add(new Cushion(shift(e.x(), px, ex), e.y(), shift(e.z(), pz, ez), e.fx(), e.fy(), e.fz(), e.facing(), e.color()));
        }
        Box b = s.body(), l = s.lot();
        return new Sample(s.name(), s.kind(), s.width() + sumX, s.height(), s.depth() + sumZ, shift(s.doorX(), px, ex),
                new Box(b.x0(), b.x1() + sumX, b.z0(), b.z1() + sumZ), s.deck(),
                new Box(l.x0(), l.x1() + sumX, l.z0(), l.z1() + sumZ), s.floors(), s.storeyHeight(), s.roof(),
                List.copyOf(cells), List.copyOf(cushions));
    }

    /** Сдвиг координаты v от вставок перед ней (столбцы строго левее v). */
    private static int shift(int v, int[] piv, int[] ext) {
        int out = v;
        for (int i = 0; i < piv.length; i++) {
            if (piv[i] < v) {
                out += ext[i];
            }
        }
        return out;
    }

    /** Лишних копий клетки с координатой v: столько, сколько вставок на столбце v. */
    private static int copies(int v, int[] piv, int[] ext) {
        for (int i = 0; i < piv.length; i++) {
            if (piv[i] == v) {
                return ext[i];
            }
        }
        return 0;
    }

    /**
     * Столбец (alongX) или ряд образца в пределах from..to с наименьшим числом блоков внутри тела, без дверей, ворот, ступеней
     * и подушек; при равенстве — ближайший к target. Нет подходящего — -1.
     */
    private static int pivot(Sample s, boolean alongX, int from, int to, int target) {
        int best = -1, bestScore = Integer.MAX_VALUE;
        for (int v = from; v <= to; v++) {
            int score = 0;
            boolean ok = true;
            for (Cell k : s.cells()) {
                if ((alongX ? k.x() : k.z()) != v || k.y() < 1 || k.y() >= s.deck()) {
                    continue;
                }
                ok &= !NOT_STRETCHABLE.contains(k.role());
                score += k.role() == Role.AIR ? 0 : 1;
            }
            final int vv = v;
            ok &= s.cushions().stream().noneMatch(e -> (alongX ? e.x() : e.z()) == vv);
            if (ok && (score < bestScore || score == bestScore && Math.abs(v - target) < Math.abs(best - target))) {
                best = v;
                bestScore = score;
            }
        }
        return best;
    }

    /**
     * Ставит образец: участок образца по центру ширины участка комплекса и вплотную к фасаду (юг); дальше от здания остаётся
     * покрытие участка. Здание образца становится основным корпусом, вход — его дверь.
     */
    static void place(ComplexSite c, Sample sample) {
        Sample s = fit(sample, c.w, c.d);
        int ox = (c.w - s.lot().width()) / 2 - s.lot().x0();
        int oz = c.d - 1 - s.lot().z1();
        put(c, s, ox, oz);
        c.body = new Box(s.body().x0() + ox, s.body().x1() + ox, s.body().z0() + oz, s.body().z1() + oz);
        c.entranceX = s.doorX() + ox;
    }

    /** Ворота образца (люки подряд в одном ряду стены) с видом на каждые: {вид, левый край, низ, ширина, высота}. */
    private static Map<Cell, int[]> gates(ComplexSite c, Sample s) {
        List<Cell> panels = s.cells().stream().filter(k -> k.role() == Role.GATE_PANEL)
                .sorted(Comparator.comparingInt(Cell::z).thenComparingInt(Cell::x)).toList();
        Map<Cell, int[]> out = new HashMap<>();
        int i = 0;
        while (i < panels.size()) {
            int j = i, x0 = panels.get(i).x(), z = panels.get(i).z(), y0 = Integer.MAX_VALUE, y1 = -1;
            while (j < panels.size() && panels.get(j).z() == z && panels.get(j).x() <= panels.get(Math.max(i, j - 1)).x() + 1) {
                y0 = Math.min(y0, panels.get(j).y());
                y1 = Math.max(y1, panels.get(j).y());
                j++;
            }
            int[] g = {c.rnd.nextInt(ComplexSite.GATE_STYLES), x0, y0, panels.get(j - 1).x() - x0 + 1, y1 - y0 + 1};
            for (int k = i; k < j; k++) {
                out.put(panels.get(k), g);
            }
            i = j;
        }
        return out;
    }

    /** Ставит блоки и подушки образца со сдвигом (ox, oz) относительно участка комплекса. */
    static void put(ComplexSite c, Sample s, int ox, int oz) {
        Map<Cell, int[]> gates = gates(c, s);
        for (Cell k : s.cells()) {
            int x = k.x() + ox, y = c.f + k.y(), z = k.z() + oz;
            int[] gate = gates.get(k); // {вид, левый край, низ, ширина, высота}
            if (gate != null) {
                c.g.put(x, y, z, ComplexSite.gateRole(gate[0]), k.facing(), k.variant(), k.key());
                continue;
            }
            int key = k.key();
            if (s.kind() == ComplexKind.MARKET && key > 0 && SWAPPABLE.contains(RoomTemplates.state(key))) {
                key = ComplexInteriors.STATIONS[c.rnd.nextInt(ComplexInteriors.STATIONS.length)]; // каждый прилавок со своим товаром
            }
            c.g.put(x, y, z, k.role(), k.facing(), k.variant(), key);
            if (k.mask() != 0) {
                var at = c.g.at(x, y, z);
                c.g.cells.computeIfPresent(at, (pos, op) -> op.withMask(k.mask()));
            }
        }
        for (Cushion e : s.cushions()) {
            c.g.entities.add(new EntityOp(c.g.at(e.x() + ox, c.f + e.y(), e.z() + oz), e.fx(), e.fy(), e.fz(), "cushion",
                    e.facing(), e.color(), 0));
        }
    }
}
