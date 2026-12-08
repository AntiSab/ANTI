package dev.anti.core;

/** Целочисленная координата без зависимости от Minecraft. */
public record Pos(int x, int y, int z) {
    public static final Pos ORIGIN = new Pos(0, 0, 0);

    public Pos add(int dx, int dy, int dz) {
        return new Pos(x + dx, y + dy, z + dz);
    }
}
