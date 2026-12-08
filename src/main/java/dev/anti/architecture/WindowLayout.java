package dev.anti.architecture;

import dev.anti.config.Variability;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.SplittableRandom;

/**
 * Ритм окон вдоль одной стены: count окон шириной width с промежутками gap,
 * симметрично, с отступом margin от угловых столбов. Одинаков на всех этажах (оконные оси).
 */
public record WindowLayout(int width, int gap, int count, int margin) {

    private static final int[][] PAIRS = {{2, 2}, {2, 3}, {1, 2}, {1, 3}, {1, 1}, {2, 1}};

    /** Начало i-го окна вдоль стены (в координатах здания); t — толщина стен (угловой столбец). */
    public int start(int i, int t) {
        return t + margin + i * (width + gap);
    }

    /**
     * @param length длина стены в блоках
     * @param t      толщина стен
     * @return раскладка окон или null, если окна не помещаются
     */
    public static WindowLayout pick(int length, int t, Variability variability, SplittableRandom rnd) {
        int usable = length - 2 * t;
        List<WindowLayout> candidates = new ArrayList<>();
        for (int[] p : PAIRS) {
            int ww = p[0];
            int g = p[1];
            for (int n = (usable - 2 + g) / (ww + g); n >= 1; n--) {
                int span = n * ww + (n - 1) * g;
                if (span <= usable - 2 && ((usable - span) & 1) == 0) {
                    candidates.add(new WindowLayout(ww, g, n, (usable - span) / 2));
                    break;
                }
            }
        }
        if (candidates.isEmpty()) {
            return null;
        }
        candidates.sort(Comparator.comparingInt((WindowLayout w) -> -w.count * w.width));
        int k = switch (variability) {
            case STRICT -> 1;
            case MINIMAL -> 2;
            case MEDIUM -> 3;
            case HIGH -> 6;
        };
        k = Math.min(k, candidates.size());
        return candidates.get(rnd.nextInt(k));
    }
}
