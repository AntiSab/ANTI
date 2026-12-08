package dev.anti.architecture;

import dev.anti.config.BuildingType;

/** Генератор типового панельного многоквартирного дома: секции, панели, окна и балконы. */
public final class PanelBlockStrategy extends UrbanStrategy {
    public PanelBlockStrategy() { super(BuildingType.PANEL_BLOCK, false); }
}
