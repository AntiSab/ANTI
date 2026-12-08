package dev.anti.build;

import dev.anti.core.BlockOp;
import dev.anti.core.BuildingPlan;
import dev.anti.core.EntityOp;
import dev.anti.core.Facing;
import dev.anti.core.Pos;
import dev.anti.core.Role;
import dev.anti.core.Rotation;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * Где и как повёрнута постройка: target — клетка перед входом (точка привязки плана), facing — куда смотрит игрок,
 * стоящий у входа лицом к дому. Один расчёт для голограммы на клиенте и для постройки на сервере, поэтому дом
 * ложится ровно туда, где стояла голограмма. Земля постройки — блок под target.
 */
public record Placement(Pos target, Facing facing) {

    /** Как раньше без голограммы: вход в двух блоках перед игроком, обращён к нему. */
    public static Placement inFront(Pos feet, Facing looking) {
        return new Placement(new Pos(feet.x() + looking.dx * 2, feet.y(), feet.z() + looking.dz * 2), looking);
    }

    /** Опция команды at=x,y,z,сторона (сторона — n, e, s, w или полное имя). */
    public static Optional<Placement> parse(String text) {
        String[] parts = text.split(",");
        if (parts.length != 4) {
            return Optional.empty();
        }
        try {
            Pos target = new Pos(Integer.parseInt(parts[0].trim()), Integer.parseInt(parts[1].trim()), Integer.parseInt(parts[2].trim()));
            String side = parts[3].trim().toLowerCase(Locale.ROOT);
            for (Facing f : Facing.values()) {
                String name = f.name().toLowerCase(Locale.ROOT);
                if (side.equals(name) || side.equals(name.substring(0, 1))) {
                    return Optional.of(new Placement(target, f));
                }
            }
        } catch (NumberFormatException ignored) {
            // ниже — пустой результат
        }
        return Optional.empty();
    }

    /** Значение опции at= для команды. */
    public String text() {
        return target.x() + "," + target.y() + "," + target.z() + "," + facing.name().substring(0, 1).toLowerCase(Locale.ROOT);
    }

    public Rotation rotation() {
        return Rotation.values()[facing.ordinal()];
    }

    public int groundY() {
        return target.y() - 1;
    }

    public Placement moved(int dx, int dy, int dz) {
        return new Placement(target.add(dx, dy, dz), facing);
    }

    /** Поворот на четверть оборота по часовой стрелке (или против) вокруг точки привязки. */
    public Placement turned(boolean clockwise) {
        return new Placement(target, Facing.values()[(facing.ordinal() + (clockwise ? 1 : 3)) & 3]);
    }

    /** Угол плана в мире: точка привязки плана попадает в target. */
    public Pos origin(BuildingPlan plan) {
        Pos offset = rotation().toWorld(Pos.ORIGIN, plan.entranceOutside(), plan.sizeX(), plan.sizeZ());
        return new Pos(target.x() - offset.x(), target.y() - offset.y(), target.z() - offset.z());
    }

    /** Место по углу участка: наименьший угол плана (x, z) в мире, высота земли — по targetY, поворот — facing. */
    public static Placement withOrigin(int x, int z, int targetY, Facing facing, BuildingPlan plan) {
        Placement p = new Placement(new Pos(0, targetY, 0), facing);
        Pos o = p.origin(plan);
        return p.moved(x - o.x(), 0, z - o.z());
    }

    /**
     * Поворот на четверть по часовой стрелке вместе с соседями: клетка target поворачивается вокруг точки (px, pz) —
     * угла блоков, — и сама постройка тоже. Так квартал поворачивается целиком, а дома и дороги остаются на своих местах в нём.
     */
    public Placement turnedAbout(int px, int pz) {
        Pos t = new Pos(px + pz - target.z() - 1, target.y(), pz - px + target.x());
        return new Placement(t, Facing.values()[(facing.ordinal() + 1) & 3]);
    }

    /** Клетка мира в координатах плана (обратно к Rotation#toWorld): x — вдоль ширины, z — вдоль глубины плана. */
    public Pos toLocal(Pos world, BuildingPlan plan) {
        Pos o = origin(plan);
        int rx = world.x() - o.x(), rz = world.z() - o.z();
        int w = plan.sizeX(), d = plan.sizeZ();
        return switch (rotation().quarterTurns()) {
            case 0 -> new Pos(rx, world.y() - o.y(), rz);
            case 1 -> new Pos(rz, world.y() - o.y(), d - 1 - rx);
            case 2 -> new Pos(w - 1 - rx, world.y() - o.y(), d - 1 - rz);
            default -> new Pos(w - 1 - rz, world.y() - o.y(), rx);
        };
    }

    /** Направление в мире (dx, dz) в координатах плана. */
    public int[] toLocalVector(int dx, int dz) {
        return Rotation.values()[(4 - rotation().quarterTurns()) & 3].rotateVector(dx, dz);
    }

    /** Ширина участка по X в мире (с учётом поворота). */
    public int sizeX(BuildingPlan plan) {
        return rotation().rotatedWidth(plan.sizeX(), plan.sizeZ());
    }

    /** Глубина участка по Z в мире (с учётом поворота). */
    public int sizeZ(BuildingPlan plan) {
        return rotation().rotatedDepth(plan.sizeX(), plan.sizeZ());
    }

    /** Привязка к сетке чанков: наименьший угол участка переносится в ближайший угол чанка, высота не меняется. */
    public Placement snappedToChunks(BuildingPlan plan) {
        Pos origin = origin(plan);
        int dx = Math.floorDiv(origin.x() + 8, 16) * 16 - origin.x();
        int dz = Math.floorDiv(origin.z() + 8, 16) * 16 - origin.z();
        return moved(dx, 0, dz);
    }

    /**
     * «Магнит»: то же место, но уровень земли дома выбран по рельефу под ним ({@link TerrainFit#settleLevel}), а не по ногам
     * игрока. Только дом со входом (дорога идёт по своему профилю); без зонда место не меняется.
     */
    public Placement settled(BuildingPlan plan, TerrainFit.Probe terrain) {
        if (terrain == null || !plan.steps()) {
            return this;
        }
        int ground = groundY();
        Set<Pos> cells = new HashSet<>();
        for (BlockOp op : plan.placed(origin(plan), rotation())) {
            if (op.pos().y() == ground && op.role() != Role.AIR) {
                cells.add(new Pos(op.pos().x(), ground, op.pos().z()));
            }
        }
        return moved(0, TerrainFit.settleLevel(terrain, cells, ground) - ground, 0);
    }

    /** Блоки плана в мире; с зондом — ещё и посадка на рельеф (подсыпка, срезка, ступени к входу). */
    public List<BlockOp> ops(BuildingPlan plan, TerrainFit.Probe terrain) {
        return fitted(plan, terrain, false).ops();
    }

    /**
     * Блоки и сущности плана в мире; с зондом сущности (подушки) едут по высоте вместе со своими столбцами. joined — ближний
     * конец дороги на уровне земли постройки, а не на земле мира (стык с соседней дорогой, {@link dev.anti.config.Terrain#JOIN}).
     */
    public TerrainFit.Fitted fitted(BuildingPlan plan, TerrainFit.Probe terrain, boolean joined) {
        return fitted(plan, terrain, joined, null);
    }

    /** То же; ramp ≠ null — дорога квартала с заданным уровнем ({@link dev.anti.config.Terrain#LEVEL}). */
    public TerrainFit.Fitted fitted(BuildingPlan plan, TerrainFit.Probe terrain, boolean joined, Integer ramp) {
        Pos origin = origin(plan);
        List<BlockOp> ops = plan.placed(origin, rotation());
        List<EntityOp> entities = plan.placedEntities(origin, rotation());
        if (terrain == null) {
            return new TerrainFit.Fitted(ops, entities);
        }
        return TerrainFit.apply(terrain, ops, entities, groundY(), plan.steps() ? plan.entranceWorld(origin, rotation()) : null,
                plan.front().rotate(rotation()), joined, ramp);
    }
}
