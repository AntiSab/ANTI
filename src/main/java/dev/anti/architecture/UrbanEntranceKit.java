package dev.anti.architecture;

import dev.anti.core.Role;

import java.util.SplittableRandom;

/**
 * Входные группы городских зданий: стеклянный портал, бетонный козырёк, современные тамбуры, навесы и витрины, пилястры у
 * двери. Только пишет блоки в сетку плана; какую группу ставить, решает {@link UrbanStrategy}.
 */
final class UrbanEntranceKit {
    private final PlanGrid g;
    private final int base, w, t, fh;

    UrbanEntranceKit(PlanGrid g, int base, int w, int t, int fh) {
        this.g = g;
        this.base = base;
        this.w = w;
        this.t = t;
        this.fh = fh;
    }

    /** Вторая колонка проёма современного входа: проём шириной в два блока без двери, как стеклянный портал. */
    int portalNeighbor(int cx) {
        return cx + 1 <= w - 2 - t ? cx + 1 : cx - 1;
    }

    /** Стеклянный портал: проём 1×3 без двери (вторую клетку открывает образец входной группы), по бокам белые (акцентные) колонны, над ним перемычка. */
    void openPortal(int cx, int fl, int doorY) {
        int lo = cx, hi = cx;
        for (int p = 0; p < t; p++) {
            for (int y = doorY; y <= doorY + 2; y++) {
                g.put(lo, y, fl - p, Role.AIR);
                g.put(lo - 1, y, fl - p, Role.STRUCTURE);
                g.put(hi + 1, y, fl - p, Role.STRUCTURE);
            }
            if (fh > 4) {
                for (int x = lo - 1; x <= hi + 1; x++) {
                    g.put(x, doorY + 3, fl - p, Role.STRUCTURE);
                }
            }
        }
    }

    /** Простенки по бокам двери: пилястры другим материалом высотой в дверной проём. */
    void surround(int cx, Role role, int dFront) {
        for (int x : new int[] {cx - 1, cx + 1}) {
            if (x < t || x > w - 1 - t) {
                continue;
            }
            for (int y = base + 1; y <= base + 2; y++) {
                g.put(x, y, dFront - 1, role);
            }
        }
    }

    /** Бетонный козырёк подъезда: плита с кромкой, кирпичные пилястры у двери, ограждение площадки. */
    void canopyEntrance(int cx, int left, int right, int dFront, long seed) {
        surround(cx, Role.FACADE_SECONDARY, dFront);
        int canopyY = base + 4;
        for (int x = left - 1; x <= right + 1; x++) {
            for (int z = dFront - 1; z <= dFront + 1; z++) {
                g.put(x, canopyY, z, z == dFront + 1 ? Role.ROOF_TRIM : Role.ROOF_BLOCK);
            }
        }
        boolean fence = new SplittableRandom(seed ^ 0xBB67AE8584CAA73BL).nextBoolean();
        Role support = fence ? Role.INTERIOR_RAILING : Role.ROOF_TRIM;
        for (int x : new int[] {left - 1, right + 1}) {
            for (int y = base + 1; y < canopyY; y++) {
                g.put(x, y, dFront + 1, support);
            }
            for (int fy = 0; fy <= base; fy++) {
                g.put(x, fy, dFront + 1, Role.FOUNDATION);
            }
        }
        // боковое ограждение площадки: железные прутья вдоль крайних колонок
        for (int x : new int[] {left, right}) {
            for (int z = dFront; z <= dFront + 1; z++) {
                g.put(x, base + 1, z, Role.BALCONY_RAILING);
            }
        }
    }

    /** Современная входная группа: 0 — остеклённый тамбур, 1 — стеклянный навес на стойках, 2 — витрина с козырьком. */
    void modernEntrance(int cx, int kind, int dFront) {
        switch (kind) {
            case 0 -> {
                int zf = dFront + 2;
                for (int y = base + 1; y <= base + 3; y++) {
                    for (int x = cx - 2; x <= cx + 2; x++) {
                        boolean post = x == cx - 2 || x == cx + 2;
                        boolean opening = (x == cx || x == portalNeighbor(cx)) && y <= base + 2;
                        g.put(x, y, zf, opening ? Role.AIR : post ? Role.STRUCTURE : Role.WINDOW);
                    }
                    for (int z = dFront; z < zf; z++) {
                        g.put(cx - 2, y, z, z == dFront + 1 ? Role.WINDOW : Role.STRUCTURE);
                        g.put(cx + 2, y, z, z == dFront + 1 ? Role.WINDOW : Role.STRUCTURE);
                    }
                }
                for (int x = cx - 3; x <= cx + 3; x++) {
                    for (int z = dFront; z <= zf + 1; z++) {
                        g.put(x, base + 4, z, Role.ROOF_TRIM);
                    }
                }
            }
            case 1 -> {
                for (int x : new int[] {cx - 3, cx + 3}) {
                    for (int y = base + 1; y <= base + 3; y++) {
                        g.put(x, y, dFront + 2, Role.STRUCTURE);
                    }
                }
                for (int x = cx - 3; x <= cx + 3; x++) {
                    for (int z = dFront; z <= dFront + 2; z++) {
                        boolean beam = (x - cx) % 2 == 0 || z == dFront + 2;
                        g.put(x, base + 4, z, beam ? Role.STRUCTURE : Role.WINDOW);
                    }
                }
            }
            case 3 -> {
                // остеклённый бокс с открытым фасадом на белой площадке: стойки по углам, плита сверху
                int nb = portalNeighbor(cx);
                int lo = Math.min(cx, nb) - 1, hi = Math.max(cx, nb) + 1;
                for (int y = base + 1; y <= base + 3; y++) {
                    for (int z = dFront; z <= dFront + 2; z++) {
                        boolean corner = z == dFront + 2;
                        g.put(lo, y, z, corner ? Role.STRUCTURE : Role.WINDOW);
                        g.put(hi, y, z, corner ? Role.STRUCTURE : Role.WINDOW);
                    }
                }
                for (int x = lo - 1; x <= hi + 1; x++) {
                    for (int z = dFront; z <= dFront + 3; z++) {
                        g.put(x, base + 4, z, Role.ROOF_TRIM);
                    }
                }
            }
            case 4 -> {
                // портал с козырьком на двух колоннах и стеклянными ширмами по бокам
                for (int y = base + 1; y <= base + 3; y++) {
                    for (int x : new int[] {cx - 3, cx + 3}) {
                        g.put(x, y, dFront + 2, Role.STRUCTURE);
                        g.put(x, y, dFront, Role.WINDOW);
                        g.put(x, y, dFront + 1, Role.WINDOW);
                    }
                }
                for (int x = cx - 3; x <= cx + 3; x++) {
                    for (int z = dFront; z <= dFront + 2; z++) {
                        g.put(x, base + 4, z, z == dFront + 2 ? Role.STRUCTURE : Role.ROOF_TRIM);
                    }
                }
            }
            default -> {
                for (int x = cx - 3; x <= cx + 3; x++) {
                    if (x == cx || x == portalNeighbor(cx) || x < t || x > w - 1 - t) {
                        continue;
                    }
                    Role pane = Math.abs(x - cx) % 2 == 1 ? Role.STRUCTURE : Role.WINDOW;
                    for (int y = base + 1; y <= base + 2; y++) {
                        for (int p = 0; p < t; p++) {
                            g.put(x, y, dFront - 1 - p, t >= 2 && p < t - 1 && pane == Role.WINDOW ? Role.AIR : pane);
                        }
                    }
                }
                for (int x = cx - 1; x <= cx + 1; x++) {
                    g.put(x, base + 3, dFront, Role.WINDOW);
                    g.put(x, base + 3, dFront + 1, Role.STRUCTURE);
                }
            }
        }
    }
}
