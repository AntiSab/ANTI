package dev.anti.architecture;

import dev.anti.config.RoofShape;

import java.util.List;
import java.util.function.BiPredicate;
import java.util.function.IntBinaryOperator;

/**
 * Карты уровней для кровель сложной формы: шатровая, пирамидальная, коническая, сводчатая, купольная, а также
 * вальма и щипцы над произвольным планом. Функция возвращает высоту ската в блоках над перекрытием, −1 вне кровли;
 * строит блоки {@link UrbanRoofs#leveled}.
 */
final class RoofLevels {
    private RoofLevels() {}

    /** Формы, которые строятся только по карте уровней. */
    static boolean handles(RoofShape s) {
        return s == RoofShape.TENT || s == RoofShape.PYRAMID || s == RoofShape.CONE
                || s == RoofShape.BARREL || s == RoofShape.DOME;
    }

    /** Кровля над прямоугольником корпуса; стены под скатом (торцы свода, фронтоны) достраиваются фасадным материалом. */
    static void apply(PlanGrid g, RoofShape shape, UrbanRoofs.Rect r, int deckY, int run, UrbanRoofs.Eaves eaves) {
        int x0 = r.x0() - eaves.west(), x1 = r.x1() + eaves.east(), z0 = r.z0() - eaves.north(), z1 = r.z1() + eaves.south();
        IntBinaryOperator level = of(shape, (x, z) -> x >= x0 && x <= x1 && z >= z0 && z <= z1, x0, x1, z0, z1,
                List.of(new Footprints.Arm(x0, x1, z0, z1)), run);
        UrbanRoofs.leveled(g, r, deckY, eaves, level,
                (x, z) -> x == r.x0() || x == r.x1() || z == r.z0() || z == r.z1());
    }

    /**
     * Уровни ската над клетками in внутри габарита [x0..x1]×[z0..z1].
     *
     * @param arms прямоугольные «руки» плана (для щипцов: у каждой руки свой конёк вдоль длинной стороны)
     * @param run  колонок на уровень: 1 — крутой скат, 2 — пологий
     */
    static IntBinaryOperator of(RoofShape shape, BiPredicate<Integer, Integer> in, int x0, int x1, int z0, int z1,
                                List<Footprints.Arm> arms, int run) {
        int w = x1 - x0 + 1, d = z1 - z0 + 1;
        int[][] dist = distance(in, x0, x1, z0, z1);
        int maxD = 1;
        for (int[] col : dist) {
            for (int v : col) {
                maxD = Math.max(maxD, v);
            }
        }
        final int maxDist = maxD;
        double cx = (x0 + x1) / 2.0, cz = (z0 + z1) / 2.0;
        double radius = Math.max(w, d) / 2.0 + 0.5;
        boolean ridgeX = w >= d;
        int span = ridgeX ? d : w;
        int rr = Math.max(1, run);
        return (x, z) -> {
            if (!in.test(x, z)) {
                return -1;
            }
            int dd = dist[x - x0][z - z0];
            switch (shape) {
                case HIP -> {
                    return (dd - 1) / rr;
                }
                case MANSARD -> {
                    return Math.min((dd - 1) / rr, 3);
                }
                case TENT -> {
                    int h = Math.max(3, (int) Math.round(maxDist * 1.5));
                    return (int) Math.floor(h * (dd - 1) / Math.max(1.0, maxDist - 1.0));
                }
                case PYRAMID -> {
                    int h = Math.max(2, (int) Math.round(maxDist * 0.7));
                    return (int) Math.floor(h * (dd - 1) / Math.max(1.0, maxDist - 1.0));
                }
                case CONE -> {
                    double r = Math.hypot(x - cx, z - cz);
                    int h = Math.max(3, (int) Math.round(radius * 1.6));
                    return Math.max(0, (int) Math.round(h * (1 - r / radius)));
                }
                case DOME -> {
                    double r = Math.hypot(x - cx, z - cz) / radius;
                    int h = Math.max(2, (int) Math.round(radius * 0.9));
                    return (int) Math.round(h * Math.sqrt(Math.max(0, 1 - r * r)));
                }
                case BARREL -> {
                    double half = (span - 1) / 2.0;
                    double c = ridgeX ? z - z0 : x - x0;
                    double t = (c - half) / (half + 0.6);
                    int h = Math.max(2, (int) Math.round(span * 0.45));
                    return (int) Math.round(h * Math.sqrt(Math.max(0, 1 - t * t)));
                }
                case SHED -> {
                    int h = Math.max(2, Math.min(5, d / 2));
                    return (int) Math.floor((double) h * (z1 - z) / Math.max(1, d - 1));
                }
                default -> { // GABLE и прочие щипцовые: максимум по рукам, у каждой конёк вдоль её длинной стороны
                    int best = 0;
                    for (Footprints.Arm a : arms) {
                        if (!a.has(x, z)) {
                            continue;
                        }
                        int c = a.width() >= a.depth() ? Math.min(z - a.z0(), a.z1() - z) : Math.min(x - a.x0(), a.x1() - x);
                        best = Math.max(best, c / rr);
                    }
                    return best;
                }
            }
        };
    }

    /** Расстояние по «шахматной доске» до ближайшей клетки вне кровли (на краю — 1). */
    private static int[][] distance(BiPredicate<Integer, Integer> in, int x0, int x1, int z0, int z1) {
        int w = x1 - x0 + 1, d = z1 - z0 + 1;
        int big = w + d + 2;
        int[][] a = new int[w][d];
        for (int x = 0; x < w; x++) {
            for (int z = 0; z < d; z++) {
                a[x][z] = in.test(x + x0, z + z0) ? big : 0;
            }
        }
        for (int x = 0; x < w; x++) {
            for (int z = 0; z < d; z++) {
                if (a[x][z] == 0) {
                    continue;
                }
                a[x][z] = Math.min(a[x][z], 1 + Math.min(Math.min(at(a, x - 1, z - 1), at(a, x, z - 1)),
                        Math.min(at(a, x + 1, z - 1), at(a, x - 1, z))));
            }
        }
        for (int x = w - 1; x >= 0; x--) {
            for (int z = d - 1; z >= 0; z--) {
                if (a[x][z] == 0) {
                    continue;
                }
                a[x][z] = Math.min(a[x][z], 1 + Math.min(Math.min(at(a, x + 1, z + 1), at(a, x, z + 1)),
                        Math.min(at(a, x - 1, z + 1), at(a, x + 1, z))));
            }
        }
        return a;
    }

    private static int at(int[][] a, int x, int z) {
        return x < 0 || z < 0 || x >= a.length || z >= a[0].length ? 0 : a[x][z];
    }
}
