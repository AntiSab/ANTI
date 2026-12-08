package dev.anti.core;

/** Горизонтальная сторона света. Порядок N,E,S,W соответствует вращению по часовой стрелке. */
public enum Facing {
    NORTH(0, -1), EAST(1, 0), SOUTH(0, 1), WEST(-1, 0);

    /**
     * Все четыре стороны в порядке обхода (N, E, S, W — тот же порядок, что у mask у CONNECTING).
     * {@link Enum#values()} каждый раз копирует массив, а вызовы идут в циклах по блокам — отсюда
     * постоянный мусор; здесь тот же массив, но один. Не мутировать.
     */
    public static final Facing[] SIDES = values();

    public final int dx;
    public final int dz;

    Facing(int dx, int dz) {
        this.dx = dx;
        this.dz = dz;
    }

    /** Поворот — сдвиг по индексу: стороны идут по часовой стрелке. */
    public Facing rotate(Rotation rotation) {
        return SIDES[(ordinal() + rotation.quarterTurns()) & 3];
    }

    public Facing opposite() {
        return SIDES[(ordinal() + 2) & 3];
    }
}
