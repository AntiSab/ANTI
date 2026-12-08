package dev.anti.architecture;

import dev.anti.architecture.ComplexSite.Box;
import dev.anti.architecture.ComplexSite.Wall;
import dev.anti.config.ComplexKind;
import dev.anti.config.RoofShape;
import dev.anti.core.BlockOp;
import dev.anti.core.EntityOp;
import dev.anti.core.Facing;
import dev.anti.core.Role;
import dev.anti.core.Variant;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;

/** Открытые участки комплексов: парк и рынок. */
final class ComplexOpen {
    private ComplexOpen() {}

    // ---------------------------------------------------------------- парк

    /**
     * Парк: ограда по краю с проходами там, где к ней выходят дорожки, столбы с фонарями у главного входа,
     * крест дорожек, кольцо вокруг фонтана, клумбы, одинаковые лавочки с урнами и фонари вдоль дорожек,
     * деревья из образцов на газоне; на большом участке — беседка и пруд.
     * Форма плана (Г, П, Т, О…) вырезает из участка лишнее; по каждому крылу идёт своя аллея.
     */
    static void park(ComplexSite c) {
        Box lot = new Box(0, c.w - 1, 0, c.d - 1);
        boolean[][] in = parkMask(c);
        c.ground(lot, Role.YARD_GRASS);
        // середина как у проходов ограды
        int mx = (c.w - 1) / 2, mz = (c.d - 1) / 2;
        List<int[]> alleys = new ArrayList<>(); // {вдоль x ? 1 : 0, линия, от, до}
        alleys.add(new int[] {1, mz, 0, c.w - 1});
        alleys.add(new int[] {0, mx, 0, c.d - 1});
        if (!all(in)) {
            // аллея по середине каждого крыла
            for (Footprints.Arm arm : Footprints.arms(c.s.shape(), c.w, c.d, parkArm(c))) {
                boolean alongX = arm.width() >= arm.depth();
                alleys.add(alongX ? new int[] {1, (arm.z0() + arm.z1()) / 2, arm.x0(), arm.x1()}
                        : new int[] {0, (arm.x0() + arm.x1()) / 2, arm.z0(), arm.z1()});
            }
        }
        for (int[] al : alleys) {
            for (int a = al[2]; a <= al[3]; a++) {
                for (int dl = -1; dl <= 1; dl++) {
                    c.g.put(al[0] == 1 ? a : al[1] + dl, c.f, al[0] == 1 ? al[1] + dl : a, Role.PATH);
                }
            }
        }
        // фонтан с кольцом и клумбами — в середине, если она внутри парка, иначе в самом просторном месте
        int[] centre = inside(in, mx, mz, Math.min(c.w, c.d) / 4 + 3) ? new int[] {mx, mz} : roomiest(in);
        int cx = centre[0], cz = centre[1];
        int room = distanceToEdge(in, cx, cz);
        int ringR = Math.min(Math.min(c.w, c.d) / 4 + 1, room - 2);
        boolean ring = Math.min(c.w, c.d) >= 16 && ringR >= 5;
        if (ring) {
            for (int x = cx - ringR - 1; x <= cx + ringR + 1; x++) {
                for (int z = cz - ringR - 1; z <= cz + ringR + 1; z++) {
                    double r = Math.hypot(x - cx, z - cz);
                    if (r >= ringR - 1.5 && r <= ringR + 0.5) {
                        c.g.put(x, c.f, z, Role.PATH);
                    }
                }
            }
            // клумбы по диагоналям внутри кольца
            int q = Math.max(2, ringR / 2);
            for (int[] s : new int[][] {{-1, -1}, {1, -1}, {-1, 1}, {1, 1}}) {
                int bx = cx + s[0] * q, bz = cz + s[1] * q;
                c.flowers(new Box(Math.min(bx, bx + s[0]), Math.max(bx, bx + s[0]), Math.min(bz, bz + s[1]), Math.max(bz, bz + s[1])));
            }
        }
        if (room >= 4) {
            c.fountainOpen(cx, cz, ring ? Math.max(2, Math.min(4, ringR - 3)) : 2);
        }
        List<int[]> keepOut = new ArrayList<>();
        if (c.w >= 28 && c.d >= 24) {
            // беседка в северо-восточной четверти, пруд в юго-западной — подальше от кольца вокруг фонтана
            int gx = Math.min(c.w - 5, mx + c.w / 3), gz = Math.max(4, mz - c.d / 3);
            if (inside(in, gx, gz, 4)) {
                gazebo(c, gx, gz);
                for (int z = gz + 3; z <= mz - 2 && in[gx][z]; z++) {
                    c.g.put(gx, c.f, z, Role.PATH);
                }
                keepOut.add(new int[] {gx, gz, 6});
            }
            int rx = Math.max(3, c.w / 8), rz = Math.max(2, c.d / 9);
            int px = Math.max(rx + 2, mx - c.w / 3), pz = Math.min(c.d - 3 - rz, mz + c.d / 3);
            if (inside(in, px, pz, Math.max(rx, rz) + 1)) {
                pond(c, px, pz, rx, rz);
                keepOut.add(new int[] {px, pz, rx + 3});
            }
        }
        // вырезаем всё вне формы парка
        int maxY = c.g.maxY();
        for (int x = 0; x < c.w; x++) {
            for (int z = 0; z < c.d; z++) {
                if (!in[x][z]) {
                    for (int y = 0; y <= maxY; y++) {
                        c.g.remove(x, y, z);
                    }
                }
            }
        }
        // ограда по краю парка; проходы — где к краю выходят дорожки
        for (int x = 0; x < c.w; x++) {
            for (int z = 0; z < c.d; z++) {
                BlockOp ground = c.g.get(x, c.f, z);
                if (in[x][z] && edge(in, x, z) && (ground == null || ground.role() != Role.PATH)) {
                    c.g.put(x, c.f + 1, z, Role.YARD_FENCE);
                }
            }
        }
        // главный вход: проход в ограде, ближайший к улице (юг) и к середине; у него столбы с фонарями
        int[] gate = mainGate(c, in, mx);
        c.entranceX = gate[0];
        c.entranceZ = gate[1] + 1;
        for (int x : new int[] {gate[0] - 2, gate[0] + 2}) {
            if (x >= 0 && x < c.w && in[x][gate[1]]) {
                for (int y = c.f + 1; y <= c.f + 2; y++) {
                    c.g.put(x, y, gate[1], Role.FOUNDATION);
                }
                c.g.put(x, c.f + 3, gate[1], Role.LAMP);
            }
        }
        int clear = ring ? ringR + 2 : 4;
        // одинаковые лавочки с урнами и фонари вдоль аллей
        // лавочка ставится везде вдоль аллеи, где целиком помещается на газоне (с урной за ней), затем фонарь и промежуток
        int len = 4;
        for (int[] al : alleys) {
            boolean alongX = al[0] == 1;
            for (int side : new int[] {-2, 2}) {
                for (int a = al[2] + 2; a + len + 2 <= al[3]; a++) {
                    int bx = alongX ? a : al[1] + side, bz = alongX ? al[1] + side : a;
                    if (!benchFits(c, in, bx, bz, alongX, side, len)) {
                        continue;
                    }
                    Facing back = alongX ? (side < 0 ? Facing.NORTH : Facing.SOUTH) : (side < 0 ? Facing.WEST : Facing.EAST);
                    c.bench(bx, bz, back, alongX ? Facing.EAST : Facing.SOUTH, len);
                    int lx = alongX ? a + len + 1 : bx, lz = alongX ? bz : a + len + 1;
                    if (lx >= 0 && lz >= 0 && lx < c.w && lz < c.d && in[lx][lz] && lawn(c, lx, lz, 0)) {
                        c.lamp(lx, lz, 4);
                    }
                    a += len + 5;
                }
            }
        }
        // деревья из образцов на газоне: не у дорожек, кроны не залезают далеко за ограду, стволы не впритык;
        // в большом парке — и высокие деревья
        boolean big = Math.min(c.w, c.d) >= 40;
        int edgeOut = ComplexSite.MARGIN - 1;
        List<int[]> trees = new ArrayList<>();
        for (int attempt = 0; attempt < c.w * c.d / 4; attempt++) {
            int x = 2 + c.rnd.nextInt(Math.max(1, c.w - 4)), z = 2 + c.rnd.nextInt(Math.max(1, c.d - 4));
            if (!lawn(c, x, z, 1) || Math.hypot(x - cx, z - cz) < clear + 2) {
                continue;
            }
            TreeLibrary.Tree t = TreeLibrary.pick(c.rnd, big ? 8 : 6, big ? 24 : 18, TreeLibrary.climateOf(c.s.paletteId()));
            if (t == null) {
                c.tree(x, z, 6, 2);
                trees.add(new int[] {x, z, 2});
                continue;
            }
            int r = t.radius();
            boolean ok = x - r >= -edgeOut && x + r < c.w + edgeOut && z - r >= -edgeOut && z + r < c.d + edgeOut;
            for (int[] o : trees) {
                ok &= Math.hypot(o[0] - x, o[1] - z) >= Math.max(4, (r + o[2]) * 0.7);
            }
            for (int[] k : keepOut) {
                ok &= Math.hypot(k[0] - x, k[1] - z) > k[2] + r / 2.0;
            }
            if (ok) {
                trees.add(new int[] {x, z, r});
                TreeLibrary.place(c.g, t, x, c.f + 1, z, c.rnd.nextInt(4));
            }
        }
    }

    /** Ширина крыла парка: аллея с лавочками, фонарями и деревьями по обе стороны (не уже 9). */
    private static int parkArm(ComplexSite c) {
        return Footprints.armFor(c.w, c.d, 3, c.s.inset());
    }

    /** Клетки участка внутри формы парка; прямоугольник или форма, которая не помещается, — весь участок. */
    static boolean[][] parkMask(ComplexSite c) {
        if (c.s.shape().isLetter() && Math.min(c.w, c.d) >= Footprints.minSide(c.s.shape(), parkArm(c))) {
            return Footprints.mask(c.s.shape(), c.w, c.d, parkArm(c));
        }
        boolean[][] all = new boolean[c.w][c.d];
        for (boolean[] col : all) {
            Arrays.fill(col, true);
        }
        return all;
    }

    private static boolean all(boolean[][] in) {
        for (boolean[] col : in) {
            for (boolean b : col) {
                if (!b) {
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean at(boolean[][] in, int x, int z) {
        return x >= 0 && z >= 0 && x < in.length && z < in[0].length && in[x][z];
    }

    /** Клетка у края парка: рядом есть клетка вне формы или граница участка. */
    private static boolean edge(boolean[][] in, int x, int z) {
        return !at(in, x - 1, z) || !at(in, x + 1, z) || !at(in, x, z - 1) || !at(in, x, z + 1);
    }

    /** Квадрат радиуса r вокруг клетки целиком внутри парка. */
    private static boolean inside(boolean[][] in, int x, int z, int r) {
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                if (!at(in, x + dx, z + dz)) {
                    return false;
                }
            }
        }
        return true;
    }

    /** Расстояние от клетки до края парка (по квадрату). */
    private static int distanceToEdge(boolean[][] in, int x, int z) {
        int r = 0;
        while (r < 64 && inside(in, x, z, r + 1)) {
            r++;
        }
        return r;
    }

    /** Самое просторное место парка: клетка, дальше всех от края. */
    private static int[] roomiest(boolean[][] in) {
        int[] best = {in.length / 2, in[0].length / 2};
        int bestR = -1;
        for (int x = 0; x < in.length; x++) {
            for (int z = 0; z < in[0].length; z++) {
                if (in[x][z]) {
                    int r = distanceToEdge(in, x, z);
                    if (r > bestR) {
                        bestR = r;
                        best = new int[] {x, z};
                    }
                }
            }
        }
        return best;
    }

    /** Проход в ограде, обращённый на юг (к улице): самый южный, затем ближайший к середине. */
    private static int[] mainGate(ComplexSite c, boolean[][] in, int mx) {
        int[] best = {mx, c.d - 1};
        int bestScore = Integer.MAX_VALUE;
        for (int x = 0; x < c.w; x++) {
            for (int z = 0; z < c.d; z++) {
                BlockOp ground = c.g.get(x, c.f, z);
                if (in[x][z] && !at(in, x, z + 1) && ground != null && ground.role() == Role.PATH) {
                    int score = (c.d - 1 - z) * 1000 + Math.abs(x - mx);
                    if (score < bestScore) {
                        bestScore = score;
                        best = new int[] {x, z};
                    }
                }
            }
        }
        return best;
    }

    /** Лавочка (с рядом спинки и урной) помещается на газоне внутри парка. */
    private static boolean benchFits(ComplexSite c, boolean[][] in, int x, int z, boolean alongX, int side, int len) {
        int back = Integer.signum(side);
        for (int i = -1; i <= len; i++) {
            for (int q = 0; q <= 1; q++) {
                int px = alongX ? x + i : x + back * q, pz = alongX ? z + back * q : z + i;
                if (!at(in, px, pz) || !lawn(c, px, pz, 0)) {
                    return false;
                }
            }
        }
        return true;
    }

    /** Газон вокруг клетки в радиусе r: трава на земле и пусто над ней (нет дорожки, скамейки, фонаря, клумбы). */
    static boolean lawn(ComplexSite c, int x, int z, int r) {
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                BlockOp ground = c.g.get(x + dx, c.f, z + dz);
                BlockOp above = c.g.get(x + dx, c.f + 1, z + dz);
                if (ground == null || ground.role() != Role.YARD_GRASS || above == null || above.role() != Role.AIR) {
                    return false;
                }
            }
        }
        return true;
    }

    /** Беседка 5×5: каменный пол, столбы по углам, перила с проходом на юг, шатровая крыша. */
    private static void gazebo(ComplexSite c, int cx, int cz) {
        Box b = new Box(cx - 2, cx + 2, cz - 2, cz + 2);
        for (int x = b.x0(); x <= b.x1(); x++) {
            for (int z = b.z0(); z <= b.z1(); z++) {
                c.g.put(x, c.f, z, Role.FLOOR);
                boolean corner = b.corner(x, z);
                if (corner) {
                    for (int y = c.f + 1; y <= c.f + 3; y++) {
                        c.g.put(x, y, z, Role.YARD_FENCE);
                    }
                } else if (b.edge(x, z) && !(z == b.z1() && Math.abs(x - cx) <= 0)) {
                    c.g.put(x, c.f + 1, z, Role.INTERIOR_RAILING);
                }
            }
        }
        c.bench(cx - 1, cz - 1, Facing.NORTH, Facing.EAST, 3);
        UrbanRoofs.pitched(c.g, RoofShape.HIP, b.rect(), c.f + 3, 1, 1);
    }

    /** Пруд: вода вровень с газоном в эллипсе с полуосями rx, rz. */
    private static void pond(ComplexSite c, int cx, int cz, int rx, int rz) {
        for (int x = cx - rx; x <= cx + rx; x++) {
            for (int z = cz - rz; z <= cz + rz; z++) {
                double e = Math.pow((x - cx) / (double) rx, 2) + Math.pow((z - cz) / (double) rz, 2);
                BlockOp ground = c.g.get(x, c.f, z);
                if (e <= 1.0 && ground != null && ground.role() == Role.YARD_GRASS) {
                    c.g.put(x, c.f, z, Role.WATER);
                }
            }
        }
    }

    // ---------------------------------------------------------------- рынок

    /** Цвета навесов прилавков: пары полос. */
    private static final Role[][] CLOTHS = {{Role.AWNING, Role.AWNING_ALT}, {Role.MURAL_BLUE, Role.MURAL_WHITE},
            {Role.MURAL_CREEPER, Role.MURAL_WHITE}, {Role.MURAL_RAY, Role.MURAL_WHITE}, {Role.MURAL_SUN, Role.MURAL_RED}};

    /** Товар на прилавке: зелень, тыквы, яблоки, лимоны, мох. */
    private static final Role[] GOODS = {Role.YARD_LEAVES, Role.MURAL_RAY, Role.MURAL_RED, Role.MURAL_SUN, Role.YARD_MOSS};

    /**
     * Рынок: мощёная площадь в ограде, арка с вывеской у входа, ряды прилавков под полосатыми навесами
     * (одиночный ряд у дальней ограды, дальше сдвоенные спина к спине через проходы), центральный проход от ворот.
     */
    static void market(ComplexSite c) {
        Box lot = new Box(0, c.w - 1, 0, c.d - 1);
        c.ground(lot, Role.FLOOR);
        int mx = (c.w - 1) / 2;
        c.fence(lot, Role.YARD_FENCE, 5, EnumSet.of(Facing.SOUTH, Facing.EAST, Facing.WEST));
        // арка входа
        Role color = c.signColor();
        for (int x : new int[] {mx - 3, mx + 3}) {
            for (int y = c.f + 1; y <= c.f + 4; y++) {
                c.g.put(x, y, c.d - 1, Role.STRUCTURE);
            }
        }
        for (int x = mx - 3; x <= mx + 3; x++) {
            c.g.put(x, c.f + 6, c.d - 1, Role.ROOF_TRIM);
        }
        c.sign(new Wall(Facing.SOUTH, c.d - 1, mx - 3, mx + 3), mx - 3, mx + 3, c.f + 5, color);
        c.entranceX = mx;
        // ряды палаток по образцу игрока: одиночный ряд у дальней ограды, дальше пары спиной к спине через узкий зазор и проходы
        int zLimit = c.d - 4;
        int z = 2;
        stallRow(c, z, Facing.SOUTH, mx);
        z += 3 + 3;
        while (z + 6 <= zLimit) {
            stallRow(c, z, Facing.NORTH, mx);
            stallRow(c, z + 4, Facing.SOUTH, mx);
            z += 7 + 3;
        }
        if (z + 2 <= zLimit) {
            stallRow(c, z, Facing.NORTH, mx);
        }
        // фонари в центральном проходе
        for (int lz = 4; lz < c.d - 3; lz += 7) {
            BlockOp at = c.g.get(mx, c.f + 1, lz);
            if (at != null && at.role() == Role.AIR) {
                c.lamp(mx, lz, 4);
            }
        }
    }

    /**
     * Ряд палаток глубиной 3 вдоль x на z..z+2, открытой стороной в сторону open; центральный проход у ворот свободен. Палатки
     * длиной 6 (иногда 3) через клетку, как в образце рынка игрока.
     */
    private static void stallRow(ComplexSite c, int z, Facing open, int mx) {
        for (int[] seg : new int[][] {{2, mx - 3}, {mx + 3, c.w - 3}}) {
            int x = seg[0];
            while (x + 2 <= seg[1]) {
                int len = x + 5 <= seg[1] && c.rnd.nextInt(5) != 0 ? 6 : 3;
                stall(c, x, len, z, open);
                x += len + 1;
            }
        }
    }

    /**
     * Палатка из образца рынка: по краям фасадные стойки из заборов с полкой между ними, у прилавка товар и станки, у задней
     * стороны полки или открытые люки (иногда место продавца на подушке), сверху полосатый навес на высоте 3.
     */
    private static void stall(ComplexSite c, int x0, int len, int z0, Facing open) {
        int dz = open == Facing.NORTH ? 1 : -1;
        int openZ = open == Facing.NORTH ? z0 : z0 + 2;
        Role[] cloth = CLOTHS[c.rnd.nextInt(CLOTHS.length)];
        int seller = c.rnd.nextInt(3) != 0 ? x0 + 1 + c.rnd.nextInt(len - 2) : -1;
        for (int u = 0; u < len; u++) {
            int x = x0 + u;
            boolean end = u == 0 || u == len - 1;
            for (int v = 0; v < 3; v++) {
                int z = openZ + v * dz;
                c.g.put(x, c.f + 3, z, v == 1 ? cloth[1] : cloth[0]);
                if (end) {
                    Role r = v == 1 ? Role.FRAME_SHELF : Role.YARD_FENCE;
                    for (int y = c.f + 1; y <= c.f + 2; y++) {
                        c.g.put(x, y, z, r, u == 0 ? Facing.WEST : Facing.EAST, Variant.NONE);
                    }
                }
            }
            if (end) {
                continue;
            }
            // прилавок: товар на уровне глаз у покупателя
            int counter = openZ + dz;
            if (c.rnd.nextInt(4) != 0) {
                if (c.rnd.nextBoolean()) {
                    c.g.put(x, c.f + 1, counter, Role.FURNITURE, Facing.SOUTH, Variant.NONE,
                            ComplexInteriors.STATIONS[c.rnd.nextInt(ComplexInteriors.STATIONS.length)]);
                } else {
                    c.g.put(x, c.f + 1, counter, GOODS[c.rnd.nextInt(GOODS.length)]);
                }
            }
            int back = openZ + 2 * dz;
            if (x == seller) {
                c.g.put(x, c.f + 1, back, Role.STAIRS, open, Variant.NONE);
                c.g.entities.add(new EntityOp(c.g.at(x, c.f + 1, back), 0.5, 0.375, 0.5, "cushion", open, "white", 0));
            } else if (c.rnd.nextInt(3) == 0) {
                c.g.put(x, c.f + 1, back, Role.SHUTTER, open, Variant.TRAPDOOR_OPEN);
                c.g.put(x, c.f + 2, back, Role.SHUTTER, open, Variant.TRAPDOOR_OPEN);
            } else {
                c.g.put(x, c.f + 1, back, Role.FRAME_SHELF, open, Variant.NONE);
                if (c.rnd.nextBoolean()) {
                    c.g.put(x, c.f + 2, back, Role.FRAME_SHELF, open, Variant.NONE);
                }
            }
        }
        // под навесом висит фонарь, в зазоре между палатками — ящики с товаром
        ComplexStyle.lit(c, x0 + len / 2, c.f + 2, openZ + dz, ComplexStyle.HANGING_LANTERN);
        if (c.rnd.nextInt(3) == 0) {
            int key = ComplexStyle.cargo(c);
            if (ComplexStyle.lit(c, x0 + len, c.f + 1, openZ + 2 * dz, key) && c.rnd.nextBoolean()) {
                ComplexStyle.lit(c, x0 + len, c.f + 2, openZ + 2 * dz, key);
            }
        }
    }
}
