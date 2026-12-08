package dev.anti.build;

import dev.anti.core.BlockOp;
import dev.anti.core.Pos;
import dev.anti.core.Role;

import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Столбцы частей квартала. Квартал уходит на сервер пачкой команд, и посадка на рельеф каждой части считается сразу, по миру
 * без соседей; строятся же части потом по очереди. Без учёта соседей откос перекрёстка ложился валиком травы поперёк будущей
 * дороги, а проход к двери дома резал тротуар. Поэтому каждая часть отмечает столбцы своих блоков, и земляные работы части
 * (подсыпка, срезка, откос, подход к двери) в столбцы другой части того же квартала не ставятся: внутри квартала части
 * стыкуются своими краями, а откосы остаются только по его внешней границе.
 *
 * <p>Только серверный поток. Квартал забывается, когда его группа закрыта (построен, сорван, отменён).</p>
 */
public final class GroupClaims {
    /** Больше стольких кварталов разом не помнится: старые вытесняются. */
    private static final int MAX_GROUPS = 16;

    private static final Map<String, Claims> ALL = new LinkedHashMap<>();

    private GroupClaims() {}

    private static final class Claims {
        final int parts;
        /** Сколько команд квартала пришло (и удачных, и отклонённых проверкой). */
        int received;
        int next;
        /** Столбец (x, z) → часть, чьи блоки в нём стоят; первая занявшая. */
        final Map<Long, Integer> owner = new HashMap<>();

        Claims(int parts) {
            this.parts = parts;
        }
    }

    private static String key(UUID player, BuildGroup group) {
        return player + ":" + group.id();
    }

    private static Claims claims(UUID player, BuildGroup group) {
        String key = key(player, group);
        Claims c = ALL.get(key);
        if (c == null) {
            while (ALL.size() >= MAX_GROUPS) {
                Iterator<String> it = ALL.keySet().iterator();
                it.next();
                it.remove();
            }
            c = new Claims(group.parts());
            ALL.put(key, c);
        }
        return c;
    }

    /** Пришла команда части квартала (до всех проверок): по числу пришедших видно, что квартал прислан целиком. */
    public static void received(UUID player, BuildGroup group) {
        claims(player, group).received++;
    }

    /**
     * Часть квартала: столбцы её собственных блоков (не воздух и не земляные работы) отмечаются за ней.
     *
     * @return номер части в квартале (с 1) для {@link #foreign}
     */
    public static int claim(UUID player, BuildGroup group, List<BlockOp> ops, Set<Pos> works) {
        Claims c = claims(player, group);
        int part = ++c.next;
        for (BlockOp op : ops) {
            if (op.role() != Role.AIR && !works.contains(op.pos())) {
                c.owner.putIfAbsent(column(op.pos().x(), op.pos().z()), part);
            }
        }
        return part;
    }

    /** Столбец (x, z) занят блоками другой части того же квартала: земляным работам части part туда нельзя. */
    public static boolean foreign(UUID player, BuildGroup group, int part, int x, int z) {
        Claims c = ALL.get(key(player, group));
        if (c == null) {
            return false;
        }
        Integer owner = c.owner.get(column(x, z));
        return owner != null && owner != part;
    }

    /** Пришли команды всех частей квартала: можно строить, не боясь, что сосед объявится позже. */
    public static boolean complete(UUID player, BuildGroup group) {
        Claims c = ALL.get(key(player, group));
        return c == null || c.received >= c.parts;
    }

    public static void release(UUID player, BuildGroup group) {
        ALL.remove(key(player, group));
    }

    public static void releaseAll(UUID player) {
        String prefix = player + ":";
        ALL.keySet().removeIf(k -> k.startsWith(prefix));
    }

    private static long column(int x, int z) {
        return ((long) x << 32) | (z & 0xffffffffL);
    }
}
