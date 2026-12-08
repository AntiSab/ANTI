package dev.anti.architecture;

import dev.anti.architecture.UrbanRoofs.Rect;
import dev.anti.config.RoofShape;
import dev.anti.core.Role;

import java.util.List;

/**
 * Венчания городских зданий над кровлей: фонарь, шпиль, рама и «шляпа» башен, обелиски и фронтон доходного дома, угловая
 * башенка, башенка сталинки. Только пишет блоки в сетку плана; какое венчание ставить, решает {@link UrbanStrategy}.
 */
final class UrbanCrowns {
    private final PlanGrid g;
    private final int top, w, d, fh;
    private final boolean tower;

    UrbanCrowns(PlanGrid g, int top, int w, int d, int fh, boolean tower) {
        this.g = g;
        this.top = top;
        this.w = w;
        this.d = d;
        this.fh = fh;
        this.tower = tower;
    }

    Rect inset(Rect r, int n) {
        return new Rect(r.x0() + n, r.x1() - n, r.z0() + n, r.z1() - n);
    }

    /** Стенки объёма над кровлей: угловые стойки и остекление (или акцентный материал) по периметру. */
    void crownWalls(Rect q, int fromY, int height, Role wall, Role corner) {
        for (int y = fromY; y < fromY + height; y++) {
            for (int x = q.x0(); x <= q.x1(); x++) {
                for (int z = q.z0(); z <= q.z1(); z++) {
                    if (x != q.x0() && x != q.x1() && z != q.z0() && z != q.z1()) {
                        continue;
                    }
                    boolean c = (x == q.x0() || x == q.x1()) && (z == q.z0() || z == q.z1());
                    g.put(x, y, z, c ? corner : wall);
                }
            }
        }
    }

    void crownSlab(Rect q, int y, Role role) {
        for (int x = q.x0(); x <= q.x1(); x++) {
            for (int z = q.z0(); z <= q.z1(); z++) {
                g.put(x, y, z, role);
            }
        }
    }

    /** Венец башни по форме крыши: фонарь, шпиль, рама, «шляпа», лепестки или технический этаж. */
    void towerCrown(RoofShape shape, List<Rect> topRects) {
        for (Rect r : topRects) {
            int small = Math.min(r.width(), r.depth());
            switch (shape) {
                case LANTERN -> {
                    Rect q = inset(r, Math.max(3, small / 4));
                    if (q.width() >= 4 && q.depth() >= 4) {
                        crownWalls(q, top + 1, 3, Role.WINDOW, Role.STRUCTURE);
                        crownSlab(new Rect(q.x0() - 1, q.x1() + 1, q.z0() - 1, q.z1() + 1), top + 4, Role.ROOF_TRIM);
                    }
                }
                case SPIRE -> {
                    int tiers = Math.max(1, Math.min(3, (small - 6) / 4));
                    int y = UrbanRoofs.stepped(g, r, top, fh, tiers, tower);
                    int cx = (r.x0() + r.x1()) / 2, cz = (r.z0() + r.z1()) / 2;
                    for (int i = 1; i <= 9; i++) {
                        g.put(cx, y + i, cz, i == 9 ? Role.INTERIOR_RAILING : Role.STRUCTURE);
                    }
                }
                case FRAME -> {
                    Rect q = inset(r, 1);
                    for (int x = q.x0(); x <= q.x1(); x++) {
                        for (int z = q.z0(); z <= q.z1(); z++) {
                            boolean edge = x == q.x0() || x == q.x1() || z == q.z0() || z == q.z1();
                            if (!edge) {
                                continue;
                            }
                            boolean post = (x - q.x0()) % 3 == 0 && (z == q.z0() || z == q.z1())
                                    || (z - q.z0()) % 3 == 0 && (x == q.x0() || x == q.x1());
                            for (int y = top + 2; y <= top + 5; y++) {
                                if (post) {
                                    g.put(x, y, z, Role.FACADE_PRIMARY);
                                }
                            }
                            g.put(x, top + 6, z, Role.FACADE_PRIMARY);
                        }
                    }
                }
                case HAT -> {
                    Rect q = inset(r, Math.max(3, small / 5));
                    if (q.width() >= 4 && q.depth() >= 4) {
                        crownWalls(q, top + 1, fh, Role.WINDOW, Role.STRUCTURE);
                        crownSlab(q, top + fh + 1, Role.ROOF_TRIM);
                    }
                    crownSlab(new Rect(r.x0() - 2, r.x1() + 2, r.z0() - 2, r.z1() + 2), top + fh + 2, Role.FACADE_PRIMARY);
                }
                case PETALS -> {
                    int i = 0;
                    for (int x = r.x0(); x <= r.x1(); x++) {
                        for (int z = r.z0(); z <= r.z1(); z++) {
                            if (x != r.x0() && x != r.x1() && z != r.z0() && z != r.z1()) {
                                continue;
                            }
                            if (i++ % 2 == 0) {
                                int h = 3 + (i * 5 + i / 3) % 7;
                                for (int y = top + 2; y <= top + h; y++) {
                                    g.put(x, y, z, Role.FACADE_PRIMARY);
                                }
                            }
                        }
                    }
                }
                default -> { // TECH_FLOOR
                    Rect q = inset(r, 1);
                    crownWalls(q, top + 1, fh - 1, Role.FACADE_SECONDARY, Role.FACADE_SECONDARY);
                    crownSlab(q, top + fh, Role.ROOF_TRIM);
                }
            }
        }
    }

    /** Венчание доходного дома: угловые тумбы-обелиски и ступенчатый фронтон над центром главного фасада. */
    void tenementCrown() {
        for (int x : new int[] {0, w - 1}) {
            for (int z : new int[] {0, d - 1}) {
                g.put(x, top + 1, z, Role.STRUCTURE);
                g.put(x, top + 2, z, Role.STRUCTURE);
                g.put(x, top + 3, z, Role.ROOF_TRIM);
            }
        }
        if (w < 13) {
            return;
        }
        int cx = (w - 1) / 2;
        int[] halfWidth = {3, 2, 1};
        for (int i = 0; i < halfWidth.length; i++) {
            for (int x = cx - halfWidth[i]; x <= cx + halfWidth[i]; x++) {
                g.put(x, top + 2 + i, d - 1, i == halfWidth.length - 1 ? Role.ROOF_TRIM : Role.FACADE_PRIMARY);
            }
        }
    }

    /**
     * Угловая башенка доходного дома (по фото игрока): на переднем углу кровли — объём 5×5 высотой в этаж с окнами
     * на обе улицы, плитой-карнизом и куполом сверху. У широких домов башенки на обоих передних углах.
     */
    void cornerTurret(int seed) {
        if (w < 16 || d < 10 || fh < 4) {
            return;
        }
        boolean both = w >= 28 && (seed & 1) == 0;
        boolean right = ((seed >>> 1) & 1) == 0;
        for (int side = 0; side < 2; side++) {
            boolean east = side == 0 ? right : !right;
            if (side == 1 && !both) {
                break;
            }
            int x0 = east ? w - 5 : 0, z0 = d - 5;
            for (int dy = 1; dy < fh; dy++) {
                for (int x = x0; x <= x0 + 4; x++) {
                    for (int z = z0; z <= z0 + 4; z++) {
                        boolean rim = x == x0 || x == x0 + 4 || z == z0 || z == z0 + 4;
                        if (!rim) {
                            g.put(x, top + dy, z, Role.AIR);
                            continue;
                        }
                        boolean corner = (x == x0 || x == x0 + 4) && (z == z0 || z == z0 + 4);
                        boolean window = !corner && (x == x0 + 2 || z == z0 + 2) && dy >= 1 && dy <= fh - 2;
                        g.put(x, top + dy, z, corner ? Role.STRUCTURE : window ? Role.WINDOW : Role.FACADE_PRIMARY);
                    }
                }
            }
            // карниз на блок шире башенки, над ним купол
            for (int x = x0 - 1; x <= x0 + 5; x++) {
                for (int z = z0 - 1; z <= z0 + 5; z++) {
                    g.put(x, top + fh, z, Role.ROOF_TRIM);
                }
            }
            RoofLevels.apply(g, RoofShape.DOME, new Rect(x0, x0 + 4, z0, z0 + 4), top + fh, 1, UrbanRoofs.Eaves.all(0));
        }
    }

    /** Башенка сталинки над центром кровли: два этажа, шатёр и шпиль. */
    void crownTower() {
        int tw = Math.min(7, Math.min(w, d) - 4);
        if (tw < 5) {
            return;
        }
        if ((tw & 1) == 0) {
            tw--;
        }
        int cx = (w - 1) / 2, cz = (d - 1) / 2;
        Rect r = new Rect(cx - tw / 2, cx + tw / 2, cz - tw / 2, cz + tw / 2);
        int height = 2 * fh;
        for (int dy = 1; dy < height; dy++) {
            for (int x = r.x0(); x <= r.x1(); x++) {
                for (int z = r.z0(); z <= r.z1(); z++) {
                    boolean wall = x == r.x0() || x == r.x1() || z == r.z0() || z == r.z1();
                    if (!wall) {
                        continue;
                    }
                    boolean mid = (x == cx || z == cz) && (dy == 1 || dy == 2 || dy == fh + 1 || dy == fh + 2);
                    boolean corner = (x == r.x0() || x == r.x1()) && (z == r.z0() || z == r.z1());
                    g.put(x, top + dy, z, corner ? Role.STRUCTURE : (mid ? Role.WINDOW : Role.FACADE_SECONDARY));
                }
            }
        }
        for (int x = r.x0(); x <= r.x1(); x++) {
            for (int z = r.z0(); z <= r.z1(); z++) {
                g.put(x, top + height, z, Role.ROOF_BLOCK);
            }
        }
        UrbanRoofs.pitched(g, RoofShape.HIP, r, top + height, 1, 0);
        int peak = UrbanRoofs.surfaceY(g, cx, cz, top + height, tw);
        for (int i = 1; i <= 3; i++) {
            g.put(cx, peak + i, cz, i == 3 ? Role.INTERIOR_RAILING : Role.STRUCTURE);
        }
    }
}
