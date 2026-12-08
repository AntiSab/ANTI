package dev.anti.menu;

import dev.anti.config.BalconyPattern;
import dev.anti.config.BuildingSpec;
import dev.anti.config.BuildingStyle;
import dev.anti.config.BuildingType;
import dev.anti.config.ComplexKind;
import dev.anti.config.CornerStyle;
import dev.anti.config.DecorStyle;
import dev.anti.config.ElementDensity;
import dev.anti.config.EndWall;
import dev.anti.config.FacadeMode;
import dev.anti.config.FootprintShape;
import dev.anti.config.HouseStyle;
import dev.anti.config.InfraOptions;
import dev.anti.config.RoofPitch;
import dev.anti.config.RoofShape;
import dev.anti.config.Sculpt;
import dev.anti.config.SpecValidator;
import dev.anti.config.Terrain;
import dev.anti.config.Variability;
import dev.anti.config.WindowGlass;

import java.util.Properties;

/**
 * Параметры здания в меню как свойства (ключ=значение): так они лежат в настройках меню и в библиотеке сохранений.
 * Читается всё снисходительно: чего нет или что не разобрать, остаётся как было в модели.
 */
public final class MenuSnapshot {
    private MenuSnapshot() {}

    /** Параметры здания в свойства (без состояния экрана). */
    public static Properties capture(MenuModel m) {
        Properties p = new Properties();
        put(p, "type", m.type); put(p, "width", m.width); put(p, "depth", m.depth); put(p, "floors", m.floors);
        put(p, "floorHeight", m.floorHeight); put(p, "wallThickness", m.wallThickness); put(p, "roof", m.roof);
        put(p, "roofOverhang", m.roofOverhang); put(p, "roofPitch", m.roofPitch); put(p, "facade", m.facade); put(p, "decor", m.decor);
        put(p, "balconies", m.balconies); put(p, "balconyChance", m.balconyChance); put(p, "balconyDepth", m.balconyDepth);
        put(p, "buildingStyle", m.buildingStyle); put(p, "houseStyle", m.houseStyle); put(p, "endWall", m.endWall);
        put(p, "windowGlass", m.windowGlass); put(p, "complexKind", m.complexKind); put(p, "terrain", m.terrain);
        put(p, "cornerStyle", m.cornerStyle); put(p, "cornerRadius", m.cornerRadius); put(p, "cornerMask", m.cornerMask);
        put(p, "lanes", m.infra.lanes()); put(p, "walkLeft", m.infra.walkLeft()); put(p, "walkRight", m.infra.walkRight());
        put(p, "paving", m.infra.paving()); put(p, "center", m.infra.center()); put(p, "fence", m.infra.fence());
        put(p, "lamps", m.infra.lamps()); put(p, "lamp", m.infra.lamp()); put(p, "end", m.infra.end());
        put(p, "lights", m.infra.lights()); put(p, "light", m.infra.light()); put(p, "signs", m.infra.signs());
        put(p, "sign", m.infra.sign()); put(p, "oneWay", m.infra.oneWay()); put(p, "arrows", m.infra.arrows());
        put(p, "bus", m.infra.bus()); put(p, "drains", m.infra.drains()); put(p, "crosswalks", m.infra.crosswalks());
        put(p, "junction", m.infra.standalone()); put(p, "lampGap", m.infra.lampGap()); put(p, "laneLine", m.infra.laneLine());
        put(p, "stop", m.infra.stop()); put(p, "stopMaterial", m.infra.stopMaterial()); put(p, "busBoth", m.infra.busBoth()); put(p, "traffic", m.infra.traffic());
        put(p, "transportKind", m.transport.kind()); put(p, "vehicle", m.transport.vehicle());
        put(p, "wagons", m.transport.wagons()); put(p, "cabs", m.transport.cabs()); put(p, "wagonMix", m.transport.mix());
        put(p, "vehicleTone", m.transport.tone()); put(p, "vehicleDye", m.transport.dye());
        put(p, "shape", m.shape); put(p, "inset", m.inset);
        put(p, "ac", m.ac); put(p, "variability", m.variability); put(p, "paletteId", m.paletteId);
        put(p, "mixSections", m.mixSections); put(p, "lighting", m.lighting); put(p, "built", m.built); put(p, "seed", m.seedText());
        put(p, "sculpt", m.sculpt.toText());
        return p;
    }

    /** Параметры здания из свойств в модель. */
    public static void restore(MenuModel m, Properties p) {
        m.type = enumValue(p, "type", BuildingType.class, m.type);
        m.width = intValue(p, "width", m.width); m.depth = intValue(p, "depth", m.depth);
        m.floors = intValue(p, "floors", m.floors); m.floorHeight = intValue(p, "floorHeight", m.floorHeight);
        m.wallThickness = intValue(p, "wallThickness", m.wallThickness);
        m.roof = enumValue(p, "roof", RoofShape.class, m.roof); m.roofOverhang = intValue(p, "roofOverhang", m.roofOverhang);
        m.roofPitch = enumValue(p, "roofPitch", RoofPitch.class, m.roofPitch);
        m.facade = enumValue(p, "facade", FacadeMode.class, m.facade); m.decor = enumValue(p, "decor", DecorStyle.class, m.decor);
        m.balconies = enumValue(p, "balconies", BalconyPattern.class, m.balconies);
        m.buildingStyle = enumValue(p, "buildingStyle", BuildingStyle.class, m.buildingStyle);
        m.houseStyle = enumValue(p, "houseStyle", HouseStyle.class, m.houseStyle);
        m.shape = enumValue(p, "shape", FootprintShape.class, m.shape);
        m.inset = intValue(p, "inset", m.inset);
        m.cornerStyle = enumValue(p, "cornerStyle", CornerStyle.class, m.cornerStyle);
        m.cornerRadius = intValue(p, "cornerRadius", m.cornerRadius);
        m.cornerMask = intValue(p, "cornerMask", m.cornerMask);
        m.endWall = enumValue(p, "endWall", EndWall.class, m.endWall);
        m.windowGlass = enumValue(p, "windowGlass", WindowGlass.class, m.windowGlass);
        m.complexKind = enumValue(p, "complexKind", ComplexKind.class, m.complexKind);
        m.terrain = enumValue(p, "terrain", Terrain.class, m.terrain);
        m.infra = new InfraOptions(intValue(p, "lanes", m.infra.lanes()), intValue(p, "walkLeft", m.infra.walkLeft()),
                intValue(p, "walkRight", m.infra.walkRight()), intValue(p, "paving", m.infra.paving()),
                enumValue(p, "center", InfraOptions.Center.class, m.infra.center()),
                enumValue(p, "fence", InfraOptions.Fence.class, m.infra.fence()), boolValue(p, "lamps", m.infra.lamps()),
                intValue(p, "lamp", m.infra.lamp()), enumValue(p, "end", InfraOptions.End.class, m.infra.end()),
                boolValue(p, "lights", m.infra.lights()), intValue(p, "light", m.infra.light()),
                boolValue(p, "signs", m.infra.signs()), intValue(p, "sign", m.infra.sign()),
                boolValue(p, "oneWay", m.infra.oneWay()), boolValue(p, "arrows", m.infra.arrows()),
                boolValue(p, "bus", m.infra.bus()), boolValue(p, "drains", m.infra.drains()),
                boolValue(p, "crosswalks", m.infra.crosswalks()), boolValue(p, "junction", m.infra.standalone()),
                intValue(p, "lampGap", m.infra.lampGap()),
                enumValue(p, "laneLine", InfraOptions.LaneLine.class, m.infra.laneLine()),
                intValue(p, "stop", m.infra.stop()), intValue(p, "stopMaterial", m.infra.stopMaterial()),
                boolValue(p, "busBoth", m.infra.busBoth()), boolValue(p, "traffic", m.infra.traffic())).clamped();
        m.transport = new dev.anti.config.TransportOptions(
                enumValue(p, "transportKind", dev.anti.transport.TransportKind.class, m.transport.kind()),
                p.getProperty("vehicle", m.transport.vehicle()),
                enumValue(p, "vehicleTone", dev.anti.transport.VehicleScheme.Tone.class, m.transport.tone()),
                p.getProperty("vehicleDye", m.transport.dye()),
                intValue(p, "wagons", m.transport.wagons()), intValue(p, "cabs", m.transport.cabs()),
                boolValue(p, "wagonMix", m.transport.mix()));
        m.balconyChance = intValue(p, "balconyChance", m.balconyChance); m.balconyDepth = intValue(p, "balconyDepth", m.balconyDepth);
        m.ac = enumValue(p, "ac", ElementDensity.class, m.ac); m.variability = enumValue(p, "variability", Variability.class, m.variability);
        m.paletteId = p.getProperty("paletteId", m.paletteId);
        m.mixSections = boolValue(p, "mixSections", m.mixSections);
        m.lighting = boolValue(p, "lighting", m.lighting);
        m.built = intValue(p, "built", m.built);
        m.setSeedText(p.getProperty("seed", m.seedText()));
        try {
            m.sculpt = Sculpt.parse(p.getProperty("sculpt", ""));
        } catch (IllegalArgumentException e) {
            m.sculpt = Sculpt.EMPTY;
        }
        // Сохранённая комбинация могла остаться от другого типа здания: CycleButton ищет значение в
        // списке текущего типа (CycleButton.java:277-279 -> indexOf == -1) и при первом же клике
        // прыгает на первый пункт. Приводим roof/facade/shape к набору текущего типа.
        if (!contains(SpecValidator.roofsFor(m.type), m.roof)) {
            m.roof = BuildingSpec.defaultsFor(m.type).roofShape();
        }
        if (!contains(SpecValidator.facadesFor(m.type), m.facade)) {
            m.facade = BuildingSpec.defaultsFor(m.type).facadeMode();
        }
        if (!contains(SpecValidator.shapesFor(m.type), m.shape)) {
            m.shape = BuildingSpec.defaultsFor(m.type).shape();
            m.inset = 0;
        }
    }

    public static void put(Properties p, String key, Object value) {
        p.setProperty(key, String.valueOf(value));
    }

    public static int intValue(Properties p, String k, int d) {
        try {
            return Integer.parseInt(p.getProperty(k, ""));
        } catch (RuntimeException e) {
            return d;
        }
    }

    public static double doubleValue(Properties p, String k, double d) {
        try {
            return Double.parseDouble(p.getProperty(k, ""));
        } catch (RuntimeException e) {
            return d;
        }
    }

    public static boolean boolValue(Properties p, String k, boolean d) {
        String v = p.getProperty(k);
        return v == null ? d : Boolean.parseBoolean(v);
    }

    public static <E extends Enum<E>> E enumValue(Properties p, String k, Class<E> type, E d) {
        try {
            return Enum.valueOf(type, p.getProperty(k, ""));
        } catch (RuntimeException e) {
            return d;
        }
    }

    private static <E> boolean contains(E[] values, E value) {
        for (E v : values) {
            if (v == value) {
                return true;
            }
        }
        return false;
    }
}
