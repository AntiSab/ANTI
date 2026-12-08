package dev.anti.architecture;

import dev.anti.config.BuildingSpec;
import dev.anti.config.BuildingType;
import dev.anti.config.InfraOptions;
import dev.anti.config.InfraOptions.Center;
import dev.anti.config.InfraOptions.End;
import dev.anti.config.Variability;
import dev.anti.core.BlockOp;
import dev.anti.core.BuildingPlan;
import dev.anti.core.EntityOp;
import dev.anti.core.Facing;
import dev.anti.core.Pos;
import dev.anti.core.Role;
import dev.anti.core.Variant;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.SplittableRandom;

/**
 * Инфраструктура: дорога по образцам игрока. Поперёк (ось x) идут левый тротуар, полосы одного направления (по 3 блока,
 * между соседними белая пунктирная разметка), разделитель встречных потоков, полосы обратного направления и правый тротуар
 * (у односторонней дороги — только полосы одного направления); вдоль (ось z) дорога растёт шагом в 3 блока. Тротуар приподнят
 * на блок над проезжей частью; у проезжей части (по краю тротуара) — ограда, в бордюре — ливнёвки, за оградой — фонари
 * (низкие через 15 блоков, высокая мачта через 31). Проезжая часть лежит на уровне земли. Покрытия, разметка, фонари,
 * светофоры и знаки — точные блоки образцов (чёрный, жёлтый и белый бетон не красятся палитрой).
 *
 * <p>На дальнем конце (север, z меньше нуля) может быть перекрёсток: поперечная дорога той же раскладки с рукавами по
 * {@link InfraOptions#ARM} блоков, зебры, стоп-линии на въездах, светофоры и знаки; у кругового перекрёстка — широкое кольцо в
 * две полосы вокруг островка с деревом. Координаты методов — относительно основной дороги: x от левого края, z от дальнего
 * края самой дороги, перекрёсток при z &lt; 0. Движение правостороннее: по правой половине дороги к перекрёстку (на север).
 */
public final class InfrastructureStrategy implements BuildingStrategy {
    private static final int MARGIN = 4;

    private static final int BLACK = RoomTemplates.intern("minecraft:black_concrete");
    private static final int YELLOW = RoomTemplates.intern("minecraft:yellow_concrete");
    private static final int WHITE = RoomTemplates.intern("minecraft:white_concrete");
    private static final int BLUE = RoomTemplates.intern("minecraft:blue_concrete");
    private static final int STONE = RoomTemplates.intern("minecraft:smooth_stone");
    private static final int SAND = RoomTemplates.intern("minecraft:sand");
    private static final int HEDGE = RoomTemplates.intern("minecraft:flowering_azalea_leaves[distance=7,persistent=true,waterlogged=false]");
    private static final int PAD = RoomTemplates.intern("minecraft:stone_bricks");
    // основа и газон — точные блоки: обычные палитры на дорогу не действуют
    private static final int DIRT = RoomTemplates.intern("minecraft:dirt");
    private static final int GRASS = RoomTemplates.intern("minecraft:grass_block[snowy=false]");
    private static final int PATH_BLOCK = RoomTemplates.intern("minecraft:dirt_path");
    private static final int LOG = RoomTemplates.intern("minecraft:oak_log[axis=y]");
    private static final int POST_WALL = RoomTemplates.intern("minecraft:blackstone_wall[east=none,north=none,south=none,up=true,waterlogged=false,west=none]");
    private static final int POST_FENCE = RoomTemplates.intern("minecraft:dark_oak_fence[east=false,north=false,south=false,waterlogged=false,west=false]");

    /** Виды клеток поперёк проезжей части; разделитель — CENTER + номер столбца. */
    private static final int LANE = 0, SEP = 1, CENTER = 2;

    @Override
    public BuildingType type() {
        return BuildingType.INFRASTRUCTURE;
    }

    @Override
    public BuildingPlan plan(BuildingSpec spec) {
        if (spec.type() != BuildingType.INFRASTRUCTURE) {
            throw new IllegalArgumentException("Не тот тип здания: " + spec.type());
        }
        BuildingSpec s = CheckedSpec.require(spec);
        return new Road(s).build();
    }

    /** Доля занятой полосы у дороги с машинами, процентов: на коротком отрезке квартала всё же несколько машин. */
    private static final int TRAFFIC_DENSITY = 65;

    /** Одна дорога: сетка плана и приёмы построения. */
    private static final class Road {
        final BuildingSpec s;
        final InfraOptions o;
        final PlanGrid g;
        final int w, len, f;
        /** Сдвиг основной дороги в плане: рукава перекрёстка слева и перекрёсток спереди. */
        final int xo, zo, armL, armR;
        final SplittableRandom rnd;
        /** Вид каждого столбца проезжей части. */
        final int[] kinds;
        /** z фонарей и клетки у бордюра, где нет ограды: переходы и въезды перекрёстка должны оставаться проходимыми. */
        final Set<Integer> noFenceZ = new java.util.HashSet<>();
        final List<Integer> lampZ = new ArrayList<>();
        /** Остановки: z середины и полуширина вдоль дороги. */
        final List<int[]> stopZones = new ArrayList<>();

        Road(BuildingSpec s) {
            this.s = s;
            o = s.infra();
            w = s.width();
            len = s.depth();
            f = s.foundationDepth();
            End e = o.effectiveEnd();
            armL = o.armLeftLength();
            armR = o.armRightLength();
            xo = armL;
            zo = o.junctionDepth();
            g = new PlanGrid(w + armL + armR, len + zo, MARGIN);
            long seed = s.variability() == Variability.STRICT ? 0 : s.seed();
            rnd = new SplittableRandom(seed * 0x9E3779B97F4A7C15L + 0x1F83D9ABFB41BD6BL);
            kinds = new int[o.roadWidth()];
            int x = 0;
            for (int side = 0; side < (o.oneWay() ? 1 : 2); side++) {
                for (int lane = 0; lane < o.lanes(); lane++) {
                    for (int dx = 0; dx < InfraOptions.LANE; dx++) {
                        kinds[x++] = LANE;
                    }
                    if (lane < o.lanes() - 1) {
                        kinds[x++] = SEP;
                    }
                }
                if (side == 0 && !o.oneWay()) {
                    for (int dx = 0; dx < o.center().width; dx++) {
                        kinds[x++] = CENTER + dx;
                    }
                }
            }
        }

        BuildingPlan build() {
            int paving = o.paving() > 0 ? o.paving() : 1 + rnd.nextInt(InfraSamples.pavingCount());
            for (int x = 0; x < w; x++) {
                column(x, paving);
            }
            if (o.center() == Center.TREES && !o.oneWay()) {
                avenue();
            }
            if (o.arrows()) {
                arrows();
            }
            if (zo > 0) {
                junction(paving);
            }
            if (o.drains()) {
                drains(paving);
            }
            if (o.crosswalks()) {
                crosswalks();
            }
            if (o.bus()) {
                busLane();
                stops();
            }
            if (o.traffic()) {
                traffic();
            }
            fence();
            if (o.lamps()) {
                lamps();
            }
            if (zo > 0) {
                fixtures();
            }
            List<BlockOp> ops = g.sortedOps();
            Pos entrance = new Pos(g.margin + xo + w / 2, f + 1, g.margin + len + zo);
            return new BuildingPlan(g.sizeX, g.maxY() + 1, g.sizeZ, List.copyOf(ops), entrance, Facing.SOUTH, g.margin, g.entities, false);
        }

        // ------------------------------------------------------------ клетки

        void block(int x, int y, int z, int key) {
            g.put(x + xo, y, z + zo, Role.FURNITURE, Facing.NORTH, Variant.NONE, key);
        }

        boolean free(int x, int y, int z) {
            return g.free(x + xo, y, z + zo);
        }

        /** Пунктир «цвет·асфальт·цвет» по три блока: на двух клетках цвет, на третьей асфальт. */
        static boolean dash(int along) {
            return Math.floorMod(along, 3) != 1;
        }

        /** Столбец основной дороги: проезжая часть или тротуар по всей длине. */
        void column(int x, int paving) {
            int road = x - o.walkLeft();
            boolean walk = road < 0 || road >= o.roadWidth();
            for (int z = 0; z < len; z++) {
                if (walk) {
                    walkCell(x, z, paving);
                } else if (o.bus() && kinds[road] == SEP && (road == o.roadWidth() - InfraOptions.LANE - 1 || o.busLeft() && road == InfraOptions.LANE)) {
                    block(x, f, z, WHITE); // слева от автобусной полосы линия сплошная
                } else {
                    roadCell(x, z, kinds[road], z, true);
                }
            }
        }

        void walkCell(int x, int z, int paving) {
            String[][] tile = InfraSamples.paving(paving);
            String state = tile == null ? "minecraft:stone_bricks" : tile[Math.floorMod(x, 3)][Math.floorMod(z, 5)];
            block(x, f, z, DIRT);
            block(x, f + 1, z, RoomTemplates.intern(state));
        }

        /** Клетка проезжей части: along — координата вдоль дороги для пунктира, alongZ — идёт ли дорога по оси z. */
        void roadCell(int x, int z, int kind, int along, boolean alongZ) {
            switch (kind) {
                case LANE -> block(x, f, z, BLACK);
                case SEP -> block(x, f, z, o.laneLine() == InfraOptions.LaneLine.SOLID || dash(along) ? WHITE : BLACK);
                default -> centerCell(x, z, kind - CENTER, along, alongZ);
            }
        }

        void centerCell(int x, int z, int dx, int along, boolean alongZ) {
            switch (o.center()) {
                case SOLID_YELLOW -> block(x, f, z, YELLOW);
                case DASHED_YELLOW -> block(x, f, z, dash(along) ? YELLOW : BLACK);
                case SOLID_WHITE -> block(x, f, z, WHITE);
                case DASHED_WHITE -> block(x, f, z, dash(along) ? WHITE : BLACK);
                case DOUBLE_YELLOW -> block(x, f, z, dx == 1 ? BLACK : YELLOW);
                case SOLID_DASHED_YELLOW -> block(x, f, z, dx == 1 ? BLACK : dx == 0 || dash(along) ? YELLOW : BLACK);
                case SOLID_DASHED_WHITE -> block(x, f, z, dx == 1 ? BLACK : dx == 0 || dash(along) ? WHITE : BLACK);
                case GRASS, TREES -> block(x, f, z, GRASS);
                case GRASS_BARS -> {
                    block(x, f, z, GRASS);
                    bars(x, f + 1, z, alongZ);
                }
                case HEDGE -> {
                    block(x, f, z, GRASS);
                    block(x, f + 1, z, HEDGE);
                }
                case STONE -> block(x, f, z, STONE);
                case STONE_BARS -> {
                    block(x, f, z, STONE);
                    bars(x, f + 1, z, alongZ);
                }
                case PATH -> block(x, f, z, PATH_BLOCK);
                case SAND -> block(x, f, z, SAND);
            }
        }

        /** Железные прутья вдоль дороги: соединены с соседними по оси z. */
        void bars(int x, int y, int z, boolean alongZ) {
            String state = alongZ
                    ? "minecraft:iron_bars[east=false,north=" + (z > 0) + ",south=" + (z < len - 1) + ",waterlogged=false,west=false]"
                    : "minecraft:iron_bars[east=true,north=false,south=false,waterlogged=false,west=true]";
            block(x, y, z, RoomTemplates.intern(state));
        }

        /** Аллея: дерево в центре каждой второй трёхблочной секции (на месте алмазного блока образца). */
        void avenue() {
            int x0 = o.walkLeft() + o.laneGroupWidth(); // первый столбец разделителя
            for (int z = 1; z < len; z += 6) {
                var tree = TreeLibrary.pick(rnd, 3, 14, Set.<String>of());
                if (tree != null) {
                    TreeLibrary.place(g, tree, x0 + 1 + xo, f + 1, z + zo, rnd.nextInt(4));
                }
            }
        }

        // ------------------------------------------------------------ стрелки

        /** Стрелки движения по центру каждой полосы: у двусторонней — вправо на север (к перекрёстку), влево на юг. */
        void arrows() {
            int groups = o.oneWay() ? 1 : 2;
            for (int group = 0; group < groups; group++) {
                int gx = o.walkLeft() + group * (o.laneGroupWidth() + o.centerWidth());
                boolean north = o.oneWay() || group == 1;
                for (int lane = 0; lane < o.lanes(); lane++) {
                    if (o.bus() && north && lane == o.lanes() - 1 || o.busLeft() && !north && lane == 0) {
                        continue; // в автобусной полосе вместо стрелок буквы
                    }
                    int cx = gx + lane * (InfraOptions.LANE + 1) + 1;
                    for (int z = zo > 0 ? 9 : 7; z + 3 < len; z += 12) {
                        arrow(cx, z, north);
                    }
                }
            }
        }

        /**
         * Машины на полосах основной дороги: случайные колёсные образцы, подходящие по ширине кузова (полоса — 3 блока) и по
         * длине (остаток отрезка), носом по ходу полосы; автобусные полосы пусты. Блоки машин — точные блоки образца.
         */
        void traffic() {
            long seed = s.variability() == Variability.STRICT ? 0 : s.seed();
            for (dev.anti.transport.VehicleSlot slot : dev.anti.transport.TrafficPlanner.plan(dev.anti.transport.RoadLanes.of(o), 1, len, TRAFFIC_DENSITY, seed)) {
                dev.anti.core.BuildingPlan car = dev.anti.transport.VehiclePlans.plan(slot.model(), slot.scheme());
                for (BlockOp op : car.placed(slot.origin(f + 1), slot.rotation())) {
                    g.putIfFree(op.pos().x() + xo, op.pos().y(), op.pos().z() + zo, op.role(), op.facing(), op.variant(), op.variantKey());
                }
            }
        }

        /** Стрелка 3×4: остриё, поперечина и хвост; north — остриём на север (к z = 0). */
        void arrow(int cx, int z, boolean north) {
            for (int i = 0; i < 4; i++) {
                int row = north ? i : 3 - i; // ряд от острия
                block(cx, f, z + i, WHITE);
                if (row == 1) {
                    block(cx - 1, f, z + i, WHITE);
                    block(cx + 1, f, z + i, WHITE);
                }
            }
        }

        /**
         * Автобусная полоса: крайняя правая полоса (при двух сторонах — и крайняя левая) с буквами «А» на асфальте через каждые
         * 45 блоков; у остановок буквы не ставятся, там шахматная разметка.
         */
        void busLane() {
            busLaneSide(false);
            if (o.busLeft()) {
                busLaneSide(true);
            }
        }

        void busLaneSide(boolean left) {
            int cx = left ? o.walkLeft() + 1 : w - o.walkRight() - 2; // середина крайней полосы
            for (int z = zo > 0 ? 12 : 6; z + 5 <= len; z += 45) {
                final int zz = z;
                if (stopZones.stream().anyMatch(sz -> Math.abs(sz[0] - zz) <= sz[1] + 8)) {
                    continue;
                }
                letterA(cx, z, left);
            }
        }

        /** Буква «А» 3×5, читается из движущейся машины: у левой полосы (встречной) перевёрнута. */
        void letterA(int cx, int z, boolean flip) {
            String[] rows = {".W.", "W.W", "WWW", "W.W", "W.W"};
            for (int r = 0; r < rows.length; r++) {
                String row = flip ? rows[rows.length - 1 - r] : rows[r];
                for (int c = 0; c < 3; c++) {
                    if (row.charAt(c) == 'W') {
                        block(cx - 1 + c, f, z + r, WHITE);
                    }
                }
            }
        }

        // ------------------------------------------------------------ ограда, ливнёвки

        /** Столбец ограды у проезжей части: край тротуара, обращённый к дороге. */
        int curb(boolean left) {
            return left ? o.walkLeft() - 1 : w - o.walkRight();
        }

        void fence() {
            if (o.fence() == InfraOptions.Fence.NONE) {
                return;
            }
            if (o.walkLeft() > 0) {
                fenceLine(curb(true));
            }
            if (o.walkRight() > 0) {
                fenceLine(curb(false));
            }
        }

        void fenceLine(int x) {
            for (int z = 0; z < len; z++) {
                if (noFenceZ.contains(z) || zo > 0 && z < 7) {
                    continue;
                }
                int y = f + 2;
                switch (o.fence()) {
                    case BARS -> bars(x, y, z, true);
                    case WALL -> wall(x, y, z, "stone_brick");
                    case MUD_WALL -> wall(x, y, z, "mud_brick");
                    case PRISMARINE_WALL -> wall(x, y, z, "prismarine");
                    case BLACKSTONE_WALL -> wall(x, y, z, "blackstone");
                    case OAK_FENCE -> woodFence(x, y, z, "oak");
                    case ACACIA_FENCE -> woodFence(x, y, z, "acacia");
                    case WARPED_FENCE -> woodFence(x, y, z, "warped");
                    case HEDGE -> block(x, y, z, HEDGE);
                    case HEDGE_TALL -> {
                        block(x, y, z, HEDGE);
                        block(x, y + 1, z, HEDGE);
                    }
                    case NONE -> { }
                }
            }
        }

        /** Стенка из камня вдоль дороги: столбик каждые три блока. */
        void wall(int x, int y, int z, String material) {
            block(x, y, z, RoomTemplates.intern("minecraft:" + material + "_wall[east=none,north=low,south=low,up="
                    + (z % 3 == 0) + ",waterlogged=false,west=none]"));
        }

        void woodFence(int x, int y, int z, String wood) {
            block(x, y, z, RoomTemplates.intern("minecraft:" + wood + "_fence[east=false,north=" + (z > 0) + ",south=" + (z < len - 1)
                    + ",waterlogged=false,west=false]"));
        }

        /**
         * Ливнёвки в бордюре обоих тротуаров: через 9–15 блоков три блока вдоль дороги — котёл с водой под ступенями и плитой
         * (того же камня, что и покрытие). Не лезут к перекрёстку; ограда над ними идёт дальше, как в образце.
         */
        void drains(int paving) {
            String material = drainMaterial(paving);
            for (boolean left : new boolean[] {true, false}) {
                if ((left ? o.walkLeft() : o.walkRight()) == 0) {
                    continue;
                }
                int x = curb(left);
                for (int z = (zo > 0 ? 18 : 5) + rnd.nextInt(5); z + 3 <= len; z += 9 + rnd.nextInt(7)) {
                    InfraSamples.Lamp drain = InfraSamples.drain(1);
                    if (drain == null) {
                        return;
                    }
                    for (InfraSamples.Cell c : drain.cells()) {
                        String state = c.state().replace("mud_brick_", material + "_");
                        block(x, f + c.y(), z + c.dx(), RoomTemplates.intern(InfraSamples.turn(state, 1)));
                    }
                }
            }
        }

        /**
         * Материал ливнёвки по покрытию тротуара: ступени и плита из того же камня, что и главный блок покрытия (образец игрока —
         * грязевой кирпич на грязевом покрытии и камень на каменном); для покрытий без ступеней — камень.
         */
        String drainMaterial(int paving) {
            String[][] tile = InfraSamples.paving(paving);
            if (tile == null) {
                return "stone";
            }
            java.util.Map<String, Integer> count = new java.util.HashMap<>();
            for (String[] row : tile) {
                for (String state : row) {
                    count.merge(state.contains("[") ? state.substring(0, state.indexOf('[')) : state, 1, Integer::sum);
                }
            }
            String main = count.entrySet().stream().max(java.util.Map.Entry.comparingByValue()).map(java.util.Map.Entry::getKey).orElse("");
            return switch (main) {
                case "minecraft:mud_bricks", "minecraft:packed_mud" -> "mud_brick";
                case "minecraft:stone_bricks" -> "stone_brick";
                case "minecraft:prismarine" -> "prismarine";
                case "minecraft:dark_prismarine" -> "dark_prismarine";
                case "minecraft:resin_bricks" -> "resin_brick";
                case "minecraft:chiseled_tuff_bricks" -> "tuff_brick";
                default -> "stone";
            };
        }

        // ------------------------------------------------------------ фонари и знаки автобусов

        /** Столбец фонарей: за оградой, если на тротуаре хватает места, иначе у самого бордюра. */
        int lampColumn(boolean left) {
            int walk = left ? o.walkLeft() : o.walkRight();
            boolean fenced = o.fence() != InfraOptions.Fence.NONE && walk >= 2;
            return curb(left) + (fenced ? (left ? -1 : 1) : 0);
        }

        void lamps() {
            int number = o.lamp() > 0 ? o.lamp()
                    : rnd.nextInt(100) < InfraOptions.TALL_LAMP_CHANCE ? InfraOptions.TALL_LAMP : 1 + rnd.nextInt(InfraSamples.lampCount() - 1);
            InfraSamples.Lamp lamp = InfraSamples.lamp(number);
            if (lamp == null) {
                return;
            }
            int gap = o.lampSpacing(number);
            int first = Math.min(gap / 2, len / 2);
            if (zo > 0) {
                first = Math.max(first, 17); // за светофорами, знаками, зеброй и стоп-линией перекрёстка
            }
            for (int z = first; z < len; z += gap) {
                final int lz = z;
                if (stopZones.stream().anyMatch(sz -> Math.abs(sz[0] - lz) <= sz[1] + 5)) {
                    continue; // остановка и её знак стоят на этом месте
                }
                if (o.walkLeft() > 0) {
                    place(lamp, lampColumn(true), z, 3); // стрела (юг) поворачивается на восток, к дороге
                }
                if (o.walkRight() > 0) {
                    place(lamp, lampColumn(false), z, 1); // стрела поворачивается на запад
                }
                lampZ.add(z);
            }
        }

        /**
         * Пешеходные переходы посреди дороги: зебра в три ряда поперёк проезжей части через каждые 30 блоков (на тротуаре
         * бордюр не прерывается); с включёнными светофорами у обоих бордюров стоит пешеходный светофор (образец 3). Не лезут
         * к перекрёстку и фонарям.
         */
        void crosswalks() {
            int first = zo > 0 ? 20 : InfraOptions.CROSSWALK_GAP / 2;
            for (int z = first; z + 3 <= len; z += InfraOptions.CROSSWALK_GAP) {
                int x0 = o.walkLeft(), x1 = x0 + o.roadWidth();
                for (int dz = 0; dz < 3; dz++) {
                    for (int x = x0; x < x1; x++) {
                        if (kinds[x - x0] < CENTER) { // разделитель переход не затирает
                            block(x, f, z + dz, x % 2 == 0 ? WHITE : BLACK);
                        }
                    }
                }
                final int zz = z;
                for (int gz = z - 2; gz <= z + 3; gz++) {
                    noFenceZ.add(gz); // забор не перекрывает переход
                }
                InfraSamples.Lamp signal = InfraSamples.fixture(3);
                if (o.lights() && signal != null && lampZ.stream().noneMatch(lz -> Math.abs(lz - zz) <= 3)) {
                    if (o.walkLeft() > 0) {
                        pad(signal, o.walkLeft() - 1, z - 2, 0);
                    }
                    if (o.walkRight() > 0) {
                        pad(signal, w - o.walkRight(), z - 2, 0);
                    }
                }
            }
        }

        /**
         * Остановки у автобусной полосы на правом тротуаре раз в {@link InfraOptions#STOP_GAP} блоков: обращённая к дороге
         * сторона — у бордюра (образец повёрнут югом к дороге), спинка — глубже на тротуаре; перед остановкой по ходу движения —
         * знак «автобусная полоса». Вид — выбранный или по seed среди помещающихся по глубине в тротуар.
         */
        void stops() {
            int wr = o.walkRight(), wl = o.walkLeft();
            InfraSamples.Stop stop;
            if (o.stop() > 0) {
                stop = InfraSamples.stop(o.stop());
            } else {
                List<InfraSamples.Stop> fit = new ArrayList<>();
                int narrow = o.busLeft() ? Math.min(wl, wr) : wr;
                for (int n = 1; n <= InfraSamples.stopCount(); n++) {
                    if (InfraSamples.stop(n) != null && InfraSamples.stop(n).depth() <= narrow) {
                        fit.add(InfraSamples.stop(n));
                    }
                }
                stop = fit.isEmpty() ? null : fit.get(rnd.nextInt(fit.size()));
            }
            if (stop == null) {
                return;
            }
            boolean right = stop.depth() <= wr, left = o.busLeft() && stop.depth() <= wl;
            if (!right && !left) {
                return;
            }
            int half = stop.width() / 2;
            for (int z = zo > 0 ? 30 : Math.min(35, len / 2); z + half + 4 < len; z += InfraOptions.STOP_GAP) {
                if (right) {
                    placeStop(stop, z, false);
                    bay(w - o.walkRight() - InfraOptions.LANE, z, half);
                    busSign(lampColumn(false), z + half + 3);
                }
                if (left) {
                    placeStop(stop, z, true);
                    bay(o.walkLeft(), z, half);
                    busSign(lampColumn(true), z - half - 3);
                }
                stopZones.add(new int[] {z, half});
                for (int gz = z - half - 1; gz <= z + half + 1; gz++) {
                    noFenceZ.add(gz); // к остановке выходят с бордюра: забор её не перекрывает
                }
            }
        }

        /** Шахматная разметка автобусной полосы у остановки: клетки белые и чёрные в шахматном порядке на всю длину остановки. */
        void bay(int x0, int z, int half) {
            for (int dz = -half - 1; dz <= half + 1; dz++) {
                for (int x = x0; x < x0 + InfraOptions.LANE; x++) {
                    block(x, f, z + dz, (x + z + dz) % 2 == 0 ? WHITE : BLACK);
                }
            }
        }

        /**
         * Ставит остановку лицом к дороге, спинкой наружу: справа образец повёрнут на четверть по часовой стрелке, слева — на три
         * четверти; лицо у самого бордюра, а если тротуар шире глубины остановки, — через блок от него.
         */
        void placeStop(InfraSamples.Stop stop, int bz, boolean left) {
            int quarter = left ? 3 : 1;
            int bx; // столбец спинки (dz = 0)
            if (left) {
                int front = o.walkLeft() > stop.depth() ? curb(true) - 1 : curb(true);
                bx = front - (stop.depth() - 1);
            } else {
                int front = o.walkRight() > stop.depth() ? curb(false) + 1 : curb(false);
                bx = front + stop.depth() - 1;
            }
            for (InfraSamples.Cell c : stop.cells()) {
                String state = InfraSamples.turn(StopMaterials.apply(o.stopMaterial(), c.state()), quarter);
                int x = left ? bx + c.dz() : bx - c.dz();
                int z = left ? bz - c.dx() : bz + c.dx();
                block(x, f + 2 + c.y(), z, RoomTemplates.intern(state));
            }
            for (InfraSamples.Cushion e : stop.cushions()) {
                Facing facing = Facing.values()[(Facing.valueOf(e.facing()).ordinal() + quarter) & 3];
                int x = left ? bx + e.dz() : bx - e.dz();
                int z = left ? bz - e.dx() : bz + e.dx();
                double fx = left ? e.fz() : 1 - e.fz(), fz = left ? 1 - e.fx() : e.fx();
                g.entities.add(new EntityOp(g.at(x + xo, f + 2 + e.y(), z + zo), fx, e.fy(), fz, "cushion", facing, e.color(), 0));
            }
        }

        /** Знак «автобусная полоса»: синий щит с белым автобусом на стойке. */
        void busSign(int x, int z) {
            if (z + 1 >= len) {
                return;
            }
            block(x, f + 1, z, PAD);
            block(x, f + 2, z, POST_WALL);
            block(x, f + 3, z, POST_FENCE);
            block(x, f + 4, z, POST_FENCE);
            block(x, f + 5, z, POST_WALL);
            // щит 3×3 поперёк дороги: белый кузов с синими окнами, колёса — белые углы снизу
            int[][] glyph = {{WHITE, WHITE, WHITE}, {WHITE, BLUE, WHITE}, {BLUE, WHITE, BLUE}};
            for (int row = 0; row < 3; row++) {
                for (int col = 0; col < 3; col++) {
                    block(x - 1 + col, f + 8 - row, z, glyph[row][col]);
                }
            }
        }

        /** Ставит образец основанием в (bx, bz), повернув на quarter четвертей по часовой стрелке; основание — на тротуаре. */
        void place(InfraSamples.Lamp lamp, int bx, int bz, int quarter) {
            for (InfraSamples.Cell c : lamp.cells()) {
                int dx = c.dx(), dz = c.dz();
                int rx = switch (quarter & 3) {
                    case 1 -> -dz;
                    case 2 -> -dx;
                    case 3 -> dz;
                    default -> dx;
                };
                int rz = switch (quarter & 3) {
                    case 1 -> dx;
                    case 2 -> -dz;
                    case 3 -> -dx;
                    default -> dz;
                };
                block(bx + rx, f + 2 + c.y(), bz + rz, RoomTemplates.intern(InfraSamples.turn(c.state(), quarter)));
            }
        }

        // ------------------------------------------------------------ перекрёсток

        /**
         * Поперечная дорога на z от -X до -1: тротуар (walkLeft), проезжая часть, тротуар (walkRight); рукава слева и справа.
         * У кругового перекрёстка площадка шире на ROUND_EXTRA с каждой стороны, внутри неё кольцо и островок.
         */
        void junction(int paving) {
            End e = o.effectiveEnd();
            if (e == End.DEAD_END) {
                turningCircle(paving);
                return;
            }
            if (e == End.DEAD_END_PARKING) {
                endParking(paving);
                return;
            }
            int wl = o.walkLeft(), rw = o.roadWidth(), wr = o.walkRight();
            boolean round = e == End.ROUNDABOUT;
            int extra = round ? InfraOptions.ROUND_EXTRA : 0;
            int square = rw + 2 * extra;
            int x0 = wl, x1 = wl + rw; // основная проезжая часть
            int xl = x0 - extra, xr = x1 + extra; // ядро: xl <= x < xr
            int tFar = o.northStub() + wl; // северный въезд, затем дальний тротуар поперечной дороги шириной walkLeft
            boolean turn = e == End.TURN_LEFT || e == End.TURN_RIGHT;
            boolean left = e == End.TURN_LEFT;
            int zs = tFar + rw - zo; // первый ряд ближнего тротуара поперечной дороги (для поворота)
            int fillet = Math.min(InfraOptions.LANE, Math.min(wl, wr));
            double rOut = square / 2.0, rIn = rOut - InfraOptions.RING;
            double cx = x0 + rw / 2.0, cz = tFar - zo + square / 2.0;
            for (int x = -armL; x < w + armR; x++) {
                for (int t = 0; t < zo; t++) {
                    int z = t - zo;
                    if (t < o.northStub() && (x < 0 || x >= w)) {
                        continue; // северный въезд шириной самой дороги: перекрёсток крестом, без площадок по углам
                    }
                    boolean bandC = t >= tFar && t < tFar + square;
                    boolean inCore = bandC && x >= xl && x < xr;
                    boolean mainCol = x >= x0 && x < x1;
                    int c = t - tFar - extra; // номер ряда проезжей части поперечной дороги
                    boolean closedLeft = x < xl && !e.armLeft();
                    boolean closedRight = x >= xr && !e.armRight();
                    if (round && inCore) {
                        double dx = x + 0.5 - cx, dz = z + 0.5 - cz, d = Math.hypot(dx, dz);
                        boolean leg = Math.abs(dx) <= rw / 2.0 || Math.abs(dz) <= rw / 2.0;
                        if (d <= rIn) {
                            block(x, f, z, GRASS);
                        } else if (d <= rOut || leg) {
                            block(x, f, z, BLACK);
                        } else {
                            walkCell(x, z, paving);
                        }
                    } else if (turn && bendCut(x, z, inCore && mainCol, left, x0, x1, zs, rw)) {
                        walkCell(x, z, paving); // внешний угол поворота срезан дугой, тротуар идёт по ней
                    } else if (turn && bendFillet(x, z, left, x0, x1, zs, fillet)) {
                        block(x, f, z, BLACK); // внутренний угол закруглён: асфальт выходит в тротуар
                    } else if (inCore) {
                        block(x, f, z, BLACK);
                    } else if (bandC) {
                        if (!closedLeft && !closedRight && c >= 0 && c < rw) {
                            roadCell(x, z, kinds[c], x, false);
                        } else {
                            walkCell(x, z, paving);
                        }
                    } else if (mainCol && (t >= tFar + square || e == End.CROSS || round)) {
                        // продолжение основной дороги: к перекрёстку и, если за ним она идёт дальше, на север
                        roadCell(x, z, kinds[x - x0], z, true);
                    } else {
                        walkCell(x, z, paving);
                    }
                }
            }
            if (round) {
                var tree = TreeLibrary.pick(rnd, Math.max(2, (int) rIn), 12, Set.<String>of());
                if (tree != null) {
                    TreeLibrary.place(g, tree, (int) Math.floor(cx) + xo, f + 1, (int) Math.floor(cz) + zo, rnd.nextInt(4));
                } else {
                    block((int) Math.floor(cx), f + 1, (int) Math.floor(cz), LOG);
                }
            }
            markings(xl, xr, tFar + extra, rw);
        }

        /**
         * Тупик с разворотом: круглая площадка шире дороги (на {@link InfraOptions#ROUND_EXTRA} с каждой стороны), по краю —
         * тротуар шириной левого (до 4), на большой площадке посередине — газонный островок с деревом. Южная половина
         * круга переходит в дорогу: проезжая часть идёт прямо в круг, тротуары — в его кольцо.
         */
        void turningCircle(int paving) {
            double ro = zo / 2.0;
            double ra = ro - Math.min(o.walkLeft(), 4);
            double island = ra - InfraOptions.LANE - 1;
            double cx = w / 2.0, cz = -zo / 2.0;
            int x0 = o.walkLeft(), x1 = x0 + o.roadWidth();
            for (int x = -armL; x < w + armR; x++) {
                for (int t = 0; t < zo; t++) {
                    int z = t - zo;
                    double d = Math.hypot(x + 0.5 - cx, z + 0.5 - cz);
                    boolean south = z + 0.5 >= cz && x >= 0 && x < w;
                    if (island >= 1.5 && d <= island) {
                        block(x, f, z, GRASS);
                    } else if (d <= ra || south && x >= x0 && x < x1) {
                        block(x, f, z, BLACK);
                    } else if (d <= ro || south) {
                        walkCell(x, z, paving);
                    }
                }
            }
            if (island >= 1.5) {
                var tree = TreeLibrary.pick(rnd, Math.max(1, (int) island), 10, Set.<String>of());
                if (tree != null) {
                    TreeLibrary.place(g, tree, (int) Math.floor(cx) + xo, f + 1, (int) Math.floor(cz) + zo, rnd.nextInt(4));
                } else {
                    block((int) Math.floor(cx), f + 1, (int) Math.floor(cz), LOG);
                }
            }
        }

        /**
         * Тупик со стоянкой: асфальтовая площадка шире дороги (на {@link InfraOptions#PARKING_EXTRA} с каждой стороны), по краю —
         * тротуар (с юга — кроме въезда), ряд мест вдоль северного края и ряд вдоль южного по сторонам от въезда (белые линии
         * через 3 блока), посередине — проезд; в северных углах — фонари стрелой к стоянке.
         */
        void endParking(int paving) {
            int x0 = o.walkLeft(), x1 = x0 + o.roadWidth();
            int stall = 5;
            for (int x = -armL; x < w + armR; x++) {
                for (int t = 0; t < zo; t++) {
                    int z = t - zo;
                    boolean entry = x >= x0 && x < x1;
                    boolean border = t == 0 || x == -armL || x == w + armR - 1 || t == zo - 1 && !entry;
                    if (border) {
                        walkCell(x, z, paving);
                        continue;
                    }
                    boolean line = Math.floorMod(x + armL - 1, 3) == 0;
                    boolean north = t >= 1 && t <= stall;
                    boolean southRow = t >= zo - 1 - stall && t <= zo - 2 && (x < x0 - 1 || x > x1);
                    block(x, f, z, line && (north || southRow) ? WHITE : BLACK);
                }
            }
            if (o.lamps()) {
                InfraSamples.Lamp lamp = InfraSamples.lamp(o.lamp() > 0 && o.lamp() != InfraOptions.TALL_LAMP ? o.lamp() : 1);
                if (lamp != null) {
                    place(lamp, -armL, -zo, 0);
                    place(lamp, w + armR - 1, -zo, 0);
                }
            }
        }

        /**
         * Внешний угол поворота: клетки ядра дальше ширины дороги от внутреннего угла (x0 или x1, ближний к игроку край
         * поперечной дороги) — вне дуги.
         */
        static boolean bendCut(int x, int z, boolean inCore, boolean left, int x0, int x1, int zs, int rw) {
            if (!inCore) {
                return false;
            }
            double dx = left ? x + 0.5 - x0 : x1 - (x + 0.5), dz = zs - (z + 0.5);
            return Math.hypot(dx, dz) > rw;
        }

        /** Внутренний угол: в квадрате радиуса r у угла асфальт заполняет всё, что дальше r от центра дуги в тротуаре. */
        static boolean bendFillet(int x, int z, boolean left, int x0, int x1, int zs, int r) {
            if (r <= 0 || z < zs) {
                return false;
            }
            double dx = left ? x0 - (x + 0.5) : x + 0.5 - x1, dz = z + 0.5 - zs;
            return dx > 0 && dx < r && dz < r && Math.hypot(r - dx, r - dz) > r;
        }

        /**
         * Разметка въездов: зебра (две клетки) и перед ней стоп-линия в две клетки на полосах, идущих к перекрёстку, —
         * на основной дороге, на обоих рукавах и на кольце. Правостороннее движение: к перекрёстку идёт правая половина дороги.
         *
         * @param xl   левый край ядра, xr — правый; row0 — первый ряд проезжей части поперечной дороги, rw — её ширина
         */
        void markings(int xl, int xr, int row0, int rw) {
            int x0 = o.walkLeft(), x1 = x0 + o.roadWidth();
            End e = o.effectiveEnd();
            int zRow0 = row0 - zo;
            int a0 = approach();
            // основная дорога: зебра на трёх рядах у ядра, два ряда асфальта и стоп-линия на полосах к перекрёстку
            for (int z = a0; z < a0 + 3 && z < len; z++) {
                for (int x = x0; x < x1; x++) {
                    if (kinds[x - x0] < CENTER) { // разделитель зебра не затирает
                        block(x, f, z, x % 2 == 0 ? WHITE : BLACK);
                    }
                }
            }
            for (int z = a0 + 5; z < a0 + 7 && z < len; z++) {
                for (int x = x0 + o.incomingFrom(); x < x1; x++) {
                    block(x, f, z, WHITE);
                }
            }
            if (o.northStub() > 0) {
                // северный въезд: зебра у ядра и стоп-линия на западной (правой для едущих на юг) половине
                int zCore = (e == End.ROUNDABOUT ? row0 - InfraOptions.ROUND_EXTRA : row0) - zo; // первый ряд ядра у севера
                for (int dz = 1; dz <= 3; dz++) {
                    for (int x = x0; x < x1; x++) {
                        if (kinds[x - x0] < CENTER) {
                            block(x, f, zCore - dz, x % 2 == 0 ? WHITE : BLACK);
                        }
                    }
                }
                if (!o.oneWay()) {
                    for (int dz = 6; dz <= 7; dz++) {
                        for (int x = x0; x < x0 + o.laneGroupWidth(); x++) {
                            block(x, f, zCore - dz, WHITE);
                        }
                    }
                }
            }
            for (int r = 0; r < rw; r++) {
                int z = zRow0 + r;
                int zebra = r % 2 == 0 ? WHITE : BLACK;
                boolean divider = kinds[r] >= CENTER; // разделитель поперечной дороги остаётся целым
                if (e.armLeft()) {
                    for (int d = 1; d <= 3 && !divider; d++) {
                        block(xl - d, f, z, zebra);
                    }
                    if (r >= o.incomingFrom()) { // едущие на восток держатся южной (правой) половины
                        block(xl - 6, f, z, WHITE);
                        block(xl - 7, f, z, WHITE);
                    }
                }
                if (e.armRight()) {
                    for (int d = 0; d < 3 && !divider; d++) {
                        block(xr + d, f, z, zebra);
                    }
                    if (!o.oneWay() && r < o.laneGroupWidth()) { // едущие на запад — северной половины; у односторонней их нет
                        block(xr + 5, f, z, WHITE);
                        block(xr + 6, f, z, WHITE);
                    }
                }
            }
        }

        /**
         * Первый ряд южного въезда сразу за ядром — на ближнем тротуаре поперечной дороги, как и у трёх других въездов:
         * зебра, стоп-линия, светофоры и знак со всех четырёх сторон на одном расстоянии от ядра.
         */
        int approach() {
            return -o.walkRight();
        }

        // ------------------------------------------------------------ светофоры и знаки

        void fixtures() {
            End e = o.effectiveEnd();
            if (e.deadEnd()) {
                return; // у тупика ни светофоров, ни знаков перекрёстка
            }
            int wl = o.walkLeft(), rw = o.roadWidth();
            boolean round = e == End.ROUNDABOUT;
            int extra = round ? InfraOptions.ROUND_EXTRA : 0;
            int x0 = wl, x1 = wl + rw, xl = x0 - extra, xr = x1 + extra;
            int tFar = o.northStub() + wl;
            int zFar = tFar + extra - 1 - zo, zNear = tFar + extra + rw - zo; // ряды, граничащие с проезжей частью поперечной дороги
            if (o.lights() && !round) {
                int n = o.light() > 0 ? o.light() : 1 + rnd.nextInt(InfraOptions.LIGHTS);
                InfraSamples.Lamp light = InfraSamples.fixture(n);
                if (light != null) {
                    pad(light, x0 - 1, approach() + 8, 0);
                    pad(light, x1, approach() + 8, 0);
                    if (o.northStub() > 0) {
                        int zn = tFar + extra - zo - 9;
                        pad(light, x0 - 1, zn, 0);
                        pad(light, x1, zn, 0);
                    }
                    if (e.armLeft()) {
                        pad(light, xl - 9, zFar, 1);
                        pad(light, xl - 9, zNear, 1);
                    }
                    if (e.armRight()) {
                        pad(light, xr + 8, zFar, 1);
                        pad(light, xr + 8, zNear, 1);
                    }
                }
            }
            if (o.signs()) {
                int n = o.sign() > 0 ? o.sign() : 1 + rnd.nextInt(InfraOptions.SIGNS);
                InfraSamples.Lamp sign = InfraSamples.fixture(InfraOptions.LIGHTS + n);
                if (sign != null) {
                    pad(sign, x1, approach() + 14, 0); // от светофора не ближе пяти блоков
                    if (o.northStub() > 0) {
                        pad(sign, x0 - 1, tFar + extra - zo - 15, 0);
                    }
                    if (e.armLeft()) {
                        pad(sign, xl - 15, zNear, 1);
                    }
                    if (e.armRight()) {
                        pad(sign, xr + 14, zFar, 1);
                    }
                }
            }
        }

        /** Светофор или знак на приподнятой площадке: основание образца на уровень выше тротуара. */
        void pad(InfraSamples.Lamp fixture, int bx, int bz, int quarter) {
            if (free(bx, f, bz)) {
                block(bx, f, bz, DIRT);
            }
            if (free(bx, f + 1, bz)) {
                block(bx, f + 1, bz, PAD);
            }
            place(fixture, bx, bz, quarter);
        }
    }
}
