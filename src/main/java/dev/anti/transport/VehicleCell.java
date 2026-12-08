package dev.anti.transport;

/** Один блок машины: клетка в её системе координат (x — к носу, y — вверх от низа колёс, z — поперёк), точное состояние и часть. */
public record VehicleCell(int x, int y, int z, String state, VehiclePart part) {}
