package dev.anti.architecture;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Stores exact block states used by procedural structures and imported samples. */
public final class RoomTemplates {
    private static final List<String> STATES = new ArrayList<>();
    private static final Map<String, Integer> INDEX = new HashMap<>();
    private static volatile String[] STATES_BY_KEY = new String[0];

    private RoomTemplates() {}

    /** Ключ (1…) для точного состояния блока: одно состояние — один ключ; им же пользуется ComplexSamples. */
    public static synchronized int intern(String state) {
        return INDEX.computeIfAbsent(state, k -> {
            STATES.add(k);
            STATES_BY_KEY = STATES.toArray(new String[0]);
            return STATES.size();
        });
    }

    /**
     * Состояние блока мебели по ключу (1…), например «minecraft:red_bed[facing=east,part=head]».
     * Без блокировки: новые ключи появляются только в {@link #intern(String)}, а готовые ключи неизменны.
     */
    public static String state(int key) {
        String[] byKey = STATES_BY_KEY;
        return key >= 1 && key <= byKey.length ? byKey[key - 1] : null;
    }
}
