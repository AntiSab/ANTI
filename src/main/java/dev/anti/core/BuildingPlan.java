package dev.anti.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Готовый архитектурный план в локальных координатах [0,sizeX) x [0,sizeY) x [0,sizeZ).
 * Операции упорядочены снизу вверх (y, затем x, затем z).
 *
 * @param entranceOutside ячейка снаружи перед входной дверью на уровне пола (точка привязки при размещении)
 * @param front           сторона фасада с входом в локальных координатах
 * @param margin          отступ корпуса от границы плана (место под свесы, балконы и навесные элементы)
 * @param entities        сущности постройки (подушки, картины)
 * @param steps           ступени (или проход в склоне) к входу при посадке на рельеф; у дорог их нет — дорога ложится как есть
 */
public record BuildingPlan(int sizeX, int sizeY, int sizeZ, List<BlockOp> ops,
                           Pos entranceOutside, Facing front, int margin, List<EntityOp> entities, boolean steps) {

    public BuildingPlan {
        ops = doorHinges(ops);
        entities = entities == null ? List.of() : entities.stream().filter(entity -> !entity.type().equals("cushion")).toList();
    }

    /** План со ступенями к входу. */
    public BuildingPlan(int sizeX, int sizeY, int sizeZ, List<BlockOp> ops, Pos entranceOutside, Facing front, int margin,
                        List<EntityOp> entities) {
        this(sizeX, sizeY, sizeZ, ops, entranceOutside, front, margin, entities, true);
    }

    /** План без сущностей. */
    public BuildingPlan(int sizeX, int sizeY, int sizeZ, List<BlockOp> ops, Pos entranceOutside, Facing front, int margin) {
        this(sizeX, sizeY, sizeZ, ops, entranceOutside, front, margin, List.of());
    }

    /**
     * Двойные (и тройные) двери открываются в разные стороны: дверь, у которой против часовой стрелки
     * (слева, если смотреть по её facing) стоит такая же дверь, получает петли справа (маска 1), как при установке
     * игроком. В ряду дверей петли чередуются: левая, правая, левая…
     */
    private static List<BlockOp> doorHinges(List<BlockOp> ops) {
        Map<Pos, BlockOp> doors = new HashMap<>();
        for (BlockOp op : ops) {
            if (op.role().kind() == BlockKind.DOOR) {
                doors.put(op.pos(), op);
            }
        }
        if (doors.size() < 4) {
            return ops;
        }
        // маски дверей зависят только от самих дверей: пока менять нечего, весь список не копируют
        // (промежуточные планы конструируются по нескольку раз за пересчёт, и копия на 100 000 операций была платой за ничего)
        Map<Pos, BlockOp> patched = null;
        for (BlockOp op : doors.values()) {
            Facing ccw = Facing.values()[(op.facing().ordinal() + 3) & 3];
            int run = 0;
            for (Pos p = op.pos().add(ccw.dx, 0, ccw.dz); ; p = p.add(ccw.dx, 0, ccw.dz)) {
                BlockOp n = doors.get(p);
                if (n == null || n.facing() != op.facing() || n.variant() != op.variant()) {
                    break;
                }
                run++;
            }
            int mask = run % 2 == 1 ? 1 : 0;
            if (mask != op.mask()) {
                if (patched == null) {
                    patched = new HashMap<>();
                }
                patched.put(op.pos(), op.withMask(mask));
            }
        }
        if (patched == null) {
            return ops;
        }
        List<BlockOp> out = new ArrayList<>(ops.size());
        for (BlockOp op : ops) {
            BlockOp fixed = op.role().kind() == BlockKind.DOOR ? patched.get(op.pos()) : null;
            out.add(fixed == null ? op : fixed);
        }
        return List.copyOf(out);
    }

    /** Число операций, реально ставящих блок (без AIR). */
    public int solidCount() {
        int n = 0;
        for (BlockOp op : ops) {
            if (op.role() != Role.AIR) {
                n++;
            }
        }
        return n;
    }

    /** Сколько секций (подъездов) с отдельной палитрой в плане; 1, если здание не делится. */
    public int sectionCount() {
        int max = 0;
        for (BlockOp op : ops) {
            max = Math.max(max, op.section());
        }
        return max + 1;
    }

    /** Перевод плана в мировые координаты с поворотом; направления и соединения блоков тоже поворачиваются. */
    public List<BlockOp> placed(Pos origin, Rotation rotation) {
        List<BlockOp> result = new ArrayList<>(ops.size());
        for (BlockOp op : ops) {
            Pos world = rotation.toWorld(origin, op.pos(), sizeX, sizeZ);
            // маска — стороны соединений только у оград; у дверей (петли) и подушек (высота) она от поворота не зависит
            int mask = op.role().kind() == BlockKind.CONNECTING ? BlockOp.rotateMask(op.mask(), rotation) : op.mask();
            result.add(new BlockOp(world, op.role(), op.facing().rotate(rotation), op.variant(),
                    mask, op.variantKey(), op.section()));
        }
        return result;
    }

    /** Сущности в мировых координатах с поворотом. */
    public List<EntityOp> placedEntities(Pos origin, Rotation rotation) {
        List<EntityOp> result = new ArrayList<>(entities.size());
        for (EntityOp e : entities) {
            result.add(e.placed(origin, rotation, sizeX, sizeZ));
        }
        return result;
    }

    /** Мировая координата точки привязки при данном origin и повороте. */
    public Pos entranceWorld(Pos origin, Rotation rotation) {
        return rotation.toWorld(origin, entranceOutside, sizeX, sizeZ);
    }
}
