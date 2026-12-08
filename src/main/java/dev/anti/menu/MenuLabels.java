package dev.anti.menu;

import dev.anti.config.BalconyPattern;
import dev.anti.config.BuildingType;
import dev.anti.config.ComplexKind;
import dev.anti.config.InfraOptions;
import dev.anti.config.CornerSet;
import dev.anti.config.CornerStyle;
import dev.anti.config.DecorStyle;
import dev.anti.config.ElementDensity;
import dev.anti.config.EndWall;
import dev.anti.config.FacadeMode;
import dev.anti.config.FootprintShape;
import dev.anti.config.HouseStyle;
import dev.anti.config.BuildingStyle;
import dev.anti.config.RoofPitch;
import dev.anti.config.RoofShape;
import dev.anti.config.Terrain;
import dev.anti.config.Variability;
import dev.anti.config.WindowGlass;

import java.util.HashMap;
import java.util.Map;

/** Русские подписи значений для интерфейса. Для каждого значения подпись обязательна (проверяется тестом). */
public final class MenuLabels {
    private static final Map<Enum<?>, String> LABELS = new HashMap<>();

    static {
        put(BuildingType.PRIVATE_HOUSE, "Частный дом");
        put(BuildingType.PANEL_BLOCK, "Панельный дом");
        put(BuildingType.MODERN_TOWER, "Современная высотка");
        put(BuildingType.COMPLEX, "Комплексы");
        put(BuildingType.INFRASTRUCTURE, "Инфраструктура");
        put(BuildingType.TRANSPORT, "Транспорт");
        put(dev.anti.transport.TransportKind.WATER, "Водный");
        put(dev.anti.transport.TransportKind.WHEELED, "Колёсный");
        put(dev.anti.transport.TransportKind.SPECIAL, "Спецтехника");
        put(dev.anti.transport.TransportKind.AIR, "Воздушный");
        put(dev.anti.transport.TransportKind.RAIL, "ЖД");
        put(dev.anti.transport.VehicleClass.MICRO, "микро");
        put(dev.anti.transport.VehicleClass.COMPACT, "компакт");
        put(dev.anti.transport.VehicleClass.STANDARD, "стандарт");
        put(dev.anti.transport.VehicleClass.ARTICULATED, "составной");
        put(dev.anti.transport.VehicleClass.BUS, "автобус");
        put(dev.anti.transport.VehicleClass.FIRE, "пожарная");
        put(dev.anti.transport.VehicleClass.POLICE, "полицейская");
        put(dev.anti.transport.VehicleClass.PLANE, "самолёт");
        put(dev.anti.transport.VehicleClass.SHIP, "судно");
        put(dev.anti.transport.VehicleClass.TRAIN, "поезд");
        put(dev.anti.transport.VehicleClass.RAILCAR, "вагон или локомотив");
        put(dev.anti.transport.VehicleClass.LOCOMOTIVE, "локомотив");
        put(dev.anti.transport.VehicleClass.WAGON, "вагон");
        put(dev.anti.transport.VehicleClass.TRAILER, "прицеп");
        put(dev.anti.transport.VehicleClass.EQUIPMENT, "оборудование");
        put(dev.anti.transport.VehicleClass.TRUCK, "грузовик");
        put(dev.anti.transport.VehicleClass.MACHINE, "машина");
        put(dev.anti.transport.VehicleClass.CRANE, "кран");
        put(dev.anti.transport.VehicleClass.UNKNOWN, "(?)");
        put(dev.anti.transport.VehicleScheme.Tone.ORIGINAL, "стандарт");
        put(dev.anti.transport.VehicleScheme.Tone.DARK, "тёмный");
        put(dev.anti.transport.VehicleScheme.Tone.LIGHT, "светлый");
        put(InfraOptions.Center.SOLID_YELLOW, "сплошная жёлтая");
        put(InfraOptions.Center.DASHED_YELLOW, "пунктир жёлтый");
        put(InfraOptions.Center.SOLID_WHITE, "сплошная белая");
        put(InfraOptions.Center.DASHED_WHITE, "пунктир белый");
        put(InfraOptions.Center.DOUBLE_YELLOW, "двойная жёлтая");
        put(InfraOptions.Center.GRASS, "газон");
        put(InfraOptions.Center.GRASS_BARS, "газон с решёткой");
        put(InfraOptions.Center.HEDGE, "живая изгородь");
        put(InfraOptions.Center.STONE, "камень");
        put(InfraOptions.Center.STONE_BARS, "камень с решёткой");
        put(InfraOptions.Center.PATH, "тропа");
        put(InfraOptions.Center.SAND, "песок");
        put(InfraOptions.Center.TREES, "аллея деревьев");
        put(InfraOptions.Center.SOLID_DASHED_YELLOW, "сплошная + пунктир жёлтые");
        put(InfraOptions.Center.SOLID_DASHED_WHITE, "сплошная + пунктир белые");
        put(InfraOptions.LaneLine.DASHED, "пунктир");
        put(InfraOptions.LaneLine.SOLID, "сплошная");
        put(InfraOptions.End.NONE, "без перекрёстка");
        put(InfraOptions.End.CROSS, "крестовой");
        put(InfraOptions.End.T, "Т-образный");
        put(InfraOptions.End.TURN_LEFT, "поворот налево");
        put(InfraOptions.End.TURN_RIGHT, "поворот направо");
        put(InfraOptions.End.ROUNDABOUT, "круговой");
        put(InfraOptions.End.DEAD_END, "тупик с разворотом");
        put(InfraOptions.End.DEAD_END_PARKING, "тупик с парковкой");
        put(InfraOptions.Fence.NONE, "нет");
        put(InfraOptions.Fence.BARS, "решётка");
        put(InfraOptions.Fence.WALL, "стенка из каменного кирпича");
        put(InfraOptions.Fence.MUD_WALL, "стенка из грязевого кирпича");
        put(InfraOptions.Fence.PRISMARINE_WALL, "стенка из призмарина");
        put(InfraOptions.Fence.BLACKSTONE_WALL, "стенка из чёрного камня");
        put(InfraOptions.Fence.OAK_FENCE, "дубовый забор");
        put(InfraOptions.Fence.ACACIA_FENCE, "акациевый забор");
        put(InfraOptions.Fence.WARPED_FENCE, "искажённый забор");
        put(InfraOptions.Fence.HEDGE, "изгородь");
        put(InfraOptions.Fence.HEDGE_TALL, "высокая изгородь");
        put(ComplexKind.BATHHOUSE, "Баня");
        put(ComplexKind.WAREHOUSE, "Склад");
        put(ComplexKind.SHOP, "Магазин");
        put(ComplexKind.KIOSK, "Ларьки");
        put(ComplexKind.PARK, "Парк");
        put(ComplexKind.FIRE_STATION, "Пожарная часть");
        put(ComplexKind.POLICE_STATION, "Полицейский участок");
        put(ComplexKind.HOSPITAL, "Больница");
        put(ComplexKind.MALL, "Торговый центр");
        put(ComplexKind.MARKET_ROWS, "Торговые ряды");
        put(ComplexKind.MARKET, "Рынок");
        put(ComplexKind.GARAGES, "Гаражи");
        put(ComplexKind.GAS_STATION, "АЗС");
        put(ComplexKind.SCHOOL, "Школа");
        put(ComplexKind.CAFE, "Кафе");
        put(ComplexKind.POWER_PLANT, "Электростанция");
        put(ComplexKind.TRANSFORMER, "Трансформатор");
        put(ComplexKind.PARKING, "Автостоянка");
        put(ComplexKind.COURTYARD, "Двор");
        put(ComplexKind.YARD, "Благоустройство");
        put(ComplexKind.DRIVEWAY, "Въезд во двор");
        put(ComplexKind.PARKING_DECK, "Двухъярусная парковка");
        put(ComplexKind.PLAYGROUND, "Детская площадка");
        put(ComplexKind.SPORTS_GROUND, "Спортплощадка");
        put(ComplexKind.GARDEN, "Сквер");
        put(ComplexKind.CONSTRUCTION, "Стройплощадка");
        put(ComplexKind.LAKE, "Озеро");
        put(BuildingStyle.KHRUSHCHEV, "Хрущёвки");
        put(BuildingStyle.EUROPEAN_PANEL, "Европейские панельные");
        put(BuildingStyle.EUROPEAN_MODERN, "Европейский модерн");
        put(BuildingStyle.ASIAN_HOUSES, "Азиатские дома");
        put(BuildingStyle.TOWNHOUSES, "Таунхаусы");
        put(BuildingStyle.STALINKA, "Сталинки");
        put(BuildingStyle.TENEMENT, "Доходные дома");
        put(BuildingStyle.AMERICAN, "Американский стиль");
        put(RoofPitch.GENTLE, "пологий");
        put(RoofPitch.STANDARD, "обычный");
        put(RoofPitch.STEEP, "крутой");
        put(RoofShape.GABLE, "двускатная");
        put(RoofShape.FLAT, "плоская");
        put(RoofShape.HIP, "вальмовая");
        put(RoofShape.SHED, "односкатная");
        put(RoofShape.MANSARD, "мансардная");
        put(RoofShape.STEPPED, "ступенчатая");
        put(RoofShape.HALF_HIP_GABLE, "полувальмовая двускатная");
        put(RoofShape.HALF_HIP_FOUR, "полувальмовая четырёхскатная");
        put(RoofShape.MULTI_GABLE, "многощипцовая");
        put(RoofShape.TENT, "шатровая");
        put(RoofShape.PYRAMID, "пирамидальная");
        put(RoofShape.CONE, "коническая");
        put(RoofShape.BARREL, "сводчатая");
        put(RoofShape.DOME, "купольная");
        put(FootprintShape.BOX, "прямоугольник");
        put(FootprintShape.L_SHAPE, "Г-образный");
        put(FootprintShape.SECTIONS, "секции");
        put(FootprintShape.PODIUM_TOWER, "башня на подиуме");
        put(FootprintShape.TWO_TOWERS, "две башни");
        put(FootprintShape.U_SHAPE, "П-образный");
        put(FootprintShape.C_SHAPE, "С-образный");
        put(FootprintShape.H_SHAPE, "Н-образный");
        put(FootprintShape.T_SHAPE, "Т-образный");
        put(FootprintShape.B_SHAPE, "Б-образный");
        put(FootprintShape.CHE_SHAPE, "Ч-образный");
        put(FootprintShape.X_SHAPE, "Х-образный (крест)");
        put(FootprintShape.SH_SHAPE, "Ш-образный");
        put(FootprintShape.COURTYARD, "кольцо с двором");
        put(FootprintShape.ZIGZAG, "зигзаг");
        put(FootprintShape.STEPPED_PLAN, "уступами");
        put(HouseStyle.SIDING, "Сайдинги");
        put(HouseStyle.SCANDINAVIAN, "Скандинавский");
        put(HouseStyle.BRICK, "Кирпич с белыми откосами");
        put(HouseStyle.IZBA, "Изба");
        put(HouseStyle.MODERN_CUBE, "Модерн (композиция объёмов)");
        put(HouseStyle.RANCH, "Ранчо");
        put(HouseStyle.JAPANESE, "Японский");
        put(HouseStyle.MEDITERRANEAN, "Средиземноморская вилла");
        put(EndWall.AUTO, "по стилю");
        put(EndWall.MURAL, "картина");
        put(EndWall.DIGIT, "цифра");
        put(EndWall.PLAIN, "глухая стена");
        put(EndWall.UTILITIES, "трубы и стояки");
        put(Terrain.FIT, "подогнать под рельеф");
        put(Terrain.FLAT, "не трогать");
        put(Terrain.JOIN, "от стыка с дорогой");
        put(WindowGlass.AUTO, "по стилю");
        put(WindowGlass.BLOCKS, "блоки стекла");
        put(WindowGlass.PANES, "стеклянные панели");
        put(FacadeMode.PLAIN, "гладкая");
        put(FacadeMode.BELTS, "пояса");
        put(FacadeMode.PANELS, "панели");
        put(FacadeMode.FRAMES, "рамки");
        put(FacadeMode.VERTICALS, "вертикали");
        put(FacadeMode.GRID, "сетка");
        put(FacadeMode.CHECKER, "шахматка");
        put(FacadeMode.WINDOW_STRIPS, "ленты окон");
        put(FacadeMode.DIAGRID, "диагрид");
        put(FacadeMode.PUNCHED, "камень и проёмы");
        put(FacadeMode.MEGAFRAME, "мега-рама");
        put(FacadeMode.SCREEN, "экран-решётка");
        put(FacadeMode.STAGGER, "шахматные панели");
        put(FacadeMode.STRIPES_V, "вертикальные полосы");
        put(FacadeMode.STRIPES_H, "горизонтальные полосы");
        put(FacadeMode.DIAMOND, "ромбы");
        put(FacadeMode.TILE, "плитка");
        put(FacadeMode.STEPS, "лесенка");
        put(FacadeMode.ACCENT_COLUMNS, "акцентные ленты");
        put(FacadeMode.BORDER, "рамки панелей");
        put(RoofShape.LANTERN, "фонарь");
        put(RoofShape.SPIRE, "шпиль");
        put(RoofShape.FRAME, "рама над крышей");
        put(RoofShape.HAT, "«шляпа»");
        put(RoofShape.PETALS, "лепестки");
        put(RoofShape.TECH_FLOOR, "техэтаж");
        put(BuildingStyle.HAUSSMANN, "Парижский (Осман)");
        put(BuildingStyle.SOCIALIST_CLASSICISM, "Соцклассицизм: ордер");
        put(BuildingStyle.BRUTALIST, "Брутализм: вафля и галереи");
        put(BuildingStyle.FACHWERK, "Фахверк");
        put(BuildingStyle.BRICK_FACTORY, "Кирпичная фабрика");
        put(BuildingStyle.SHOP_STREET, "Торговая улица");
        put(BuildingStyle.TOWER_PRISM, "Стеклянная призма");
        put(BuildingStyle.TOWER_SETBACKS, "Уступы со шпилем (Эмпайр-стейт)");
        put(BuildingStyle.TOWER_PAGODA, "Восемь модулей (Тайбэй 101)");
        put(BuildingStyle.TOWER_TWIN, "Башни-близнецы с мостом (Петронас)");
        put(BuildingStyle.TOWER_BUNDLE, "Связка труб (Сирс-тауэр)");
        put(BuildingStyle.TOWER_TWIST, "Скрученная (Эволюшн)");
        put(BuildingStyle.TOWER_NEEDLE, "Игла (Лотте)");
        put(BuildingStyle.TOWER_HANCOCK, "Пирамида с диагоналями (Хэнкок)");
        put(BuildingStyle.TOWER_WTC, "Квадрат в восьмигранник (1 WTC)");
        put(BuildingStyle.TOWER_BOTTLE, "Трапеция с проёмом (ШВФЦ)");
        put(BuildingStyle.TOWER_BURJ, "Y-план со спиралью (Бурдж-Халифа)");
        put(BuildingStyle.TOWER_CLOCK, "Башня с часами и крыльями (Абрадж)");
        put(BuildingStyle.TOWER_ARCH, "Башня с аркой");
        put(BuildingStyle.TOWER_GHERKIN, "Огурец (Гёркин)");
        put(BuildingStyle.TOWER_CYLINDER, "Цилиндр с ширмой (Аль-Бахар)");
        put(BuildingStyle.TOWER_SLANT, "Скошенная вершина");
        put(BuildingStyle.TOWER_DIAGRID, "Диагональная сетка (Херст)");
        put(BuildingStyle.TOWER_SECTIONS, "Секции разной высоты");
        put(BuildingStyle.TOWER_JENGA, "Сдвинутые объёмы");
        put(BuildingStyle.TOWER_TWOTONE, "Двухцветная: кирпичный низ, белый верх");
        put(BuildingStyle.TOWER_FRAME, "Каркасная решётка (красная башня)");
        put(BuildingStyle.TOWER_NOTCH, "Диагональные вырезы");
        put(CornerStyle.STRAIGHT, "прямые");
        put(CornerStyle.ROUNDED, "скруглённые");
        put(CornerStyle.CHAMFER, "срезанные");
        put(CornerSet.ALL, "все четыре");
        put(CornerSet.NW, "один: северо-западный");
        put(CornerSet.NE, "один: северо-восточный");
        put(CornerSet.SE, "один: юго-восточный (у входа справа)");
        put(CornerSet.SW, "один: юго-западный (у входа слева)");
        put(CornerSet.NW_NE, "два: задние");
        put(CornerSet.SE_SW, "два: передние");
        put(CornerSet.NW_SW, "два: левые");
        put(CornerSet.NE_SE, "два: правые");
        put(CornerSet.NW_SE, "два: по диагонали СЗ и ЮВ");
        put(CornerSet.NE_SW, "два: по диагонали СВ и ЮЗ");
        put(CornerSet.NO_NW, "три: кроме северо-западного");
        put(CornerSet.NO_NE, "три: кроме северо-восточного");
        put(CornerSet.NO_SE, "три: кроме юго-восточного");
        put(CornerSet.NO_SW, "три: кроме юго-западного");
        put(DecorStyle.NONE, "нет");
        put(DecorStyle.SILLS, "подоконники");
        put(DecorStyle.FRAMES, "подоконники и перемычки");
        put(DecorStyle.TRIM, "наличники (по образцам)");
        put(BalconyPattern.NONE, "нет");
        put(BalconyPattern.ALL, "на всех окнах");
        put(BalconyPattern.CHECKER, "шахматка");
        put(BalconyPattern.COLUMNS, "через колонку");
        put(BalconyPattern.ROWS, "через этаж");
        put(BalconyPattern.RANDOM, "случайно");
        put(ElementDensity.NONE, "нет");
        put(ElementDensity.LOW, "мало");
        put(ElementDensity.MEDIUM, "средне");
        put(ElementDensity.HIGH, "много");
        put(Variability.STRICT, "строгая");
        put(Variability.MINIMAL, "минимальная");
        put(Variability.MEDIUM, "средняя");
        put(Variability.HIGH, "высокая");
    }

    private MenuLabels() {}

    private static void put(Enum<?> value, String label) {
        LABELS.put(value, label);
    }

    public static String of(Enum<?> value) {
        String label = LABELS.get(value);
        return label != null ? dev.anti.lang.Lang.tr(label) : value.name().toLowerCase();
    }

    private static final Map<String, String> DYES = Map.ofEntries(Map.entry("white", "белый"), Map.entry("orange", "оранжевый"),
            Map.entry("magenta", "пурпурный"), Map.entry("light_blue", "голубой"), Map.entry("yellow", "жёлтый"),
            Map.entry("lime", "салатовый"), Map.entry("pink", "розовый"), Map.entry("gray", "серый"),
            Map.entry("light_gray", "светло-серый"), Map.entry("cyan", "бирюзовый"), Map.entry("purple", "фиолетовый"),
            Map.entry("blue", "синий"), Map.entry("brown", "коричневый"), Map.entry("green", "зелёный"), Map.entry("red", "красный"),
            Map.entry("black", "чёрный"));

    /** Подпись цвета кузова по имени красителя («red» → «красный»). */
    public static String dye(String dye) {
        String label = DYES.get(dye);
        return label != null ? dev.anti.lang.Lang.tr(label) : dye;
    }

    public static boolean has(Enum<?> value) {
        return LABELS.containsKey(value);
    }
}
