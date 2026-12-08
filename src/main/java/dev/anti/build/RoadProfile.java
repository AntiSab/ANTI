package dev.anti.build;

import java.util.Arrays;

/**
 * Продольный профиль дороги в полублоках — то же правило, что у дорог мира «Город»: высота меняется на полублок, и не
 * чаще, чем раз в {@link #STEP} блоков. Подбирается профиль с наименьшей суммой отклонений от заданной высоты земли.
 */
public final class RoadProfile {
    /** Самое частое изменение высоты дороги вдоль: полблока не чаще, чем раз в столько блоков. */
    public static final int STEP = 6;

    private RoadProfile() {}

    /**
     * @param target желаемая высота в полублоках в каждой точке вдоль дороги; NaN — точка без земли (не влияет на выбор)
     * @param anchor точка, где профиль лежит прямо на земле (ближний конец дороги, где стоит игрок); -1 — нет
     * @return высота профиля в полублоках в каждой точке
     */
    static int[] fit(double[] target, int anchor) {
        int n = target.length;
        double lo = Double.POSITIVE_INFINITY, hi = Double.NEGATIVE_INFINITY;
        for (double t : target) {
            if (!Double.isNaN(t)) {
                lo = Math.min(lo, t);
                hi = Math.max(hi, t);
            }
        }
        int[] out = new int[n];
        if (lo > hi) {
            return out;
        }
        int fixed = anchor >= 0 && !Double.isNaN(target[anchor]) ? (int) Math.round(target[anchor]) : Integer.MIN_VALUE;
        int min = (int) Math.floor(lo) - 1, levels = (int) Math.ceil(hi) + 1 - min + 1;
        // состояние: высота и сколько точек подряд она держится (не больше STEP); стоимость — сумма отклонений
        double[] cost = new double[levels * (STEP + 1)], next = new double[cost.length];
        int[][] from = new int[n][cost.length];
        Arrays.fill(cost, Double.POSITIVE_INFINITY);
        for (int h = 0; h < levels; h++) {
            cost[h * (STEP + 1) + STEP] = cost(target, anchor, fixed, 0, min + h); // с первой точки можно менять сразу
        }
        for (int a = 1; a < n; a++) {
            Arrays.fill(next, Double.POSITIVE_INFINITY);
            for (int h = 0; h < levels; h++) {
                for (int k = 1; k <= STEP; k++) {
                    double c = cost[h * (STEP + 1) + k];
                    if (c == Double.POSITIVE_INFINITY) {
                        continue;
                    }
                    relax(next, from[a], h * (STEP + 1) + Math.min(STEP, k + 1), h * (STEP + 1) + k, c);
                    if (k == STEP) {
                        for (int dh = -1; dh <= 1; dh += 2) {
                            int g = h + dh;
                            if (g >= 0 && g < levels) {
                                relax(next, from[a], g * (STEP + 1) + 1, h * (STEP + 1) + k, c);
                            }
                        }
                    }
                }
            }
            for (int s = 0; s < next.length; s++) {
                if (next[s] != Double.POSITIVE_INFINITY) {
                    next[s] += cost(target, anchor, fixed, a, min + s / (STEP + 1));
                }
            }
            double[] t = cost;
            cost = next;
            next = t;
        }
        int best = 0;
        for (int s = 1; s < cost.length; s++) {
            if (cost[s] < cost[best]) {
                best = s;
            }
        }
        for (int a = n - 1; a >= 0; a--) {
            out[a] = min + best / (STEP + 1);
            if (a > 0) {
                best = from[a][best];
            }
        }
        return out;
    }

    private static void relax(double[] next, int[] from, int to, int source, double c) {
        if (c < next[to]) {
            next[to] = c;
            from[to] = source;
        }
    }

    private static double cost(double[] target, int anchor, int fixed, int a, int level) {
        if (a == anchor && fixed != Integer.MIN_VALUE && level != fixed) {
            return Double.POSITIVE_INFINITY;
        }
        return Double.isNaN(target[a]) ? 0 : Math.abs(target[a] - level);
    }
}
