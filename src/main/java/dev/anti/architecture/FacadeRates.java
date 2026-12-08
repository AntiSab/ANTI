package dev.anti.architecture;

import dev.anti.config.ElementDensity;

/**
 * Частота элементов фасада на один пролёт (окно). Кондиционеры по умолчанию вдвое реже балконов:
 * шанс балкона по умолчанию у дома — 10 %, плотность кондиционеров LOW — 5 %.
 */
public final class FacadeRates {
    private FacadeRates() {}

    public static double acProbability(ElementDensity density) {
        return switch (density) {
            case NONE -> 0.0;
            case LOW -> 0.05;
            case MEDIUM -> 0.10;
            case HIGH -> 0.25;
        };
    }

    public static double balconyProbability(int chancePercent) {
        return Math.max(0, Math.min(100, chancePercent)) / 100.0;
    }
}
