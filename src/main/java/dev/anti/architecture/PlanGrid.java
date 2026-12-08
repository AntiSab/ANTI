package dev.anti.architecture;

import dev.anti.core.BlockKind;
import dev.anti.core.BlockOp;
import dev.anti.core.EntityOp;
import dev.anti.core.Facing;
import dev.anti.core.Pos;
import dev.anti.core.Role;
import dev.anti.core.Variant;

import java.util.AbstractCollection;
import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;

/**
 * Сетка плана: хранит операции по клеткам. Принимает координаты корпуса здания (x вдоль ширины,
 * z вдоль глубины, начало в углу корпуса) и сама добавляет отступ margin до координат плана.
 * Координаты за пределами плана игнорируются: так навесные элементы никогда не выходят за границы.
 *
 * <p>Хранение — плоские слои по высоте (слой = {@code sizeX × sizeZ}), а не хеш-отображение координат:
 * обращений «что в клетке» на порядок больше, чем самих операций, и каждое прежнее
 * {@code cells.get(new Pos(...))} стоило объекта-ключа, вычисления хеша и узла отображения.
 */
final class PlanGrid {
    final int margin;
    final int sizeX;
    final int sizeZ;
    /** Слои плана по y; слой появляется при первой операции на этой высоте. */
    private BlockOp[][] layers = new BlockOp[32][];
    /** Число операций в сетке (слои всегда полнее). */
    private int count;
    /** Живое представление клеток: обходу и работе с объектом клетки не нужен ключ-объект. */
    final CellMap cells = new CellMap();
    /** Сущности (подушки, картины) в координатах плана. */
    final List<EntityOp> entities = new ArrayList<>();
    /** Панельный дом (не новостройка и не таунхаус): в его санузлах бывают образцы «только для панелек». */
    boolean panel;
    /** Таунхаус: каждая секция — отдельный дом на все этажи, лестница открыта внутри дома. */
    boolean townhouse;

    PlanGrid(int bodyWidth, int bodyDepth, int margin) {
        this.margin = margin;
        this.sizeX = bodyWidth + 2 * margin;
        this.sizeZ = bodyDepth + 2 * margin;
    }

    Pos at(int x, int y, int z) {
        return new Pos(margin + x, y, margin + z);
    }

    private boolean inside(Pos p) {
        return p.x() >= 0 && p.z() >= 0 && p.x() < sizeX && p.z() < sizeZ && p.y() >= 0;
    }

    /** Клетка внутри плана (координаты уже с отступом). Вне плана — false: навесные элементы не выходят за границы. */
    private boolean bounds(int x, int y, int z) {
        return x >= 0 && z >= 0 && x < sizeX && z < sizeZ && y >= 0;
    }

    /** Слой высоты y, создаётся при первой записи. */
    private BlockOp[] writeLayer(int y) {
        if (y >= layers.length) {
            int len = layers.length;
            while (len <= y) {
                len <<= 1;
            }
            BlockOp[][] grown = new BlockOp[len][];
            System.arraycopy(layers, 0, grown, 0, layers.length);
            layers = grown;
        }
        BlockOp[] layer = layers[y];
        if (layer == null) {
            layer = new BlockOp[sizeX * sizeZ];
            layers[y] = layer;
        }
        return layer;
    }

    // ==== доступ по координатам плана (без отступа) ====

    BlockOp cell(int x, int y, int z) {
        if (!bounds(x, y, z) || y >= layers.length) {
            return null;
        }
        BlockOp[] layer = layers[y];
        return layer == null ? null : layer[z * sizeX + x];
    }

    boolean has(int x, int y, int z) {
        return cell(x, y, z) != null;
    }

    BlockOp cell(Pos p) {
        return cell(p.x(), p.y(), p.z());
    }

    /** Записывает операцию в клетку плана; клетка вне плана игнорируется. */
    void setCell(int x, int y, int z, BlockOp op) {
        if (!bounds(x, y, z)) {
            return;
        }
        BlockOp[] layer = writeLayer(y);
        int idx = z * sizeX + x;
        if (layer[idx] == null) {
            count++;
        }
        layer[idx] = op;
    }

    void setCell(Pos p, BlockOp op) {
        setCell(p.x(), p.y(), p.z(), op);
    }

    /** Ставит операцию, только если клетка свободна; false — занята или вне плана. */
    boolean setCellIfAbsent(Pos p, BlockOp op) {
        if (!bounds(p.x(), p.y(), p.z())) {
            return false;
        }
        BlockOp[] layer = writeLayer(p.y());
        int idx = p.z() * sizeX + p.x();
        if (layer[idx] != null) {
            return false;
        }
        layer[idx] = op;
        count++;
        return true;
    }

    BlockOp removeCell(int x, int y, int z) {
        if (!bounds(x, y, z) || y >= layers.length || layers[y] == null) {
            return null;
        }
        BlockOp[] layer = layers[y];
        int idx = z * sizeX + x;
        BlockOp old = layer[idx];
        if (old != null) {
            layer[idx] = null;
            count--;
        }
        return old;
    }

    BlockOp removeCell(Pos p) {
        return removeCell(p.x(), p.y(), p.z());
    }

    /** Обновляет операцию занятой клетки; незанятую клетку не создаёт. */
    void replaceCell(Pos p, UnaryOperator<BlockOp> f) {
        BlockOp old = cell(p.x(), p.y(), p.z());
        if (old != null) {
            setCell(p.x(), p.y(), p.z(), f.apply(old));
        }
    }

    int opCount() {
        return count;
    }

    /** Обход всех операций снизу вверх, без выделения на операцию. */
    void forEachOp(Consumer<BlockOp> sink) {
        for (BlockOp[] layer : layers) {
            if (layer == null) {
                continue;
            }
            for (BlockOp op : layer) {
                if (op != null) {
                    sink.accept(op);
                }
            }
        }
    }

    // ==== доступ по координатам корпуса (с отступом margin) ====

    void put(int x, int y, int z, Role role, Facing facing, Variant variant, int key) {
        int px = margin + x;
        int pz = margin + z;
        if (bounds(px, y, pz)) {
            setCell(px, y, pz, new BlockOp(new Pos(px, y, pz), role, facing, variant, 0, key));
        }
    }

    void put(int x, int y, int z, Role role, Facing facing, Variant variant) {
        put(x, y, z, role, facing, variant, 0);
    }

    void put(int x, int y, int z, Role role) {
        put(x, y, z, role, Facing.NORTH, Variant.NONE, 0);
    }

    /** Ставит блок, только если клетка ещё свободна (для навесных элементов поверх готовой геометрии). */
    boolean putIfFree(int x, int y, int z, Role role, Facing facing, Variant variant, int key) {
        int px = margin + x;
        int pz = margin + z;
        if (!bounds(px, y, pz)) {
            return false;
        }
        Pos p = new Pos(px, y, pz);
        return setCellIfAbsent(p, new BlockOp(p, role, facing, variant, 0, key));
    }

    boolean free(int x, int y, int z) {
        int px = margin + x;
        int pz = margin + z;
        return bounds(px, y, pz) && cell(px, y, pz) == null;
    }

    BlockOp get(int x, int y, int z) {
        return cell(margin + x, y, margin + z);
    }

    void remove(int x, int y, int z) {
        removeCell(margin + x, y, margin + z);
    }

    /** Ограждения получают соединения с соседними ограждениями и цельными блоками. */
    void connectRailings() {
        List<BlockOp> railings = new ArrayList<>();
        forEachOp(op -> {
            if (op.role().kind() == BlockKind.CONNECTING) {
                railings.add(op);
            }
        });
        for (BlockOp op : railings) {
            int mask = 0;
            Pos p = op.pos();
            for (Facing side : Facing.values()) {
                BlockOp n = cell(p.x() + side.dx, p.y(), p.z() + side.dz);
                if (n != null && (n.role().kind() == BlockKind.CONNECTING || n.role().kind() == BlockKind.FULL_BLOCK
                        || gateAlong(n, side))) {
                    mask |= 1 << side.ordinal();
                }
            }
            setCell(p, op.withMask(mask));
        }
    }

    /**
     * Калитка ограждения соединяется с соседом со стороны side, если стоит поперёк этого направления (как в игре:
     * калитка, смотрящая на север, перекрывает проход с запада на восток и примыкает к оградам по бокам).
     */
    static boolean gateAlong(BlockOp n, Facing side) {
        if (n.role() != Role.BALCONY_GATE) {
            return false;
        }
        boolean gateNs = n.facing() == Facing.NORTH || n.facing() == Facing.SOUTH;
        boolean facingNs = side == Facing.NORTH || side == Facing.SOUTH;
        return gateNs == facingNs;
    }

    /**
     * Снимок операций в том порядке, который нужен потребителям: снизу вверх, и внутри горизонтали —
     * ряд за рядом от северной границы (y, x, z). Порядок здесь — контракт для {@code BuildingPlan} и
     * постановки в мир. {@link #forEachOp} идёт в порядке (y, z, x), поэтому слой обходится поперёк:
     * прямой обход даёт нужный порядок дешевле, чем сортировка ста тысяч операций компаратором.
     */
    List<BlockOp> sortedOps() {
        List<BlockOp> ops = new ArrayList<>(count);
        for (BlockOp[] layer : layers) {
            if (layer == null) {
                continue;
            }
            for (int x = 0; x < sizeX; x++) {
                for (int z = 0; z < sizeZ; z++) {
                    BlockOp op = layer[z * sizeX + x];
                    if (op != null) {
                        ops.add(op);
                    }
                }
            }
        }
        return ops;
    }

    int maxY() {
        for (int y = layers.length - 1; y >= 0; y--) {
            BlockOp[] layer = layers[y];
            if (layer == null) {
                continue;
            }
            for (BlockOp op : layer) {
                if (op != null) {
                    return y;
                }
            }
        }
        return 0;
    }

    /** Итератор по клеткам слоёв: узла отображения и ключа-объекта нет. */
    private Iterator<BlockOp> cursor() {
        return new Iterator<>() {
            private int y = -1;
            private int idx = -1;
            private BlockOp[] layer;
            private BlockOp next;
            private BlockOp[] lastLayer;
            private int lastIdx = -1;

            {
                advance();
            }

            private void advance() {
                next = null;
                lastLayer = null;
                lastIdx = -1;
                while (next == null) {
                    if (layer != null) {
                        while (++idx < layer.length) {
                            if (layer[idx] != null) {
                                next = layer[idx];
                                lastLayer = layer;
                                lastIdx = idx;
                                return;
                            }
                        }
                        layer = null;
                    }
                    if (++y >= layers.length) {
                        return;
                    }
                    layer = layers[y];
                    idx = -1;
                }
            }

            @Override
            public boolean hasNext() {
                return next != null;
            }

            @Override
            public BlockOp next() {
                if (next == null) {
                    throw new NoSuchElementException();
                }
                BlockOp op = next;
                advance();
                return op;
            }

            @Override
            public void remove() {
                if (lastLayer == null) {
                    throw new IllegalStateException();
                }
                if (lastLayer[lastIdx] != null) {
                    lastLayer[lastIdx] = null;
                    count--;
                }
                lastLayer = null;
                lastIdx = -1;
            }
        };
    }

    /**
     * Клетки поверх плоских слоёв. Обход {@code cells.values()} идёт по слоям без узлов и ключей,
     * поэтому не порождает мусор на каждую клетку.
     */
    final class CellMap extends AbstractMap<Pos, BlockOp> {
        @Override
        public int size() {
            return count;
        }

        @Override
        public boolean isEmpty() {
            return count == 0;
        }

        @Override
        public boolean containsKey(Object key) {
            return key instanceof Pos p && cell(p.x(), p.y(), p.z()) != null;
        }

        @Override
        public BlockOp get(Object key) {
            return key instanceof Pos p ? cell(p.x(), p.y(), p.z()) : null;
        }

        @Override
        public BlockOp put(Pos key, BlockOp value) {
            BlockOp old = cell(key.x(), key.y(), key.z());
            setCell(key.x(), key.y(), key.z(), value);
            return old;
        }

        @Override
        public BlockOp remove(Object key) {
            return key instanceof Pos p ? removeCell(p.x(), p.y(), p.z()) : null;
        }

        @Override
        public void clear() {
            Arrays.fill(layers, null);
            count = 0;
        }

        @Override
        public Collection<BlockOp> values() {
            return new AbstractCollection<>() {
                @Override
                public int size() {
                    return count;
                }

                @Override
                public Iterator<BlockOp> iterator() {
                    return cursor();
                }
            };
        }

        @Override
        public Set<Pos> keySet() {
            LinkedHashSet<Pos> out = new LinkedHashSet<>(Math.max(16, count));
            forEachOp(op -> out.add(op.pos()));
            return out;
        }

        @Override
        public Set<Entry<Pos, BlockOp>> entrySet() {
            Set<Entry<Pos, BlockOp>> out = new LinkedHashSet<>();
            forEachOp(op -> out.add(new SimpleEntry<>(op.pos(), op)));
            return out;
        }
    }
}
