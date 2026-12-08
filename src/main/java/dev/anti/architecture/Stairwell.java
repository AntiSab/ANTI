package dev.anti.architecture;

import dev.anti.config.BuildingSpec;
import dev.anti.config.Variability;
import dev.anti.core.BlockKind;
import dev.anti.core.BlockOp;
import dev.anti.core.Facing;
import dev.anti.core.Role;
import dev.anti.core.Variant;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.BiPredicate;
import java.util.function.IntUnaryOperator;

/**
 * Лестница между этажами. Предпочтительный вид — марш шириной в два блока с площадкой и поворотом на 90°:
 * первый подъём к северу, квадратная площадка из полных блоков, второй подъём вбок. Длина подъёмов зависит от высоты
 * этажа (fh ступеней на этаж), поэтому от размера дома зависит и сам марш. Если места под поворот нет — прямой
 * марш в два блока, затем в один.
 *
 * Высоты: ступень j стоит в слое S+1+j, последняя (j = fh−1) — в слое перекрытия S+fh, и её верх вровень с плитой
 * этажа выше; площадка — полный блок в слое, где заканчивается первый подъём. Над клетками, где голова упёрлась бы в
 * перекрытие, перекрытие вскрыто.
 */
final class Stairwell {
    private Stairwell() {}

    /** Площадь плана, с которой дом считается большим: ему нужна широкая лестница в два блока, малым — узкая. */
    private static final int BIG_PLAN = 200;

    /** Куда писать блоки: координаты корпуса здания. */
    interface Sink {
        void put(int x, int y, int z, Role role, Facing facing, Variant variant);

        void remove(int x, int y, int z);
    }

    /** Клетка лестницы: dy — слой над перекрытием нижнего этажа (слой 0 — само перекрытие). */
    /** groundOnly — клетка только у лестницы первого этажа (рыхлый снег и ковёр в центре винтовой). */
    record Cell(int x, int z, int dy, Role role, Facing facing, Variant variant, boolean groundOnly) {}

    /** Готовая раскладка: ступени и площадка, плюс клетки выхода на плиту (они лишь должны быть внутри здания). */
    record Spot(List<Cell> cells, List<int[]> arrival) {}

    /** Эmitter геометрии марша: один и тот же обход клеток служит и дешёвой проверке кандидата, и сборке победителя. */
    private interface Emit {
        void cell(int x, int z, int dy, Role role, Facing facing, Variant variant, boolean groundOnly);

        void arrival(int x, int z);
    }

    /** Клетки плана в маске: предикат «клетка внутри здания» — а с ним обход всех этажей и список дверей — раньше звали
     *  на каждую клетку каждого кандидата. Здесь он вызван по разу на клетку плана, дальше только чтение массива. */
    private static final class Inside {
        private final BiPredicate<Integer, Integer> test;
        private final boolean[] mask;
        private final int w;
        private final int d;

        Inside(BiPredicate<Integer, Integer> test, int w, int d) {
            this.test = test;
            this.w = w;
            this.d = d;
            this.mask = new boolean[w * d];
            for (int x = 0; x < w; x++) {
                for (int z = 0; z < d; z++) {
                    mask[x * d + z] = test.test(x, z);
                }
            }
        }

        boolean at(int x, int z) {
            // вне плана — прежний вызов предиката: как он ведёт себя за границами w × d, нам неизвестно
            return x >= 0 && z >= 0 && x < w && z < d ? mask[x * d + z] : test.test(x, z);
        }
    }

    /** Черновик кандидата: колонки марша против маски плана, ни одной аллокации на кандидата — только арифметика.
     *  Габарит (minX..maxX, minZ..maxZ) собирается здесь же: он нужен только штрафу за положение. */
    private static final class Probe implements Emit {
        private final Inside inside;
        private final int doorX;
        private final int doorZ;
        private boolean foot; // подход за нижней ступенью: у винтовой лестницы свой список подхода, её не проверяем
        boolean bad;
        int minX;
        int maxX;
        int minZ;
        int maxZ;

        Probe(Inside inside, int doorX, int doorZ) {
            this.inside = inside;
            this.doorX = doorX;
            this.doorZ = doorZ;
        }

        void reset(boolean foot) {
            this.foot = foot;
            bad = false;
            minX = Integer.MAX_VALUE;
            maxX = Integer.MIN_VALUE;
            minZ = Integer.MAX_VALUE;
            maxZ = Integer.MIN_VALUE;
        }

        @Override
        public void cell(int x, int z, int dy, Role role, Facing facing, Variant variant, boolean groundOnly) {
            // дальше можно не ходить: кандидат уже отброшен, а геометрия марша побочных эффектов не имеет
            if (bad) {
                return;
            }
            if (x < minX) {
                minX = x;
            }
            if (x > maxX) {
                maxX = x;
            }
            if (z < minZ) {
                minZ = z;
            }
            if (z > maxZ) {
                maxZ = z;
            }
            // те же условия, что проверяла fits: клетка марша внутри здания и не ближе двух клеток к двери…
            if (!inside.at(x, z) || Math.max(Math.abs(x - doorX), Math.abs(z - doorZ)) < 2) {
                bad = true;
            }
            // …и за первой ступенью есть подход: эту колонку добавляет layout, проверяем её заранее здесь
            if (foot && role == Role.STAIRS && dy == 1 && variant == Variant.NONE
                    && !inside.at(x - facing.dx, z - facing.dz)) {
                bad = true;
            }
        }

        @Override
        public void arrival(int x, int z) {
            if (bad) {
                return;
            }
            if (!inside.at(x, z)) {
                bad = true;
            }
        }
    }

    /** Сборка раскладки победителя: аллокации уже можно, раскладка на прогон одна. */
    private static final class Build implements Emit {
        final List<Cell> cells = new ArrayList<>();
        final List<int[]> arrival = new ArrayList<>();

        @Override
        public void cell(int x, int z, int dy, Role role, Facing facing, Variant variant, boolean groundOnly) {
            cells.add(new Cell(x, z, dy, role, facing, variant, groundOnly));
        }

        @Override
        public void arrival(int x, int z) {
            arrival.add(new int[] {x, z});
        }
    }

    /** Обход кольца винтовой лестницы — смещения клеток относительно начальной клетки. Считается один раз на прогон
     *  вместо списка координат на каждого кандидата; порядок обхода тот же, что был у списка. */
    private record Ring(int n, int[] dx, int[] dz) {
        static Ring of(int fh) {
            int n = fh / 2 + 1;
            int[] dx = new int[n + 2 * Math.max(0, n - 1) + Math.max(0, n - 2)];
            int[] dz = new int[dx.length];
            int i = 0;
            for (int z = 0; z >= -(n - 1); z--) { // восточная сторона, с севера на юг
                dx[i] = n - 1;
                dz[i] = z;
                i++;
            }
            for (int x = n - 2; x >= 0; x--) { // южная сторона, с востока на запад
                dx[i] = x;
                dz[i] = -(n - 1);
                i++;
            }
            for (int z = -(n - 2); z <= 0; z++) { // западная сторона, с юга на север
                dx[i] = 0;
                dz[i] = z;
                i++;
            }
            for (int x = 1; x <= n - 2; x++) { // северная сторона, с запада на восток
                dx[i] = x;
                dz[i] = 0;
                i++;
            }
            return new Ring(n, dx, dz);
        }
    }

    /** Seed для выбора вида лестницы: в строгом режиме 0 (винтовых нет), иначе seed здания. */
    static long seedOf(BuildingSpec spec) {
        return spec.variability() == Variability.STRICT ? 0 : spec.seed();
    }

    /** Колонки дверей (двери и балконные двери) в координатах корпуса: лестница держится от них подальше. */
    static java.util.List<int[]> doorColumns(Collection<BlockOp> ops, int margin) {
        java.util.List<int[]> out = new ArrayList<>();
        for (BlockOp o : ops) {
            if (o.role() == Role.DOOR || o.role() == Role.BALCONY_DOOR) {
                out.add(new int[] {o.pos().x() - margin, o.pos().z() - margin});
            }
        }
        return out;
    }

    /** То же условие, но без клеток ближе двух блоков к любой из дверей. */
    static BiPredicate<Integer, Integer> awayFromDoors(BiPredicate<Integer, Integer> base, java.util.List<int[]> doors) {
        return (x, z) -> {
            if (!base.test(x, z)) {
                return false;
            }
            for (int[] dr : doors) {
                if (Math.abs(dr[0] - x) <= 2 && Math.abs(dr[1] - z) <= 2) {
                    return false;
                }
            }
            return true;
        };
    }

    /** Ищет место: все клетки внутри здания (interior), ступени не ближе двух клеток к двери (doorX, doorZ). */
    static Spot find(BiPredicate<Integer, Integer> interior, int w, int d, int fh, int doorX, int doorZ) {
        return find(interior, w, d, fh, doorX, doorZ, false, w * d < BIG_PLAN);
    }

    /** centered: ставить марш по центру подъезда (по x у двери, по глубине в середине плана), иначе — к дальней от двери стене. */
    static Spot find(BiPredicate<Integer, Integer> interior, int w, int d, int fh, int doorX, int doorZ, boolean centered) {
        return find(interior, w, d, fh, doorX, doorZ, centered, false);
    }

    /** compact: для малых частных домов предпочтителен узкий марш в один блок, затем малый поворот; для подъездов — марш в два блока с площадкой. */
    /** Как основной поиск, но с seed: часть лестниц винтовые (по образцам игрока); 0 — без винтовых. */
    static Spot find(BiPredicate<Integer, Integer> interior, int w, int d, int fh, int doorX, int doorZ, long seed) {
        return find(interior, w, d, fh, doorX, doorZ, false, w * d < BIG_PLAN, seed);
    }

    static Spot find(BiPredicate<Integer, Integer> interior, int w, int d, int fh, int doorX, int doorZ, boolean centered,
                     boolean compact) {
        return find(interior, w, d, fh, doorX, doorZ, centered, compact, 0);
    }

    /**
     * seed != 0 выбирает вид по образцам игрока: в части случаев (при чётной высоте этажа) лестница винтовая — из плит или
     * из ступеней, с рыхлым снегом и ковром в центре на первом этаже; иначе марши с подбоем.
     */
    static Spot find(BiPredicate<Integer, Integer> interior, int w, int d, int fh, int doorX, int doorZ, boolean centered,
                     boolean compact, long seed) {
        // Кандидатов 12·w·d, и раньше для каждого строили раскладку со всеми клетками, списками и множеством занятых
        // клеток, а предикат плана вызывали на каждую клетку марша. Теперь кандидат проверяется по маске плана без
        // аллокаций, а раскладку собираем один раз — для победителя.
        Inside inside = new Inside(interior, w, d);
        Probe probe = new Probe(inside, doorX, doorZ);
        int bestScore = Integer.MAX_VALUE;
        // винтовая только узкая — кольцо 3×3 вокруг одной клетки (этаж высотой 4); при более высоких этажах кольцо шире
        int spiral = seed != 0 && fh == 4 && Math.floorMod(seed ^ (seed >>> 7), 3) == 0
                ? 10 + (int) Math.floorMod(seed >>> 3, 2) : -1;
        Ring ring = spiral >= 0 ? Ring.of(fh) : null;
        int bestVariant = -1, bestX0 = 0, bestZ0 = 0;
        for (int variant = 0; variant < 12; variant++) {
            if (variant >= 10 && variant != spiral) {
                continue;
            }
            // 0, 1 — поворот шириной 2 (восток, запад); 2 — прямой шириной 2; 3 — прямой в один блок; 4, 5 — малый поворот шириной 1
            // 8, 9 — разворот на 180° с маршами шириной 2 (предпочтителен для подъездов)
            int penalty = variant >= 10 ? -1 : compact
                    ? (variant == 3 ? 0 : variant >= 8 ? 7 : variant >= 6 ? 2 : variant >= 4 ? 3 : variant == 2 ? 6 : 9)
                    : (variant >= 8 ? 0 : variant <= 1 ? 4 : variant == 2 ? 6 : variant >= 6 ? 8 : variant >= 4 ? 9 : 12);
            for (int x0 = 0; x0 < w; x0++) {
                for (int z0 = d - 1; z0 >= 0; z0--) {
                    probe.reset(variant < 10);
                    emit(variant, x0, z0, fh, ring, probe);
                    if (probe.bad) { // габарит марша не лёг на маску плана — клетки не строим вовсе
                        continue;
                    }
                    // чем дальше от входной двери (особенно к противоположной стене), тем лучше; затем — вплотную к стенам
                    // centered: x по оси подъезда (у двери), иначе по середине стены; по глубине всегда у дальней от двери стены
                    int score = againstFarWall(probe, inside, centered ? (double) doorX : null, doorZ * 2 < d ? 1 : -1, d)
                            + penalty * 100_000; // вид марша важнее положения
                    if (score < bestScore) {
                        bestScore = score;
                        bestVariant = variant;
                        bestX0 = x0;
                        bestZ0 = z0;
                    }
                }
            }
        }
        return bestVariant < 0 ? null : layout(bestVariant, bestX0, bestZ0, fh, ring);
    }

    /**
     * Штраф за положение: лестница должна стоять вплотную к стене, противоположной входной двери (дверь на +z, значит к
     * северной), и по центру этой стены. Считается зазор до северной стены и смещение от середины стены.
     */
    private static int againstFarWall(Probe s, Inside interior, Double targetX, int dir, int d) {
        // габарит черновика — колонки всех клеток марша; у подбоя колонка та же, что у его ступени
        int minX = s.minX, maxX = s.maxX, minZ = s.minZ, maxZ = s.maxZ;
        // dir > 0: дверь с малым z, дальняя стена — с большим z; dir < 0: наоборот
        int edge = dir > 0 ? maxZ : minZ;
        int gap = 0;
        while (interior.at((minX + maxX) / 2, edge + dir * (1 + gap))) {
            gap++;
        }
        int far = dir > 0 ? d - 1 - maxZ : minZ;
        int mid = (minX + maxX) / 2;
        int l = mid, r = mid;
        while (interior.at(l - 1, edge)) {
            l--;
        }
        while (interior.at(r + 1, edge)) {
            r++;
        }
        if (targetX == null) {
            // без оси подъезда лестница жмётся в угол: вплотную к дальней стене и к ближайшей боковой
            int side = Math.min(minX - l, r - maxX);
            return gap * 1000 + side * 500 + far * 20;
        }
        double offset = Math.abs((minX + maxX) / 2.0 - targetX);
        return gap * 1000 + far * 20 + (int) Math.round(offset * 10);
    }

    /** Сколько боковых граней ступеней и площадки упирается в стену или край плана: лестница жмётся к стенам. */
    private static int contact(Spot s, BiPredicate<Integer, Integer> interior) {
        int n = 0;
        for (Cell c : s.cells()) {
            for (Facing f : Facing.SIDES) {
                if (!interior.test(c.x() + f.dx, c.z() + f.dz)) {
                    n++;
                }
            }
        }
        return n;
    }

    /** Геометрия марша для начальной клетки (x0, z0): один обход и для проверки кандидата, и для сборки раскладки. */
    private static void emit(int variant, int x0, int z0, int fh, Ring ring, Emit out) {
        if (variant >= 10) {
            emitSpiral(variant == 11, x0, z0, ring, out);
        } else {
            emitFlight(variant, x0, z0, fh, out);
        }
    }

    /**
     * Раскладка победителя от начальной клетки (x0, z0): 0 — поворот к востоку, 1 — к западу, 2 — прямой в два блока, 3 — в один,
     * 4–7 — малые, 8–9 — разворот шириной 2, 10 — винтовая из плит, 11 — винтовая из ступеней (по образцам игрока).
     * Под каждой ступенью стоит перевёрнутая ступень: подбой делает марш гладким снизу.
     */
    private static Spot layout(int variant, int x0, int z0, int fh, Ring ring) {
        Build b = new Build();
        emit(variant, x0, z0, fh, ring, b);
        List<Cell> cells = b.cells;
        if (variant >= 10) {
            return new Spot(cells, b.arrival); // подбой и подход винтовая рисует сама, их не добавляем
        }
        int raw = cells.size(); // подбой добавляем обходом исходных клеток, в прежнем порядке
        for (int i = 0; i < raw; i++) {
            Cell c = cells.get(i);
            if (c.role() == Role.STAIRS && c.dy() >= 2 && !occupied(cells, c.x(), c.z(), c.dy() - 1)) {
                cells.add(new Cell(c.x(), c.z(), c.dy() - 1, Role.STAIRS, c.facing().opposite(), Variant.STAIRS_TOP, false));
            }
        }
        // у подножия лестницы должно быть свободное место: клетка позади нижней ступени внутри здания, а не стена
        for (int i = 0; i < raw; i++) {
            Cell c = cells.get(i);
            if (c.role() == Role.STAIRS && c.dy() == 1 && c.variant() == Variant.NONE) {
                b.arrival.add(new int[] {c.x() - c.facing().dx, c.z() - c.facing().dz});
            }
        }
        return new Spot(cells, b.arrival);
    }

    /** Клетка раскладки уже занята: список короткий, линейный поиск дешевле множества из boxed Long с их хешами. */
    private static boolean occupied(List<Cell> cells, int x, int z, int dy) {
        for (int i = 0, n = cells.size(); i < n; i++) {
            Cell c = cells.get(i);
            if (c.x() == x && c.z() == z && c.dy() == dy) {
                return true;
            }
        }
        return false;
    }

    /**
     * Винтовая лестница по кольцу n×n вокруг центра (n = fh/2 + 1, высота этажа чётная): каждая клетка кольца поднимает на
     * пол-блока. Нечётные шаги — целый блок, чётные — плита (или ступень по ходу подъёма) с подпоркой снизу. Последняя клетка
     * кольца лежит на уровне перекрытия верхнего этажа; вход — на первой клетке у южной стороны. В центре на первом этаже
     * стоят рыхлый снег и ковёр над ним, над ними перекрытия вскрыты до последнего этажа. Кольцо — смещения из Ring
     * относительно начальной клетки: на каждого кандидата список координат больше не строим.
     */
    private static void emitSpiral(boolean stairs, int x0, int z0, Ring ring, Emit out) {
        int[] rx = ring.dx(), rz = ring.dz();
        int n = ring.n();
        for (int i = 0; i < rx.length; i++) {
            int px = x0 + rx[i], pz = z0 + rz[i];
            if (i % 2 == 1) {
                out.cell(px, pz, (i + 1) / 2, Role.FLOOR, Facing.NORTH, Variant.NONE, false);
                continue;
            }
            int k = i / 2;
            if (stairs) {
                int nx = x0 + rx[i + 1], nz = z0 + rz[i + 1];
                Facing travel = nx > px ? Facing.EAST : nx < px ? Facing.WEST : nz > pz ? Facing.SOUTH : Facing.NORTH;
                out.cell(px, pz, k + 1, Role.STAIRS, travel, Variant.NONE, false);
                if (k >= 1) {
                    out.cell(px, pz, k, Role.STAIRS, travel.opposite(), Variant.STAIRS_TOP, false);
                }
            } else {
                out.cell(px, pz, k + 1, Role.SILL, Facing.NORTH, Variant.SLAB_BOTTOM, false);
                if (k >= 1) {
                    out.cell(px, pz, k, Role.SILL, Facing.NORTH, Variant.SLAB_TOP, false);
                }
            }
        }
        int cx = x0 + (n - 1) / 2, cz = z0 - (n - 1) + (n - 1) / 2;
        out.cell(cx, cz, 0, Role.STAIR_SNOW, Facing.NORTH, Variant.NONE, true);
        out.cell(cx, cz, 1, Role.STAIR_CARPET, Facing.NORTH, Variant.NONE, true);
        int ex = x0 + rx[rx.length - 1], ez = z0 + rz[rx.length - 1];
        out.arrival(ex, ez);
        out.arrival(ex, ez + 1);
    }

    /** Геометрия марша: 0 — поворот к востоку, 1 — к западу, 2 — прямой в два блока, 3 — в один, 4–7 — малые,
     *  8–9 — разворот шириной 2. Клетки идут в приёмник: им проверяют кандидата и из них же собирают победителя. */
    private static void emitFlight(int variant, int x0, int z0, int fh, Emit out) {
        if (variant >= 8) {
            // разворот на 180° шириной 2: подъём, площадка на всю ширину двух маршей, обратный подъём рядом
            int m = fh / 2;
            boolean east = variant == 8;
            int bx = x0 + (east ? 2 : -2);
            for (int j = 0; j < m; j++) {
                for (int dx = 0; dx <= 1; dx++) {
                    out.cell(x0 + dx, z0 - j, 1 + j, Role.STAIRS, Facing.NORTH, Variant.NONE, false);
                }
            }
            int lx0 = east ? x0 : x0 - 2;
            for (int dx = 0; dx < 4; dx++) {
                out.cell(lx0 + dx, z0 - m, m, Role.FLOOR, Facing.NORTH, Variant.NONE, false);
            }
            int rest = fh - m;
            for (int i = 0; i < rest; i++) {
                for (int dx = 0; dx <= 1; dx++) {
                    out.cell(bx + dx, z0 - m + 1 + i, m + 1 + i, Role.STAIRS, Facing.SOUTH, Variant.NONE, false);
                }
            }
            for (int dx = 0; dx <= 1; dx++) {
                out.arrival(bx + dx, z0 - m + 1 + rest);
            }
            return;
        }
        if (variant >= 6) {
            // разворот: подъём вдоль стены, площадка 1×2, обратный подъём рядом — для высоких этажей занимает всего около fh/2 рядов
            int m = fh / 2;
            boolean east = variant == 6;
            int bx = x0 + (east ? 1 : -1);
            Facing back = Facing.SOUTH;
            for (int j = 0; j < m; j++) {
                out.cell(x0, z0 - j, 1 + j, Role.STAIRS, Facing.NORTH, Variant.NONE, false);
            }
            out.cell(x0, z0 - m, m, Role.FLOOR, Facing.NORTH, Variant.NONE, false);
            out.cell(bx, z0 - m, m, Role.FLOOR, Facing.NORTH, Variant.NONE, false);
            int rest = fh - m;
            for (int i = 0; i < rest; i++) {
                out.cell(bx, z0 - m + 1 + i, m + 1 + i, Role.STAIRS, back, Variant.NONE, false);
            }
            out.arrival(bx, z0 - m + 1 + rest);
            return;
        }
        if (variant <= 1 || variant >= 4) {
            int wd = variant <= 1 ? 2 : 1;
            boolean east = variant == 0 || variant == 4;
            int m = fh / 2;
            Facing turn = east ? Facing.EAST : Facing.WEST;
            for (int j = 0; j < m; j++) {
                for (int dx = 0; dx < wd; dx++) {
                    out.cell(x0 + dx, z0 - j, 1 + j, Role.STAIRS, Facing.NORTH, Variant.NONE, false);
                }
            }
            for (int dz = m; dz < m + wd; dz++) {
                for (int dx = 0; dx < wd; dx++) {
                    out.cell(x0 + dx, z0 - dz, m, Role.FLOOR, Facing.NORTH, Variant.NONE, false);
                }
            }
            int rest = fh - m;
            int first = east ? wd : -1;
            for (int i = 0; i < rest; i++) {
                int x = x0 + (east ? first + i : first - i);
                for (int dz = m; dz < m + wd; dz++) {
                    out.cell(x, z0 - dz, m + 1 + i, Role.STAIRS, turn, Variant.NONE, false);
                }
            }
            int endX = x0 + (east ? first + rest : first - rest);
            for (int dz = m; dz < m + wd; dz++) {
                out.arrival(endX, z0 - dz);
            }
            return;
        }
        int width = variant == 2 ? 2 : 1; // вариант 3 — один блок
        for (int j = 0; j < fh; j++) {
            for (int dx = 0; dx < width; dx++) {
                out.cell(x0 + dx, z0 - j, 1 + j, Role.STAIRS, Facing.NORTH, Variant.NONE, false);
            }
        }
        for (int dx = 0; dx < width; dx++) {
            out.arrival(x0 + dx, z0 - fh);
        }
    }

    // ------------------------------------------------------------------ вертикальная лестница

    /** Какая роль стоит в точке корпуса (координаты корпуса, абсолютная высота), или null, если там пусто. */
    interface Walls {
        Role at(int x, int y, int z);
    }

    /**
     * Вертикальная лестница-скоба (по образцу игрока «ЛЕсенка мини»): столбец из скоб у сплошной стены от пола нижнего этажа
     * до перекрытия верхнего, по fh скоб на этаж. x, z — клетка скобы, facing — куда она смотрит (в комнату), стена за ней —
     * с противоположной стороны. Клетка перед скобой на каждом этаже — подход и выход на этаж.
     */
    record Ladder(int x, int z, Facing facing) {
        int wallX() {
            return x - facing.dx;
        }

        int wallZ() {
            return z - facing.dz;
        }
    }

    /** Окна, которые можно заделать стеной, если сплошной стены для скобы нет (панели, ставни). */
    private static boolean pluggable(Role r) {
        return r == Role.WINDOW || r == Role.WINDOW_PANE || r == Role.SHUTTER;
    }

    /** Сплошной блок стены: скоба держится только на таком. */
    private static boolean solidWall(Role r) {
        return r != null && r.kind() == BlockKind.FULL_BLOCK && r != Role.WINDOW && r != Role.STAIR_SNOW
                && r != Role.WATER && r != Role.PATH && r != Role.PLANT && r != Role.LAMP;
    }

    /**
     * Место для вертикальной лестницы в доме, где марш не поместился: клетка пола у стены, перед ней — свободная клетка
     * пола (подход и выход), клетки столбца свободны (кроме перекрытий, их вскроет build), а стена за скобой на всю высоту
     * сплошная — без дверей и проёмов. Окна на этой стене не нужны: предпочитается стена без окон, а если такой нет, окна
     * за скобой заделываются стеной. Подальше от входной двери, у угла.
     *
     * @param interior  клетки пола внутри здания (координаты корпуса)
     * @param doors     колонки дверей (doorColumns): скоба и подход держатся от них не ближе двух клеток
     * @param slabY     высота перекрытия под этажом k
     */
    static Ladder findLadder(BiPredicate<Integer, Integer> interior, Walls walls, java.util.List<int[]> doors, IntUnaryOperator slabY,
                             int floors, int w, int d) {
        if (floors < 2) {
            return null;
        }
        int lo = slabY.applyAsInt(0) + 1, hi = slabY.applyAsInt(floors - 1);
        // отметки перекрытий считаем один раз на прогон: раньше slabY звали по floors раз на каждый y каждого кандидата
        boolean[] slabAt = new boolean[Math.max(0, hi - lo + 1)];
        for (int k = 1; k < floors; k++) {
            int y = slabY.applyAsInt(k);
            if (y >= lo && y <= hi) {
                slabAt[y - lo] = true;
            }
        }

        for (boolean strict : new boolean[] {true, false}) {
            Ladder best = null;
            long bestScore = Long.MAX_VALUE;
            for (int x = 0; x < w; x++) {
                for (int z = 0; z < d; z++) {
                    if (!interior.test(x, z) || nearDoor(doors, x, z)) {
                        continue;
                    }
                    for (Facing f : Facing.SIDES) {
                        int fx = x + f.dx, fz = z + f.dz, bx = x - f.dx, bz = z - f.dz;
                        if (!interior.test(fx, fz) || interior.test(bx, bz) || strict && nearDoor(doors, fx, fz)) {
                            continue;
                        }
                        int windows = 0;
                        boolean ok = true;
                        for (int y = lo; y <= hi && ok; y++) {
                            Role here = walls.at(x, y, z);
                            boolean slab = slabAt[y - lo]; // перекрытие под этим этажом: отметки посчитаны выше
                            ok = here == null || here == Role.AIR || slab && here.kind() == BlockKind.FULL_BLOCK;
                            Role behind = walls.at(bx, y, bz);
                            if (!solidWall(behind)) {
                                ok &= pluggable(behind);
                                windows += 1;
                            }
                            // окна в глубине толстой стены тоже не нужны за скобой
                            for (int i = 1; i <= 2; i++) {
                                Role deeper = walls.at(bx - f.dx * i, y, bz - f.dz * i);
                                windows += deeper != null && (deeper == Role.WINDOW || deeper == Role.WINDOW_PANE) ? 1 : 0;
                            }
                        }
                        if (!ok) {
                            continue;
                        }
                        // чем дальше от дверей и чем ближе к углу (меньше свободных соседей), тем лучше
                        int near = 8;
                        for (int[] dr : doors) {
                            near = Math.min(near, Math.max(Math.abs(dr[0] - x), Math.abs(dr[1] - z)));
                        }
                        int open = 0;
                        for (Facing g : Facing.SIDES) {
                            open += interior.test(x + g.dx, z + g.dz) ? 1 : 0;
                        }
                        long score = windows * 1_000_000L - near * 1000L + open * 10L;
                        if (score < bestScore) {
                            bestScore = score;
                            best = new Ladder(x, z, f);
                        }
                    }
                }
            }
            if (best != null) {
                return best;
            }
        }
        return null;
    }

    private static boolean nearDoor(java.util.List<int[]> doors, int x, int z) {
        for (int[] dr : doors) {
            if (Math.max(Math.abs(dr[0] - x), Math.abs(dr[1] - z)) < 2) {
                return true;
            }
        }
        return false;
    }

    /**
     * Строит вертикальную лестницу: скобы на всю высоту между перекрытиями (верхняя скоба — в проёме перекрытия, вровень с
     * полом этажа выше), а окна на стене за ними заделываются сплошным блоком.
     */
    static void buildLadder(Sink out, Walls walls, Ladder l, IntUnaryOperator slabY, int floors) {
        int lo = slabY.applyAsInt(0) + 1, hi = slabY.applyAsInt(floors - 1);
        for (int y = lo; y <= hi; y++) {
            out.put(l.x(), y, l.z(), Role.LADDER, l.facing(), Variant.NONE);
            if (pluggable(walls.at(l.wallX(), y, l.wallZ()))) {
                out.put(l.wallX(), y, l.wallZ(), Role.FACADE_PRIMARY, Facing.NORTH, Variant.NONE);
            }
        }
    }

    /**
     * Запасной вариант, когда обычный марш не поместился: вертикальная лестница у сплошной стены. Дом с несколькими
     * этажами не остаётся без подъёма наверх. Возвращает false, если и скобе места нет.
     */
    static boolean ladderInstead(Sink out, Walls walls, BiPredicate<Integer, Integer> interior, java.util.List<int[]> doors,
                                 IntUnaryOperator slabY, int floors, int w, int d) {
        Ladder l = findLadder(interior, walls, doors, slabY, floors, w, d);
        if (l == null) {
            return false;
        }
        buildLadder(out, walls, l, slabY, floors);
        return true;
    }

    /** Строит лестницы между этажами 0..floors−1; slabY(k) — высота перекрытия под этажом k. */
    static void build(Sink out, Spot s, IntUnaryOperator slabY, int fh, int floors) {
        for (int k = 0; k + 1 < floors; k++) {
            int y0 = slabY.applyAsInt(k);
            int ceiling = slabY.applyAsInt(k + 1);
            for (Cell c : s.cells()) {
                // над ступенями запас воздуха не меньше двух блоков с запасом: перекрытие вскрыто над последними пятью слоями подъёма
                if (c.dy() > fh - 5 && !c.groundOnly()) {
                    out.remove(c.x(), ceiling, c.z());
                }
                // центр винтовой: сквозной пролёт с первого до последнего этажа над рыхлым снегом и ковром
                if (c.role() == Role.STAIR_SNOW) {
                    out.remove(c.x(), ceiling, c.z());
                }
            }
            for (Cell c : s.cells()) {
                if (c.groundOnly() && k > 0) {
                    continue; // снег и ковёр только на первом этаже
                }
                out.put(c.x(), y0 + c.dy(), c.z(), c.role(), c.facing(), c.variant());
            }
        }
    }
}
