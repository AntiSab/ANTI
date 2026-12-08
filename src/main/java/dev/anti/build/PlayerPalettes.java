package dev.anti.build;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Палитра по умолчанию для каждого игрока (хранится до перезапуска сервера). */
public final class PlayerPalettes {
    public static final String FALLBACK = "default";
    private static final Map<UUID, String> CURRENT = new HashMap<>();

    private PlayerPalettes() {}

    public static synchronized String get(UUID player) {
        return CURRENT.getOrDefault(player, FALLBACK);
    }

    public static synchronized void set(UUID player, String paletteId) {
        CURRENT.put(player, paletteId);
    }
}
