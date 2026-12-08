package dev.anti.architecture;

import dev.anti.config.BuildingSpec;
import dev.anti.config.BuildingType;
import dev.anti.core.BuildingPlan;

import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;

/** Реестр реализованных стратегий. Новый тип здания добавляется регистрацией здесь. */
public final class Strategies {
    private static final Map<BuildingType, BuildingStrategy> ALL = new EnumMap<>(BuildingType.class);

    static {
        register(new Finishing(new PrivateHouseStrategy()));
        register(new Finishing(new PanelBlockStrategy()));
        register(new Finishing(new ModernTowerStrategy()));
        register(new ComplexStrategy());
        register(new InfrastructureStrategy());
        register(new TransportStrategy());
    }

    private Strategies() {}

    /** Дома с достроенностью меньше ста процентов остаются стройкой (см. {@link Unfinished}); готовые проходят без изменений. */
    private record Finishing(BuildingStrategy inner) implements BuildingStrategy {
        @Override
        public BuildingType type() {
            return inner.type();
        }

        @Override
        public BuildingPlan plan(BuildingSpec spec) {
            return Unfinished.apply(inner.plan(spec), spec);
        }
    }

    private static void register(BuildingStrategy s) {
        ALL.put(s.type(), s);
    }

    public static Optional<BuildingStrategy> forType(BuildingType type) {
        return Optional.ofNullable(ALL.get(type));
    }
}
