package dev.anti.architecture;

import dev.anti.core.BlockOp;
import dev.anti.core.Facing;
import dev.anti.core.Role;
import dev.anti.core.Variant;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;

/**
 * Ставит входную группу по образцам игрока ({@link EntranceTemplates}). Образец выбирается по seed; иногда берётся
 * «среднее» из двух: площадка и ступени одного, столбы и козырёк другого (только там, где они стоят на площадке первого);
 * образец может быть отзеркален вдоль стены. Все блоки — роли палитры дома.
 */
final class EntrancePorches {
    private EntrancePorches() {}

    /**
     * @param cx      клетка двери вдоль стены (координаты корпуса)
     * @param line    клетка наружной грани стены в плоскости двери (вдоль оси наружу)
     * @param out     направление наружу
     * @param doorY   высота нижней половины двери
     * @param maxDepth насколько далеко от стены можно строить (запас плана)
     * @param nonce   отличает входы одного здания
     * @return true, если входная группа поставлена
     */
    static boolean place(PlanGrid g, boolean modern, long seed, int nonce, int cx, int line, Facing out, int doorY, int maxDepth) {
        List<EntranceTemplates.Template> pool = EntranceTemplates.of(modern, maxDepth);
        if (pool.isEmpty()) {
            return false;
        }
        SplittableRandom rnd = new SplittableRandom(seed * 0x9E3779B97F4A7C15L + nonce * 0xBF58476D1CE4E5B9L + 17);
        EntranceTemplates.Template a = pool.get(rnd.nextInt(pool.size()));
        EntranceTemplates.Template b0 = rnd.nextInt(3) == 0 ? pool.get(rnd.nextInt(pool.size())) : null;
        boolean mirror = rnd.nextBoolean();
        int turns = Math.floorMod(out.ordinal() - Facing.EAST.ordinal(), 4);

        // площадка первого образца: на неё опираются столбы и козырёк второго
        Set<Long> pad = new HashSet<>();
        for (EntranceTemplates.Cell c : a.cells()) {
            if (c.h() < 0) {
                pad.add(key(c.q(), c.a()));
            }
        }
        // «среднее» только если столбы и козырёк второго образца целиком стоят на площадке первого, иначе выходит висящая конструкция
        EntranceTemplates.Template b = b0;
        if (b != null) {
            for (EntranceTemplates.Cell c : b.cells()) {
                if (c.h() >= 0 && !pad.contains(key(c.q(), c.a()))) {
                    b = null;
                    break;
                }
            }
        }
        Map<Long, Integer> lowest = new HashMap<>();
        for (EntranceTemplates.Cell c : a.cells()) {
            lowest.merge(key(c.q(), c.a()), c.h(), Math::min);
        }
        if (b != null && b != a) {
            for (EntranceTemplates.Cell c : b.cells()) {
                if (c.h() >= 0 && pad.contains(key(c.q(), c.a()))) {
                    lowest.merge(key(c.q(), c.a()), c.h(), Math::min);
                }
            }
        }
        for (EntranceTemplates.Cell c : a.cells()) {
            put(g, modern, c, mirror, turns, cx, line, doorY, true, c.h() == lowest.get(key(c.q(), c.a())) && c.h() <= 0);
        }
        if (b != null && b != a) {
            for (EntranceTemplates.Cell c : b.cells()) {
                if (c.h() >= 0 && pad.contains(key(c.q(), c.a()))) {
                    put(g, modern, c, mirror, turns, cx, line, doorY, false, c.h() == lowest.get(key(c.q(), c.a())) && c.h() <= 0);
                }
            }
        }
        // проём в стене у современных зданий: клетки двери образца свободны, дверь не ставится
        if (modern) {
            for (int[] d : a.doors()) {
                if (d[0] == 0) {
                    int[] w = world(d[0], mirror ? -d[1] : d[1], turns, cx, line);
                    for (int h = 0; h <= 2; h++) {
                        g.put(w[0], doorY + d[2] + h, w[1], Role.AIR);
                    }
                }
            }
        }
        return true;
    }

    private static long key(int q, int a) {
        return ((long) q << 32) ^ (a & 0xffffffffL);
    }

    /** Мировые x, z клетки образца (q наружу, a вдоль стены) при повороте на turns четвертей по часовой стрелке. */
    private static int[] world(int q, int a, int turns, int cx, int line) {
        int x = q, z = a;
        for (int i = 0; i < turns; i++) {
            int nx = -z, nz = x;
            x = nx;
            z = nz;
        }
        // образец рисован от клетки двери (cx, line)
        return new int[] {cx + x, line + z};
    }

    private static void put(PlanGrid g, boolean modern, EntranceTemplates.Cell c, boolean mirror, int turns, int cx, int line,
                            int doorY, boolean overwriteBelow, boolean grounded) {
        int a = mirror ? -c.a() : c.a();
        int[] w = world(c.q(), a, turns, cx, line);
        int y = doorY + c.h();
        Facing f = c.facing();
        if (f != null) {
            Facing m = mirror && (f == Facing.NORTH || f == Facing.SOUTH) ? f.opposite() : f;
            f = Facing.values()[(m.ordinal() + turns) % 4];
        }
        Role role = EntranceTemplates.role(c.code(), modern);
        Variant v = EntranceTemplates.variant(c.code());
        boolean placed;
        if (c.h() < 0 && overwriteBelow) {
            g.put(w[0], y, w[1], role, f, v);
            placed = true;
        } else {
            placed = g.putIfFree(w[0], y, w[1], role, f, v, 0);
        }
        // столбы, прутья и стекло на уровне двери не висят: если под ними пусто (ступень ниже площадки), под них — основание
        boolean upright = c.h() == 0 && "WIPG".indexOf(c.code()) >= 0 && g.get(w[0], y - 1, w[1]) == null;
        if (placed && (grounded || upright)) {
            // колонны и площадка доходят до земли: основание под нижней клеткой столбца
            for (int fy = y - 1; fy >= 0; fy--) {
                BlockOp below = g.get(w[0], fy, w[1]);
                if (below != null) {
                    break;
                }
                g.put(w[0], fy, w[1], Role.FOUNDATION);
            }
        }
    }
}
