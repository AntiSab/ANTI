package dev.anti.core;

/**
 * Сущность постройки (подушка, картина): клетка, положение внутри клетки (доли блока 0..1), поворот и данные.
 *
 * @param cell     клетка, в которой стоит сущность
 * @param fx       доля по x внутри клетки
 * @param fy       высота над полом клетки
 * @param fz       доля по z внутри клетки
 * @param type     «cushion» или «painting»
 * @param facing   для подушки — куда повёрнута (как спинка сиденья), для картины — куда смотрит лицевая сторона
 * @param data     цвет подушки (имя красителя, «» — по ключу) или вариант картины (minecraft:…)
 * @param key      ключ цвета (квартира, лавочка): одинаковый ключ — одинаковый цвет
 */
public record EntityOp(Pos cell, double fx, double fy, double fz, String type, Facing facing, String data, int key) {

    /** Перевод в мировые координаты с поворотом здания: клетка как у блоков, доли — вокруг центра клетки. */
    public EntityOp placed(Pos origin, Rotation rotation, int sizeX, int sizeZ) {
        Pos world = rotation.toWorld(origin, cell, sizeX, sizeZ);
        double dx = fx - 0.5, dz = fz - 0.5;
        for (int i = 0; i < rotation.quarterTurns(); i++) {
            double nx = -dz;
            dz = dx;
            dx = nx;
        }
        return new EntityOp(world, dx + 0.5, fy, dz + 0.5, type, facing.rotate(rotation), data, key);
    }
}
