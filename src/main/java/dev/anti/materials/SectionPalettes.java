package dev.anti.materials;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Список палитр здания с несколькими секциями (подъездами таунхауса): в команде и в параметре palette
 * записывается через запятую — «brick,sand,graphite». Секция i берёт палитру i по кругу.
 */
public final class SectionPalettes {
    private SectionPalettes() {}

    /** «a, b,c» → [a, b, c]; пустые элементы отбрасываются. */
    public static List<String> parse(String text) {
        List<String> ids = new ArrayList<>();
        if (text != null) {
            for (String part : text.split(",")) {
                String id = part.trim();
                if (!id.isEmpty()) {
                    ids.add(id);
                }
            }
        }
        return ids;
    }

    public static String join(List<String> ids) {
        return String.join(",", ids);
    }

    /** Палитра секции с номером section; список короче числа секций повторяется по кругу. */
    public static String idFor(List<String> ids, int section) {
        return ids.get(Math.floorMod(section, ids.size()));
    }

    /**
     * Выбирает палитры для секций: первая — основная (выбранная игроком), остальные — разные палитры из
     * доступных, в порядке, зависящем от seed (при том же seed выбор тот же). Если доступных палитр меньше,
     * чем секций, они повторяются, но соседние секции подряд не совпадают, пока есть из чего выбирать.
     */
    public static List<String> pick(String main, List<String> available, int sections, int seed) {
        List<String> result = new ArrayList<>();
        result.add(main);
        if (sections <= 1) {
            return result;
        }
        List<String> pool = new ArrayList<>(available);
        pool.remove(main);
        Collections.shuffle(pool, new Random(seed * 0x9E3779B97F4A7C15L + 17));
        if (main.startsWith("grad_")) {
            // градиентные палитры идут по кругу оттенков: соседние секции берут ближайшие по оттенку, а не любые
            Map<String, Integer> order = new HashMap<>();
            for (int k = 0; k < available.size(); k++) {
                order.put(available.get(k), k);
            }
            Integer atBox = order.get(main);
            int at = atBox == null ? -1 : atBox;
            List<String> near = new ArrayList<>();
            for (String id : pool) {
                if (id.startsWith("grad_")) {
                    near.add(id);
                }
            }
            near.sort(Comparator.comparingInt(id -> Math.abs(order.get(id) - at)));
            if (!near.isEmpty()) {
                pool = near;
            }
        }
        if (pool.isEmpty()) {
            while (result.size() < sections) {
                result.add(main);
            }
            return result;
        }
        int next = 0;
        while (result.size() < sections) {
            result.add(pool.get(next % pool.size()));
            next++;
        }
        return result;
    }
}
