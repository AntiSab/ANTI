package dev.anti.architecture;

import dev.anti.core.BlockOp;
import dev.anti.core.Facing;
import dev.anti.core.Role;
import dev.anti.core.Variant;

import java.util.Arrays;
import java.util.function.IntUnaryOperator;

/**
 * Глубина стены по трём образцам (толщина 1, 2, 3). Наружная плоскость здания определяется угловыми столбами;
 * сама стена с окнами — один слой, отодвинутый вглубь на t − 1 блок, а снаружи от неё остаётся только рельеф:
 * <ul>
 *   <li>t = 1: стена и окна в наружной плоскости, рельефа нет;</li>
 *   <li>t = 2: стена на блок вглубь, по бокам каждого окна в наружной плоскости стоят стойки (на высоту окна ±1),
 *       наружные слои между окнами пусты, углы и плиты перекрытий остаются;</li>
 *   <li>t = 3: стена на два блока вглубь, откос ступенью: у каждого проёма на среднем слое стоит возврат стены на всю высоту,
 *       под окном и над ним на среднем слое плиты-карнизы по всей ширине проёма с откосами.</li>
 * </ul>
 * В нише перед окном на каждом ряду окна — закрытый люк в верхней половине клетки (по фасадам игрока): горизонтальные
 * ламели, как жалюзи, во всех наружных слоях ниши.
 * Алгоритм работает над готовой сеткой: убирает массу в наружных слоях и оставляет лишь перечисленный рельеф, поэтому
 * одинаково подходит любому зданию с окнами в плоскости стены. Угловые клетки (в двух направлениях от края), клетки под
 * входными дверями, фундамент и плиты перекрытий не затрагиваются. Перед балконом рельефа нет: наружные слои этажа пусты.
 */
final class WallDepth {
    private WallDepth() {}

    /** Какие клетки плана на этаже k лежат внутри корпуса (координаты корпуса, как у PlanGrid). */
    @FunctionalInterface
    interface Inside {
        boolean test(int x, int z, int k);
    }

    /** Значение winLo у столбца, который на этом этаже ещё не просматривали; NONE — рядов окна в столбце нет. */
    private static final int UNSET = Integer.MIN_VALUE;
    private static final int NONE = Integer.MAX_VALUE;

    /** Род отложенной правки: REMOVE — снять блок, остальные — поставить его вариант (бывшие поля Object[]-записи). */
    private static final byte REMOVE = -1;
    private static final byte PLACE_SECONDARY = 0;
    private static final byte PLACE_VENT = 1;
    private static final byte PLACE_SLAB_TOP = 2;
    private static final byte PLACE_SLAB_BOTTOM = 3;

    static void carve(PlanGrid g, int t, int floors, IntUnaryOperator slabY, Inside inside, int w, int d) {
        if (t < 2) {
            return;
        }
        // Занятость корпуса на этаж считается заранее и с запасом 2t + 1 клеток вокруг: наружная клетка отстоит
        // не дальше чем на t, а shallowStep заглядывает ещё на t − 1 поперёк направления — дальше обращения
        // метода не выходят. Без снимка на каждую клетку уходило до 4t обращений к предикату, а он у дома из
        // многих объёмов перебирает их все.
        int pad = 2 * t + 1;
        int pw = w + 2 * pad, pd = d + 2 * pad;
        boolean[] floorInside = new boolean[pw * pd];
        // Границы проёма столбца по y: раньше ту же колонку просматривали по три раза — сама клетка и её соседи
        // слева/справа. Теперь колонка читается один раз на этаж, а Range вместо неё не заводится вовсе.
        int[] winLo = new int[pw * pd];
        int[] winHi = new int[pw * pd];
        Edits edits = new Edits();
        for (int k = 0; k < floors; k++) {
            int y0 = slabY.applyAsInt(k) + 1;
            int y1 = slabY.applyAsInt(k + 1) - 1;
            for (int z = -pad, iz = 0; iz < pd; z++, iz++) {
                int row = iz * pw;
                for (int x = -pad, ix = 0; ix < pw; x++, ix++) {
                    floorInside[row + ix] = inside.test(x, z, k);
                }
            }
            Arrays.fill(winLo, UNSET);
            edits.clear();
            for (int x = 0; x < w; x++) {
                for (int z = 0; z < d; z++) {
                    if (!floorInside[mi(x, z, pw, pad)]) {
                        continue;
                    }
                    Facing out = null;
                    int dist = 0;
                    int dirs = 0;
                    for (Facing dir : Facing.SIDES) {
                        for (int i = 1; i <= t; i++) {
                            int ox = x + dir.dx * i, oz = z + dir.dz * i;
                            if (!floorInside[mi(ox, oz, pw, pad)]) {
                                if (shallowStep(floorInside, pw, pad, ox, oz, dir, t)) {
                                    break; // мелкий уступ фасада (соседняя секция отступила на 1–2 блока), а не угол дома
                                }
                                dirs++;
                                out = dir;
                                dist = i;
                                break;
                            }
                        }
                    }
                    if (dirs != 1 || dist >= t) {
                        continue; // внутри, угол или слой самой стены
                    }
                    int p = dist - 1;
                    int px = x - out.dx * (t - dist), pz = z - out.dz * (t - dist);
                    int ux = out.dx == 0 ? 1 : 0, uz = out.dx == 0 ? 0 : 1;
                    // перед стеной площадка балкона: рельеф встал бы на неё и перекрыл дверь — наружные слои пусты, как у двери
                    BlockOp front = g.get(x + out.dx * dist, y0 - 1, z + out.dz * dist);
                    boolean door = doorColumn(g, px, pz, y0, y1) || front != null && front.role() == Role.BALCONY_FLOOR;
                    int ownMi = mi(px, pz, pw, pad), leftMi = mi(px - ux, pz - uz, pw, pad), rightMi = mi(px + ux, pz + uz, pw, pad);
                    windowSpan(g, px, pz, y0, y1, winLo, winHi, ownMi);
                    windowSpan(g, px - ux, pz - uz, y0, y1, winLo, winHi, leftMi);
                    windowSpan(g, px + ux, pz + uz, y0, y1, winLo, winHi, rightMi);
                    int ownLo = winLo[ownMi], ownHi = winHi[ownMi];
                    boolean own = ownLo != NONE;
                    int sideMi = winLo[leftMi] != NONE ? leftMi : rightMi;
                    int sideLo = winLo[sideMi], sideHi = winHi[sideMi];
                    for (int y = y0; y <= y1; y++) {
                        BlockOp cur = g.get(x, y, z);
                        boolean empty = cur == null || cur.role() == Role.AIR;
                        if (empty && !door && own && y >= ownLo && y <= ownHi && windowAt(g, px, y, pz)) {
                            edits.add(x, y, z, PLACE_VENT, out); // ламель перед стеклом (ниша уже пуста)
                            continue;
                        }
                        if (cur == null || !wallMass(cur.role())) {
                            continue;
                        }
                        if (door) {
                            edits.add(x, y, z, REMOVE, null); // над дверью и по бокам в нише лишних блоков нет
                            continue;
                        }
                        if (own) {
                            // ниша перед окном; на среднем слое t = 3 остаются подоконная и надоконная плиты
                            if (t == 3 && p == 1 && y == ownLo - 1) {
                                edits.add(x, y, z, PLACE_SLAB_TOP, null);
                            } else if (t == 3 && p == 1 && y == ownHi + 1) {
                                edits.add(x, y, z, PLACE_SLAB_BOTTOM, null);
                            } else if (y >= ownLo && y <= ownHi && windowAt(g, px, y, pz)) {
                                edits.add(x, y, z, PLACE_VENT, out); // ламель перед стеклом
                            } else {
                                edits.add(x, y, z, REMOVE, null);
                            }
                        } else if (sideLo != NONE) {
                            if (t == 2 && y >= sideLo - 1 && y <= sideHi + 1) {
                                edits.add(x, y, z, PLACE_SECONDARY, null); // стойка у проёма
                            } else if (t == 3 && p == 1) {
                                if (y == sideLo - 1) {
                                    edits.add(x, y, z, PLACE_SLAB_TOP, null);
                                } else if (y == sideHi + 1) {
                                    edits.add(x, y, z, PLACE_SLAB_BOTTOM, null);
                                }
                                // иначе возврат стены остаётся как есть
                            } else {
                                edits.add(x, y, z, REMOVE, null);
                            }
                        } else {
                            edits.add(x, y, z, REMOVE, null);
                        }
                    }
                }
            }
            edits.apply(g);
        }
    }

    /** Клетка этажа в снимке занятости; окно снимка охватывает все обращения carve (см. pad). */
    private static int mi(int x, int z, int pw, int pad) {
        return (z + pad) * pw + x + pad;
    }

    /**
     * Ряды окна или двери столбца (x, z): колонка читается один раз на этаж, результат — в winLo/winHi по индексу
     * mi. NONE в winLo — проёма нет (раньше за это отвечал null Range).
     */
    private static void windowSpan(PlanGrid g, int x, int z, int y0, int y1, int[] winLo, int[] winHi, int mi) {
        if (winLo[mi] != UNSET) {
            return;
        }
        int lo = NONE, hi = 0;
        for (int y = y0; y <= y1; y++) {
            BlockOp o = g.get(x, y, z);
            if (o != null && (o.role() == Role.WINDOW || o.role() == Role.DOOR)) {
                if (lo == NONE) {
                    lo = y;
                }
                hi = y;
            }
        }
        winLo[mi] = lo;
        winHi[mi] = hi;
    }

    /**
     * Наружная клетка (ox, oz), найденная по направлению dir, — край мелкого уступа: поперёк dir не дальше t − 1 клеток
     * снова начинается масса дома (соседняя секция стоит на 1–2 блока глубже). Такой край не делает клетку угловой:
     * иначе у уступа на всю толщину стены остаётся сплошной столб, отдельно стоящий перед утопленной стеной.
     */
    private static boolean shallowStep(boolean[] floorInside, int pw, int pad, int ox, int oz, Facing dir, int t) {
        int px = dir.dz, pz = dir.dx; // поперёк направления
        for (int i = 1; i < t; i++) {
            if (floorInside[mi(ox + px * i, oz + pz * i, pw, pad)] || floorInside[mi(ox - px * i, oz - pz * i, pw, pad)]) {
                return true;
            }
        }
        return false;
    }

    private static boolean wallMass(Role r) {
        return r == Role.FACADE_PRIMARY || r == Role.FACADE_SECONDARY || r == Role.STRUCTURE || r == Role.WINDOW;
    }

    /** В клетке стены (x, y, z) — стекло окна. */
    private static boolean windowAt(PlanGrid g, int x, int y, int z) {
        BlockOp o = g.get(x, y, z);
        return o != null && o.role() == Role.WINDOW;
    }

    private static boolean doorColumn(PlanGrid g, int x, int z, int y0, int y1) {
        for (int y = y0; y <= y1; y++) {
            BlockOp o = g.get(x, y, z);
            if (o != null && (o.role() == Role.DOOR || o.role() == Role.BALCONY_DOOR)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Отложенные правки этажа: параллельные массивы вместо {@code List<int[]>} и {@code List<Object[]>} — на этаж
     * их приходятся тысячи, и каждая прежняя запись стоила своему объекту-коробке, а координаты в ней ещё и
     * Integer'ом. Порядок тот же: сначала снятие блоков, потом установки.
     */
    private static final class Edits {
        private int[] xs = new int[64], ys = new int[64], zs = new int[64];
        private byte[] kind = new byte[64];
        private Facing[] out = new Facing[64];
        private int n;

        void add(int x, int y, int z, byte what, Facing face) {
            if (n == xs.length) {
                int cap = n << 1;
                xs = Arrays.copyOf(xs, cap);
                ys = Arrays.copyOf(ys, cap);
                zs = Arrays.copyOf(zs, cap);
                kind = Arrays.copyOf(kind, cap);
                out = Arrays.copyOf(out, cap);
            }
            xs[n] = x;
            ys[n] = y;
            zs[n] = z;
            kind[n] = what;
            out[n] = face;
            n++;
        }

        void clear() {
            n = 0;
        }

        void apply(PlanGrid g) {
            for (int i = 0; i < n; i++) {
                if (kind[i] == REMOVE) {
                    g.remove(xs[i], ys[i], zs[i]);
                }
            }
            for (int i = 0; i < n; i++) {
                int x = xs[i], y = ys[i], z = zs[i];
                switch (kind[i]) {
                    case PLACE_SECONDARY -> g.put(x, y, z, Role.FACADE_SECONDARY);
                    case PLACE_VENT -> g.put(x, y, z, Role.AC_VENT, out[i], Variant.TRAPDOOR_TOP);
                    case PLACE_SLAB_TOP -> g.put(x, y, z, Role.SILL, Facing.NORTH, Variant.SLAB_TOP);
                    case PLACE_SLAB_BOTTOM -> g.put(x, y, z, Role.SILL, Facing.NORTH, Variant.SLAB_BOTTOM);
                    default -> {
                    }
                }
            }
        }
    }
}
