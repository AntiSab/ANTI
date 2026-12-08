package dev.anti.client;

import dev.anti.core.BlockOp;
import dev.anti.core.Facing;
import dev.anti.core.Pos;
import dev.anti.core.Role;

import java.util.Arrays;
import java.util.BitSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Геометрия голограммы: только внешняя оболочка постройки. Грань блока попадает в голограмму, если от неё по прямой
 * наружу нет других блоков (её видно снаружи вдоль одной из шести осей); комнаты, перекрытия и мебель внутри не
 * рисуются вовсе. Заливка — полупрозрачные грани, контур — рёбра, где видимая поверхность переламывается или
 * кончается; на ровной стене сетки по блокам нет, видны углы, проёмы, карнизы и уступы.
 * Координаты — от base (наименьший угол постройки), чтобы float не терял точность вдали от нуля мира.
 */
final class HologramMesh {
    /** Грань сдвинута внутрь блока, чтобы линии контура на её краю не мерцали поверх заливки. */
    private static final float INSET = 0.004f;
    private static final int[][] DIRS = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

    final Pos base;
    final int sizeX;
    final int sizeY;
    final int sizeZ;
    /** По 4 вершины (x, y, z) на грань. */
    final float[] faces;
    /** По 2 вершины (x, y, z) на ребро. */
    final float[] lines;
    final int blocks;

    private HologramMesh(Pos base, int sizeX, int sizeY, int sizeZ, float[] faces, float[] lines, int blocks) {
        this.base = base;
        this.sizeX = sizeX;
        this.sizeY = sizeY;
        this.sizeZ = sizeZ;
        this.faces = faces;
        this.lines = lines;
        this.blocks = blocks;
    }

    /** Та же сетка, сдвинутая целиком: квартал двигается без пересчёта каждой части. */
    HologramMesh translated(int dx, int dy, int dz) {
        return new HologramMesh(base.add(dx, dy, dz), sizeX, sizeY, sizeZ, faces, lines, blocks);
    }

    int faceCount() {
        return faces.length / 12;
    }

    int lineCount() {
        return lines.length / 6;
    }

    /** Сетка по блокам постройки в мире; воздух (вырезы, срезанный рельеф) не показывается. */
    static HologramMesh of(List<BlockOp> ops) {
        return of(ops, 1);
    }

    /**
     * Упрощённая сетка: постройка собрана из кубов cell×cell×cell (куб занят, если в нём есть хоть один блок). Граней и
     * рёбер в разы меньше, а силуэт, проёмы дворов и высоты частей узнаются; нижний угол — там же, где у полной.
     */
    static HologramMesh of(List<BlockOp> ops, int cell) {
        int x0 = Integer.MAX_VALUE, y0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE;
        int x1 = Integer.MIN_VALUE, y1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
        for (BlockOp op : ops) {
            if (op.role() == Role.AIR) {
                continue;
            }
            Pos p = op.pos();
            x0 = Math.min(x0, p.x());
            y0 = Math.min(y0, p.y());
            z0 = Math.min(z0, p.z());
            x1 = Math.max(x1, p.x());
            y1 = Math.max(y1, p.y());
            z1 = Math.max(z1, p.z());
        }
        if (x0 > x1) {
            return new HologramMesh(Pos.ORIGIN, 0, 0, 0, new float[0], new float[0], 0);
        }
        Grid grid = new Grid(x1 - x0 + 1, y1 - y0 + 1, z1 - z0 + 1);
        for (BlockOp op : ops) {
            if (op.role() == Role.AIR) {
                grid.clear(op.pos().x() - x0, op.pos().y() - y0, op.pos().z() - z0);
            } else {
                grid.set(op.pos().x() - x0, op.pos().y() - y0, op.pos().z() - z0);
            }
        }
        int blocks = grid.bits.cardinality();
        if (cell > 1) {
            Grid coarse = new Grid(Math.ceilDiv(grid.sx, cell), Math.ceilDiv(grid.sy, cell), Math.ceilDiv(grid.sz, cell));
            for (int i = grid.bits.nextSetBit(0); i >= 0; i = grid.bits.nextSetBit(i + 1)) {
                int z = i % grid.sz, y = i / grid.sz % grid.sy, x = i / grid.sz / grid.sy;
                coarse.set(x / cell, y / cell, z / cell);
            }
            grid = coarse;
        }
        FloatList faces = new FloatList();
        FloatList lines = new FloatList();
        Set<Long> edges = new HashSet<>();
        BitSet[] outer = grid.outerFaces();
        for (int x = 0; x < grid.sx; x++) {
            for (int y = 0; y < grid.sy; y++) {
                for (int z = 0; z < grid.sz; z++) {
                    if (!grid.solid(x, y, z)) {
                        continue;
                    }
                    for (int k = 0; k < DIRS.length; k++) {
                        int[] d = DIRS[k];
                        if (!outer[k].get(grid.index(x, y, z))) {
                            continue; // грань внутри постройки или закрыта другими блоками снаружи
                        }
                        face(faces, x, y, z, d, cell);
                        for (int[] e : DIRS) {
                            if (e[0] * d[0] + e[1] * d[1] + e[2] * d[2] != 0) {
                                continue; // ребро лежит в плоскости грани: только направления поперёк нормали
                            }
                            int nx = x + e[0], ny = y + e[1], nz = z + e[2];
                            if (grid.solid(nx, ny, nz) && outer[k].get(grid.index(nx, ny, nz))) {
                                continue; // видимая поверхность ровно продолжается в соседнем блоке — ребра нет
                            }
                            edge(lines, edges, x, y, z, d, e, cell);
                        }
                    }
                }
            }
        }
        return new HologramMesh(new Pos(x0, y0, z0), x1 - x0 + 1, y1 - y0 + 1, z1 - z0 + 1, faces.toArray(), lines.toArray(), blocks);
    }

    /**
     * Габариты постройки: коробка от min до max (клетки включительно) — шесть полупрозрачных граней и двенадцать рёбер.
     * Блоки не перебираются, поэтому схема двигается мгновенно и на слабом компьютере.
     */
    static HologramMesh outline(Pos min, Pos max) {
        int sx = max.x() - min.x() + 1, sy = max.y() - min.y() + 1, sz = max.z() - min.z() + 1;
        int[] size = {sx, sy, sz};
        FloatList faces = new FloatList();
        FloatList lines = new FloatList();
        for (int[] d : DIRS) {
            int axis = d[0] != 0 ? 0 : d[1] != 0 ? 1 : 2;
            int u = (axis + 1) % 3;
            int v = (axis + 2) % 3;
            float plane = d[axis] > 0 ? size[axis] - INSET : INSET;
            float[][] corners = {{0, 0}, {1, 0}, {1, 1}, {0, 1}};
            for (float[] c : corners) {
                float[] p = new float[3];
                p[axis] = plane;
                p[u] = c[0] * size[u];
                p[v] = c[1] * size[v];
                faces.add(p[0], p[1], p[2]);
            }
        }
        // рёбра: вдоль каждой оси по четыре, на углах двух других
        for (int along = 0; along < 3; along++) {
            int u = (along + 1) % 3;
            int v = (along + 2) % 3;
            for (int a = 0; a <= 1; a++) {
                for (int b = 0; b <= 1; b++) {
                    float[] s = new float[3];
                    s[u] = a * size[u];
                    s[v] = b * size[v];
                    float[] e = s.clone();
                    e[along] = size[along];
                    lines.add(s[0], s[1], s[2]);
                    lines.add(e[0], e[1], e[2]);
                }
            }
        }
        return new HologramMesh(min, sx, sy, sz, faces.toArray(), lines.toArray(), 0);
    }

    /**
     * Стрелка на земле у входа: от клетки перед входом в сторону дома (toward). По ней видно, где у схемы вход и куда она
     * повёрнута, когда сама схема показана упрощённо. Только линии, от base = клетка перед входом.
     */
    static HologramMesh arrow(Pos target, Facing toward) {
        float y = 0.06f;
        float cx = 0.5f, cz = 0.5f;
        float dx = toward.dx, dz = toward.dz;
        float px = -dz, pz = dx; // поперёк стрелки
        float tx = cx - 3 * dx, tz = cz - 3 * dz; // хвост — снаружи, в трёх блоках от входа
        float hx = cx + dx, hz = cz + dz; // острие — у самого входа
        FloatList lines = new FloatList();
        lines.add(tx, y, tz);
        lines.add(hx, y, hz);
        for (int side = -1; side <= 1; side += 2) {
            lines.add(hx, y, hz);
            lines.add(hx - 1.2f * dx + side * 0.9f * px, y, hz - 1.2f * dz + side * 0.9f * pz);
        }
        return new HologramMesh(target, 1, 1, 1, new float[0], lines.toArray(), 0);
    }

    /** Грань клетки (x, y, z) размером cell со стороны d: четыре угла квадрата на плоскости, чуть утопленного внутрь. */
    private static void face(FloatList out, int x, int y, int z, int[] d, int cell) {
        int axis = d[0] != 0 ? 0 : d[1] != 0 ? 1 : 2;
        int sign = d[axis];
        int u = (axis + 1) % 3;
        int v = (axis + 2) % 3;
        int[] at = {x * cell, y * cell, z * cell};
        float[][] corners = {{0, 0}, {1, 0}, {1, 1}, {0, 1}};
        for (float[] c : corners) {
            float[] p = {at[0], at[1], at[2]};
            p[axis] += sign > 0 ? cell - INSET : INSET;
            p[u] += c[0] * cell;
            p[v] += c[1] * cell;
            out.add(p[0], p[1], p[2]);
        }
    }

    /** Ребро грани d клетки (x, y, z) на её краю со стороны e; одинаковые рёбра соседних граней пишутся один раз. */
    private static void edge(FloatList out, Set<Long> seen, int x, int y, int z, int[] d, int[] e, int cell) {
        // ребро параллельно третьей оси (не нормали и не направлению к краю)
        int axisD = d[0] != 0 ? 0 : d[1] != 0 ? 1 : 2;
        int axisE = e[0] != 0 ? 0 : e[1] != 0 ? 1 : 2;
        int along = 3 - axisD - axisE;
        int[] start = {x, y, z};
        if (d[axisD] > 0) {
            start[axisD]++;
        }
        if (e[axisE] > 0) {
            start[axisE]++;
        }
        long key = ((long) start[0] & 0xFFFFF) << 42 | ((long) start[1] & 0xFFFFF) << 22 | ((long) start[2] & 0xFFFFF) << 2 | along;
        if (!seen.add(key)) {
            return;
        }
        int[] end = start.clone();
        end[along]++;
        out.add(start[0] * cell, start[1] * cell, start[2] * cell);
        out.add(end[0] * cell, end[1] * cell, end[2] * cell);
    }

    /** Занятые клетки в габарите постройки. */
    private static final class Grid {
        final int sx;
        final int sy;
        final int sz;
        private final BitSet bits;

        Grid(int sx, int sy, int sz) {
            this.sx = sx;
            this.sy = sy;
            this.sz = sz;
            this.bits = new BitSet(sx * sy * sz);
        }

        int index(int x, int y, int z) {
            return (x * sy + y) * sz + z;
        }

        void set(int x, int y, int z) {
            bits.set(index(x, y, z));
        }

        /** Воздух (срезка рельефа над участком, кроны соседей) бывает и за габаритом блоков: там и так пусто. */
        void clear(int x, int y, int z) {
            if (x >= 0 && y >= 0 && z >= 0 && x < sx && y < sy && z < sz) {
                bits.clear(index(x, y, z));
            }
        }

        boolean solid(int x, int y, int z) {
            return x >= 0 && y >= 0 && z >= 0 && x < sx && y < sy && z < sz && bits.get(index(x, y, z));
        }

        /**
         * Для каждого из DIRS — блоки, чья грань с этой стороны видна снаружи: на каждой линии вдоль оси это первый
         * блок, если идти от края габарита внутрь.
         */
        BitSet[] outerFaces() {
            int[] size = {sx, sy, sz};
            BitSet[] out = new BitSet[DIRS.length];
            for (int k = 0; k < DIRS.length; k++) {
                int[] d = DIRS[k];
                int axis = d[0] != 0 ? 0 : d[1] != 0 ? 1 : 2;
                int u = (axis + 1) % 3;
                int v = (axis + 2) % 3;
                out[k] = new BitSet(sx * sy * sz);
                int[] c = new int[3];
                for (int a = 0; a < size[u]; a++) {
                    for (int b = 0; b < size[v]; b++) {
                        c[u] = a;
                        c[v] = b;
                        // от стороны, куда смотрит грань, внутрь до первого блока
                        for (int t = 0; t < size[axis]; t++) {
                            c[axis] = d[axis] > 0 ? size[axis] - 1 - t : t;
                            if (solid(c[0], c[1], c[2])) {
                                out[k].set(index(c[0], c[1], c[2]));
                                break;
                            }
                        }
                    }
                }
            }
            return out;
        }
    }

    private static final class FloatList {
        private float[] data = new float[1024];
        private int size;

        void add(float x, float y, float z) {
            if (size + 3 > data.length) {
                data = Arrays.copyOf(data, data.length * 2);
            }
            data[size++] = x;
            data[size++] = y;
            data[size++] = z;
        }

        float[] toArray() {
            return Arrays.copyOf(data, size);
        }
    }
}
