package dev.anti.config;

public enum BuildingType {
    PRIVATE_HOUSE, PANEL_BLOCK, MODERN_TOWER,
    /** Комплексы: бани, склады, магазины, парки, больницы и другие нежилые постройки (подкатегория — {@link ComplexKind}). */
    COMPLEX,
    /** Инфраструктура: дороги с тротуарами, разметкой, оградой и фонарями (настройки — {@link InfraOptions}). */
    INFRASTRUCTURE,
    /** Транспорт: машины по образцам игрока — колёсные, спецтехника, водный, воздушный, ЖД (настройки — {@link TransportOptions}). */
    TRANSPORT
}
