package dev.anti.config;

import dev.anti.architecture.Footprints;
import dev.anti.core.SeedCode;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Проверка и коррекция параметров здания по правилам конструктивной совместимости.
 * Невозможные значения исправляются с объяснением; если исправить нельзя — ERROR.
 * Допустимые значения ограничены тем, что генераторы реально умеют строить.
 */
public final class SpecValidator {

    /** Ограничения для одного типа здания. */
    record Limits(int minW, int maxW, int minD, int maxD, int minFloors, int maxFloors,
                  int minFloorHeight, int maxFloorHeight, int maxOverhang,
                  Set<FootprintShape> shapes, Set<RoofShape> roofs, Set<FacadeMode> facades,
                  Set<RoofPitch> pitches, boolean roundedCorners, boolean fullInterior) {}

    private static final Map<BuildingType, Limits> LIMITS = Map.of(
            BuildingType.PRIVATE_HOUSE, new Limits(7, 100, 7, 100, 1, 3, 4, 8, 2,
                    letterShapes(FootprintShape.BOX),
                    EnumSet.of(RoofShape.GABLE, RoofShape.FLAT, RoofShape.SHED, RoofShape.HIP, RoofShape.HALF_HIP_GABLE,
                            RoofShape.HALF_HIP_FOUR, RoofShape.MANSARD, RoofShape.MULTI_GABLE, RoofShape.TENT, RoofShape.PYRAMID,
                            RoofShape.CONE, RoofShape.BARREL, RoofShape.DOME),
                    EnumSet.of(FacadeMode.PLAIN, FacadeMode.BELTS),
                    EnumSet.of(RoofPitch.STANDARD), false, true),
            BuildingType.PANEL_BLOCK, new Limits(12, 100, 9, 100, 2, 16, 4, 8, 2,
                    letterShapes(FootprintShape.BOX, FootprintShape.SECTIONS),
                    EnumSet.of(RoofShape.FLAT, RoofShape.GABLE, RoofShape.HIP, RoofShape.SHED,
                            RoofShape.MANSARD, RoofShape.STEPPED, RoofShape.TENT, RoofShape.PYRAMID, RoofShape.BARREL, RoofShape.DOME),
                    EnumSet.of(FacadeMode.PLAIN, FacadeMode.PANELS, FacadeMode.BELTS, FacadeMode.WINDOW_STRIPS, FacadeMode.STAGGER,
                            FacadeMode.STRIPES_V, FacadeMode.STRIPES_H, FacadeMode.DIAMOND, FacadeMode.TILE, FacadeMode.STEPS,
                            FacadeMode.ACCENT_COLUMNS, FacadeMode.BORDER),
                    EnumSet.of(RoofPitch.GENTLE, RoofPitch.STANDARD), true, true),
            BuildingType.MODERN_TOWER, new Limits(14, 100, 14, 100, 5, 100, 4, 8, 2,
                    letterShapes(FootprintShape.BOX, FootprintShape.PODIUM_TOWER, FootprintShape.TWO_TOWERS),
                    EnumSet.of(RoofShape.FLAT, RoofShape.STEPPED, RoofShape.HIP, RoofShape.SHED, RoofShape.MANSARD, RoofShape.TENT,
                            RoofShape.PYRAMID, RoofShape.CONE, RoofShape.BARREL, RoofShape.DOME,
                            RoofShape.LANTERN, RoofShape.SPIRE, RoofShape.FRAME, RoofShape.HAT, RoofShape.PETALS,
                            RoofShape.TECH_FLOOR),
                    EnumSet.complementOf(EnumSet.of(FacadeMode.STAGGER, FacadeMode.STRIPES_V, FacadeMode.STRIPES_H, FacadeMode.DIAMOND,
                            FacadeMode.TILE, FacadeMode.STEPS, FacadeMode.ACCENT_COLUMNS, FacadeMode.BORDER)),
                    EnumSet.of(RoofPitch.GENTLE, RoofPitch.STANDARD), true, true),
            BuildingType.COMPLEX, new Limits(5, 100, 5, 100, 1, 10, 4, 8, 2,
                    letterShapes(FootprintShape.BOX),
                    EnumSet.of(RoofShape.FLAT, RoofShape.GABLE, RoofShape.HIP, RoofShape.SHED, RoofShape.MANSARD,
                            RoofShape.BARREL, RoofShape.TENT),
                    EnumSet.of(FacadeMode.PLAIN, FacadeMode.BELTS),
                    EnumSet.of(RoofPitch.GENTLE, RoofPitch.STANDARD), false, true),
            // дорога: ширину задают полосы и тротуары, длина кратна трём; крыши и фасадов нет
            BuildingType.INFRASTRUCTURE, new Limits(1, 200, 3, 300, 1, 200, 4, 8, 2,
                    EnumSet.of(FootprintShape.BOX), EnumSet.of(RoofShape.FLAT), EnumSet.of(FacadeMode.PLAIN),
                    EnumSet.of(RoofPitch.GENTLE), false, false),
            // транспорт: габариты задаёт образец машины; пределы — по самому большому образцу (кран 26×26×44)
            BuildingType.TRANSPORT, new Limits(1, 64, 1, 64, 1, 64, 1, 1, 2,
                    EnumSet.of(FootprintShape.BOX), EnumSet.of(RoofShape.FLAT), EnumSet.of(FacadeMode.PLAIN),
                    EnumSet.of(RoofPitch.GENTLE), false, false));

    // Массивы и диапазоны для меню собираются один раз: их читают виджеты настроек при каждой
    // часть квартала, а вызывающие только читают — копий на каждый вызов не нужно.
    private static final Map<BuildingType, FootprintShape[]> SHAPES = new EnumMap<>(BuildingType.class);
    private static final Map<BuildingType, RoofShape[]> ROOFS = new EnumMap<>(BuildingType.class);
    private static final Map<BuildingType, RoofPitch[]> PITCHES = new EnumMap<>(BuildingType.class);
    private static final Map<BuildingType, FacadeMode[]> FACADES = new EnumMap<>(BuildingType.class);
    private static final Map<BuildingType, Ranges> RANGES = new EnumMap<>(BuildingType.class);

    static {
        for (Map.Entry<BuildingType, Limits> e : LIMITS.entrySet()) {
            Limits l = e.getValue();
            SHAPES.put(e.getKey(), l.shapes().toArray(new FootprintShape[0]));
            ROOFS.put(e.getKey(), l.roofs().toArray(new RoofShape[0]));
            PITCHES.put(e.getKey(), l.pitches().toArray(new RoofPitch[0]));
            FACADES.put(e.getKey(), l.facades().toArray(new FacadeMode[0]));
            RANGES.put(e.getKey(), new Ranges(l.minW(), l.maxW(), l.minD(), l.maxD(), l.minFloors(), l.maxFloors(),
                    l.minFloorHeight(), l.maxFloorHeight(), l.maxOverhang()));
        }
    }

    /** Венцы башен строятся над ограничивающим прямоугольником верхнего этажа, скаты и ступени — нет. */
    private static boolean crownRoof(RoofShape r) {
        return r == RoofShape.LANTERN || r == RoofShape.SPIRE || r == RoofShape.FRAME || r == RoofShape.HAT
                || r == RoofShape.PETALS || r == RoofShape.TECH_FLOOR;
    }

    /** Базовые формы типа плюс все буквенные планы. */
    private static Set<FootprintShape> letterShapes(FootprintShape... base) {
        Set<FootprintShape> set = EnumSet.noneOf(FootprintShape.class);
        set.addAll(Arrays.asList(base));
        for (FootprintShape s : FootprintShape.values()) {
            if (s.isLetter()) {
                set.add(s);
            }
        }
        return set;
    }

    /** Грубый порог предупреждения о размере: объём корпуса в блоках. */
    static final long LARGE_VOLUME_WARNING = 400_000L;

    private SpecValidator() {}

    public static Limits limitsFor(BuildingType type) {
        return LIMITS.get(type);
    }

    /** Диапазоны числовых параметров для интерфейса (ползунки). */
    public record Ranges(int minWidth, int maxWidth, int minDepth, int maxDepth, int minFloors, int maxFloors,
                         int minFloorHeight, int maxFloorHeight, int maxOverhang) {}

    public static Ranges rangesFor(BuildingType type) {
        return RANGES.get(type);
    }

    /** Формы плана, доступные для типа здания, в порядке показа в меню. Общий массив, вызывающим не менять. */
    public static FootprintShape[] shapesFor(BuildingType type) {
        return SHAPES.get(type);
    }

    /** Формы крыши, доступные для типа здания, в порядке показа в меню. Общий массив, вызывающим не менять. */
    public static RoofShape[] roofsFor(BuildingType type) {
        return ROOFS.get(type);
    }

    /** Уклоны скатной крыши, доступные для типа здания, в порядке показа в меню. Общий массив, вызывающим не менять. */
    public static RoofPitch[] pitchesFor(BuildingType type) {
        return PITCHES.get(type);
    }

    /** Режимы облицовки, доступные для типа здания, в порядке показа в меню. Общий массив, вызывающим не менять. */
    public static FacadeMode[] facadesFor(BuildingType type) {
        return FACADES.get(type);
    }

    /**
     * @param availableHeight сколько блоков по вертикали доступно над точкой строительства
     */
    public static ValidationResult validate(BuildingSpec input, int availableHeight) {
        List<Issue> issues = new ArrayList<>();
        BuildingSpec defaults = BuildingSpec.defaultsFor(input.type());
        Limits lim = LIMITS.get(input.type());
        BuildingSpec.Builder b = input.toBuilder();

        // --- размеры
        String sculptText = input.sculpt() == null ? "" : input.sculpt();
        Sculpt.Shape sculpted = null;
        Sculpt parsedSculpt = null;
        if (!sculptText.isBlank()) {
            if (input.type() == BuildingType.PRIVATE_HOUSE || input.type() == BuildingType.COMPLEX) {
                issues.add(adjusted("Лепка объёма пока работает только для панельных домов и башен."));
                sculptText = "";
            } else {
                try {
                    sculpted = (parsedSculpt = Sculpt.parse(sculptText)).build(input.width(), input.depth(), input.floors());
                } catch (IllegalArgumentException e) {
                    issues.add(new Issue(Issue.Severity.ERROR, "Лепка: " + e.getMessage() + "."));
                    sculptText = "";
                }
            }
        }
        // у вылепленного здания пределов размера нет: ограничивает только высота мира
        int width = sculpted != null ? sculpted.width() : clamp("Ширина", input.width(), lim.minW(), lim.maxW(), issues);
        int depth = sculpted != null ? sculpted.depth() : clamp("Глубина", input.depth(), lim.minD(), lim.maxD(), issues);
        int floors = sculpted != null ? sculpted.floors() : clamp("Этажи", input.floors(), lim.minFloors(), lim.maxFloors(), issues);
        if (input.type() == BuildingType.PRIVATE_HOUSE && input.houseStyle() == HouseStyle.IZBA && floors > 2) {
            issues.add(adjusted("Изба бывает не выше двух этажей: этажей 2."));
            floors = 2;
        }
        if (input.type() == BuildingType.COMPLEX) {
            // у каждой подкатегории свой наименьший участок и предельная этажность
            ComplexKind kind = input.complexKind();
            width = clamp("Ширина", width, kind.minWidth, lim.maxW(), issues);
            depth = clamp("Глубина", depth, kind.minDepth, lim.maxD(), issues);
            floors = clamp("Этажи", floors, 1, kind.maxFloors, issues);
        }
        InfraOptions infra = input.infra() == null ? InfraOptions.DEFAULT : input.infra().clamped();
        if (input.type() == BuildingType.INFRASTRUCTURE) {
            // ширина складывается из полос, разделителя и тротуаров, длина идёт шагом в одну полосу: тихая нормализация
            width = infra.totalWidth();
            depth = infra.roadLength(depth);
            floors = 1;
        }
        TransportOptions transport = input.transport() == null ? TransportOptions.DEFAULT : input.transport();
        if (input.type() == BuildingType.TRANSPORT) {
            // габариты — у образца: ширина — длина машины, глубина — её ширина, этажи — высота в блоках
            dev.anti.transport.VehicleModel model = dev.anti.architecture.TransportStrategy.model(input);
            if (model == null) {
                issues.add(new Issue(Issue.Severity.ERROR, "Для подкатегории «" + transport.kind() + "» пока нет образцов."));
            } else {
                width = model.length();
                depth = model.width();
                floors = model.height();
            }
        }
        int floorHeight = clamp("Высота этажа", input.floorHeight(), lim.minFloorHeight(), lim.maxFloorHeight(), issues);
        int foundation = clamp("Фундамент", input.foundationDepth(), 0, 4, issues);
        int rowCount = clamp("Ряд домов", input.rowCount(), 1, 5, issues);

        // --- стены: внутри должно остаться хотя бы 3 блока
        int minSide = Math.min(width, depth);
        // у комплексов стены в один блок: толщина не настраивается
        int maxWall = input.type() == BuildingType.COMPLEX ? 1 : Math.max(1, Math.min(3, (minSide - 3) / 2));
        int wall = clamp("Толщина стен", input.wallThickness(), 1, maxWall, issues);

        // --- форма и крыша
        FootprintShape shape = input.shape();
        if (sculpted != null) {
            shape = FootprintShape.BOX;
        }
        BuildingStyle style = input.buildingStyle();
        if (style.isTower() != (input.type() == BuildingType.MODERN_TOWER)) {
            issues.add(adjusted("Стиль «" + style + "» не подходит для типа " + input.type() + ", выбран «" + defaults.buildingStyle() + "»."));
            style = defaults.buildingStyle();
        }
        if (!lim.shapes().contains(shape)) {
            issues.add(adjusted("Форма «" + shape + "» не подходит для типа " + input.type()
                    + ", выбрана «" + defaults.shape() + "»."));
            shape = defaults.shape();
        }
        if (input.type() == BuildingType.COMPLEX && shape != FootprintShape.BOX && !input.complexKind().shaped()) {
            issues.add(adjusted("У подкатегории «" + input.complexKind() + "» план только прямоугольный."));
            shape = FootprintShape.BOX;
        }
        if (shape.isLetter() && (minSide < Footprints.minSide(shape, 2 * wall + 3)
                || input.type() == BuildingType.PRIVATE_HOUSE && input.houseStyle() == HouseStyle.MODERN_CUBE)) {
            issues.add(adjusted("План «" + shape + "» не помещается в " + width + "×" + depth + " с такими стенами (или стиль задаёт композицию сам): выбран прямоугольник."));
            shape = FootprintShape.BOX;
        }
        RoofShape roof = input.roofShape();
        if (sculpted != null && roof != RoofShape.FLAT) {
            issues.add(new Issue(Issue.Severity.WARNING, "У вылепленного здания крыша плоская: скаты на сложный контур не ложатся."));
            roof = RoofShape.FLAT;
        }
        if (!lim.roofs().contains(roof)) {
            issues.add(adjusted("Крыша «" + roof + "» не подходит для типа " + input.type()
                    + ", выбрана «" + defaults.roofShape() + "»."));
            roof = defaults.roofShape();
        }
        if (roof != RoofShape.FLAT && input.type() != BuildingType.PRIVATE_HOUSE && (shape.isLetter() || style.isSkyscraper() && shape == FootprintShape.BOX && !crownRoof(roof))) {
            issues.add(adjusted("Скатная и ступенчатая крыша не строится на сложном плане (венцы башен доступны): выбрана плоская."));
            roof = RoofShape.FLAT;
        }
        RoofPitch pitch = input.roofPitch();
        if (roof != RoofShape.FLAT && !lim.pitches().contains(pitch)) {
            issues.add(adjusted("Уклон «" + pitch + "» пока не поддерживается для типа " + input.type()
                    + ", выбран «" + defaults.roofPitch() + "»."));
            pitch = defaults.roofPitch();
        }
        // свес работает у любой кровли: у скатной выступает карниз, у плоской — плита за парапетом
        int overhang = clamp("Свес крыши", input.roofOverhang(), 0, lim.maxOverhang(), issues);
        Cornice cornice = input.cornice();
        if (cornice != Cornice.STRAIGHT) {
            issues.add(adjusted("Отогнутый карниз пока не реализован, выбран прямой."));
            cornice = Cornice.STRAIGHT;
        }

        // --- углы
        CornerStyle corner = input.cornerStyle();
        int radius = 0;
        if (corner != CornerStyle.STRAIGHT && !lim.roundedCorners()) {
            issues.add(adjusted("Скруглённые и срезанные углы пока не поддерживаются для типа "
                    + input.type() + ", углы сделаны прямыми."));
            corner = CornerStyle.STRAIGHT;
        } else if (corner != CornerStyle.STRAIGHT) {
            int maxRadius = Math.min(8, minSide / 2 - wall - 1);
            if (maxRadius < 1) {
                issues.add(adjusted("Здание слишком мало для скруглённых или срезанных углов, углы сделаны прямыми."));
                corner = CornerStyle.STRAIGHT;
            } else {
                radius = clamp("Радиус угла", Math.max(1, input.cornerRadius()), 1, maxRadius, issues);
            }
        }

        // --- фасад и интерьер
        FacadeMode facade = input.facadeMode();
        if (!lim.facades().contains(facade)) {
            issues.add(adjusted("Облицовка «" + facade + "» не подходит для типа " + input.type()
                    + ", выбрана «" + defaults.facadeMode() + "»."));
            facade = defaults.facadeMode();
        }
        InteriorMode interior = input.interiorMode();
        if (interior == InteriorMode.FULL && !lim.fullInterior()) {
            issues.add(adjusted("Полная внутренняя планировка пока не реализована для типа "
                    + input.type() + ": строится оболочка с перекрытиями."));
            interior = InteriorMode.SHELL;
        }
        if (interior == InteriorMode.FULL) {
            interior = InteriorMode.SHELL; // в ANTI комнат нет: остаются перекрытия и лестницы подъездов
        }

        // --- высота (корпус без крыши; высота крыши проверяется по готовому плану)
        if (foundation + floors * floorHeight > availableHeight) {
            int fit = (availableHeight - foundation) / floorHeight;
            if (fit < lim.minFloors()) {
                issues.add(new Issue(Issue.Severity.ERROR, "Не хватает высоты мира: для минимального здания нужно "
                        + (foundation + lim.minFloors() * floorHeight) + " блоков, доступно " + availableHeight + "."));
            } else {
                issues.add(adjusted("Этажи уменьшены с " + floors + " до " + fit
                        + ": здание не помещается по высоте (доступно " + availableHeight + " блоков)."));
                floors = fit;
            }
        }

        // --- балконы: глубина 2–3 (меньше — не пройти на балкон), нужен хотя бы второй этаж
        int balconyDepth = clamp("Глубина балкона", input.balconyDepth(), 2, 3, issues);
        int balconyChance = clamp("Шанс балкона, %", input.balconyChance(), 0, 100, issues);
        BalconyPattern balconies = input.balconies();
        if (balconies != BalconyPattern.NONE && floors < 2) {
            issues.add(adjusted("Балконы возможны только начиная со второго этажа, балконы отключены."));
            balconies = BalconyPattern.NONE;
        }

        String palette = (input.paletteId() == null || input.paletteId().isBlank()) ? "default" : input.paletteId();
        if (input.type() == BuildingType.INFRASTRUCTURE) {
            palette = "default"; // у инфраструктуры свои материалы (покрытие, ограда, фонари): обычные палитры на неё не действуют
        }

        BuildingSpec result = b.buildingStyle(style).shape(shape).width(width).depth(depth).floors(floors).floorHeight(floorHeight)
                .wallThickness(wall).foundationDepth(foundation).cornerStyle(corner).cornerRadius(radius).cornerMask(corner == CornerStyle.STRAIGHT ? 15 : (input.cornerMask() & 15) == 0 ? 15 : input.cornerMask() & 15)
                .roofShape(roof).roofPitch(pitch).roofOverhang(overhang).cornice(cornice).facadeMode(facade)
                .interiorMode(interior).rowCount(rowCount).balconies(balconies).balconyDepth(balconyDepth).balconyChance(balconyChance)
                .paletteId(palette).seed(input.seed() & SeedCode.MASK).sculpt(sculpted == null ? "" : parsedSculpt.withBase(input.width(), input.depth(), input.floors()).toText())
                .infra(infra).built(clamp("Достроенность, %", input.built(), 1, 100, issues)).build();

        long volume = (long) width * depth * floors * floorHeight;
        if (volume > LARGE_VOLUME_WARNING) {
            issues.add(new Issue(Issue.Severity.WARNING, "Здание большое (объём корпуса около " + volume
                    + " блоков): генерация будет идти порциями и может занять заметное время."));
        }
        return new ValidationResult(result, List.copyOf(issues));
    }

    private static int clamp(String name, int value, int min, int max, List<Issue> issues) {
        int c = Math.max(min, Math.min(max, value));
        if (c != value) {
            issues.add(adjusted("Параметр «" + name + "» скорректирован: " + value + " → " + c
                    + " (допустимо " + min + "–" + max + ")."));
        }
        return c;
    }

    private static Issue adjusted(String message) {
        return new Issue(Issue.Severity.ADJUSTED, message);
    }
}
