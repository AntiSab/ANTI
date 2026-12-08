package dev.anti.config;

/** Вырезание углов плана: скругление дугой или срез по диагонали у выбранных углов. */
public final class CornerCut {
    private CornerCut() {}

    /** Смещения углов плана: 0 — начало координат, 1 — последний индекс. Углы: СЗ (0,0), СВ (w−1,0), ЮВ (w−1,d−1), ЮЗ (0,d−1). */
    private static final int[] CORNER_X = {0, 1, 1, 0};
    private static final int[] CORNER_Z = {0, 0, 1, 1};

    /** Убрана ли клетка плана w × d из-за скругления или среза в одном из выбранных углов. */
    public static boolean removed(int x, int z, int w, int d, CornerStyle style, int radius, int mask) {
        if (style == CornerStyle.STRAIGHT || radius < 1 || mask == 0) {
            return false;
        }
        // Проверку зовёт UrbanStrategy.fp на каждую клетку каждой итерации плана — миллионы вызовов на здание,
        // поэтому ни массива углов, ни объектов: только локалы и два статических массива смещений.
        boolean chamfer = style == CornerStyle.CHAMFER;
        int x1 = w - 1, z1 = d - 1;
        double rr = (double) radius * radius;
        for (int i = 0; i < 4; i++) {
            if ((mask & (1 << i)) == 0) {
                continue;
            }
            int u = Math.abs(x - (CORNER_X[i] == 0 ? 0 : x1));
            int v = Math.abs(z - (CORNER_Z[i] == 0 ? 0 : z1));
            if (u >= radius || v >= radius) {
                continue;
            }
            if (chamfer) {
                if (u + v < radius - 1) {
                    return true;
                }
            } else {
                double dx = u + 0.5 - radius, dz = v + 0.5 - radius;
                if (dx * dx + dz * dz > rr) {
                    return true;
                }
            }
        }
        return false;
    }
}
