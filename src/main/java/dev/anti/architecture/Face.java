package dev.anti.architecture;

import dev.anti.core.Facing;

/**
 * Сторона фасада в локальных координатах здания. FRONT — сторона +Z (там вход).
 * Позиция на фасаде: a — вдоль стены, q — расстояние от наружной грани стены:
 * q = 0 — наружный блок стены, q &gt; 0 — наружу, q &lt; 0 — вглубь стены.
 */
public enum Face {
    FRONT(Facing.SOUTH), BACK(Facing.NORTH), LEFT(Facing.WEST), RIGHT(Facing.EAST);

    public final Facing outward;

    Face(Facing outward) {
        this.outward = outward;
    }

    public int length(int width, int depth) {
        return (this == FRONT || this == BACK) ? width : depth;
    }

    public int x(int a, int q, int width, int depth) {
        return switch (this) {
            case FRONT, BACK -> a;
            case LEFT -> -q;
            case RIGHT -> width - 1 + q;
        };
    }

    public int z(int a, int q, int width, int depth) {
        return switch (this) {
            case FRONT -> depth - 1 + q;
            case BACK -> -q;
            case LEFT, RIGHT -> a;
        };
    }
}
