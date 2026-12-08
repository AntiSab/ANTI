package dev.anti.build;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.server.level.ServerLevel;

/**
 * Выбор движка постановки блоков. Порядок по приоритету: Axiom, WorldEdit, свой путь; порядок один
 * для всех задач, поэтому {@code /anti build} всегда ведёт себя одинаково (ADR-0003).
 *
 * <p>Движок можно назначить явно ({@code /anti engine <имя>}) — например, чтобы сравнить скорость
 * или построить там, где Axiom мешает. {@code /anti engine auto} возвращает автоматический выбор.</p>
 */
public final class PlacementEngines {
    private static final List<PlacementEngine> ENGINES = List.of(
            new AxiomEngine(),
            new WorldEditEngine(),
            new VanillaEngine());

    /** Явное назначение игрока; null — выбирать по приоритету. */
    private static final Map<UUID, String> OVERRIDE = new ConcurrentHashMap<>();
    /** Что сообщил клиент игрока о своих движках (см. {@code EngineAnnouncePayload}); без сообщения Axiom недоступен. */
    private static final Map<UUID, String> ANNOUNCED = new ConcurrentHashMap<>();

    private PlacementEngines() {}

    /** Движок для этой постройки: назначенный игроком, иначе первый доступный по приоритету. */
    public static PlacementEngine pick(ServerLevel world, UUID owner) {
        String forced = OVERRIDE.get(owner);
        if (forced != null) {
            for (PlacementEngine engine : ENGINES) {
                if (engine.id().equals(forced)) {
                    String why = engine.unavailable(world, owner);
                    if (why != null) {
                        throw new EngineUnavailable("Движок «" + forced + "» недоступен: " + why);
                    }
                    return engine;
                }
            }
        }
        PlacementEngine best = ENGINES.get(ENGINES.size() - 1);
        for (PlacementEngine engine : ENGINES) {
            if (engine.unavailable(world, owner) == null) {
                return engine;
            }
            best = engine;
        }
        return best; // свой путь недоступным не бывает
    }

    /** Сообщение о недоступности выбранного вручную движка; задача на нём не стартует. */
    public static final class EngineUnavailable extends RuntimeException {
        public EngineUnavailable(String reason) {
            super(reason);
        }
    }

    /** Явное назначение; null или {@code auto} — автоматический выбор. */
    public static void override(UUID owner, String engineId) {
        if (engineId == null || engineId.isBlank() || engineId.equalsIgnoreCase("auto")) {
            OVERRIDE.remove(owner);
            return;
        }
        OVERRIDE.put(owner, engineId.toLowerCase(java.util.Locale.ROOT));
    }

    public static String override(UUID owner) {
        return OVERRIDE.getOrDefault(owner, "auto");
    }

    /** Клиент сообщил, какие движки у него есть (id мода или {@code none}). */
    public static void announce(UUID owner, String engine) {
        ANNOUNCED.put(owner, engine == null || engine.isBlank() ? "none" : engine);
    }

    public static void forget(UUID owner) {
        ANNOUNCED.remove(owner);
        OVERRIDE.remove(owner);
    }

    /** Имя движка, о котором сообщил клиент игрока; null — клиент ещё ничего не сообщил. */
    public static String announced(UUID owner) {
        return ANNOUNCED.get(owner);
    }

    /** Все движки по приоритету — для {@code /anti engine}. */
    public static List<PlacementEngine> all() {
        return ENGINES;
    }
}
