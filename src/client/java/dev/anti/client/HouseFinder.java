package dev.anti.client;

import dev.anti.core.Pos;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Поиск дома для редактора F8: все блоки постройки, связанные по граням с блоком под прицелом. Земля, трава и деревья
 * в дом не входят, поэтому рамка дома кончается на фундаменте. Поиск ограничен числом блоков и расстоянием от начала:
 * через тротуар он может уйти на соседнюю постройку, тогда рамку дома лучше задать вручную.
 */
final class HouseFinder {
    static final int MAX_BLOCKS = 400_000;
    static final int RADIUS = 128;
    private static final int[][] DIRS = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

    /** Наименьший и наибольший угол дома; truncated — поиск упёрся в предел и рамка может быть неполной. */
    record Bounds(Pos min, Pos max, int blocks, boolean truncated) {}

    private HouseFinder() {}

    /** null — под прицелом не постройка. */
    static Bounds find(Pos start, Predicate<Pos> building) {
        if (!building.test(start)) {
            return null;
        }
        Set<Pos> seen = new HashSet<>();
        ArrayDeque<Pos> queue = new ArrayDeque<>();
        seen.add(start);
        queue.add(start);
        int x0 = start.x(), y0 = start.y(), z0 = start.z(), x1 = x0, y1 = y0, z1 = z0;
        boolean truncated = false;
        while (!queue.isEmpty()) {
            Pos p = queue.poll();
            x0 = Math.min(x0, p.x());
            y0 = Math.min(y0, p.y());
            z0 = Math.min(z0, p.z());
            x1 = Math.max(x1, p.x());
            y1 = Math.max(y1, p.y());
            z1 = Math.max(z1, p.z());
            for (int[] d : DIRS) {
                Pos n = p.add(d[0], d[1], d[2]);
                if (Math.abs(n.x() - start.x()) > RADIUS || Math.abs(n.z() - start.z()) > RADIUS) {
                    truncated = true;
                    continue;
                }
                if (seen.contains(n)) {
                    continue;
                }
                if (seen.size() >= MAX_BLOCKS) {
                    truncated = true;
                    queue.clear();
                    break;
                }
                if (building.test(n)) {
                    seen.add(n);
                    queue.add(n);
                }
            }
        }
        return new Bounds(new Pos(x0, y0, z0), new Pos(x1, y1, z1), seen.size(), truncated);
    }
}
