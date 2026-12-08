package dev.anti.menu;

import dev.anti.architecture.BuildingStrategy;
import dev.anti.architecture.Strategies;
import dev.anti.config.BalconyPattern;
import dev.anti.config.BuildingSpec;
import dev.anti.config.BuildingType;
import dev.anti.config.ComplexKind;
import dev.anti.config.InteriorMode;
import dev.anti.config.InfraOptions;
import dev.anti.config.CornerStyle;
import dev.anti.config.EndWall;
import dev.anti.config.FootprintShape;
import dev.anti.config.Sculpt;
import dev.anti.config.DecorStyle;
import dev.anti.config.ElementDensity;
import dev.anti.config.FacadeMode;
import dev.anti.config.Issue;
import dev.anti.config.BuildingStyle;
import dev.anti.config.HouseStyle;
import dev.anti.config.RoofPitch;
import dev.anti.config.RoofShape;
import dev.anti.config.SpecValidator;
import dev.anti.config.Terrain;
import dev.anti.config.TransportOptions;
import dev.anti.config.ValidationResult;
import dev.anti.config.Variability;
import dev.anti.config.WindowGlass;
import dev.anti.core.BuildingPlan;
import dev.anti.core.SeedCode;
import dev.anti.materials.SectionPalettes;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Состояние меню строителя (дом). Не зависит от Minecraft и интерфейса: из него получаются
 * параметры здания, проверенный план для предпросмотра, итоговые строки и команда для сервера.
 * Предпросмотр и стройка используют один и тот же seed и одни и те же параметры.
 */
public final class MenuModel {
    public BuildingType type = BuildingType.PRIVATE_HOUSE;
    public int width;
    public int depth;
    public int floors;
    public int floorHeight;
    public int wallThickness;
    public RoofShape roof;
    public int roofOverhang;
    public RoofPitch roofPitch;
    public FacadeMode facade;
    public DecorStyle decor;
    public BalconyPattern balconies;
    public int balconyChance;
    public int balconyDepth;
    public BuildingStyle buildingStyle = BuildingStyle.KHRUSHCHEV;
    public HouseStyle houseStyle = HouseStyle.SIDING;
    /** Лепка объёма: операции над исходным корпусом (только панельные дома и башни). */
    public Sculpt sculpt = Sculpt.EMPTY;
    public FootprintShape shape = FootprintShape.BOX;
    public int inset = 0;
    /** Скругление углов: вид, радиус и какие углы (маска: 1 — СЗ, 2 — СВ, 4 — ЮВ, 8 — ЮЗ). */
    public CornerStyle cornerStyle = CornerStyle.STRAIGHT;
    public int cornerRadius = 3;
    public int cornerMask = 15;
    public EndWall endWall = EndWall.AUTO;
    public WindowGlass windowGlass = WindowGlass.AUTO;
    /** Подкатегория комплекса (тип «Комплексы»). */
    public ComplexKind complexKind = ComplexKind.BATHHOUSE;
    /** Настройки дороги (тип «Инфраструктура»). */
    public InfraOptions infra = InfraOptions.DEFAULT;
    /** Настройки транспорта (тип «Транспорт»). */
    public TransportOptions transport = TransportOptions.DEFAULT;
    /** Посадка на рельеф при постройке. */
    public Terrain terrain = Terrain.FIT;
    public ElementDensity ac;
    public Variability variability;
    public String paletteId;
    /** Таунхаус: каждой секции (подъезду) своя палитра, выбранная автоматически из доступных. */
    public boolean mixSections = true;
    /** Освещение при постройке (фонари в комнатах, свет в подъездах и у окон). */
    public boolean lighting = true;
    /** Достроенность дома, %: 100 — готов (см. {@link BuildingSpec#built()}). */
    public int built = 100;
    /** Только оболочка без интерьеров: для картинок вариантов в меню (снаружи интерьер не виден, а строится долго). */
    public boolean shellOnly;
    private List<String> sectionPalettes = List.of();
    /**
     * Выбор палитр по секциям зависит от палитры, seed и числа секций, но не от ширины или этажности: драг
     * ползунка пересчитывает план на каждое событие, а перебор всего списка палитр (копия, перемешивание,
     * сортировка) при этом даёт тот же результат.
     */
    private List<String> cachedPick = List.of();
    private String cachedPickPalette;
    private List<String> cachedPickAvailable = List.of();
    private int cachedPickSections = -1;
    private int cachedPickSeed;
    private int seed;

    /** Результат проверки и построения плана для предпросмотра. */
    public record Evaluation(ValidationResult validation, BuildingPlan plan, List<String> lines) {
        public boolean buildable() {
            return plan != null && !validation.hasErrors();
        }
    }

    private MenuModel() {}

    public static MenuModel defaults() {
        BuildingSpec d = BuildingSpec.defaultsFor(BuildingType.PRIVATE_HOUSE);
        MenuModel m = new MenuModel();
        m.width = d.width();
        m.depth = d.depth();
        m.floors = d.floors();
        m.floorHeight = d.floorHeight();
        m.wallThickness = d.wallThickness();
        m.roof = d.roofShape();
        m.roofOverhang = d.roofOverhang();
        m.roofPitch = d.roofPitch();
        m.facade = d.facadeMode();
        m.decor = d.decor();
        m.balconies = d.balconies();
        m.balconyChance = d.balconyChance();
        m.balconyDepth = d.balconyDepth();
        m.ac = d.acDensity();
        m.variability = d.variability();
        m.paletteId = d.paletteId();
        m.seed = SeedCode.random(ThreadLocalRandom.current());
        return m;
    }

    /**
     * Параметры из готовой постройки или схемы (команда из реестра или голограммы): меню открывается с ними, и правка
     * относится к этой части квартала, а не к последнему дому из меню. Палитры секций идут как есть, одной строкой.
     */
    public void load(BuildingSpec s) {
        type = s.type();
        width = s.width();
        depth = s.depth();
        floors = s.floors();
        floorHeight = s.floorHeight();
        wallThickness = s.wallThickness();
        roof = s.roofShape();
        roofOverhang = s.roofOverhang();
        roofPitch = s.roofPitch();
        facade = s.facadeMode();
        decor = s.decor();
        balconies = s.balconies();
        balconyChance = s.balconyChance();
        balconyDepth = s.balconyDepth();
        buildingStyle = s.buildingStyle();
        houseStyle = s.houseStyle();
        sculpt = s.sculpt() == null || s.sculpt().isBlank() ? Sculpt.EMPTY : Sculpt.parse(s.sculpt());
        shape = s.shape();
        inset = s.inset();
        cornerStyle = s.cornerStyle();
        cornerRadius = s.cornerRadius();
        cornerMask = s.cornerMask();
        endWall = s.endWall();
        windowGlass = s.windowGlass();
        complexKind = s.complexKind();
        infra = s.infra();
        transport = s.transport();
        terrain = s.terrain();
        lighting = s.lighting();
        built = s.built();
        ac = s.acDensity();
        variability = s.variability();
        paletteId = s.paletteId();
        mixSections = false;
        seed = s.seed();
    }

    /** Независимая копия: на ней превью вариантов меняет параметры, не трогая меню. */
    public MenuModel copy() {
        MenuModel m = new MenuModel();
        m.load(rawSpec());
        m.mixSections = mixSections;
        return m;
    }

    /** Меняет тип здания и загружает его подходящие параметры по умолчанию. */
    public void setType(BuildingType nextType) {
        if (nextType == null || nextType == type) return;
        String oldPalette = paletteId;
        int oldSeed = seed;
        BuildingSpec d = BuildingSpec.defaultsFor(nextType);
        type = nextType;
        shape = FootprintShape.BOX;
        if (buildingStyle.isTower() != (nextType == BuildingType.MODERN_TOWER)) {
            buildingStyle = d.buildingStyle();
        }
        inset = 0;
        if (nextType == BuildingType.PRIVATE_HOUSE) {
            sculpt = Sculpt.EMPTY;
        }
        width = d.width();
        depth = d.depth();
        floors = d.floors();
        floorHeight = d.floorHeight();
        wallThickness = d.wallThickness();
        roof = d.roofShape();
        roofOverhang = d.roofOverhang();
        roofPitch = d.roofPitch();
        facade = d.facadeMode();
        decor = d.decor();
        balconies = d.balconies();
        balconyChance = d.balconyChance();
        balconyDepth = d.balconyDepth();
        ac = d.acDensity();
        variability = d.variability();
        paletteId = oldPalette;
        seed = oldSeed;
        if (nextType == BuildingType.COMPLEX) {
            setComplexKind(complexKind);
        }
        if (nextType == BuildingType.INFRASTRUCTURE) {
            width = infra.totalWidth();
        }
        if (nextType == BuildingType.TRANSPORT) {
            syncTransport();
        }
    }

    /** Меняет настройки транспорта; размеры следуют за габаритами выбранной (или подобранной по seed) машины. */
    public void setTransport(TransportOptions next) {
        transport = next;
        syncTransport();
    }

    /** Габариты машины в параметрах: ширина — длина машины, глубина — её ширина, этажи — высота в блоках. */
    private void syncTransport() {
        dev.anti.transport.VehicleModel model = dev.anti.architecture.TransportStrategy.model(rawSpec());
        width = model == null ? 1 : model.length();
        depth = model == null ? 1 : model.width();
        floors = model == null ? 1 : model.height();
        floorHeight = 1;
    }

    /** Меняет настройки дороги; ширина всегда следует за полосами, разделителем и тротуарами, длина идёт шагом в 3 блока. */
    public void setInfra(InfraOptions next) {
        infra = next.clamped();
        width = infra.totalWidth();
        depth = infra.roadLength(depth);
    }

    /** Выбирает подкатегорию комплекса и подставляет её типичный размер, этажность, высоту этажа и крышу. */
    public void setComplexKind(ComplexKind kind) {
        complexKind = kind;
        BuildingSpec k = BuildingSpec.forComplex(BuildingSpec.defaultsFor(BuildingType.COMPLEX), kind);
        width = k.width();
        depth = k.depth();
        floors = k.floors();
        floorHeight = k.floorHeight();
        roof = k.roofShape();
        roofOverhang = k.roofOverhang();
    }

    public int seed() {
        return seed;
    }

    /** Палитры секций, если для текущего здания выбрано несколько; иначе пусто. */
    public List<String> sectionPalettes() {
        return sectionPalettes;
    }

    /** Значение параметра palette для команды: одна палитра или список по секциям. */
    public String paletteArgument() {
        return sectionPalettes.isEmpty() ? paletteId : SectionPalettes.join(sectionPalettes);
    }

    private void updateSectionPalettes(List<String> available, int sections) {
        if (!(buildingStyle == BuildingStyle.TOWNHOUSES && mixSections && sections > 1)) {
            sectionPalettes = List.of();
            return;
        }
        if (paletteId.equals(cachedPickPalette) && sections == cachedPickSections && seed == cachedPickSeed
                && available.equals(cachedPickAvailable)) {
            sectionPalettes = cachedPick;
            return;
        }
        cachedPick = SectionPalettes.pick(paletteId, available, sections, seed);
        cachedPickPalette = paletteId;
        cachedPickAvailable = List.copyOf(available);
        cachedPickSections = sections;
        cachedPickSeed = seed;
        sectionPalettes = cachedPick;
    }

    public void rerollSeed() {
        seed = SeedCode.random(ThreadLocalRandom.current());
    }

    public String seedText() {
        return SeedCode.format(seed);
    }

    /** Принимает введённый текст seed; пока он некорректен, прежнее значение сохраняется. Возвращает true, если принят. */
    public boolean setSeedText(String text) {
        Optional<Integer> parsed = SeedCode.parse(text);
        parsed.ifPresent(v -> seed = v);
        return parsed.isPresent();
    }

    /** Параметры в том виде, как их сформировал игрок (до проверки). */
    public BuildingSpec rawSpec() {
        return BuildingSpec.defaultsFor(type).toBuilder()
                .width(width).depth(depth).floors(floors).floorHeight(floorHeight).wallThickness(wallThickness)
                .roofShape(roof).roofPitch(roofPitch).roofOverhang(roofOverhang).facadeMode(facade).decor(decor)
                .balconies(balconies).balconyChance(balconyChance).balconyDepth(balconyDepth)
                .acDensity(ac).variability(variability).paletteId(paletteId).seed(seed).buildingStyle(buildingStyle).houseStyle(houseStyle).sculpt(sculpt.toText()).endWall(endWall).shape(shape).inset(inset)
                .windowGlass(windowGlass).complexKind(complexKind).terrain(terrain).infra(infra).transport(transport).lighting(lighting).built(built)
                .cornerStyle(cornerStyle).cornerRadius(cornerRadius).cornerMask(cornerMask)
                .interiorMode(shellOnly ? InteriorMode.SHELL : BuildingSpec.defaultsFor(type).interiorMode()).build();
    }

    /**
     * Проверка, план и итоговые строки.
     * @param availableHeight сколько блоков по вертикали доступно над землёй в месте строительства
     */
    public Evaluation evaluate(int availableHeight) {
        return evaluate(availableHeight, List.of());
    }

    /**
     * То же, но с учётом доступных палитр: у таунхауса секциям подбираются разные палитры
     * (по одной на подъезд, основная — у первой секции).
     */
    public Evaluation evaluate(int availableHeight, List<String> availablePalettes) {
        sectionPalettes = List.of();
        ValidationResult validation = SpecValidator.validate(rawSpec(), availableHeight);
        List<String> lines = new ArrayList<>();
        BuildingSpec s = validation.spec();
        for (Issue issue : validation.issues()) {
            String prefix = switch (issue.severity()) {
                case ADJUSTED -> "Исправлено: ";
                case WARNING -> "Внимание: ";
                case ERROR -> "Ошибка: ";
            };
            lines.add(prefix + issue.message());
        }
        if (validation.hasErrors()) {
            return new Evaluation(validation, null, lines);
        }
        Optional<BuildingStrategy> strategy = Strategies.forType(type);
        if (strategy.isEmpty()) {
            lines.add("Генератор для этого типа ещё не реализован.");
            return new Evaluation(validation, null, lines);
        }
        BuildingPlan plan = strategy.get().plan(s);
        List<String> head = new ArrayList<>();
        if (type == BuildingType.INFRASTRUCTURE) {
            head.add("Дорога " + s.width() + "×" + s.depth() + ", полос " + 2 * s.infra().lanes() + ", проезжая часть " + s.infra().roadWidth());
        } else if (type == BuildingType.TRANSPORT) {
            dev.anti.transport.VehicleModel model = dev.anti.architecture.TransportStrategy.model(s);
            head.add("Машина " + model.label() + " [" + model.id() + ", " + MenuLabels.of(model.vehicleClass()) + "], " + model.length() + "×" + model.width() + "×" + model.height()
                    + (model.accentDyes().isEmpty() ? "" : ", красится: " + String.join(", ", model.accentDyes())));
        } else {
            head.add("Дом " + s.width() + "×" + s.depth() + ", этажей " + s.floors() + ", высота этажа " + s.floorHeight());
        }
        head.add("С крышей и навесными элементами: " + plan.sizeX() + "×" + plan.sizeZ() + "×" + plan.sizeY() + " блоков");
        if (!s.sculpt().isBlank()) {
            head.add("Лепка: операций " + sculpt.ops().size() + ", исходный корпус вытянут до " + s.width() + "×" + s.depth() + "×" + s.floors() + " эт.");
        }
        head.add("Блоков: " + plan.solidCount() + ", seed " + s.seedCode());
        if (type == BuildingType.INFRASTRUCTURE && s.infra().bus()) {
            int need = s.infra().stop() > 0 ? dev.anti.architecture.InfraCatalog.stopDepth(s.infra().stop()) : 3;
            if (s.infra().walkRight() < need) {
                head.add("Внимание: остановка не поместится: тротуар справа должен быть не уже " + need + " блоков.");
            }
        }
        updateSectionPalettes(availablePalettes, plan.sectionCount());
        if (!sectionPalettes.isEmpty()) {
            head.add("Подъездов: " + sectionPalettes.size() + ", палитры: " + String.join(", ", sectionPalettes));
        }
        head.addAll(lines);
        return new Evaluation(validation, plan, head);
    }

    /**
     * Команда для сервера (без ведущего «/»). Содержит только отличия от значений по умолчанию,
     * чтобы не упираться в предел длины команды; seed указывается всегда, поэтому дом совпадает с предпросмотром.
     */
    public String commandText(boolean build) {
        return commandText(build ? "build" : "check");
    }

    /** Команда с глаголом: build, check или export (сохранить в файл схемы). */
    public String commandText(String verb) {
        BuildingSpec d = BuildingSpec.defaultsFor(type);
        StringBuilder sb = new StringBuilder("anti ").append(verb).append(" ").append(typeCommandName(type)).append(" ")
                .append(width).append(' ').append(depth).append(' ').append(floors);
        if (type != BuildingType.INFRASTRUCTURE && !paletteArgument().equals(d.paletteId())) { // у дорог своих материалов хватает
            sb.append(" palette=").append(paletteArgument());
        }
        if (floorHeight != d.floorHeight()) {
            sb.append(" floorheight=").append(floorHeight);
        }
        if (wallThickness != d.wallThickness()) {
            sb.append(" wall=").append(wallThickness);
        }
        if (roof != d.roofShape()) {
            sb.append(" roof=").append(name(roof));
        }
        if (roofOverhang != d.roofOverhang()) {
            sb.append(" overhang=").append(roofOverhang);
        }
        if (roof != RoofShape.FLAT && roofPitch != d.roofPitch()) {
            sb.append(" pitch=").append(name(roofPitch));
        }
        if (facade != d.facadeMode()) {
            sb.append(" facade=").append(name(facade));
        }
        if (decor != d.decor()) {
            sb.append(" decor=").append(name(decor));
        }
        if (balconies != d.balconies()) {
            sb.append(" balconies=").append(name(balconies));
        }
        if (balconyChance != d.balconyChance()) {
            sb.append(" balconychance=").append(balconyChance);
        }
        if (balconyDepth != d.balconyDepth()) {
            sb.append(" balconydepth=").append(balconyDepth);
        }
        if (ac != d.acDensity()) {
            sb.append(" ac=").append(name(ac));
        }
        if (variability != d.variability()) {
            sb.append(" variability=").append(name(variability));
        }
        if (buildingStyle != d.buildingStyle()) {
            sb.append(" buildingstyle=").append(name(buildingStyle));
        }
        if (type == BuildingType.PRIVATE_HOUSE && houseStyle != d.houseStyle()) {
            sb.append(" housestyle=").append(name(houseStyle));
        }
        if (cornerStyle != CornerStyle.STRAIGHT) {
            sb.append(" cornerstyle=").append(name(cornerStyle)).append(" cornerradius=").append(cornerRadius);
            if (cornerMask != 15) {
                sb.append(" corners=").append(cornerMask);
            }
        }
        if (inset != d.inset() && shape.isLetter()) {
            sb.append(" inset=").append(inset);
        }
        if (shape != d.shape()) {
            sb.append(" shape=").append(name(shape));
        }
        if (type == BuildingType.PANEL_BLOCK && endWall != d.endWall()) {
            sb.append(" endwall=").append(name(endWall));
        }
        if (windowGlass != d.windowGlass()) {
            sb.append(" glass=").append(name(windowGlass));
        }
        if (terrain != d.terrain()) {
            sb.append(" terrain=").append(name(terrain));
        }
        if (lighting != d.lighting()) {
            sb.append(" lighting=").append(lighting ? "on" : "off");
        }
        if (built != d.built()) {
            sb.append(" built=").append(built);
        }
        if (type == BuildingType.COMPLEX && complexKind != d.complexKind()) {
            sb.append(" complex=").append(name(complexKind));
        }
        if (type == BuildingType.INFRASTRUCTURE) {
            InfraOptions i = infra, di = InfraOptions.DEFAULT;
            if (i.lanes() != di.lanes()) sb.append(" lanes=").append(i.lanes());
            if (i.walkLeft() != di.walkLeft()) sb.append(" walkleft=").append(i.walkLeft());
            if (i.walkRight() != di.walkRight()) sb.append(" walkright=").append(i.walkRight());
            if (i.paving() != di.paving()) sb.append(" paving=").append(i.paving());
            if (i.center() != di.center()) sb.append(" center=").append(name(i.center()));
            if (i.fence() != di.fence()) sb.append(" fence=").append(name(i.fence()));
            if (i.lamps() != di.lamps()) sb.append(" lamps=").append(i.lamps());
            if (i.lamp() != di.lamp()) sb.append(" lamp=").append(i.lamp());
            if (i.end() != di.end()) sb.append(" end=").append(name(i.end()));
            if (i.lights() != di.lights()) sb.append(" lights=").append(i.lights());
            if (i.light() != di.light()) sb.append(" light=").append(i.light());
            if (i.signs() != di.signs()) sb.append(" signs=").append(i.signs());
            if (i.sign() != di.sign()) sb.append(" sign=").append(i.sign());
            if (i.oneWay() != di.oneWay()) sb.append(" oneway=").append(i.oneWay());
            if (i.arrows() != di.arrows()) sb.append(" arrows=").append(i.arrows());
            if (i.bus() != di.bus()) sb.append(" bus=").append(i.bus());
            if (i.drains() != di.drains()) sb.append(" drains=").append(i.drains());
            if (i.crosswalks() != di.crosswalks()) sb.append(" crosswalks=").append(i.crosswalks());
            if (i.traffic() != di.traffic()) sb.append(" traffic=").append(i.traffic());
            if (i.standalone() != di.standalone()) sb.append(" junction=").append(i.standalone());
            if (i.lampGap() != di.lampGap()) sb.append(" lampgap=").append(i.lampGap());
            if (i.laneLine() != di.laneLine()) sb.append(" laneline=").append(name(i.laneLine()));
            if (i.stop() != di.stop()) sb.append(" stop=").append(i.stop());
            if (i.stopMaterial() != di.stopMaterial()) sb.append(" stopmat=").append(i.stopMaterial());
            if (i.busBoth() != di.busBoth()) sb.append(" busboth=").append(i.busBoth());
        }
        if (type == BuildingType.TRANSPORT) {
            TransportOptions t = transport, dt = TransportOptions.DEFAULT;
            if (t.kind() != dt.kind()) sb.append(" transport=").append(name(t.kind()));
            if (!t.vehicle().isEmpty()) sb.append(" vehicle=").append(t.vehicle());
            if (t.tone() != dt.tone()) sb.append(" tone=").append(name(t.tone()));
            if (!t.dye().isEmpty()) sb.append(" dye=").append(t.dye());
            if (t.wagons() != dt.wagons()) sb.append(" wagons=").append(t.wagons());
            if (t.cabs() != dt.cabs()) sb.append(" cabs=").append(t.cabs());
            if (t.mix()) sb.append(" wagonmix=on");
        }
        if (!sculpt.isEmpty() && type != BuildingType.PRIVATE_HOUSE) {
            sb.append(" sculpt=").append(sculpt.toText());
        }
        sb.append(" seed=").append(seedText());
        return sb.toString();
    }

    private static String typeCommandName(BuildingType value) {
        return switch (value) {
            case PRIVATE_HOUSE -> "house";
            case PANEL_BLOCK -> "panel";
            case MODERN_TOWER -> "tower";
            case COMPLEX -> "complex";
            case INFRASTRUCTURE -> "infra";
            case TRANSPORT -> "transport";
        };
    }

    private static String name(Enum<?> value) {
        return value.name().toLowerCase();
    }
}
