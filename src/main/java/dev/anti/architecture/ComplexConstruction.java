package dev.anti.architecture;

import dev.anti.architecture.ComplexSite.Box;
import dev.anti.core.BlockOp;
import dev.anti.core.Facing;
import dev.anti.core.Role;
import dev.anti.core.Variant;
import dev.anti.transport.CraneAssembly;
import dev.anti.transport.VehicleClass;
import dev.anti.transport.VehicleLibrary;
import dev.anti.transport.VehicleModel;
import dev.anti.transport.VehiclePlans;
import dev.anti.transport.VehicleScheme;
import dev.anti.transport.VehicleSlot;

import java.util.ArrayList;
import java.util.List;

/**
 * Стройплощадка: ограда с воротами, грунт со щебнем, подъездная дорога от ворот, башенные краны из секций игрока, строительная
 * техника и оборудование из образцов, бытовка, штабели материалов и бочки. Всё стоит на свободных местах: каждая вещь занимает
 * прямоугольник, пересечений нет, посередине от ворот остаётся проезд.
 *
 * <p>В квартале «Стройка» площадка — весь участок, а недостроенные дома стоят на ней (их места и высоту она получает раскладкой,
 * см. {@link #layout}): техника и основания кранов дома обходят, стрела крана проходит выше самого высокого дома.</p>
 */
final class ComplexConstruction {
    private static final int DIRT = RoomTemplates.intern("minecraft:coarse_dirt");
    private static final int DIRT_PLAIN = RoomTemplates.intern("minecraft:dirt");
    private static final int GRAVEL = RoomTemplates.intern("minecraft:gravel");
    private static final int SAND = RoomTemplates.intern("minecraft:sand");
    private static final int BRICKS = RoomTemplates.intern("minecraft:bricks");
    private static final int PLANKS = RoomTemplates.intern("minecraft:spruce_planks");
    private static final int LOG = RoomTemplates.intern("minecraft:oak_log[axis=x]");
    private static final int BARREL = RoomTemplates.intern("minecraft:barrel[facing=up,open=false]");
    private static final int CABIN_WALL = RoomTemplates.intern("minecraft:orange_concrete");
    private static final int CABIN_ROOF = RoomTemplates.intern("minecraft:smooth_stone_slab[type=bottom,waterlogged=false]");
    private static final int CABIN_GLASS = RoomTemplates.intern("minecraft:glass_pane[east=false,north=false,south=false,waterlogged=false,west=false]");
    private static final int CONE = RoomTemplates.intern("minecraft:orange_concrete");
    private static final int BARRIER = RoomTemplates.intern("minecraft:white_concrete");

    /** Проезд посередине от ворот: в него ничего не ставится. */
    private static final int LANE_HALF = 2;
    /** Зазор между вещами, блоков. */
    private static final int GAP = 1;
    /** Кран на площадке без домов: уровень от {@value #LONE_LEVEL} и ещё до {@value #LONE_SPREAD} ярусов сверху. */
    private static final int LONE_LEVEL = 4, LONE_SPREAD = 4;
    /** На сколько блоков низ стрелы выше самого высокого дома площадки. */
    private static final int CLEARANCE = 4;
    /** Края ограды в раскладке: север, восток, юг, запад. */
    private static final int NORTH = 1, EAST = 2, SOUTH = 4, WEST = 8;

    private ComplexConstruction() {}

    /** Занятый прямоугольник участка: [x0..x1]×[z0..z1] включительно. */
    private record Rect(int x0, int x1, int z0, int z1) {
        boolean hits(Rect o) {
            return x0 - GAP <= o.x1 && o.x0 <= x1 + GAP && z0 - GAP <= o.z1 && o.z0 <= z1 + GAP;
        }
    }

    /**
     * Раскладка площадки (spec.layout(), у стройки квартала; координаты — от угла площадки): «H.x0.z0.x1.z1» — недостроенный дом
     * (на его месте ничего не ставится), «G.x» — ворота в южной ограде (-1 — без ворот), «T.h» — высота самого высокого дома над
     * землёй, «E.m» — по каким краям ограда (сумма {@link #NORTH} 1, {@link #EAST} 2, {@link #SOUTH} 4, {@link #WEST} 8). Без
     * раскладки — отдельная площадка: ограда вокруг, ворота посередине юга, домов нет.
     */
    private record Layout(List<Rect> houses, int gate, int tallest, int edges) {}

    private static Layout layout(ComplexSite c) {
        List<Rect> houses = new ArrayList<>();
        int gate = c.w / 2, tallest = 0, edges = NORTH | EAST | SOUTH | WEST;
        String text = c.s.layout();
        if (text != null && !text.isEmpty()) {
            for (String token : text.split("_")) {
                String[] f = token.split("\\.");
                try {
                    switch (f[0]) {
                        case "H" -> {
                            if (f.length == 5) {
                                houses.add(new Rect(Integer.parseInt(f[1]), Integer.parseInt(f[3]), Integer.parseInt(f[2]), Integer.parseInt(f[4])));
                            }
                        }
                        case "G" -> gate = Integer.parseInt(f[1]);
                        case "T" -> tallest = Integer.parseInt(f[1]);
                        case "E" -> edges = Integer.parseInt(f[1]);
                        default -> { }
                    }
                } catch (RuntimeException e) {
                    // битый кусок раскладки пропускается: площадка встанет и без него
                }
            }
        }
        return new Layout(houses, gate, tallest, edges);
    }

    static void site(ComplexSite c) {
        Layout plan = layout(c);
        Box lot = new Box(0, c.w - 1, 0, c.d - 1);
        c.ground(lot, Role.FLOOR);
        for (int x = 0; x < c.w; x++) {
            for (int z = 0; z < c.d; z++) {
                int roll = c.rnd.nextInt(100);
                lit(c, x, c.f, z, lot.edge(x, z) || roll < 12 ? GRAVEL : roll < 30 ? DIRT_PLAIN : DIRT);
            }
        }
        boolean gated = plan.gate() >= 0 && (plan.edges() & SOUTH) != 0;
        int mx = gated ? Math.max(LANE_HALF + 2, Math.min(c.w - LANE_HALF - 3, plan.gate())) : c.w / 2;
        int gate0 = mx - 3, gate1 = mx + 3;
        List<Rect> taken = new ArrayList<>(plan.houses());
        for (int x = 0; x < c.w; x++) {
            for (int z = 0; z < c.d; z++) {
                boolean fenced = z == 0 && (plan.edges() & NORTH) != 0 || x == c.w - 1 && (plan.edges() & EAST) != 0
                        || z == c.d - 1 && (plan.edges() & SOUTH) != 0 || x == 0 && (plan.edges() & WEST) != 0;
                boolean gate = gated && z == c.d - 1 && x >= gate0 && x <= gate1;
                if (fenced && !gate) {
                    c.g.put(x, c.f + 1, z, Role.YARD_FENCE);
                }
            }
        }
        if (gated) {
            // подъезд: полоса щебня от ворот вглубь
            for (int x = mx - LANE_HALF; x <= mx + LANE_HALF; x++) {
                for (int z = 2; z < c.d; z++) {
                    lit(c, x, c.f, z, GRAVEL);
                }
            }
            taken.add(new Rect(mx - LANE_HALF, mx + LANE_HALF, 0, c.d - 1));
        }
        taken.add(new Rect(0, c.w - 1, 0, 0)); // ограда (и край куска площадки без ограды: вещи от него отступают так же)
        taken.add(new Rect(0, 0, 0, c.d - 1));
        taken.add(new Rect(c.w - 1, c.w - 1, 0, c.d - 1));
        taken.add(new Rect(0, c.w - 1, c.d - 1, c.d - 1));
        for (int x : new int[] {3, c.w - 4}) {
            for (int z : new int[] {3, c.d - 4}) {
                Rect lamp = new Rect(x, x, z, z);
                if (plan.houses().stream().noneMatch(lamp::hits)) {
                    c.lamp(x, z, 6);
                    taken.add(lamp);
                }
            }
        }
        cabin(c, taken);
        cranes(c, taken, plan.tallest());
        machines(c, taken);
        piles(c, taken);
        barrels(c, taken);
        if (gated) {
            for (int x : new int[] {gate0 - 1, gate1 + 1}) {
                lit(c, x, c.f + 1, c.d - 2, CONE);
                c.g.put(x, c.f + 2, c.d - 2, Role.AIR);
            }
        }
        c.entranceX = mx;
        c.entranceZ = c.d;
    }

    private static void lit(ComplexSite c, int x, int y, int z, int state) {
        c.g.put(x, y, z, Role.FURNITURE, Facing.NORTH, Variant.NONE, state);
    }

    /** Место для прямоугольника sx × sz внутри участка не пересекаясь с занятыми; null — не нашлось за разумное число попыток. */
    private static Rect find(ComplexSite c, List<Rect> taken, int sx, int sz) {
        for (int tries = 0; tries < 60; tries++) {
            int x = 1 + c.rnd.nextInt(Math.max(1, c.w - 1 - sx));
            int z = 1 + c.rnd.nextInt(Math.max(1, c.d - 1 - sz));
            Rect r = new Rect(x, x + sx - 1, z, z + sz - 1);
            if (r.x1() > c.w - 2 || r.z1() > c.d - 2) {
                continue;
            }
            if (taken.stream().noneMatch(r::hits)) {
                taken.add(r);
                return r;
            }
        }
        return null;
    }

    /** Бытовка: оранжевая будка 5×3 с окном, плоской крышей и проёмом двери на юг; у ворот, с краю от проезда. */
    private static void cabin(ComplexSite c, List<Rect> taken) {
        if (c.w < 18 || c.d < 14) {
            return;
        }
        boolean left = c.rnd.nextBoolean();
        int z0 = c.d - 6;
        Rect r = null;
        for (int side = 0; side < 2 && r == null; side++) {
            int x0 = (left ^ side == 1) ? 2 : c.w - 7;
            Rect candidate = new Rect(x0, x0 + 4, z0, z0 + 2);
            if (taken.stream().noneMatch(candidate::hits)) {
                r = candidate;
            }
        }
        if (r == null) {
            return; // ни слева, ни справа от проезда бытовка не помещается
        }
        taken.add(r);
        for (int x = r.x0(); x <= r.x1(); x++) {
            for (int z = r.z0(); z <= r.z1(); z++) {
                boolean wall = x == r.x0() || x == r.x1() || z == r.z0() || z == r.z1();
                c.g.put(x, c.f + 1, z, wall ? Role.FURNITURE : Role.AIR, Facing.NORTH, Variant.NONE, wall ? CABIN_WALL : 0);
                c.g.put(x, c.f + 2, z, wall ? Role.FURNITURE : Role.AIR, Facing.NORTH, Variant.NONE, wall ? CABIN_WALL : 0);
                lit(c, x, c.f + 3, z, CABIN_ROOF);
            }
        }
        int mid = (r.x0() + r.x1()) / 2;
        c.g.put(mid, c.f + 1, r.z1(), Role.AIR); // дверной проём: два блока, смотрит на юг
        c.g.put(mid, c.f + 2, r.z1(), Role.AIR);
        lit(c, r.x0() + 1, c.f + 2, r.z1(), CABIN_GLASS);
        lit(c, r.x1() - 1, c.f + 2, r.z1(), CABIN_GLASS);
    }

    /**
     * Башенные краны: один на участке, где длинная сторона от {@value #CRANE_MIN} (самый короткий кран — 42 блока от конца
     * контрконсоли до конца стрелы), два — от {@value #TWO_CRANES} по длинной стороне. Высота — выше самого высокого дома
     * площадки (низ стрелы на {@value #CLEARANCE} блока над ним и ещё до яруса сверху), на площадке без домов — от
     * {@value #LONE_LEVEL} ярусов; вылет — самая длинная стрела, что умещается на участке. Поворот у каждого свой.
     */
    private static void cranes(ComplexSite c, List<Rect> taken, int tallest) {
        if (Math.max(c.w, c.d) < CRANE_MIN) {
            return;
        }
        int count = Math.max(c.w, c.d) >= TWO_CRANES && Math.min(c.w, c.d) >= 24 ? 2 : 1;
        for (int k = 0; k < count; k++) {
            int level = tallest > 0 ? CraneAssembly.levelAbove(tallest + CLEARANCE) + c.rnd.nextInt(2)
                    : LONE_LEVEL + c.rnd.nextInt(LONE_SPREAD);
            for (int segments = CraneAssembly.maxSegments(); segments >= 1; segments--) {
                VehicleModel crane = CraneAssembly.model(level, segments).orElse(null);
                if (crane == null) {
                    return;
                }
                VehicleSlot slot = craneFit(c, taken, crane);
                if (slot != null) {
                    park(c, slot);
                    break;
                }
            }
        }
    }

    /** Основание крана — квадрат {@link CraneAssembly#BASE_SIZE} под мачтой; стрела и контрконсоль над землёй ничего не занимают, но не должны выйти за участок. */
    private static final int CRANE_BASE = CraneAssembly.BASE_SIZE;
    /** Длинная сторона участка, на которой помещается самый короткий кран, и на которой — два. */
    private static final int CRANE_MIN = 46, TWO_CRANES = 90;

    /**
     * Место для крана: весь габарит (стрела) — внутри участка, а на земле занято только основание. Поэтому стрела может висеть над
     * проездом, оградой и стоящей техникой, и кран в 40 блоков длиной помещается на участок в 40 блоков шириной.
     */
    private static VehicleSlot craneFit(ComplexSite c, List<Rect> taken, VehicleModel crane) {
        int start = c.rnd.nextInt(4);
        for (int turn = 0; turn < 4; turn++) {
            Facing heading = Facing.values()[(start + turn) % 4];
            VehicleSlot probe = new VehicleSlot(crane, VehicleScheme.ORIGINAL, heading, 0, 0);
            if (probe.sizeX() > c.w - 4 || probe.sizeZ() > c.d - 4) {
                continue;
            }
            for (int tries = 0; tries < 60; tries++) {
                int x = 2 + c.rnd.nextInt(c.w - 3 - probe.sizeX());
                int z = 2 + c.rnd.nextInt(c.d - 3 - probe.sizeZ());
                VehicleSlot slot = new VehicleSlot(crane, VehicleScheme.ORIGINAL, heading, x, z);
                Rect base = baseRect(slot);
                if (taken.stream().noneMatch(base::hits)) {
                    taken.add(base);
                    return slot;
                }
            }
        }
        return null;
    }

    /** Прямоугольник основания крана на земле: образ квадрата 9×9 под мачтой (от x = {@link CraneAssembly#DX} плана) после поворота. */
    private static Rect baseRect(VehicleSlot slot) {
        var rotation = slot.rotation();
        dev.anti.core.Pos o = slot.origin(0);
        int x0 = CraneAssembly.DX;
        dev.anti.core.Pos a = rotation.toWorld(o, new dev.anti.core.Pos(x0, 0, 0), slot.model().length(), slot.model().width());
        dev.anti.core.Pos b = rotation.toWorld(o, new dev.anti.core.Pos(x0 + CRANE_BASE - 1, 0, CRANE_BASE - 1), slot.model().length(), slot.model().width());
        return new Rect(Math.min(a.x(), b.x()), Math.max(a.x(), b.x()), Math.min(a.z(), b.z()), Math.max(a.z(), b.z()));
    }

    /** Место для машины: поворот берётся случайный, а если с ним не нашлось места — остальные по кругу (кран в 19 блоков влезает не любой стороной). */
    private static VehicleSlot fit(ComplexSite c, List<Rect> taken, VehicleModel model, VehicleScheme scheme) {
        int start = c.rnd.nextInt(4);
        for (int turn = 0; turn < 4; turn++) {
            Facing heading = Facing.values()[(start + turn) % 4];
            VehicleSlot probe = new VehicleSlot(model, scheme, heading, 0, 0);
            Rect r = find(c, taken, probe.sizeX(), probe.sizeZ());
            if (r != null) {
                return new VehicleSlot(model, scheme, heading, r.x0(), r.z0());
            }
        }
        return null;
    }

    /** Техника и оборудование из образцов спецтехники: грузовики, машины и небольшое оборудование; краны и секции не берутся. */
    private static void machines(ComplexSite c, List<Rect> taken) {
        List<VehicleModel> pool = VehicleLibrary.all().stream()
                .filter(m -> (m.vehicleClass() == VehicleClass.TRUCK || m.vehicleClass() == VehicleClass.MACHINE
                        || m.vehicleClass() == VehicleClass.EQUIPMENT) && !m.id().startsWith("k") && !m.id().startsWith("g")
                        && m.length() <= 22 && m.width() <= 12).toList();
        if (pool.isEmpty()) {
            return;
        }
        int count = Math.max(1, c.w * c.d / 260);
        for (int k = 0; k < count; k++) {
            VehicleSlot slot = fit(c, taken, pool.get(c.rnd.nextInt(pool.size())), VehicleScheme.ORIGINAL);
            if (slot != null) {
                park(c, slot);
            }
        }
    }

    private static void park(ComplexSite c, VehicleSlot slot) {
        for (BlockOp op : VehiclePlans.plan(slot.model(), slot.scheme()).placed(slot.origin(c.f + 1), slot.rotation())) {
            c.g.put(op.pos().x(), op.pos().y(), op.pos().z(), op.role(), op.facing(), op.variant(), op.variantKey());
        }
    }

    /** Штабели: песок и щебень кучей, кирпич и доски в стопках, брёвна. */
    private static void piles(ComplexSite c, List<Rect> taken) {
        int count = Math.max(2, c.w * c.d / 220);
        for (int k = 0; k < count; k++) {
            int kind = c.rnd.nextInt(4);
            int sx = kind == 0 || kind == 1 ? 3 : 4, sz = kind == 0 || kind == 1 ? 3 : 2;
            Rect r = find(c, taken, sx, sz);
            if (r == null) {
                continue;
            }
            for (int x = r.x0(); x <= r.x1(); x++) {
                for (int z = r.z0(); z <= r.z1(); z++) {
                    boolean center = x == (r.x0() + r.x1()) / 2 && z == (r.z0() + r.z1()) / 2;
                    switch (kind) {
                        case 0 -> { // куча песка: бугор из двух слоёв
                            lit(c, x, c.f + 1, z, SAND);
                            if (center) {
                                lit(c, x, c.f + 2, z, SAND);
                            }
                        }
                        case 1 -> { // куча щебня
                            lit(c, x, c.f + 1, z, GRAVEL);
                            if (center) {
                                lit(c, x, c.f + 2, z, GRAVEL);
                            }
                        }
                        case 2 -> { // кирпич на поддоне: два слоя
                            lit(c, x, c.f + 1, z, BRICKS);
                            lit(c, x, c.f + 2, z, BRICKS);
                        }
                        default -> { // доски и брёвна стопкой
                            lit(c, x, c.f + 1, z, PLANKS);
                            lit(c, x, c.f + 2, z, k % 2 == 0 ? LOG : PLANKS);
                        }
                    }
                }
            }
        }
    }

    /** Бочки по одной и по две, барьеры у ворот. */
    private static void barrels(ComplexSite c, List<Rect> taken) {
        int count = Math.max(2, c.w * c.d / 300);
        for (int k = 0; k < count; k++) {
            Rect r = find(c, taken, 2, 1);
            if (r == null) {
                continue;
            }
            lit(c, r.x0(), c.f + 1, r.z0(), BARREL);
            if (c.rnd.nextBoolean()) {
                lit(c, r.x1(), c.f + 1, r.z0(), BARREL);
            }
        }
        int mx = c.w / 2;
        for (int x : new int[] {mx - 4, mx + 4}) {
            lit(c, x, c.f + 1, c.d - 1, BARRIER);
        }
    }
}
