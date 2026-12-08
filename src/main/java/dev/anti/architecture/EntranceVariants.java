package dev.anti.architecture;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Ещё 50 входных групп (30 каменных, 20 современных) в том же формате, что и образцы игрока ({@link EntranceTemplates}).
 * Их строит сочетание узлов, снятых с образцов: площадка шириной 3…7 и глубиной 1…3, лестница (спереди, по бокам, двойная),
 * козырёк (на столбах, вынесенный, консольный), ограждение (бортик, прутья). Набор детерминирован: из полного перебора
 * сочетаний берутся разбросанные друг от друга. Проход перед дверью (a = 0, h = 0…1) всегда свободен, столбы и ограждение
 * стоят на площадке.
 */
final class EntranceVariants {
    private EntranceVariants() {}

    static final int STONE = 30;
    static final int MODERN = 20;

    static String[] generate() {
        List<String> out = new ArrayList<>();
        int stoneCombos = 3 * 3 * 4 * 4 * 4;
        for (int i = 0; i < STONE; i++) {
            int n = (i * 389 + 11) % stoneCombos;
            int k = 1 + n % 3;
            int depth = 1 + n / 3 % 3;
            int steps = n / 9 % 4;
            int canopy = n / 36 % 4;
            int edge = n / 144 % 4;
            out.add("S|" + stone(k, depth, steps, canopy, edge));
        }
        int modernCombos = 2 * 3 * 3 * 3;
        for (int i = 0; i < MODERN; i++) {
            int n = (i * 31 + 5) % modernCombos;
            int k = 1 + n % 2;
            int depth = 1 + n / 2 % 3;
            int side = n / 6 % 3;
            int canopy = n / 18 % 3;
            out.add("M|" + modern(k, depth, side, canopy, i % 3 != 2));
        }
        return out.toArray(new String[0]);
    }

    /** Клетки одной группы: ключ — позиция, значение — код блока; первая запись побеждает. */
    private static final class Cells {
        final Map<String, String> map = new LinkedHashMap<>();

        void add(int q, int a, int h, String code) {
            map.putIfAbsent(q + "," + a + "," + h, code);
        }

        @Override
        public String toString() {
            StringBuilder sb = new StringBuilder();
            map.forEach((pos, code) -> sb.append(pos).append(',').append(code).append(';'));
            return sb.toString();
        }
    }

    private static String stone(int k, int depth, int steps, int canopy, int edge) {
        Cells c = new Cells();
        c.add(0, 0, -1, "B");
        for (int q = 1; q <= depth; q++) {
            for (int a = -k; a <= k; a++) {
                c.add(q, a, -1, "B");
            }
        }
        // козырёк: столбы (1, 2) или консоль без столбов (3); столбы идут первыми и занимают свои клетки
        if (canopy > 0) {
            if (canopy != 3) {
                for (int h = 0; h <= 2; h++) {
                    c.add(depth, -k, h, "W");
                    c.add(depth, k, h, "W");
                }
            }
            int reach = canopy == 2 ? depth + 1 : depth;
            for (int q = 1; q <= reach; q++) {
                for (int a = -k; a <= k; a++) {
                    c.add(q, a, 3, "L");
                }
            }
        }
        // ограждение: бортик (L) или прутья (I) по бокам, у 3 — ещё и по фронту с проходом посередине
        if (edge > 0) {
            String code = edge == 1 ? "L" : "I";
            for (int q = 1; q <= depth; q++) {
                c.add(q, -k, 0, code);
                c.add(q, k, 0, code);
            }
            if (edge == 3) {
                for (int a = -k; a <= k; a++) {
                    if (a != 0) {
                        c.add(depth, a, 0, "I");
                    }
                }
            }
        }
        // лестница: боковая (2) заменяет фронтальную краем площадки, остальные идут вперёд от площадки
        int front = depth + 1;
        if (steps == 2) {
            for (int a = -k; a <= k; a++) {
                c.add(front, a, -1, "B");
            }
        } else {
            for (int a = -k; a <= k; a++) {
                c.add(front, a, -1, "SW");
            }
        }
        if (steps == 1) {
            for (int a = -k; a <= k; a++) {
                c.add(front + 1, a, -2, "SW");
            }
        } else if (steps >= 2) {
            for (int q = 1; q <= depth; q++) {
                c.add(q, -k - 1, -1, "SS");
                c.add(q, k + 1, -1, "SN");
            }
        }
        return c.toString();
    }

    private static String modern(int k, int depth, int side, int canopy, boolean steps) {
        Cells c = new Cells();
        c.add(0, 0, -1, "B");
        for (int q = 1; q <= depth; q++) {
            for (int a = -k; a <= k; a++) {
                c.add(q, a, -1, "B");
            }
        }
        // боковины: тонкие столбы по фронтальным углам (1) или стеклянные панели вдоль бортов с импостом из стекла (2)
        if (side == 1) {
            for (int h = 0; h <= 2; h++) {
                c.add(depth, -k, h, "W");
                c.add(depth, k, h, "W");
            }
        } else if (side == 2) {
            for (int q = 1; q <= depth; q++) {
                for (int h = 0; h <= 2; h++) {
                    String code = q == depth ? "G" : "P";
                    c.add(q, -k, h, code);
                    c.add(q, k, h, code);
                }
            }
        }
        if (canopy > 0) {
            for (int q = 1; q <= depth; q++) {
                for (int a = -k; a <= k; a++) {
                    // у козырька с кромкой фронтальный ряд — полный блок
                    c.add(q, a, 3, canopy == 2 && q == depth ? "B" : "L");
                }
            }
        }
        if (steps) {
            for (int a = -k; a <= k; a++) {
                c.add(depth + 1, a, -1, "SW");
            }
        }
        return c.toString();
    }
}
