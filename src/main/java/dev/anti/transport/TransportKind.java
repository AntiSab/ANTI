package dev.anti.transport;

/**
 * Подкатегория категории «Транспорт». Образцы: {@link #WHEELED} (АВТОТЕХНИКА, пожарные и полицейские машины), {@link #SPECIAL}
 * (СПЕЦТЕХНИКА: грузовики, тягачи с прицепами, строительная техника; краны и секции кранов), {@link #AIR} (самолёты),
 * {@link #WATER} (водный транспорт) и {@link #RAIL} (ЖД техника).
 */
public enum TransportKind {
    WATER, WHEELED, SPECIAL, AIR, RAIL
}
