package dev.anti.transport;

import dev.anti.core.Facing;
import dev.anti.core.Pos;
import dev.anti.core.Rotation;

/**
 * Место машины на дороге: какая машина, в какой цвет, куда смотрит и где стоит её габарит. Координаты — в плане дороги.
 *
 * @param model   образец
 * @param scheme  перекраска
 * @param heading куда едет (нос машины)
 * @param x       минимальный угол габарита после поворота
 * @param z       то же по z
 */
public record VehicleSlot(VehicleModel model, VehicleScheme scheme, Facing heading, int x, int z) {
    /** Поворот плана машины (нос — на восток) так, чтобы нос смотрел по {@link #heading}. */
    public Rotation rotation() {
        return Rotation.values()[Math.floorMod(heading.ordinal() - Facing.EAST.ordinal(), 4)];
    }

    /** Размер габарита вдоль x после поворота. */
    public int sizeX() {
        return rotation().rotatedWidth(model.length(), model.width());
    }

    /** Размер габарита вдоль z после поворота. */
    public int sizeZ() {
        return rotation().rotatedDepth(model.length(), model.width());
    }

    /** Начало плана машины для {@code plan.placed(origin, rotation)}. */
    public Pos origin(int y) {
        return new Pos(x, y, z);
    }

    /** Пересекаются ли габариты двух машин. */
    public boolean overlaps(VehicleSlot o) {
        return x < o.x + o.sizeX() && o.x < x + sizeX() && z < o.z + o.sizeZ() && o.z < z + sizeZ();
    }
}
