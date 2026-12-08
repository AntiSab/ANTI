package dev.anti.config;

import dev.anti.core.Rotation;
import dev.anti.core.SeedCode;

/**
 * Полное описание здания. Не зависит от Minecraft; проверяется и корректируется
 * в {@link SpecValidator} до начала генерации.
 */
public record BuildingSpec(
        BuildingType type,
        FootprintShape shape,
        int width,
        int depth,
        int floors,
        int floorHeight,
        int wallThickness,
        int foundationDepth,
        CornerStyle cornerStyle,
        int cornerRadius,
        /** Какие углы скруглены: биты 1 — северо-западный, 2 — северо-восточный, 4 — юго-восточный, 8 — юго-западный (15 — все). */
        int cornerMask,
        RoofShape roofShape,
        RoofPitch roofPitch,
        int roofOverhang,
        Cornice cornice,
        FacadeMode facadeMode,
        InteriorMode interiorMode,
        Variability variability,
        String paletteId,
        int seed,
        Rotation rotation,
        int rowCount,
        BalconyPattern balconies,
        int balconyDepth,
        ElementDensity acDensity,
        DecorStyle decor,
        int balconyChance,
        BuildingStyle buildingStyle,
        HouseStyle houseStyle,
        String sculpt,
        EndWall endWall,
        int inset,
        WindowGlass windowGlass,
        /** Подкатегория комплекса (только для типа COMPLEX). */
        ComplexKind complexKind,
        /** Посадка на рельеф при постройке в мире. */
        Terrain terrain,
        /** Для {@link Terrain#LEVEL}: подъём дороги от низкой координаты к высокой, полублоков (у перекрёстка 0 — ровная плита). */
        int ramp,
        /** Настройки дороги (только для типа INFRASTRUCTURE). */
        InfraOptions infra,
        /** Раскладка участка квартала (комплекс «благоустройство»): где дома и середина, какое покрытие; иначе пусто. */
        String layout,
        /** Освещение при постройке: фонари в комнатах, невидимый свет в подъездах и у окон (см. Lighting). */
        boolean lighting,
        /** Настройки транспорта (только для типа TRANSPORT). */
        TransportOptions transport,
        /**
         * Достроенность дома, %: 100 — готов; меньше — стройка (только частный дом, панельный дом и башня): этажи выше
         * достроенных остаются каркасом или пусты, крыши нет, у стены стоят леса (см. Unfinished).
         */
        int built) {

    /** Лепка объёма текстом операций (см. {@link Sculpt}); пусто — обычный прямоугольный корпус. */
    public Sculpt sculptOps() {
        return Sculpt.parse(sculpt);
    }

    /** Высота корпуса: фундамент + этажи (без крыши, её высота считается в плане). */
    public int bodyHeight() {
        return foundationDepth + floors * floorHeight;
    }

    /** Окна стеклянными панелями: выбор игрока или, при AUTO, по стилю (кирпичная фабрика). */
    public boolean glassPanes() {
        return windowGlass == WindowGlass.PANES || windowGlass == WindowGlass.AUTO
                && type != BuildingType.PRIVATE_HOUSE && buildingStyle == BuildingStyle.BRICK_FACTORY;
    }

    /** Машина по умолчанию: та, что подбирается по seed 0 в колёсной подкатегории; от неё габариты параметров транспорта. */
    private static final dev.anti.transport.VehicleModel DEFAULT_CAR =
            dev.anti.transport.VehicleLibrary.pick(dev.anti.transport.TransportKind.WHEELED, 0);

    public static BuildingSpec defaultsFor(BuildingType type) {
        return switch (type) {
            case PRIVATE_HOUSE -> new BuildingSpec(type, FootprintShape.BOX, 12, 10, 2, 5, 1, 1,
                    CornerStyle.STRAIGHT, 0, 15, RoofShape.GABLE, RoofPitch.STANDARD, 1, Cornice.STRAIGHT,
                    FacadeMode.PLAIN, InteriorMode.SHELL, Variability.MEDIUM, "default", 0, Rotation.R0, 1,
                    BalconyPattern.NONE, 2, ElementDensity.LOW, DecorStyle.SILLS, 10, BuildingStyle.KHRUSHCHEV, HouseStyle.SIDING, "", EndWall.AUTO, 0, WindowGlass.AUTO, ComplexKind.BATHHOUSE, Terrain.FIT, 0, InfraOptions.DEFAULT, "", true, TransportOptions.DEFAULT, 100);
            case PANEL_BLOCK -> new BuildingSpec(type, FootprintShape.BOX, 48, 12, 5, 5, 1, 1,
                    CornerStyle.STRAIGHT, 0, 15, RoofShape.GABLE, RoofPitch.GENTLE, 1, Cornice.STRAIGHT,
                    FacadeMode.PANELS, InteriorMode.SHELL, Variability.MINIMAL, "default", 0, Rotation.R0, 1,
                    BalconyPattern.ALL, 2, ElementDensity.MEDIUM, DecorStyle.NONE, 30, BuildingStyle.KHRUSHCHEV, HouseStyle.SIDING, "", EndWall.AUTO, 0, WindowGlass.AUTO, ComplexKind.BATHHOUSE, Terrain.FIT, 0, InfraOptions.DEFAULT, "", true, TransportOptions.DEFAULT, 100);
            case MODERN_TOWER -> new BuildingSpec(type, FootprintShape.BOX, 24, 24, 16, 5, 1, 2,
                    CornerStyle.STRAIGHT, 0, 15, RoofShape.FLAT, RoofPitch.GENTLE, 0, Cornice.STRAIGHT,
                    FacadeMode.FRAMES, InteriorMode.SHELL, Variability.MEDIUM, "default", 0, Rotation.R0, 1,
                    BalconyPattern.CHECKER, 2, ElementDensity.LOW, DecorStyle.NONE, 30, BuildingStyle.TOWER_PRISM, HouseStyle.SIDING, "", EndWall.AUTO, 0, WindowGlass.AUTO, ComplexKind.BATHHOUSE, Terrain.FIT, 0, InfraOptions.DEFAULT, "", true, TransportOptions.DEFAULT, 100);
            case COMPLEX -> forComplex(new BuildingSpec(type, FootprintShape.BOX, 9, 8, 1, 4, 1, 1,
                    CornerStyle.STRAIGHT, 0, 15, RoofShape.GABLE, RoofPitch.STANDARD, 1, Cornice.STRAIGHT,
                    FacadeMode.PLAIN, InteriorMode.SHELL, Variability.MEDIUM, "default", 0, Rotation.R0, 1,
                    BalconyPattern.NONE, 2, ElementDensity.LOW, DecorStyle.NONE, 0, BuildingStyle.KHRUSHCHEV, HouseStyle.SIDING, "", EndWall.AUTO, 0, WindowGlass.AUTO, ComplexKind.BATHHOUSE, Terrain.FIT, 0, InfraOptions.DEFAULT, "", true, TransportOptions.DEFAULT, 100),
                    ComplexKind.BATHHOUSE);
            case INFRASTRUCTURE -> new BuildingSpec(type, FootprintShape.BOX, InfraOptions.DEFAULT.totalWidth(), 30, 1, 4, 1, 1,
                    CornerStyle.STRAIGHT, 0, 15, RoofShape.FLAT, RoofPitch.GENTLE, 0, Cornice.STRAIGHT,
                    FacadeMode.PLAIN, InteriorMode.SHELL, Variability.MEDIUM, "default", 0, Rotation.R0, 1,
                    BalconyPattern.NONE, 2, ElementDensity.LOW, DecorStyle.NONE, 0, BuildingStyle.KHRUSHCHEV, HouseStyle.SIDING, "", EndWall.AUTO, 0, WindowGlass.AUTO, ComplexKind.BATHHOUSE, Terrain.FIT, 0, InfraOptions.DEFAULT, "", true, TransportOptions.DEFAULT, 100);
            case TRANSPORT -> new BuildingSpec(type, FootprintShape.BOX, DEFAULT_CAR.length(), DEFAULT_CAR.width(), DEFAULT_CAR.height(), 1, 1, 0,
                    CornerStyle.STRAIGHT, 0, 15, RoofShape.FLAT, RoofPitch.GENTLE, 0, Cornice.STRAIGHT,
                    FacadeMode.PLAIN, InteriorMode.SHELL, Variability.MEDIUM, "default", 0, Rotation.R0, 1,
                    BalconyPattern.NONE, 2, ElementDensity.LOW, DecorStyle.NONE, 0, BuildingStyle.KHRUSHCHEV, HouseStyle.SIDING, "", EndWall.AUTO, 0, WindowGlass.AUTO, ComplexKind.BATHHOUSE, Terrain.FIT, 0, InfraOptions.DEFAULT, "", false, TransportOptions.DEFAULT, 100);
        };
    }

    /** Типичные для подкатегории комплекса размер, этажность, высота этажа и крыша. */
    public static BuildingSpec forComplex(BuildingSpec base, ComplexKind kind) {
        return base.toBuilder().complexKind(kind).width(kind.width).depth(kind.depth).floors(kind.floors)
                .floorHeight(kind.floorHeight).roofShape(kind.roof).roofOverhang(kind.roof == RoofShape.FLAT ? 0 : 1).build();
    }

    public Builder toBuilder() {
        return new Builder(this);
    }

    public String seedCode() {
        return SeedCode.format(seed);
    }

    public static final class Builder {
        private BuildingType type;
        private FootprintShape shape;
        private int width, depth, floors, floorHeight, wallThickness, foundationDepth;
        private CornerStyle cornerStyle;
        private int cornerRadius;
        private int cornerMask;
        private RoofShape roofShape;
        private RoofPitch roofPitch;
        private int roofOverhang;
        private Cornice cornice;
        private FacadeMode facadeMode;
        private InteriorMode interiorMode;
        private Variability variability;
        private String paletteId;
        private int seed;
        private Rotation rotation;
        private int rowCount;
        private BalconyPattern balconies;
        private int balconyDepth;
        private ElementDensity acDensity;
        private DecorStyle decor;
        private int balconyChance;
        private BuildingStyle buildingStyle;
        private HouseStyle houseStyle;
        private String sculpt;
        private EndWall endWall;
        private int inset;
        private WindowGlass windowGlass;
        private ComplexKind complexKind;
        private Terrain terrain;
        private int ramp;
        private InfraOptions infra;
        private String layout;
        private boolean lighting;
        private TransportOptions transport;
        private int built;

        private Builder(BuildingSpec s) {
            type = s.type; shape = s.shape; width = s.width; depth = s.depth; floors = s.floors;
            floorHeight = s.floorHeight; wallThickness = s.wallThickness; foundationDepth = s.foundationDepth;
            cornerStyle = s.cornerStyle; cornerRadius = s.cornerRadius; cornerMask = s.cornerMask; roofShape = s.roofShape;
            roofPitch = s.roofPitch; roofOverhang = s.roofOverhang; cornice = s.cornice;
            facadeMode = s.facadeMode; interiorMode = s.interiorMode; variability = s.variability;
            paletteId = s.paletteId; seed = s.seed; rotation = s.rotation; rowCount = s.rowCount;
            balconies = s.balconies; balconyDepth = s.balconyDepth; acDensity = s.acDensity; decor = s.decor;
            balconyChance = s.balconyChance; buildingStyle = s.buildingStyle; houseStyle = s.houseStyle; sculpt = s.sculpt;
            endWall = s.endWall;
            inset = s.inset;
            windowGlass = s.windowGlass;
            complexKind = s.complexKind;
            terrain = s.terrain;
            ramp = s.ramp;
            infra = s.infra;
            layout = s.layout;
            lighting = s.lighting;
            transport = s.transport;
            built = s.built;
        }

        public Builder type(BuildingType v) { type = v; return this; }
        public Builder shape(FootprintShape v) { shape = v; return this; }
        public Builder width(int v) { width = v; return this; }
        public Builder depth(int v) { depth = v; return this; }
        public Builder floors(int v) { floors = v; return this; }
        public Builder floorHeight(int v) { floorHeight = v; return this; }
        public Builder wallThickness(int v) { wallThickness = v; return this; }
        public Builder foundationDepth(int v) { foundationDepth = v; return this; }
        public Builder cornerStyle(CornerStyle v) { cornerStyle = v; return this; }
        public Builder cornerRadius(int v) { cornerRadius = v; return this; }
        public Builder cornerMask(int v) { cornerMask = v; return this; }
        public Builder roofShape(RoofShape v) { roofShape = v; return this; }
        public Builder roofPitch(RoofPitch v) { roofPitch = v; return this; }
        public Builder roofOverhang(int v) { roofOverhang = v; return this; }
        public Builder cornice(Cornice v) { cornice = v; return this; }
        public Builder facadeMode(FacadeMode v) { facadeMode = v; return this; }
        public Builder interiorMode(InteriorMode v) { interiorMode = v; return this; }
        public Builder variability(Variability v) { variability = v; return this; }
        public Builder paletteId(String v) { paletteId = v; return this; }
        public Builder seed(int v) { seed = v; return this; }
        public Builder rotation(Rotation v) { rotation = v; return this; }
        public Builder rowCount(int v) { rowCount = v; return this; }
        public Builder balconies(BalconyPattern v) { balconies = v; return this; }
        public Builder balconyDepth(int v) { balconyDepth = v; return this; }
        public Builder acDensity(ElementDensity v) { acDensity = v; return this; }
        public Builder decor(DecorStyle v) { decor = v; return this; }
        public Builder balconyChance(int v) { balconyChance = v; return this; }
        public Builder buildingStyle(BuildingStyle v) { buildingStyle = v; return this; }
        public Builder houseStyle(HouseStyle v) { houseStyle = v; return this; }
        public Builder sculpt(String v) { sculpt = v == null ? "" : v; return this; }
        public Builder endWall(EndWall v) { endWall = v == null ? EndWall.AUTO : v; return this; }
        public Builder inset(int v) { inset = Math.max(0, v); return this; }
        public Builder windowGlass(WindowGlass v) { windowGlass = v == null ? WindowGlass.AUTO : v; return this; }
        public Builder complexKind(ComplexKind v) { complexKind = v == null ? ComplexKind.BATHHOUSE : v; return this; }
        public Builder terrain(Terrain v) { terrain = v == null ? Terrain.FIT : v; return this; }
        public Builder ramp(int v) { ramp = v; return this; }

        public Builder infra(InfraOptions v) { infra = v == null ? InfraOptions.DEFAULT : v; return this; }

        public InfraOptions infra() { return infra == null ? InfraOptions.DEFAULT : infra; }

        public Builder layout(String v) { layout = v == null ? "" : v; return this; }

        public Builder lighting(boolean v) { lighting = v; return this; }

        public Builder transport(TransportOptions v) { transport = v == null ? TransportOptions.DEFAULT : v; return this; }

        public TransportOptions transport() { return transport == null ? TransportOptions.DEFAULT : transport; }

        public Builder built(int v) { built = v; return this; }

        public BuildingSpec build() {
            return new BuildingSpec(type, shape, width, depth, floors, floorHeight, wallThickness,
                    foundationDepth, cornerStyle, cornerRadius, cornerMask, roofShape, roofPitch, roofOverhang,
                    cornice, facadeMode, interiorMode, variability, paletteId, seed, rotation, rowCount,
                    balconies, balconyDepth, acDensity, decor, balconyChance, buildingStyle, houseStyle, sculpt,
                    endWall == null ? EndWall.AUTO : endWall, inset, windowGlass == null ? WindowGlass.AUTO : windowGlass,
                    complexKind == null ? ComplexKind.BATHHOUSE : complexKind, terrain == null ? Terrain.FIT : terrain, ramp,
                    infra == null ? InfraOptions.DEFAULT : infra, layout == null ? "" : layout, lighting,
                    transport == null ? TransportOptions.DEFAULT : transport, built);
        }
    }
}
