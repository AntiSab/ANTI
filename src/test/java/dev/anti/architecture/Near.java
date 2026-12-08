package dev.anti.architecture;

import dev.anti.core.Pos;

import java.util.Set;

/** Достижима ли клетка или любая рядом (лестница может занять центр комнаты). */
final class Near {
    private Near() {}

    static boolean contains(Set<Pos> reach, Pos c) {
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                if (reach.contains(new Pos(c.x() + dx, c.y(), c.z() + dz))) {
                    return true;
                }
            }
        }
        return false;
    }
}
