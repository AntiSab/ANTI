package dev.anti.core;

/**
 * Поворот здания по часовой стрелке (вид сверху, +X восток, +Z юг, как в Minecraft).
 * План строится в локальных координатах [0,width) x [0,depth); поворот применяется
 * только при переводе в мировые координаты. Минимальный угол повёрнутого контура
 * всегда совпадает с точкой origin.
 */
public enum Rotation {
    R0(0), R90(1), R180(2), R270(3);

    private final int quarterTurns;

    Rotation(int quarterTurns) {
        this.quarterTurns = quarterTurns;
    }

    public int quarterTurns() {
        return quarterTurns;
    }

    public int degrees() {
        return quarterTurns * 90;
    }

    public static Rotation fromDegrees(int degrees) {
        if (degrees % 90 != 0) {
            throw new IllegalArgumentException("Поворот должен быть кратен 90°: " + degrees);
        }
        return values()[Math.floorMod(degrees / 90, 4)];
    }

    public boolean swapsAxes() {
        return (quarterTurns & 1) == 1;
    }

    public int rotatedWidth(int width, int depth) {
        return swapsAxes() ? depth : width;
    }

    public int rotatedDepth(int width, int depth) {
        return swapsAxes() ? width : depth;
    }

    /** Поворот вектора (dx,dz) по часовой стрелке: за один шаг (x,z) -> (-z,x). */
    public int[] rotateVector(int dx, int dz) {
        int x = dx;
        int z = dz;
        for (int i = 0; i < quarterTurns; i++) {
            int nx = -z;
            int nz = x;
            x = nx;
            z = nz;
        }
        return new int[] {x, z};
    }

    /** Локальная координата (x в [0,width), z в [0,depth)) -> мировая координата. */
    public Pos toWorld(Pos origin, Pos local, int width, int depth) {
        int x = local.x();
        int z = local.z();
        int rx;
        int rz;
        switch (quarterTurns) {
            case 0 -> { rx = x; rz = z; }
            case 1 -> { rx = depth - 1 - z; rz = x; }
            case 2 -> { rx = width - 1 - x; rz = depth - 1 - z; }
            default -> { rx = z; rz = width - 1 - x; }
        }
        return new Pos(origin.x() + rx, origin.y() + local.y(), origin.z() + rz);
    }
}
