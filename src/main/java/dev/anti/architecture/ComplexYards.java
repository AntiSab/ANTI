package dev.anti.architecture;

import dev.anti.architecture.ComplexSite.Box;
import dev.anti.core.Facing;
import dev.anti.core.Role;
import dev.anti.core.Variant;

import java.util.ArrayList;
import java.util.List;

/**
 * Открытые участки для середины квартала: автостоянка и двор. Покрытия и разметка — точными блоками (асфальт как у дорог —
 * чёрный бетон, разметка — белый), остальное — ролями палитры (газон, дорожки, ограда, фонари, лавочки, деревья).
 */
final class ComplexYards {
    private static final int ASPHALT = RoomTemplates.intern("minecraft:black_concrete");
    private static final int MARKING = RoomTemplates.intern("minecraft:white_concrete");
    private static final int CURB = RoomTemplates.intern("minecraft:smooth_stone");
    private static final int SAND = RoomTemplates.intern("minecraft:sand");
    private static final int SANDBOX = RoomTemplates.intern("minecraft:spruce_slab[type=bottom,waterlogged=false]");
    private static final int COURT = RoomTemplates.intern("minecraft:green_concrete");
    private static final int COURT_FENCE = RoomTemplates.intern("minecraft:iron_bars");
    private static final int GOAL = RoomTemplates.intern("minecraft:white_concrete_wall");
    private static final int POST = RoomTemplates.intern("minecraft:oak_fence");
    private static final int BEAM = RoomTemplates.intern("minecraft:oak_slab[type=top,waterlogged=false]");
    private static final int SEAT = RoomTemplates.intern("minecraft:oak_slab[type=top,waterlogged=false]");
    private static final int CHAIN = RoomTemplates.intern("minecraft:iron_chain[axis=y,waterlogged=false]");
    private static final int SLIDE_POST = RoomTemplates.intern("minecraft:stripped_oak_log[axis=y]");
    private static final int SLIDE_TOP = RoomTemplates.intern("minecraft:smooth_quartz");
    private static final int SLIDE_STEP = RoomTemplates.intern("minecraft:smooth_quartz_stairs[facing=north,half=bottom,shape=straight,waterlogged=false]");
    private static final int SLIDE_END = RoomTemplates.intern("minecraft:smooth_quartz_slab[type=bottom,waterlogged=false]");
    /** Место на стоянке: 3 блока в ширину, 5 в глубину; проезд — 6. */
    private static final int STALL_W = 3;
    private static final int STALL_D = 5;
    private static final int AISLE = 6;

    private ComplexYards() {}

    private static void lit(ComplexSite c, int x, int y, int z, int state) {
        c.g.put(x, y, z, Role.FURNITURE, Facing.NORTH, Variant.NONE, state);
    }

    // ---------------------------------------------------------------- стоянка

    /**
     * Автостоянка: асфальт с бордюром и живой изгородью по краю, въезд посередине южной стороны, продольный проезд от
     * въезда, поперечные проезды с местами по обе стороны (белые линии через 3 блока), фонари на бордюре.
     */
    static void parking(ComplexSite c) {
        Box lot = new Box(0, c.w - 1, 0, c.d - 1);
        c.ground(lot, Role.FLOOR);
        for (int x = 0; x < c.w; x++) {
            for (int z = 0; z < c.d; z++) {
                lit(c, x, c.f, z, lot.edge(x, z) ? CURB : ASPHALT);
            }
        }
        int mx = gateCenter(c);
        // с раскладкой квартала проём во всю ширину подъезда (7 блоков), иначе у края подъезда остаётся «губа» изгороди
        boolean onDriveAxis = c.s.layout() != null && c.s.layout().startsWith("G");
        int gate0 = onDriveAxis ? mx - GATE_HALF : mx - AISLE / 2, gate1 = onDriveAxis ? mx + GATE_HALF : gate0 + AISLE - 1;
        // изгородь по краю, кроме въезда
        for (int x = 0; x < c.w; x++) {
            for (int z = 0; z < c.d; z++) {
                boolean entrance = z == c.d - 1 && x >= gate0 && x <= gate1;
                if (lot.edge(x, z) && !entrance) {
                    c.g.put(x, c.f + 1, z, Role.YARD_LEAVES);
                }
            }
        }
        // ряды мест: [места][проезд][места], снизу вверх от северного края
        int z = 1;
        while (z + STALL_D + AISLE <= c.d - 2) {
            stalls(c, z, gate0, gate1);
            int aisleEnd = z + STALL_D + AISLE;
            if (aisleEnd + STALL_D <= c.d - 1) {
                stalls(c, aisleEnd, gate0, gate1);
                z = aisleEnd + STALL_D;
            } else {
                z = aisleEnd;
            }
        }
        // фонари на бордюре через 10 блоков
        for (int x = 4; x < c.w - 2; x += 10) {
            if (x < gate0 - 1 || x > gate1 + 1) {
                c.lamp(x, 0, 5);
                c.lamp(x, c.d - 1, 5);
            }
        }
        c.entranceX = mx;
        c.entranceZ = c.d;
    }

    /**
     * Ось въезда: середина южной стороны или, если раскладка квартала задала («G12» — клетка 12 от западного края), ось подъезда,
     * к которой въезд должен стыковаться; проём остаётся внутри ограды с запасом в два блока от углов.
     */
    /** Половина ширины подъезда квартала: проём на его оси идёт на столько в обе стороны (всего 7 блоков, как DRIVE). */
    private static final int GATE_HALF = 3;

    private static int gateCenter(ComplexSite c) {
        String layout = c.s.layout();
        if (layout != null && layout.startsWith("G")) {
            try {
                int wanted = Integer.parseInt(layout.substring(1).trim());
                return Math.max(GATE_HALF + 2, Math.min(c.w - GATE_HALF - 3, wanted));
            } catch (NumberFormatException e) {
                // не число — как без раскладки
            }
        }
        return c.w / 2;
    }

    /** Ряд мест глубиной STALL_D от z0: белые линии между местами, продольный проезд от въезда не размечается. */
    private static void stalls(ComplexSite c, int z0, int gate0, int gate1) {
        for (int x = 1; x < c.w - 1; x += STALL_W) {
            if (x >= gate0 - 1 && x <= gate1 + 1) {
                continue;
            }
            for (int z = z0; z < z0 + STALL_D && z < c.d - 1; z++) {
                lit(c, x, c.f, z, MARKING);
            }
        }
    }

    // ---------------------------------------------------------------- двухъярусная парковка

    private static final int RAMP = RoomTemplates.intern("minecraft:smooth_stone");
    private static final int RAMP_SLAB = RoomTemplates.intern("minecraft:smooth_stone_slab[type=bottom,waterlogged=false]");
    private static final int PILLAR = RoomTemplates.intern("minecraft:polished_andesite");
    private static final int CEILING_LIGHT = RoomTemplates.intern("minecraft:sea_lantern");
    /** Высота второго яруса: настил на 4 блока выше земли, под ним три блока проезда. */
    private static final int DECK_H = 4;
    /** Пандус: 4 блока в ширину, подъём на полблока за блок. */
    private static final int RAMP_W = 4;
    /** Площадка у южного края во всю ширину: с неё въезжают и на нижний ярус, и на пандус. */
    private static final int APRON = 5;

    /**
     * Двухъярусная парковка: внизу асфальт с местами вдоль северного края (и второй ряд, если хватает глубины), над ним
     * настил на столбах со светильниками; на настиле — свои места, ограждение из прутьев и фонари по углам. У южного края
     * во всю ширину — площадка въезда: с неё прямо — на нижний ярус, направо — на пандус вдоль восточного края, который
     * поднимается на север к настилу.
     */
    static void parkingDeck(ComplexSite c) {
        int w = c.w, d = c.d, f = c.f;
        int top = f + DECK_H;
        int rampX0 = w - 1 - RAMP_W, rampX1 = w - 2;
        int ramp = 2 * DECK_H;
        int deckZ1 = d - 1 - APRON - ramp; // южный край настила: к нему примыкает верх пандуса, под пандусом — площадка въезда
        Box lot = new Box(0, w - 1, 0, d - 1);
        c.ground(lot, Role.FLOOR);
        for (int x = 0; x < w; x++) {
            for (int z = 0; z < d; z++) {
                lit(c, x, f, z, lot.edge(x, z) ? CURB : ASPHALT);
                for (int y = f + 3; y < top; y++) {
                    c.g.put(x, y, z, Role.AIR);
                }
            }
        }
        // настил второго яруса со светильниками в шаге 6 (светят и вниз, и на площадку)
        for (int x = 0; x < w; x++) {
            for (int z = 0; z <= deckZ1; z++) {
                lit(c, x, top, z, x % 6 == 3 && z % 6 == 3 && x < rampX0 - 1 ? CEILING_LIGHT : ASPHALT);
                c.g.put(x, top + 1, z, Role.AIR);
                c.g.put(x, top + 2, z, Role.AIR);
            }
        }
        // столбы: по краям настила через 6 блоков, внутри — ряд у мест, если настил глубокий
        for (int x = 0; x < w; x++) {
            for (int z = 0; z <= deckZ1; z++) {
                boolean edgeX = x == 0 || x == w - 1, edgeZ = z == 0 || z == deckZ1;
                boolean perimeter = edgeX && (z % 6 == 0 || z == deckZ1) || edgeZ && (x % 6 == 0 || x == w - 1);
                boolean inner = z == STALL_D + 1 && deckZ1 >= 2 * STALL_D + 2 && x % 6 == 1 && x < rampX0 - 1;
                if (perimeter || inner) {
                    for (int y = f + 1; y < top; y++) {
                        lit(c, x, y, z, PILLAR);
                    }
                }
            }
        }
        // места внизу: северный ряд и второй ряд за проездом, если глубины хватает
        deckStalls(c, f, 1, rampX0);
        if (deckZ1 - 1 - (1 + STALL_D + AISLE) + 1 >= STALL_D) {
            deckStalls(c, f, 1 + STALL_D + AISLE, rampX0);
        }
        // места наверху: у северного края и у южного (за проездом от пандуса)
        deckStalls(c, top, 1, rampX0);
        if (deckZ1 - STALL_D >= 1 + STALL_D + AISLE) {
            deckStalls(c, top, deckZ1 - STALL_D, rampX0);
        }
        // пандус: от площадки въезда на север, ступень — полблока, по бокам — бортики с прутьями
        for (int i = 1; i <= ramp; i++) {
            int z = deckZ1 + 1 + ramp - i;
            int full = i / 2;
            for (int x = rampX0 - 1; x <= rampX1 + 1; x++) {
                boolean side = x == rampX0 - 1 || x == rampX1 + 1;
                for (int y = f + 1; y <= f + full; y++) {
                    lit(c, x, y, z, RAMP);
                }
                int surface = f + full; // верх полных блоков
                if (i % 2 == 1) {
                    lit(c, x, f + full + 1, z, side ? RAMP : RAMP_SLAB);
                    surface = f + full + 1;
                }
                if (side) {
                    lit(c, x, surface + 1, z, COURT_FENCE);
                }
            }
        }
        // ограждение настила, кроме выезда с пандуса; фонари по углам
        Box deck = new Box(0, w - 1, 0, deckZ1);
        for (int x = 0; x < w; x++) {
            for (int z = 0; z <= deckZ1; z++) {
                boolean landing = z == deckZ1 && x >= rampX0 && x <= rampX1;
                if (deck.edge(x, z) && !landing && !deck.corner(x, z)) {
                    lit(c, x, top + 1, z, COURT_FENCE);
                }
            }
        }
        for (int[] q : new int[][] {{0, 0}, {w - 1, 0}, {0, deckZ1}, {w - 1, deckZ1}}) {
            for (int y = top + 1; y < top + 5; y++) {
                c.g.put(q[0], y, q[1], Role.WALL_POST);
            }
            c.g.put(q[0], top + 5, q[1], Role.LAMP);
        }
        // фонари по углам площадки въезда
        c.lamp(0, d - 1, 5);
        c.lamp(w - 1, d - 1, 5);
        c.entranceX = w / 2;
        c.entranceZ = d;
    }

    /** Ряд мест глубиной STALL_D от z0 на уровне y: белые линии через 3 блока, до полосы пандуса. */
    private static void deckStalls(ComplexSite c, int y, int z0, int rampX0) {
        for (int x = 1; x < rampX0 - 1; x += STALL_W) {
            for (int z = z0; z < z0 + STALL_D; z++) {
                lit(c, x, y, z, MARKING);
            }
        }
    }

    // ---------------------------------------------------------------- площадки двора отдельно

    /** Газон участка и дорожка в блок вдоль края с выходом к южной стороне посередине. */
    private static void lawnWithPath(ComplexSite c) {
        Box lot = new Box(0, c.w - 1, 0, c.d - 1);
        c.ground(lot, Role.YARD_GRASS);
        int mx = c.w / 2;
        for (int x = 0; x < c.w; x++) {
            for (int z = 0; z < c.d; z++) {
                boolean ring = (x == 1 || x == c.w - 2) && z >= 1 && z <= c.d - 2 || (z == 1 || z == c.d - 2) && x >= 1 && x <= c.w - 2;
                if (ring || x == mx && z == c.d - 1) {
                    c.g.put(x, c.f, z, Role.PATH);
                }
            }
        }
        c.entranceX = mx;
        c.entranceZ = c.d;
    }

    /** Лавочки на южной дорожке лицом к площадке и фонари на углах дорожки. */
    private static void benchesAndLamps(ComplexSite c) {
        int z = c.d - 2;
        c.bench(2, z, Facing.SOUTH, Facing.EAST, 2);
        if (c.w - 4 > c.w / 2 + 1) {
            c.bench(c.w - 4, z, Facing.SOUTH, Facing.EAST, 2);
        }
        c.lamp(1, 1, 4);
        c.lamp(c.w - 2, 1, 4);
        c.lamp(1, c.d - 2, 4);
        c.lamp(c.w - 2, c.d - 2, 4);
    }

    /** Детская площадка: дорожка вокруг, посередине песочница, горка и качели, у дорожки лавочки и фонари. */
    static void playgroundLot(ComplexSite c) {
        lawnWithPath(c);
        playground(c, new Box(2, c.w - 3, 2, c.d - 3));
        benchesAndLamps(c);
    }

    /** Спортплощадка: поле с разметкой и воротами в ограде, вокруг дорожка, лавочки для зрителей и фонари. */
    static void sportsGround(ComplexSite c) {
        lawnWithPath(c);
        court(c, new Box(2, c.w - 3, 2, c.d - 3));
        benchesAndLamps(c);
    }

    /** Сквер: дорожка вокруг и крест дорожек, сады по четвертям, посередине — фонтан (на большом участке) или клумба. */
    static void square(ComplexSite c) {
        lawnWithPath(c);
        int mx = c.w / 2, mz = c.d / 2;
        for (int x = 1; x < c.w - 1; x++) {
            c.g.put(x, c.f, mz, Role.PATH);
        }
        for (int z = 1; z < c.d; z++) {
            c.g.put(mx, c.f, z, Role.PATH);
        }
        garden(c, new Box(2, mx - 1, 2, mz - 1));
        garden(c, new Box(mx + 1, c.w - 3, 2, mz - 1));
        garden(c, new Box(2, mx - 1, mz + 1, c.d - 3));
        garden(c, new Box(mx + 1, c.w - 3, mz + 1, c.d - 3));
        if (c.w >= 15 && c.d >= 15) {
            c.fountainOpen(mx, mz, 2);
        } else {
            c.flowers(new Box(mx, mx, mz, mz));
        }
        c.lamp(1, 1, 4);
        c.lamp(c.w - 2, c.d - 2, 4);
    }

    // ---------------------------------------------------------------- благоустройство участка квартала

    private static final int GREEN = 0, PAVED = 1, HOUSE = 2, KEEP = 3;

    /**
     * Благоустройство участка: дома стоят на площадках из плитки тротуара (отмостка вокруг каждого, полоса вдоль улиц,
     * дорожки к середине участка), остальное — зелёные островки: газон, деревья, клумбы, лавочки у дорожек.
     * Раскладка (spec.layout()): «P5» — покрытие тротуара (образец игрока), «H.x0.z0.x1.z1» — дом, «M.…» — середина участка
     * (её ставит своя постройка), «C.…» — не трогать (тротуары перекрёстков, подъезд). Координаты — от угла участка.
     * Строится раньше домов: плитка под домом уходит под их фундамент.
     */
    static void yard(ComplexSite c) {
        int w = c.w, d = c.d;
        int[][] kind = new int[w][d];
        int paving = 0;
        List<int[]> houses = new ArrayList<>();
        List<int[]> middles = new ArrayList<>();
        for (String token : c.s.layout().split("_")) {
            String[] f = token.split("\\.");
            if (f[0].startsWith("P") && f[0].length() > 1) {
                paving = parse(f[0].substring(1), 0);
                continue;
            }
            if (f.length != 5) {
                continue;
            }
            int[] r = {parse(f[1], 0), parse(f[2], 0), parse(f[3], -1), parse(f[4], -1)};
            int mark = f[0].equals("H") ? HOUSE : KEEP;
            for (int x = Math.max(0, r[0]); x <= Math.min(w - 1, r[2]); x++) {
                for (int z = Math.max(0, r[1]); z <= Math.min(d - 1, r[3]); z++) {
                    kind[x][z] = mark;
                }
            }
            if (f[0].equals("H")) {
                houses.add(r);
            } else if (f[0].equals("M")) {
                middles.add(r);
            }
        }
        // плитка: полоса вдоль улиц, отмостка в блок вокруг домов и середины, дорожки от середины к улицам
        for (int x = 0; x < w; x++) {
            for (int z = 0; z < d; z++) {
                if (kind[x][z] != GREEN) {
                    continue;
                }
                boolean street = x < 3 || z < 3 || x >= w - 3 || z >= d - 3;
                if (street || near(houses, x, z, 1) || near(middles, x, z, 1)) {
                    kind[x][z] = PAVED;
                }
            }
        }
        for (int[] m : middles) {
            int mx = (m[0] + m[2]) / 2, mz = (m[1] + m[3]) / 2;
            for (int x = 0; x < w; x++) {
                for (int dz = -1; dz <= 1; dz++) {
                    pave(kind, x, mz + dz);
                }
            }
            for (int z = 0; z < d; z++) {
                for (int dx = -1; dx <= 1; dx++) {
                    pave(kind, mx + dx, z);
                }
            }
        }
        // зелень не квадратами: край газона местами «съедает» плитка, в больших газонах — круглые площадки с фонарём
        int[][] before = new int[w][];
        for (int x = 0; x < w; x++) {
            before[x] = kind[x].clone();
        }
        for (int x = 0; x < w; x++) {
            for (int z = 0; z < d; z++) {
                if (before[x][z] == GREEN && pavedAround(before, x, z) > 0 && c.rnd.nextInt(100) < 35) {
                    kind[x][z] = PAVED;
                }
            }
        }
        for (int x = 0; x < w; x++) {
            for (int z = 0; z < d; z++) {
                if (kind[x][z] == GREEN && pavedAround(kind, x, z) >= 3) {
                    kind[x][z] = PAVED; // одинокие клетки газона среди плитки
                }
            }
        }
        List<int[]> plazas = new ArrayList<>();
        for (int x = 3; x < w - 3; x++) {
            for (int z = 3; z < d - 3; z++) {
                if (green(kind, x, z, 4) && c.rnd.nextInt(40) == 0) {
                    for (int dx = -2; dx <= 2; dx++) {
                        for (int dz = -2; dz <= 2; dz++) {
                            if (dx * dx + dz * dz <= 5) {
                                kind[x + dx][z + dz] = PAVED;
                            }
                        }
                    }
                    plazas.add(new int[] {x, z});
                }
            }
        }
        String[][] tile = InfraSamples.paving(paving);
        int border = RoomTemplates.intern(darkPaving(tile) ? LIGHT_BORDER : DARK_BORDER);
        for (int x = 0; x < w; x++) {
            for (int z = 0; z < d; z++) {
                switch (kind[x][z]) {
                    case PAVED, HOUSE -> {
                        lit(c, x, c.f, z, tile == null ? CURB
                                : RoomTemplates.intern(tile[Math.floorMod(z, tile.length)][Math.floorMod(x, tile[0].length)]));
                        if (kind[x][z] == PAVED) {
                            // бортик вокруг газона: нижний полублок, контрастный к плитке
                            if (touches(kind, x, z, GREEN)) {
                                lit(c, x, c.f + 1, z, border);
                            } else {
                                c.g.put(x, c.f + 1, z, Role.AIR);
                            }
                            c.g.put(x, c.f + 2, z, Role.AIR);
                        }
                    }
                    case GREEN -> {
                        c.g.put(x, c.f, z, Role.YARD_GRASS);
                        c.g.put(x, c.f + 1, z, Role.AIR);
                        c.g.put(x, c.f + 2, z, Role.AIR);
                    }
                    default -> { }
                }
            }
        }
        for (int[] q : plazas) {
            c.lamp(q[0], q[1], 4);
        }
        // зелень: деревья (в узких полосах — поменьше), клумбы, лавочки у плитки
        for (int x = 0; x < w; x++) {
            for (int z = 0; z < d; z++) {
                if (kind[x][z] != GREEN) {
                    continue;
                }
                if (x % 5 == 2 && z % 5 == 2 && green(kind, x, z, 1)) {
                    c.tree(x, z, green(kind, x, z, 2) ? 10 : 7, green(kind, x, z, 2) ? 2 : 1);
                } else if (x % 5 == 0 && z % 5 == 4 && green(kind, x, z, 1) && x + 1 < w && z + 1 < d && kind[x + 1][z + 1] == GREEN) {
                    c.flowers(new Box(x, x + 1, z, z + 1));
                } else if (x % 9 == 5 && z + 1 < d && kind[x][z + 1] == PAVED && x + 1 < w && kind[x + 1][z] == GREEN
                        && z > 0 && kind[x][z - 1] == GREEN) {
                    c.bench(x, z, Facing.NORTH, Facing.EAST, 2);
                }
            }
        }
        // кусты и цветы по остальному газону
        for (int x = 0; x < w; x++) {
            for (int z = 0; z < d; z++) {
                if (kind[x][z] == GREEN) {
                    bushOrFlower(c, x, z);
                }
            }
        }
        c.entranceX = w / 2;
        c.entranceZ = d;
    }

    private static final int ASPHALT_SLAB = RoomTemplates.intern("minecraft:black_concrete_slab[type=bottom,waterlogged=false]");

    /**
     * Въезд во двор: участок w×d, въезд в середину — с севера (z = 0), дорога — за южным краем. Последние W рядов лежат на
     * тротуаре: там зебра поперёк въезда (пешеходы идут вдоль улицы), самый южный ряд — пандус из полублока к проезжей части.
     * Посередине въезда — белый пунктир.
     */
    static void driveway(ComplexSite c) {
        int walk = 3;
        for (String token : c.s.layout().split("_")) {
            if (token.startsWith("W") && token.length() > 1) {
                walk = Math.max(0, parse(token.substring(1), 3));
            }
        }
        int mx = c.w / 2;
        for (int x = 0; x < c.w; x++) {
            for (int z = 0; z < c.d; z++) {
                boolean ramp = walk > 0 && z == c.d - 1;
                boolean zebra = !ramp && z >= c.d - walk;
                int state = ramp ? ASPHALT_SLAB
                        : zebra ? ((x - mx) % 2 == 0 ? MARKING : ASPHALT)
                        : x == mx && z % 4 < 2 ? MARKING : ASPHALT;
                lit(c, x, c.f, z, state);
                c.g.put(x, c.f + 1, z, Role.AIR);
                c.g.put(x, c.f + 2, z, Role.AIR);
            }
        }
        c.entranceX = mx;
        c.entranceZ = c.d;
    }

    private static final String LIGHT_BORDER = "minecraft:smooth_quartz_slab[type=bottom,waterlogged=false]";
    private static final String DARK_BORDER = "minecraft:polished_blackstone_slab[type=bottom,waterlogged=false]";

    /** Тёмная плитка (по первому блоку образца): к ней — светлый бортик, к светлой — тёмный. */
    private static boolean darkPaving(String[][] tile) {
        if (tile == null || tile.length == 0 || tile[0].length == 0) {
            return false;
        }
        String b = tile[0][0];
        for (String dark : new String[] {"black", "dark", "deepslate", "blackstone", "basalt", "gray", "prismarine", "mud", "tuff",
                "brown", "obsidian", "nether", "green", "blue", "cyan", "purple"}) {
            if (b.contains(dark) && !b.contains("light_gray")) {
                return true;
            }
        }
        return false;
    }

    /** Сколько из четырёх соседей клетки — плитка. */
    private static int pavedAround(int[][] kind, int x, int z) {
        int n = 0;
        for (int[] q : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            int a = x + q[0], b = z + q[1];
            if (a >= 0 && b >= 0 && a < kind.length && b < kind[0].length && kind[a][b] == PAVED) {
                n++;
            }
        }
        return n;
    }

    /** Есть ли среди восьми соседей клетки клетка вида what. */
    private static boolean touches(int[][] kind, int x, int z, int what) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                int a = x + dx, b = z + dz;
                if ((dx != 0 || dz != 0) && a >= 0 && b >= 0 && a < kind.length && b < kind[0].length && kind[a][b] == what) {
                    return true;
                }
            }
        }
        return false;
    }

    private static int parse(String s, int fallback) {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static boolean near(List<int[]> rects, int x, int z, int r) {
        for (int[] q : rects) {
            if (x >= q[0] - r && x <= q[2] + r && z >= q[1] - r && z <= q[3] + r) {
                return true;
            }
        }
        return false;
    }

    private static void pave(int[][] kind, int x, int z) {
        if (x >= 0 && z >= 0 && x < kind.length && z < kind[0].length && kind[x][z] == GREEN) {
            kind[x][z] = PAVED;
        }
    }

    /** Вокруг клетки (x, z) в радиусе r — только газон. */
    private static boolean green(int[][] kind, int x, int z, int r) {
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                int a = x + dx, b = z + dz;
                if (a < 0 || b < 0 || a >= kind.length || b >= kind[0].length || kind[a][b] != GREEN) {
                    return false;
                }
            }
        }
        return true;
    }

    // ---------------------------------------------------------------- двор

    /**
     * Двор: газон, дорожка вдоль края и крест дорожек к середине, детская площадка (песочница, горка, качели) и
     * спортплощадка в ограде из прутьев, лавочки с урнами, деревья и клумбы, фонари у дорожек.
     */
    static void courtyard(ComplexSite c) {
        Box lot = new Box(0, c.w - 1, 0, c.d - 1);
        c.ground(lot, Role.YARD_GRASS);
        int mx = c.w / 2, mz = c.d / 2;
        for (int x = 0; x < c.w; x++) {
            for (int z = 0; z < c.d; z++) {
                boolean ring = (x == 1 || x == 2 || x == c.w - 2 || x == c.w - 3) && z >= 1 && z <= c.d - 2
                        || (z == 1 || z == 2 || z == c.d - 2 || z == c.d - 3) && x >= 1 && x <= c.w - 2;
                boolean cross = (x == mx || x == mx - 1) || (z == mz || z == mz - 1);
                if (ring || cross) {
                    c.g.put(x, c.f, z, Role.PATH);
                }
            }
        }
        Box nw = new Box(4, mx - 3, 4, mz - 3);
        Box ne = new Box(mx + 2, c.w - 5, 4, mz - 3);
        Box sw = new Box(4, mx - 3, mz + 2, c.d - 5);
        Box se = new Box(mx + 2, c.w - 5, mz + 2, c.d - 5);
        playground(c, nw);
        if (ne.width() >= 9 && ne.depth() >= 7) {
            court(c, ne);
        } else {
            garden(c, ne);
        }
        garden(c, sw);
        garden(c, se);
        // лавочки у креста дорожек, фонари на перекрестье и у входов
        for (int[] b : new int[][] {{mx - 3, mz + 1}, {mx + 2, mz - 2}}) {
            if (lot.contains(b[0], b[1])) {
                c.bench(b[0], b[1], b[1] > mz ? Facing.SOUTH : Facing.NORTH, Facing.EAST, 2);
            }
        }
        c.lamp(mx + 1, mz + 1, 4);
        c.lamp(mx - 2, mz - 2, 4);
        c.lamp(3, 3, 4);
        c.lamp(c.w - 4, c.d - 4, 4);
        c.entranceX = mx;
        c.entranceZ = c.d;
    }

    /**
     * Детская площадка на песке: песочница в бортике в северо-западном углу, у восточного края — горка (лесенка с севера,
     * площадка на столбе, спуск из ступеней на юг), у южного края — качели: два столба, перекладина, сиденья на цепях.
     * Снаряды друг друга не задевают: горка занимает столбец, качели встают западнее него.
     */
    private static void playground(ComplexSite c, Box b) {
        if (b.width() < 5 || b.depth() < 5) {
            garden(c, b);
            return;
        }
        for (int x = b.x0(); x <= b.x1(); x++) {
            for (int z = b.z0(); z <= b.z1(); z++) {
                lit(c, x, c.f, z, SAND);
            }
        }
        // песочница 3×3 в углу
        for (int x = b.x0(); x <= b.x0() + 2; x++) {
            for (int z = b.z0(); z <= b.z0() + 2; z++) {
                if (x != b.x0() + 1 || z != b.z0() + 1) {
                    lit(c, x, c.f + 1, z, SANDBOX);
                }
            }
        }
        // горка: лесенка на северной стороне столба до площадки, спуск ступенями на юг до полублока у земли
        int gx = b.x1() - 1, gz = b.z0();
        c.g.put(gx, c.f + 1, gz, Role.LADDER, Facing.NORTH, Variant.NONE, 0);
        c.g.put(gx, c.f + 2, gz, Role.LADDER, Facing.NORTH, Variant.NONE, 0);
        c.g.put(gx, c.f + 3, gz, Role.LADDER, Facing.NORTH, Variant.NONE, 0);
        lit(c, gx, c.f + 1, gz + 1, SLIDE_POST);
        lit(c, gx, c.f + 2, gz + 1, SLIDE_POST);
        lit(c, gx, c.f + 3, gz + 1, SLIDE_TOP);
        lit(c, gx, c.f + 3, gz + 2, SLIDE_STEP);
        lit(c, gx, c.f + 2, gz + 3, SLIDE_STEP);
        lit(c, gx, c.f + 1, gz + 4, SLIDE_END);
        // качели западнее горки: столбы, перекладина, на ней цепи с сиденьями
        int sz = b.z1() - 1;
        int sx0 = b.x0(), sx1 = Math.min(b.x0() + 4, gx - 2);
        if (sx1 - sx0 >= 2 && sz > b.z0() + 3) {
            for (int y = c.f + 1; y <= c.f + 3; y++) {
                lit(c, sx0, y, sz, POST);
                lit(c, sx1, y, sz, POST);
            }
            for (int x = sx0; x <= sx1; x++) {
                lit(c, x, c.f + 4, sz, BEAM);
            }
            for (int x = sx0 + 1; x < sx1; x += 2) {
                lit(c, x, c.f + 3, sz, CHAIN);
                lit(c, x, c.f + 2, sz, CHAIN);
                lit(c, x, c.f + 1, sz, SEAT);
            }
        }
    }

    /** Спортплощадка: зелёное покрытие, белая разметка по краю и посередине, ворота у коротких сторон, ограда из прутьев. */
    private static void court(ComplexSite c, Box b) {
        int midX = b.cx();
        for (int x = b.x0(); x <= b.x1(); x++) {
            for (int z = b.z0(); z <= b.z1(); z++) {
                boolean line = x == b.x0() + 1 || x == b.x1() - 1 || z == b.z0() + 1 || z == b.z1() - 1 || x == midX;
                lit(c, x, c.f, z, line && !b.edge(x, z) ? MARKING : COURT);
                if (b.edge(x, z) && !(z == b.z1() && Math.abs(x - midX) <= 1)) {
                    lit(c, x, c.f + 1, z, COURT_FENCE);
                    lit(c, x, c.f + 2, z, COURT_FENCE);
                }
            }
        }
        // ворота: столбики у коротких сторон
        int cz = b.cz();
        for (int x : new int[] {b.x0() + 1, b.x1() - 1}) {
            lit(c, x, c.f + 1, cz - 1, GOAL);
            lit(c, x, c.f + 1, cz + 1, GOAL);
            lit(c, x, c.f + 2, cz - 1, GOAL);
            lit(c, x, c.f + 2, cz, GOAL);
            lit(c, x, c.f + 2, cz + 1, GOAL);
        }
    }

    /**
     * Сад: деревья по сетке через 5 блоков, клумба посередине, лавочка с урной у края, по газону — кусты (местами в два
     * блока) и россыпь цветов, чтобы лужайка не пустовала.
     */
    private static void garden(ComplexSite c, Box b) {
        if (b.width() < 3 || b.depth() < 3) {
            return;
        }
        if (b.width() < 7 || b.depth() < 7) {
            c.tree(b.cx(), b.cz(), 7, 2);
            scatter(c, b);
            return;
        }
        for (int x = b.x0() + 1; x <= b.x1() - 1; x += 5) {
            for (int z = b.z0() + 1; z <= b.z1() - 1; z += 5) {
                if (Math.abs(x - b.cx()) > 2 || Math.abs(z - b.cz()) > 2) {
                    c.tree(x, z, 9, 2);
                }
            }
        }
        c.flowers(new Box(b.cx() - 1, b.cx() + 1, b.cz() - 1, b.cz() + 1));
        c.bench(b.x0() + 1, b.z1(), Facing.SOUTH, Facing.EAST, 2);
        c.g.put(b.x0() + 3, c.f + 1, b.z1(), Role.TRASH_BIN);
        scatter(c, b);
    }

    /** Кусты и отдельные цветы по свободному газону прямоугольника (поверх уже поставленного не ложатся). */
    private static void scatter(ComplexSite c, Box b) {
        for (int x = b.x0(); x <= b.x1(); x++) {
            for (int z = b.z0(); z <= b.z1(); z++) {
                bushOrFlower(c, x, z);
            }
        }
    }

    /** На клетке газона наугад куст (иногда в два блока), цветок или ничего. */
    private static void bushOrFlower(ComplexSite c, int x, int z) {
        int r = c.rnd.nextInt(100);
        if (r < 9) {
            c.g.putIfFree(x, c.f + 1, z, Role.YARD_LEAVES, Facing.NORTH, Variant.NONE, 0);
            if (r < 3) {
                c.g.putIfFree(x, c.f + 2, z, Role.YARD_LEAVES, Facing.NORTH, Variant.NONE, 0);
            }
        } else if (r < 24) {
            c.g.putIfFree(x, c.f + 1, z, Role.PLANT, Facing.NORTH, Variant.NONE, 0);
        }
    }
}
