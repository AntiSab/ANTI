package dev.anti.build;

import dev.anti.core.Pos;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Вытягивание и сжатие готовой постройки (редактор F8). Часть — срез постройки вдоль одной оси (например, пролёт с окнами),
 * поперёк оси она занимает всё сечение дома. Вытянуть: часть повторяется ещё раз сразу за собой, всё, что за ней
 * по направлению dir («хвост» до конца дома), сдвигается дальше на длину части. Сжать: часть вырезается, хвост
 * придвигается на её место, а освободившийся конец занимает то, что было за домом (воздух, земля).
 * Конец дома по направлению задаётся (выделенный дом) или находится сам: последний подряд срез сечения,
 * где есть блоки постройки. Считается без Minecraft: мир — это {@link World}, состояния блоков — любой тип S.
 */
public final class Stretch {
    /** Сколько срезов за частью просматривается в поисках конца дома. */
    public static final int MAX_SCAN = 256;
    /** Предел изменяемых клеток за одну правку. */
    public static final int MAX_CELLS = 2_000_000;

    /** Направление вытягивания: шесть сторон; буква — для команды. */
    public enum Dir {
        EAST(0, 1, "e"), WEST(0, -1, "w"), UP(1, 1, "u"), DOWN(1, -1, "d"), SOUTH(2, 1, "s"), NORTH(2, -1, "n");

        public final int axis;
        public final int sign;
        public final String letter;

        Dir(int axis, int sign, String letter) {
            this.axis = axis;
            this.sign = sign;
            this.letter = letter;
        }

        public static Optional<Dir> parse(String text) {
            String t = text.toLowerCase(Locale.ROOT);
            for (Dir d : values()) {
                if (d.letter.equals(t) || d.name().toLowerCase(Locale.ROOT).equals(t)) {
                    return Optional.of(d);
                }
            }
            return Optional.empty();
        }
    }

    /** Что правке нужно знать о мире. */
    public interface World<S> {
        S get(int x, int y, int z);

        /** Блок постройки: не воздух и не природный рельеф. */
        boolean building(S state);

        /** Сюда можно сдвинуть дом: воздух, трава, земля, листва. */
        boolean free(S state);

        S air();
    }

    /**
     * Итог: changes — новые состояния (только изменившиеся клетки); shift — на сколько блоков вдоль dir сдвинут хвост
     * (минус — к части); tailFrom..tailTo — хвост до сдвига, координаты вдоль оси dir в мире; cutFrom..cutTo — вырезанная
     * часть при сжатии (иначе пусто, cutFrom > cutTo).
     */
    public record Result<S>(Map<Pos, S> changes, int shift, int tailFrom, int tailTo, int cutFrom, int cutTo, String error) {
        public boolean ok() {
            return error == null;
        }

        static <S> Result<S> fail(String error) {
            return new Result<>(Map.of(), 0, 0, -1, 0, -1, error);
        }
    }

    private Stretch() {}

    /**
     * @param min, max  коробка: вдоль оси dir — сама часть, поперёк — сечение дома
     * @param end       конец дома вдоль оси dir (мировая координата) или null — искать самим
     */
    public static <S> Result<S> apply(World<S> world, Pos min, Pos max, Dir dir, boolean grow, Integer end) {
        int[] lo = {Math.min(min.x(), max.x()), Math.min(min.y(), max.y()), Math.min(min.z(), max.z())};
        int[] hi = {Math.max(min.x(), max.x()), Math.max(min.y(), max.y()), Math.max(min.z(), max.z())};
        int ax = dir.axis;
        int s = dir.sign;
        // t — координата «вперёд» по dir: растёт в сторону вытягивания
        int tA = Math.min(s * lo[ax], s * hi[ax]);
        int tB = Math.max(s * lo[ax], s * hi[ax]);
        int len = tB - tA + 1;
        int u = (ax + 1) % 3;
        int v = (ax + 2) % 3;
        long area = (long) (hi[u] - lo[u] + 1) * (hi[v] - lo[v] + 1);

        int tE;
        if (end != null) {
            tE = Math.max(tB, s * end);
        } else {
            tE = tB;
            for (int t = tB + 1; t <= tB + MAX_SCAN && hasBuilding(world, lo, hi, ax, u, v, s * t); t++) {
                tE = t;
            }
        }
        long cells = area * (tE - tB + len);
        if (cells > MAX_CELLS) {
            return Result.fail("Слишком большая область правки: " + cells + " блоков (предел " + MAX_CELLS + ").");
        }

        Map<Pos, S> changes = new LinkedHashMap<>();
        int[] c = new int[3];
        if (grow) {
            // за концом дома должно быть свободно: туда уедет хвост
            for (int t = tE + 1; t <= tE + len; t++) {
                Pos blocked = firstBlocked(world, lo, hi, ax, u, v, s * t);
                if (blocked != null) {
                    return Result.fail("За домом занято (" + blocked.x() + " " + blocked.y() + " " + blocked.z()
                            + "): вытянуть некуда.");
                }
            }
            for (int t = tE + len; t > tB; t--) {
                // хвост переезжает на len вперёд, на его место — копия части по кругу
                int from = t > tB + len ? t - len : tA + (t - tB - 1) % len;
                copy(world, changes, lo, hi, ax, u, v, s * from, s * t, c, false);
            }
            return new Result<>(changes, len, s * (tB + 1), s * tE, 0, -1, null);
        }
        for (int t = tA; t <= tE; t++) {
            // освободившийся конец берёт то, что было за домом, но не соседнюю постройку: её блоки стали бы копией
            copy(world, changes, lo, hi, ax, u, v, s * (t + len), s * t, c, t + len > tE);
        }
        return new Result<>(changes, -len, s * (tB + 1), s * tE, s * tA, s * tB, null);
    }

    /** Есть ли в срезе сечения (координата along по оси ax) блоки постройки. */
    private static <S> boolean hasBuilding(World<S> world, int[] lo, int[] hi, int ax, int u, int v, int along) {
        int[] c = new int[3];
        c[ax] = along;
        for (int a = lo[u]; a <= hi[u]; a++) {
            for (int b = lo[v]; b <= hi[v]; b++) {
                c[u] = a;
                c[v] = b;
                if (world.building(world.get(c[0], c[1], c[2]))) {
                    return true;
                }
            }
        }
        return false;
    }

    private static <S> Pos firstBlocked(World<S> world, int[] lo, int[] hi, int ax, int u, int v, int along) {
        int[] c = new int[3];
        c[ax] = along;
        for (int a = lo[u]; a <= hi[u]; a++) {
            for (int b = lo[v]; b <= hi[v]; b++) {
                c[u] = a;
                c[v] = b;
                if (!world.free(world.get(c[0], c[1], c[2]))) {
                    return new Pos(c[0], c[1], c[2]);
                }
            }
        }
        return null;
    }

    /** Срез from переносится в срез to (координаты вдоль оси в мире); записываются только изменившиеся клетки. */
    private static <S> void copy(World<S> world, Map<Pos, S> changes, int[] lo, int[] hi, int ax, int u, int v, int from, int to, int[] c,
                                 boolean outside) {
        for (int a = lo[u]; a <= hi[u]; a++) {
            for (int b = lo[v]; b <= hi[v]; b++) {
                c[u] = a;
                c[v] = b;
                c[ax] = from;
                S state = world.get(c[0], c[1], c[2]);
                if (outside && !world.free(state)) {
                    state = world.air();
                }
                c[ax] = to;
                S old = world.get(c[0], c[1], c[2]);
                if (!state.equals(old)) {
                    changes.put(new Pos(c[0], c[1], c[2]), state);
                }
            }
        }
    }
}
