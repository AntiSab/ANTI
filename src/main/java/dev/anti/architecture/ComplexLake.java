package dev.anti.architecture;

import dev.anti.architecture.ComplexSite.Box;
import dev.anti.core.Facing;
import dev.anti.core.Role;
import dev.anti.core.Variant;

/**
 * Озеро во весь участок: газон, песчаный берег, вода от уровня земли вглубь (на дне — песок), мощёная дорожка вокруг с
 * фонарями, деревья и цветы по лужайке. Берег неровный (сумма трёх гармоник по углу, как у озёр мира «Город»), глубина растёт
 * от берега к середине и ограничена фундаментом плана: вода лежит в земле, а не над ней.
 */
final class ComplexLake {
    private static final int SAND = RoomTemplates.intern("minecraft:sand");
    /** Самое глубокое место озера, блоков: глубже вода уходит в слой фундамента, которого у плана нет. */
    private static final int MAX_DEPTH = 4;
    /** Песчаный берег — от кромки воды до этой доли радиуса. */
    private static final double SHORE = 1.12;
    /** Дорожка вокруг озера: от берега до этой доли радиуса. */
    private static final double WALK = 1.3;
    /** Каждая какая по счёту клетка дорожки несёт фонарь. */
    private static final int LAMP_EVERY = 30;

    private ComplexLake() {}

    static void lake(ComplexSite c) {
        Box lot = new Box(0, c.w - 1, 0, c.d - 1);
        c.ground(lot, Role.YARD_GRASS);
        int margin = Math.max(4, Math.min(c.w, c.d) / 6);
        double rx = (c.w / 2.0 - margin) / 1.25, rz = (c.d / 2.0 - margin) / 1.25;
        double a = c.rnd.nextDouble() * 6.28, b = c.rnd.nextDouble() * 6.28, d = c.rnd.nextDouble() * 6.28;
        int deepest = Math.max(1, Math.min(MAX_DEPTH, c.f));
        int walk = 0;
        for (int x = 0; x < c.w; x++) {
            for (int z = 0; z < c.d; z++) {
                double u = (x + 0.5 - c.w / 2.0) / rx, v = (z + 0.5 - c.d / 2.0) / rz;
                double angle = Math.atan2(v, u);
                double wobble = 0.09 * Math.sin(2 * angle + a) + 0.07 * Math.sin(3 * angle + b) + 0.05 * Math.sin(5 * angle + d);
                double r = Math.sqrt(u * u + v * v) / (1 + wobble);
                if (r < 1.0) {
                    int depth = Math.max(1, (int) Math.ceil(deepest * (1 - r * r)));
                    for (int y = c.f - depth + 1; y <= c.f; y++) {
                        c.g.put(x, y, z, Role.WATER);
                    }
                    if (c.f - depth >= 0) {
                        c.g.put(x, c.f - depth, z, Role.FURNITURE, Facing.NORTH, Variant.NONE, SAND);
                    }
                } else if (r < SHORE) {
                    c.g.put(x, c.f, z, Role.FURNITURE, Facing.NORTH, Variant.NONE, SAND);
                } else if (r < WALK) {
                    c.g.put(x, c.f, z, Role.PATH);
                    if (walk++ % LAMP_EVERY == LAMP_EVERY / 2) { // фонарь на каждой тридцатой клетке дорожки, по порядку обхода
                        c.lamp(x, z, 4);
                    }
                }
            }
        }
        for (int x = 3; x < c.w - 3; x += 6) {
            for (int z = 3; z < c.d - 3; z += 6) {
                int tx = x + c.rnd.nextInt(3) - 1, tz = z + c.rnd.nextInt(3) - 1;
                if (!onLawn(c, tx, tz, rx, rz, a, b, d) || c.rnd.nextInt(100) < 35) {
                    continue;
                }
                c.tree(tx, tz, 8, 3);
            }
        }
        for (int x = 1; x < c.w - 1; x++) {
            for (int z = 1; z < c.d - 1; z++) {
                if (onLawn(c, x, z, rx, rz, a, b, d) && c.rnd.nextInt(100) < 4) {
                    c.putIfAir(x, c.f + 1, z, Role.PLANT, Facing.NORTH, Variant.NONE, 0);
                }
            }
        }
        c.entranceX = c.w / 2;
        c.entranceZ = c.d;
    }

    /** Клетка на лужайке: за дорожкой, дальше {@link #WALK} долей радиуса от середины озера, и на ней ничего не стоит. */
    private static boolean onLawn(ComplexSite c, int x, int z, double rx, double rz, double a, double b, double d) {
        double u = (x + 0.5 - c.w / 2.0) / rx, v = (z + 0.5 - c.d / 2.0) / rz;
        double angle = Math.atan2(v, u);
        double wobble = 0.09 * Math.sin(2 * angle + a) + 0.07 * Math.sin(3 * angle + b) + 0.05 * Math.sin(5 * angle + d);
        double r = Math.sqrt(u * u + v * v) / (1 + wobble);
        var at = c.g.get(x, c.f + 1, z);
        return r >= WALK + 0.1 && (at == null || at.role() == Role.AIR);
    }
}
