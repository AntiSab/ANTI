package dev.anti.config;

import java.util.ArrayList;
import java.util.List;

/** Architectural generation profile: controls facade rhythm, entrances, bays and accents. */
public enum BuildingStyle {
    KHRUSHCHEV,
    EUROPEAN_PANEL,
    EUROPEAN_MODERN,
    ASIAN_HOUSES,
    TOWNHOUSES,
    STALINKA,
    TENEMENT,
    AMERICAN,
    /** Парижский дом эпохи Османа: рустованный низ, балконные пояса, мансарда. */
    HAUSSMANN,
    /** Соцклассицизм: ордер, портик, карниз. */
    SOCIALIST_CLASSICISM,
    /** Брутализм: бетонная вафля и галереи. */
    BRUTALIST,
    /** Фахверк: тёмный каркас на светлых стенах. */
    FACHWERK,
    /** Кирпичная фабрика: пилястры, высокие окна, труба. */
    BRICK_FACTORY,
    /** Торговая улица: витрины с навесами на первом этаже. */
    SHOP_STREET,
    /** Современная высотка: стеклянная призма без особой формы. */
    TOWER_PRISM,
    /** Небоскрёбы по реальным образцам (только для современной высотки): форма меняется по высоте. */
    TOWER_SETBACKS, TOWER_PAGODA, TOWER_TWIN, TOWER_BUNDLE, TOWER_TWIST, TOWER_NEEDLE, TOWER_HANCOCK, TOWER_WTC, TOWER_BOTTLE,
    TOWER_BURJ, TOWER_CLOCK, TOWER_ARCH, TOWER_GHERKIN, TOWER_CYLINDER, TOWER_SLANT, TOWER_DIAGRID,
    /** Жилые высотки по современным образцам: секции разной высоты, сдвинутые объёмы, двухцветный фасад, каркасная решётка, диагональные вырезы. */
    TOWER_SECTIONS, TOWER_JENGA, TOWER_TWOTONE, TOWER_FRAME, TOWER_NOTCH;

    /** Стиль современной высотки (призма или небоскрёб). */
    public boolean isTower() {
        return ordinal() >= TOWER_PRISM.ordinal();
    }

    /** Небоскрёб с собственной формой по высоте (всё из группы башен, кроме призмы). */
    public boolean isSkyscraper() {
        return ordinal() > TOWER_PRISM.ordinal();
    }

    /** Стили, которые предлагаются для типа здания: у современной высотки только свои, у остальных городских — без башенных. */
    public static BuildingStyle[] forType(BuildingType type) {
        List<BuildingStyle> out = new ArrayList<>();
        for (BuildingStyle s : values()) {
            if (s == TOWER_GHERKIN) {
                continue; // «Огурец» убран из выбора; константа осталась, чтобы старые сохранения читались
            }
            if (s.isTower() == (type == BuildingType.MODERN_TOWER)) {
                out.add(s);
            }
        }
        return out.toArray(new BuildingStyle[0]);
    }
}
