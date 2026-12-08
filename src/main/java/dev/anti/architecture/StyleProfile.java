package dev.anti.architecture;

import dev.anti.config.BuildingStyle;

/**
 * Архитектурный профиль стиля: не материалы, а подход к построению фасада и объёма.
 * Генератор читает только поля профиля, а не названия стилей, поэтому новый стиль добавляется записью в of().
 *
 * @param bay          колонки пролёта: 'w' — окно, '.' — простенок внутри пролёта (пара окон «w.w»)
 * @param pier         ширина простенка между пролётами (центр простенка — вертикальная полоса, если pierStrips)
 * @param tallWindows  высокие окна: на 2 блока выше обычных (при высоте этажа 3 — 2 блока вместо одного)
 * @param ribbon       пролёт — сплошная лента остекления между стойками
 * @param balcony      тип балкона
 * @param oriels       эркеры: остеклённые выступы на нескольких этажах
 * @param shutters     ставни: цветные полосы по бокам окон
 * @param pierStrips   вертикальные полосы в простенках другим материалом
 * @param slabBelts    пояса по линиям перекрытий
 * @param cornice      тяжёлый выступающий карниз
 * @param plinth       выделенный цоколь
 * @param acBias       во сколько раз кондиционеров больше обычной плотности
 * @param poles        шесты для белья над окнами
 * @param raise        высота приподнятого первого этажа (крыльцо из raise ступеней), 0 — вровень с землёй
 * @param unitWidth    ширина секции таунхауса (0 — здание не делится на секции)
 * @param endWindows   окна на торцах (иначе торцы глухие, с росписью)
 * @param roofTower    башенка над центральной частью фасада
 * @param voidDeck     открытый первый этаж на колоннах
 */
record StyleProfile(String bay, int pier, boolean tallWindows, boolean ribbon, BalconyKind balcony,
                    boolean oriels, boolean shutters, boolean pierStrips, boolean slabBelts, boolean cornice,
                    boolean plinth, int acBias, boolean poles, int raise, int unitWidth, boolean endWindows,
                    boolean roofTower, boolean voidDeck) {

    /** BALUSTRADE — балкон доходного дома: плита на консолях, каменные балясины с поручнем из плит. */
    enum BalconyKind { NONE, CANTILEVER, JULIET, RIBBON, FIRE_ESCAPE, BALUSTRADE }

    /** Сколько подвариантов у стиля; подвариант выбирается из потока LAYOUT (при STRICT — всегда первый). */
    static int variantCount(BuildingStyle style) {
        return switch (style.isTower() ? BuildingStyle.EUROPEAN_MODERN : style) {
            case EUROPEAN_PANEL, EUROPEAN_MODERN, ASIAN_HOUSES, KHRUSHCHEV -> 2;
            case TENEMENT -> 3;
            default -> 1;
        };
    }

    static StyleProfile of(BuildingStyle style, int variant) {
        return switch (style.isTower() ? BuildingStyle.EUROPEAN_MODERN : style) {
            // Хрущёвка 1-447: парные узкие окна, вертикальные полосы в простенках, малые балконы.
            // подвариант 0 — парные узкие окна «w.w», подвариант 1 — одно спаренное окно 2 блока шириной «ww»
            case KHRUSHCHEV -> new StyleProfile(variant == 0 ? "w.w" : "ww", 3, false, false, BalconyKind.CANTILEVER,
                    false, false, true, false, false, true, 1, false, 0, 0, false, false, false);
            // Европейская панелька: эркеры; подвариант 1 — брежневка с лентами лоджий.
            case EUROPEAN_PANEL -> variant == 0
                    ? new StyleProfile("ww", 3, false, false, BalconyKind.JULIET,
                            true, false, true, false, false, true, 1, false, 0, 0, false, false, false)
                    : new StyleProfile("ww", 2, false, false, BalconyKind.RIBBON,
                            false, false, false, true, false, true, 1, false, 0, 0, false, false, false);
            // Европейский модерн: подвариант 0 — баухаус с лентами окон; 1 — ровная сетка окон с французскими балконами.
            case EUROPEAN_MODERN -> variant == 0
                    ? new StyleProfile("wwwww", 1, true, true, BalconyKind.CANTILEVER,
                            false, false, false, true, false, false, 1, false, 0, 0, true, false, false)
                    : new StyleProfile("ww", 3, true, false, BalconyKind.JULIET,
                            false, false, true, true, false, false, 1, false, 0, 0, true, false, false);
            // Азиатские дома: подвариант 0 — узкие окна, много кондиционеров и шесты; 1 — void deck с лентами.
            case ASIAN_HOUSES -> variant == 0
                    ? new StyleProfile("w", 2, false, false, BalconyKind.JULIET,
                            false, false, false, false, false, false, 3, true, 0, 0, true, false, false)
                    : new StyleProfile("wwww", 1, true, true, BalconyKind.RIBBON,
                            false, false, false, true, false, false, 2, false, 0, 0, true, false, true);
            // Таунхаусы: узкие секции, у каждой свой вход, свой фронтон и свой ритм окон.
            case TOWNHOUSES -> new StyleProfile("ww", 2, true, false, BalconyKind.JULIET,
                    true, false, false, false, false, true, 1, false, 0, 8, true, false, false);
            // Сталинка: симметрия, пояса, карниз, башенка над центром.
            case STALINKA -> new StyleProfile("w", 2, true, false, BalconyKind.CANTILEVER,
                    false, false, false, true, true, true, 1, false, 0, 0, true, true, false);
            // Доходный дом: подвариант 0 — Нью-Йорк с пожарными площадками; 1 — браунстоун с высоким крыльцом;
            // 2 — российский доходный дом (по фото игрока): колонны эркеров через все этажи, балконы с балюстрадой.
            case TENEMENT -> switch (variant) {
                case 0 -> new StyleProfile("w", 2, true, false, BalconyKind.FIRE_ESCAPE,
                        false, false, false, true, true, true, 1, false, 0, 0, true, false, false);
                case 1 -> new StyleProfile("ww", 2, true, false, BalconyKind.NONE,
                        false, false, false, true, true, true, 1, false, 3, 7, true, false, false);
                default -> new StyleProfile("ww", 2, true, false, BalconyKind.BALUSTRADE,
                        true, false, false, true, true, true, 1, false, 0, 0, true, false, false);
            };
            // Американский стиль: пары окон со ставнями, приподнятое крыльцо с колоннами.
            case AMERICAN -> new StyleProfile("w.w", 3, false, false, BalconyKind.CANTILEVER,
                    false, true, false, false, false, true, 1, false, 2, 0, true, false, false);
            // Османовский Париж: высокие окна, балконные пояса, карниз, рустованный низ.
            case HAUSSMANN -> new StyleProfile("w", 2, true, false, BalconyKind.JULIET,
                    false, false, false, true, true, true, 1, false, 0, 0, true, false, false);
            // Соцклассицизм: пилястры в простенках, карниз, высокие окна, портик по центру.
            case SOCIALIST_CLASSICISM -> new StyleProfile("w", 3, true, false, BalconyKind.JULIET,
                    false, false, true, true, true, true, 1, false, 0, 0, true, false, false);
            // Брутализм: бетонная вафля, выступающие плиты, галереи.
            case BRUTALIST -> new StyleProfile("ww", 2, false, false, BalconyKind.RIBBON,
                    false, false, true, true, false, false, 1, false, 0, 0, true, false, false);
            // Фахверк: тёмный каркас на светлых стенах.
            case FACHWERK -> new StyleProfile("ww", 2, false, false, BalconyKind.JULIET,
                    false, false, false, false, false, true, 1, false, 0, 0, true, false, false);
            // Кирпичная фабрика: пилястры и высокие окна, труба на кровле.
            // окна высокие и широкие (по фото игрока): пролёт в 3 стекла, верхние углы скруглены ступенями
            case BRICK_FACTORY -> new StyleProfile("www", 2, true, false, BalconyKind.JULIET,
                    false, false, true, true, false, true, 1, false, 0, 0, true, false, false);
            // Торговая улица: витрины первого этажа с навесами.
            case SHOP_STREET -> new StyleProfile("ww", 2, false, false, BalconyKind.JULIET,
                    false, false, false, true, true, false, 1, false, 0, 0, true, false, false);
            default -> of(BuildingStyle.EUROPEAN_MODERN, variant);
        };
    }

    /** Башня остеклена целиком: из профиля остаются только материалы и венчание, но не форма пролётов. */
    StyleProfile forTower() {
        return new StyleProfile(bay, pier, false, false, BalconyKind.NONE, false, false, false, false, false,
                false, 1, false, 0, 0, false, roofTower, false);
    }

    /** Режим «Ленты окон»: лента остекления вместо отдельных окон. */
    StyleProfile asStrips() {
        return new StyleProfile("wwwww", 1, true, true, balcony, oriels, shutters, false, slabBelts, cornice,
                plinth, acBias, poles, raise, unitWidth, endWindows, roofTower, voidDeck);
    }

    /** Раскладка пролётов вдоль одной стены. */
    record BayLayout(int bayWidth, int pier, int count, int first) {
        int start(int i) {
            return first + i * (bayWidth + pier);
        }

        /**
         * @param usable длина участка стены между угловыми столбами
         * @return раскладка, симметричная относительно центра участка, или null, если пролёт не помещается
         */
        static BayLayout pick(int usable, int bayWidth, int pier) {
            for (int n = (usable - 2 + pier) / (bayWidth + pier); n >= 1; n--) {
                for (int p = pier; p <= pier + 2; p++) {
                    int span = n * bayWidth + (n - 1) * p;
                    if (span <= usable - 2 && ((usable - span) & 1) == 0) {
                        return new BayLayout(bayWidth, p, n, (usable - span) / 2);
                    }
                }
            }
            if (bayWidth <= usable - 2) {
                return new BayLayout(bayWidth, pier, 1, (usable - bayWidth) / 2);
            }
            return null;
        }
    }
}
