package dev.anti.config;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Лепка объёма: список операций над исходным прямоугольным корпусом. Операции хранятся текстом
 * («p.E.12.0.99_u.3_w.S.10.8.2.6»), поэтому форма переезжает вместе с остальными настройками дома:
 * в команду, в сохранённые настройки меню и обратно. Предела на вытягивание нет — только высота мира.
 *
 * Операции (стороны S — юг, +z, N — север, E — восток, +x, W — запад; этажи считаются с 0, «до» не включается):
 *  p.side.n.k0.k1        тянуть сторону на n блоков на этажах k0..k1 (n &lt; 0 — срезать, n &gt; 0 — выдвинуть)
 *  u.n                   надстроить n этажей над самыми высокими частями (n &lt; 0 — снести верхние этажи)
 *  w.side.len.width.off.floors  крыло длиной len и шириной width у стороны, со смещением off, высотой floors этажей
 *  n.side.depth.width.off.k0.k1 выемка (ниша, проход, арка) глубиной depth в стороне здания
 *  b.x0.z0.x1.z1.k0.k1   добавить параллелепипед (координаты от угла исходного корпуса)
 *  c.x0.z0.x1.z1.k0.k1   вырезать параллелепипед
 */
public final class Sculpt {
    public static final Sculpt EMPTY = new Sculpt(List.of());

    /** Операция лепки: тип, сторона (или 0) и числовые параметры. */
    public record Op(char kind, char side, int[] v) {
        public String toText() {
            StringBuilder sb = new StringBuilder().append(kind);
            if (side != 0) {
                sb.append('.').append(side);
            }
            for (int n : v) {
                sb.append('.').append(n);
            }
            return sb.toString();
        }

        /** Короткое описание для списка в меню. */
        public String label() {
            return switch (kind) {
                case 'p' -> (v[0] >= 0 ? "Тянуть +" : "Срезать ") + v[0] + " · " + sideName(side) + " · эт. " + (v[1] + 1)
                        + "–" + (v[2] >= 999 ? "верх" : String.valueOf(v[2]));
                case 'u' -> v[0] >= 0 ? "Надстроить +" + v[0] + " эт." : "Снести " + (-v[0]) + " эт.";
                case 'w' -> "Крыло " + v[0] + "×" + v[1] + " · " + sideName(side) + " · " + v[3] + " эт.";
                case 'n' -> "Выемка " + v[0] + "×" + v[1] + " · " + sideName(side);
                case 'b' -> "Объём " + (v[2] - v[0] + 1) + "×" + (v[3] - v[1] + 1);
                default -> "Вырез " + (v[2] - v[0] + 1) + "×" + (v[3] - v[1] + 1);
            };
        }
    }

    /** Итог лепки: клетки плана по этажам; координаты сдвинуты так, что минимальные x и z равны 0. */
    public static final class Shape {
        private final int w, d, floors;
        private final boolean[] cells;

        Shape(int w, int d, int floors, boolean[] cells) {
            this.w = w;
            this.d = d;
            this.floors = floors;
            this.cells = cells;
        }

        /** Контур с отдельной маской первого этажа (например, с проездом-аркой); выше — общая маска. */
        public static Shape fromMasks(boolean[][] ground, boolean[][] upper, int floors) {
            Shape s = fromMask(upper, floors);
            int w = upper.length, d = upper[0].length;
            for (int z = 0; z < d; z++) {
                for (int x = 0; x < w; x++) {
                    s.cells[z * w + x] = ground[x][z];
                }
            }
            return s;
        }

        /** Контур, заданный маской каждого этажа: byFloor[k][x][z]. */
        public static Shape fromLevels(int w, int d, int floors, boolean[][][] byFloor) {
            boolean[] c = new boolean[w * d * floors];
            for (int k = 0; k < floors; k++) {
                for (int z = 0; z < d; z++) {
                    for (int x = 0; x < w; x++) {
                        c[(k * d + z) * w + x] = byFloor[k][x][z];
                    }
                }
            }
            return new Shape(w, d, floors, c);
        }

        /** Контур из готовой маски плана: один и тот же на всех этажах. */
        public static Shape fromMask(boolean[][] mask, int floors) {
            int w = mask.length, d = mask[0].length;
            boolean[] c = new boolean[w * d * floors];
            for (int k = 0; k < floors; k++) {
                for (int z = 0; z < d; z++) {
                    for (int x = 0; x < w; x++) {
                        c[(k * d + z) * w + x] = mask[x][z];
                    }
                }
            }
            return new Shape(w, d, floors, c);
        }

        public int width() { return w; }

        public int depth() { return d; }

        public int floors() { return floors; }

        public boolean has(int x, int z, int k) {
            if (x < 0 || z < 0 || k < 0 || x >= w || z >= d || k >= floors) {
                return false;
            }
            return cells[(k * d + z) * w + x];
        }
    }

    private final List<Op> ops;
    private final int[] base; // исходный корпус {ширина, глубина, этажи}, зафиксированный проверкой; null — берётся из параметров

    private Sculpt(List<Op> ops) {
        this(ops, null);
    }

    private Sculpt(List<Op> ops, int[] base) {
        this.ops = ops;
        this.base = base;
    }

    /** Та же лепка, привязанная к исходному корпусу: после проверки размеры здания уже итоговые, а не исходные. */
    public Sculpt withBase(int w, int d, int floors) {
        return base != null ? this : new Sculpt(ops, new int[] {w, d, floors});
    }

    public List<Op> ops() { return ops; }

    public boolean isEmpty() { return ops.isEmpty(); }

    public Sculpt with(Op op) {
        List<Op> next = new ArrayList<>(ops);
        next.add(op);
        return new Sculpt(List.copyOf(next), base);
    }

    public Sculpt without(int index) {
        if (index < 0 || index >= ops.size()) {
            return this;
        }
        List<Op> next = new ArrayList<>(ops);
        next.remove(index);
        return new Sculpt(List.copyOf(next), base);
    }

    public Sculpt withoutLast() {
        return without(ops.size() - 1);
    }

    public String toText() {
        StringBuilder sb = new StringBuilder();
        if (base != null) {
            sb.append("s.").append(base[0]).append('.').append(base[1]).append('.').append(base[2]);
        }
        for (Op op : ops) {
            if (sb.length() > 0) {
                sb.append('_');
            }
            sb.append(op.toText());
        }
        return sb.toString();
    }

    public static Op pull(char side, int n, int k0, int k1) { return new Op('p', side, new int[] {n, k0, k1}); }

    public static Op raise(int n) { return new Op('u', (char) 0, new int[] {n}); }

    public static Op wing(char side, int len, int width, int off, int floors) {
        return new Op('w', side, new int[] {len, width, off, floors});
    }

    public static Op notch(char side, int depth, int width, int off, int k0, int k1) {
        return new Op('n', side, new int[] {depth, width, off, k0, k1});
    }

    /** Разбор текста операций; пустая строка — пустая лепка. */
    public static Sculpt parse(String text) {
        if (text == null || text.isBlank() || text.equals("-")) {
            return EMPTY;
        }
        List<Op> list = new ArrayList<>();
        int[] base = null;
        for (String token : text.trim().split("_")) {
            String[] f = token.split("\\.");
            if (f[0].equals("s") && f.length == 4) {
                try {
                    base = new int[] {Integer.parseInt(f[1]), Integer.parseInt(f[2]), Integer.parseInt(f[3])};
                } catch (NumberFormatException e) {
                    throw new IllegalArgumentException("не понял исходный корпус «" + token + "»");
                }
                continue;
            }
            if (f.length == 0 || f[0].length() != 1) {
                throw new IllegalArgumentException("не понял операцию «" + token + "»");
            }
            char kind = f[0].charAt(0);
            boolean sided = kind == 'p' || kind == 'w' || kind == 'n';
            int need = switch (kind) {
                case 'p' -> 3;
                case 'u' -> 1;
                case 'w' -> 4;
                case 'n' -> 5;
                case 'b', 'c' -> 6;
                default -> throw new IllegalArgumentException("неизвестная операция «" + token + "»");
            };
            int start = sided ? 2 : 1;
            if (f.length != start + need) {
                throw new IllegalArgumentException("операция «" + token + "»: нужно " + need + " чисел");
            }
            char side = 0;
            if (sided) {
                String s = f[1].toUpperCase(Locale.ROOT);
                if (s.length() != 1 || "SNEW".indexOf(s.charAt(0)) < 0) {
                    throw new IllegalArgumentException("сторона в «" + token + "» — S, N, E или W");
                }
                side = s.charAt(0);
            }
            int[] v = new int[need];
            for (int i = 0; i < need; i++) {
                try {
                    v[i] = Integer.parseInt(f[start + i]);
                } catch (NumberFormatException e) {
                    throw new IllegalArgumentException("в «" + token + "» ожидалось целое число, а не «" + f[start + i] + "»");
                }
            }
            list.add(new Op(kind, side, v));
        }
        return new Sculpt(List.copyOf(list), base);
    }

    // ---------------------------------------------------------------- вычисление формы

    /** Растущая сетка клеток со смещением начала координат. */
    private static final class Grid {
        int minX, minZ, w, d, h;
        boolean[] c;

        Grid(int w, int d, int h) {
            this.w = w;
            this.d = d;
            this.h = h;
            c = new boolean[w * d * h];
            for (int i = 0; i < c.length; i++) {
                c[i] = true;
            }
        }

        boolean get(int x, int z, int k) {
            int lx = x - minX, lz = z - minZ;
            if (lx < 0 || lz < 0 || lx >= w || lz >= d || k < 0 || k >= h) {
                return false;
            }
            return c[(k * d + lz) * w + lx];
        }

        void set(int x, int z, int k, boolean v) {
            if (k < 0) {
                return;
            }
            if (v) {
                grow(x, z, k);
            }
            int lx = x - minX, lz = z - minZ;
            if (lx < 0 || lz < 0 || lx >= w || lz >= d || k >= h) {
                return;
            }
            c[(k * d + lz) * w + lx] = v;
        }

        void grow(int x, int z, int k) {
            int nMinX = Math.min(minX, x), nMinZ = Math.min(minZ, z);
            int nMaxX = Math.max(minX + w - 1, x), nMaxZ = Math.max(minZ + d - 1, z);
            int nh = Math.max(h, k + 1);
            if (nMinX == minX && nMinZ == minZ && nMaxX == minX + w - 1 && nMaxZ == minZ + d - 1 && nh == h) {
                return;
            }
            int nw = nMaxX - nMinX + 1, nd = nMaxZ - nMinZ + 1;
            if ((long) nw * nd * nh > 64_000_000L) {
                throw new IllegalArgumentException("лепка слишком велика для расчёта (" + nw + "×" + nd + "×" + nh + ")");
            }
            boolean[] n = new boolean[nw * nd * nh];
            for (int kk = 0; kk < h; kk++) {
                for (int zz = 0; zz < d; zz++) {
                    for (int xx = 0; xx < w; xx++) {
                        if (c[(kk * d + zz) * w + xx]) {
                            n[(kk * nd + (zz + minZ - nMinZ)) * nw + (xx + minX - nMinX)] = true;
                        }
                    }
                }
            }
            minX = nMinX;
            minZ = nMinZ;
            w = nw;
            d = nd;
            h = nh;
            c = n;
        }

        /** Габариты занятых клеток: {minX, minZ, maxX, maxZ, этажей}; null, если пусто. */
        int[] bounds() {
            int x0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE, top = 0;
            for (int k = 0; k < h; k++) {
                for (int z = 0; z < d; z++) {
                    for (int x = 0; x < w; x++) {
                        if (c[(k * d + z) * w + x]) {
                            x0 = Math.min(x0, x + minX);
                            x1 = Math.max(x1, x + minX);
                            z0 = Math.min(z0, z + minZ);
                            z1 = Math.max(z1, z + minZ);
                            top = Math.max(top, k + 1);
                        }
                    }
                }
            }
            return top == 0 ? null : new int[] {x0, z0, x1, z1, top};
        }
    }

    /**
     * Применяет операции к исходному корпусу baseW×baseD×baseFloors.
     * @throws IllegalArgumentException если форма опустела или слишком велика
     */
    public Shape build(int baseW, int baseD, int baseFloors) {
        int[] b0 = base != null ? base : new int[] {baseW, baseD, baseFloors};
        Grid g = new Grid(Math.max(1, b0[0]), Math.max(1, b0[1]), Math.max(1, b0[2]));
        for (Op op : ops) {
            apply(g, op);
            if (g.bounds() == null) {
                throw new IllegalArgumentException("лепка убрала всё здание");
            }
        }
        int[] b = g.bounds();
        int w = b[2] - b[0] + 1, d = b[3] - b[1] + 1, h = b[4];
        boolean[] cells = new boolean[w * d * h];
        for (int k = 0; k < h; k++) {
            for (int z = 0; z < d; z++) {
                for (int x = 0; x < w; x++) {
                    cells[(k * d + z) * w + x] = g.get(x + b[0], z + b[1], k);
                }
            }
        }
        return new Shape(w, d, h, cells);
    }

    /**
     * Где исходный корпус в итоговой форме: {x, z} наименьшего угла формы в координатах исходного корпуса (≤ 0, если
     * лепка выдвинула здание на запад или север). Координата операции = координата в форме + это смещение.
     */
    public int[] origin(int baseW, int baseD, int baseFloors) {
        int[] b0 = base != null ? base : new int[] {baseW, baseD, baseFloors};
        Grid g = new Grid(Math.max(1, b0[0]), Math.max(1, b0[1]), Math.max(1, b0[2]));
        for (Op op : ops) {
            apply(g, op);
        }
        int[] b = g.bounds();
        return b == null ? new int[] {0, 0} : new int[] {b[0], b[1]};
    }

    /** Та же лепка с ещё одной операцией в конце. */
    public static String append(String text, Op op) {
        return text == null || text.isBlank() ? op.toText() : text + "_" + op.toText();
    }

    public static Op box(boolean add, int x0, int z0, int x1, int z1, int k0, int k1) {
        return new Op(add ? 'b' : 'c', (char) 0, new int[] {x0, z0, x1, z1, k0, k1});
    }

    private static void apply(Grid g, Op op) {
        int[] v = op.v();
        switch (op.kind()) {
            case 'p' -> pull(g, op.side(), v[0], v[1], v[2]);
            case 'u' -> raise(g, v[0]);
            case 'w' -> wing(g, op.side(), v[0], v[1], v[2], v[3]);
            case 'n' -> notch(g, op.side(), v[0], v[1], v[2], v[3], v[4]);
            case 'b' -> fill(g, v[0], v[1], v[2], v[3], v[4], v[5], true);
            case 'c' -> fill(g, v[0], v[1], v[2], v[3], v[4], v[5], false);
            default -> { }
        }
    }

    private static void fill(Grid g, int x0, int z0, int x1, int z1, int k0, int k1, boolean on) {
        int ax0 = Math.min(x0, x1), ax1 = Math.max(x0, x1), az0 = Math.min(z0, z1), az1 = Math.max(z0, z1);
        for (int k = Math.max(0, k0); k < k1; k++) {
            for (int z = az0; z <= az1; z++) {
                for (int x = ax0; x <= ax1; x++) {
                    g.set(x, z, k, on);
                }
            }
        }
    }

    private static int dx(char side) { return side == 'E' ? 1 : side == 'W' ? -1 : 0; }

    private static int dz(char side) { return side == 'S' ? 1 : side == 'N' ? -1 : 0; }

    /** Тянет сторону: в каждой строке (или столбце) этажа крайняя клетка сдвигается на n блоков наружу или внутрь. */
    private static void pull(Grid g, char side, int n, int k0, int k1) {
        if (n == 0) {
            return;
        }
        int dx = dx(side), dz = dz(side);
        int[] b = g.bounds();
        int kEnd = Math.min(k1, g.h);
        int lo = dx != 0 ? b[1] : b[0];
        int hi = dx != 0 ? b[3] : b[2];
        for (int k = Math.max(0, k0); k < kEnd; k++) {
            for (int line = lo; line <= hi; line++) {
                int ex = Integer.MIN_VALUE, ez = Integer.MIN_VALUE;
                // крайняя клетка линии в направлении тяги
                int from = dx != 0 ? b[0] : b[1], to = dx != 0 ? b[2] : b[3];
                int step = (dx + dz) > 0 ? -1 : 1;
                for (int a = (step < 0 ? to : from); step < 0 ? a >= from : a <= to; a += step) {
                    int x = dx != 0 ? a : line, z = dx != 0 ? line : a;
                    if (g.get(x, z, k)) {
                        ex = x;
                        ez = z;
                        break;
                    }
                }
                if (ex == Integer.MIN_VALUE) {
                    continue;
                }
                if (n > 0) {
                    for (int i = 1; i <= n; i++) {
                        g.set(ex + dx * i, ez + dz * i, k, true);
                    }
                } else {
                    for (int i = 0; i < -n; i++) {
                        g.set(ex - dx * i, ez - dz * i, k, false);
                    }
                }
            }
        }
    }

    private static void raise(Grid g, int n) {
        int[] b = g.bounds();
        int top = b[4];
        if (n > 0) {
            for (int z = b[1]; z <= b[3]; z++) {
                for (int x = b[0]; x <= b[2]; x++) {
                    if (g.get(x, z, top - 1)) {
                        for (int i = 0; i < n; i++) {
                            g.set(x, z, top + i, true);
                        }
                    }
                }
            }
        } else if (n < 0) {
            int keep = Math.max(1, top + n);
            for (int k = keep; k < top; k++) {
                for (int z = b[1]; z <= b[3]; z++) {
                    for (int x = b[0]; x <= b[2]; x++) {
                        g.set(x, z, k, false);
                    }
                }
            }
        }
    }

    private static void wing(Grid g, char side, int len, int width, int off, int floors) {
        if (len <= 0 || width <= 0 || floors <= 0) {
            return;
        }
        int[] b = g.bounds();
        switch (side) {
            case 'S' -> fill(g, b[0] + off, b[3] + 1, b[0] + off + width - 1, b[3] + len, 0, floors, true);
            case 'N' -> fill(g, b[0] + off, b[1] - len, b[0] + off + width - 1, b[1] - 1, 0, floors, true);
            case 'E' -> fill(g, b[2] + 1, b[1] + off, b[2] + len, b[1] + off + width - 1, 0, floors, true);
            default -> fill(g, b[0] - len, b[1] + off, b[0] - 1, b[1] + off + width - 1, 0, floors, true);
        }
    }

    private static void notch(Grid g, char side, int depth, int width, int off, int k0, int k1) {
        if (depth <= 0 || width <= 0) {
            return;
        }
        int[] b = g.bounds();
        switch (side) {
            case 'S' -> fill(g, b[0] + off, b[3] - depth + 1, b[0] + off + width - 1, b[3], k0, k1, false);
            case 'N' -> fill(g, b[0] + off, b[1], b[0] + off + width - 1, b[1] + depth - 1, k0, k1, false);
            case 'E' -> fill(g, b[2] - depth + 1, b[1] + off, b[2], b[1] + off + width - 1, k0, k1, false);
            default -> fill(g, b[0], b[1] + off, b[0] + depth - 1, b[1] + off + width - 1, k0, k1, false);
        }
    }

    public static String sideName(char side) {
        return switch (side) {
            case 'S' -> "юг";
            case 'N' -> "север";
            case 'E' -> "восток";
            default -> "запад";
        };
    }
}
