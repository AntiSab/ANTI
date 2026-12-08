package dev.anti.architecture;

import dev.anti.config.BuildingType;

/** Генератор современных высоток: стеклянные фасады, каркас, башенная геометрия и террасы. */
public final class ModernTowerStrategy extends UrbanStrategy {
    public ModernTowerStrategy() { super(BuildingType.MODERN_TOWER, true); }
}
