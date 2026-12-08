package dev.anti.architecture;

import dev.anti.config.FootprintShape;

import java.util.ArrayList;
import java.util.List;

/**
 * Планы зданий в виде букв: набор прямоугольников «рук» в габарите w×d. Координата z растёт к фасаду (вход при z = d−1).
 * Ширина руки задаётся снаружи, чтобы внутри руки оставалось место под стены и комнату.
 */
public final class Footprints {
    private Footprints() {}

    record Arm(int x0, int x1, int z0, int z1) {
        boolean has(int x, int z) {
            return x >= x0 && x <= x1 && z >= z0 && z <= z1;
        }

        int width() { return x1 - x0 + 1; }
        int depth() { return z1 - z0 + 1; }
    }

    /** Ширина руки: треть меньшей стороны, не тоньше minArm. */
    static int armWidth(int w, int d, int minArm) {
        return Math.max(minArm, Math.min(w, d) / 3);
    }

    /** Ширина руки с учётом настройки «внутренний отступ» (0 — автоматически); не тоньше стен с комнатой и не шире, чем остаётся двор. */
    public static int armFor(int w, int d, int wall, int inset) {
        int min = 2 * wall + 3;
        if (inset <= 0) {
            return armWidth(w, d, min);
        }
        return Math.max(min, Math.min(inset, (Math.min(w, d) - 3) / 2));
    }

    /** Наименьшая сторона габарита, при которой форма читается: руки и двор помещаются. */
    public static int minSide(FootprintShape shape, int minArm) {
        return switch (shape) {
            case L_SHAPE -> 2 * minArm + 2;
            case COURTYARD -> 2 * minArm + 4;
            case B_SHAPE -> 3 * minArm + 2;
            default -> 3 * minArm;
        };
    }

    static List<Arm> arms(FootprintShape shape, int w, int d, int a) {
        List<Arm> r = new ArrayList<>();
        int cx = (w - a) / 2;
        int cz = (d - a) / 2;
        switch (shape) {
            case L_SHAPE -> {
                r.add(new Arm(0, w - 1, 0, a - 1));
                r.add(new Arm(0, a - 1, 0, d - 1));
            }
            case U_SHAPE -> {
                r.add(new Arm(0, w - 1, 0, a - 1));
                r.add(new Arm(0, a - 1, 0, d - 1));
                r.add(new Arm(w - a, w - 1, 0, d - 1));
            }
            case C_SHAPE -> {
                r.add(new Arm(0, a - 1, 0, d - 1));
                r.add(new Arm(0, w - 1, 0, a - 1));
                r.add(new Arm(0, w - 1, d - a, d - 1));
            }
            case H_SHAPE -> {
                r.add(new Arm(0, a - 1, 0, d - 1));
                r.add(new Arm(w - a, w - 1, 0, d - 1));
                r.add(new Arm(0, w - 1, cz, cz + a - 1));
            }
            case T_SHAPE -> {
                r.add(new Arm(0, w - 1, 0, a - 1));
                r.add(new Arm(cx, cx + a - 1, 0, d - 1));
            }
            case B_SHAPE -> {
                int bz = d - Math.max(a + 2, d * 3 / 5);
                r.add(new Arm(0, a - 1, 0, d - 1));
                r.add(new Arm(0, w - a - 1, 0, a - 1));
                r.add(new Arm(0, w - 1, bz, bz + a - 1));
                r.add(new Arm(0, w - 1, d - a, d - 1));
                r.add(new Arm(w - a, w - 1, bz, d - 1));
            }
            case CHE_SHAPE -> {
                r.add(new Arm(0, a - 1, 0, cz + a - 1));
                r.add(new Arm(0, w - 1, cz, cz + a - 1));
                r.add(new Arm(w - a, w - 1, 0, d - 1));
            }
            case X_SHAPE -> {
                r.add(new Arm(cx, cx + a - 1, 0, d - 1));
                r.add(new Arm(0, w - 1, cz, cz + a - 1));
            }
            case SH_SHAPE -> {
                r.add(new Arm(0, w - 1, 0, a - 1));
                r.add(new Arm(0, a - 1, 0, d - 1));
                r.add(new Arm(cx, cx + a - 1, 0, d - 1));
                r.add(new Arm(w - a, w - 1, 0, d - 1));
            }
            case COURTYARD -> {
                r.add(new Arm(0, w - 1, 0, a - 1));
                r.add(new Arm(0, w - 1, d - a, d - 1));
                r.add(new Arm(0, a - 1, 0, d - 1));
                r.add(new Arm(w - a, w - 1, 0, d - 1));
            }
            case ZIGZAG -> {
                // два сдвинутых объёма: чем толще «рука» a, тем крупнее объёмы и меньше вырезы по углам
                int bw = Math.min(w - 3, Math.max(2 * a + 2, (w + 4) / 2));
                int bh = Math.min(d - 3, Math.max(2 * a + 2, (d + 4) / 2));
                r.add(new Arm(0, bw - 1, 0, bh - 1));
                r.add(new Arm(w - bw, w - 1, d - bh, d - 1));
            }
            case STEPPED_PLAN -> {
                // три объёма уступами по диагонали; размер объёма задаёт толщина руки a
                int bw = Math.min(w - 4, Math.max(2 * a + 2, (w + 6) / 3 + 1));
                int bh = Math.min(d - 4, Math.max(2 * a + 2, (d + 6) / 3 + 1));
                int sx = (w - bw) / 2, sz = (d - bh) / 2;
                for (int i = 0; i < 3; i++) {
                    r.add(new Arm(i * sx, i * sx + bw - 1, i * sz, i * sz + bh - 1));
                }
            }
            default -> r.add(new Arm(0, w - 1, 0, d - 1));
        }
        return r;
    }

    /** Проезд-арка на первом этаже: в кольце с двором и в «Б» (замкнутая петля) — проход через переднюю перекладину по центру; иначе null. */
    static boolean[][] archCells(FootprintShape shape, int w, int d, int a) {
        if (shape != FootprintShape.COURTYARD && shape != FootprintShape.B_SHAPE) {
            return null;
        }
        boolean[][] m = new boolean[w][d];
        int cx = (w - 1) / 2;
        for (int x = cx - 1; x <= cx + 1; x++) {
            for (int z = d - a; z < d; z++) {
                m[x][z] = true;
            }
        }
        return m;
    }

    static boolean[][] mask(FootprintShape shape, int w, int d, int a) {
        boolean[][] m = new boolean[w][d];
        for (Arm arm : arms(shape, w, d, a)) {
            for (int x = Math.max(0, arm.x0); x <= Math.min(w - 1, arm.x1); x++) {
                for (int z = Math.max(0, arm.z0); z <= Math.min(d - 1, arm.z1); z++) {
                    m[x][z] = true;
                }
            }
        }
        return m;
    }
}
