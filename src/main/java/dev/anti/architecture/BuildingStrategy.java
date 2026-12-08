package dev.anti.architecture;

import dev.anti.config.BuildingSpec;
import dev.anti.config.BuildingType;
import dev.anti.core.BuildingPlan;

/** Стратегия генерации одного типа здания. Работает только с планом, без обращения к миру. */
public interface BuildingStrategy {
    BuildingType type();

    /** @param spec проверенные параметры (см. SpecValidator); иначе IllegalArgumentException */
    BuildingPlan plan(BuildingSpec spec);
}
