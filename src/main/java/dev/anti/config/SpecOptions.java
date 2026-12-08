package dev.anti.config;

import dev.anti.materials.Palette;
import dev.anti.materials.SectionPalettes;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * Разбор текстовых опций вида «balconies=checker ac=high decor=frames» поверх параметров здания.
 * Временная замена интерфейсу редактора: команда /anti build принимает такие опции после seed.
 */
public final class SpecOptions {

    // String.split("\s+") компилирует регулярку на каждый вызов — одной статической достаточно
    private static final Pattern WS = Pattern.compile("\\s+");

    public record Result(BuildingSpec spec, List<String> errors) {
        public boolean ok() {
            return errors.isEmpty();
        }
    }

    @FunctionalInterface
    private interface Setter {
        void apply(BuildingSpec.Builder b, String value) throws IllegalArgumentException;
    }

    private static final Map<String, Setter> SETTERS = new HashMap<>();
    private static final Map<String, List<String>> CHOICES = new HashMap<>();

    /** Отсортированные ключи опций, уже с «seed» — единый источник подсказок Brigadier без пересборки на каждый символ ввода. */
    static final String[] SORTED_KEYS;
    private static final List<String> KEYS;
    private static final String KEYS_HINT;

    /** Значения enum по имени UPPER_SNAKE: поиск по карте вместо линейного перебора констант на каждую опцию. */
    private static final Map<Class<?>, Map<String, Enum<?>>> ENUM_NAMES = new ConcurrentHashMap<>();
    private static final Map<Class<?>, String> ENUM_HINTS = new ConcurrentHashMap<>();

    static {
        SETTERS.put("balconies", (b, v) -> b.balconies(parse(BalconyPattern.class, v)));
        SETTERS.put("balconydepth", (b, v) -> b.balconyDepth(number(v)));
        SETTERS.put("balconychance", (b, v) -> b.balconyChance(number(v)));
        SETTERS.put("ac", (b, v) -> b.acDensity(parse(ElementDensity.class, v)));
        SETTERS.put("decor", (b, v) -> b.decor(parse(DecorStyle.class, v)));
        SETTERS.put("facade", (b, v) -> b.facadeMode(parse(FacadeMode.class, v)));
        SETTERS.put("roof", (b, v) -> b.roofShape(parse(RoofShape.class, v)));
        SETTERS.put("overhang", (b, v) -> b.roofOverhang(number(v)));
        SETTERS.put("pitch", (b, v) -> b.roofPitch(parse(RoofPitch.class, v)));
        SETTERS.put("variability", (b, v) -> b.variability(parse(Variability.class, v)));
        SETTERS.put("buildingstyle", (b, v) -> b.buildingStyle(parse(BuildingStyle.class, v)));
        SETTERS.put("housestyle", (b, v) -> b.houseStyle(parse(HouseStyle.class, v)));
        SETTERS.put("inset", (b, v) -> b.inset(number(v)));
        SETTERS.put("shape", (b, v) -> b.shape(parse(FootprintShape.class, v)));
        SETTERS.put("endwall", (b, v) -> b.endWall(parse(EndWall.class, v)));
        SETTERS.put("glass", (b, v) -> b.windowGlass(parse(WindowGlass.class, v)));
        SETTERS.put("lighting", (b, v) -> b.lighting(flag(v)));
        SETTERS.put("built", (b, v) -> b.built(number(v)));
        SETTERS.put("complex", (b, v) -> b.complexKind(parse(ComplexKind.class, v)));
        SETTERS.put("layout", (b, v) -> b.layout(v));
        SETTERS.put("lanes", (b, v) -> b.infra(b.infra().withLanes(number(v))));
        SETTERS.put("walkleft", (b, v) -> b.infra(b.infra().withWalkLeft(number(v))));
        SETTERS.put("walkright", (b, v) -> b.infra(b.infra().withWalkRight(number(v))));
        SETTERS.put("paving", (b, v) -> b.infra(b.infra().withPaving(number(v))));
        SETTERS.put("center", (b, v) -> b.infra(b.infra().withCenter(parse(InfraOptions.Center.class, v))));
        SETTERS.put("fence", (b, v) -> b.infra(b.infra().withFence(parse(InfraOptions.Fence.class, v))));
        SETTERS.put("lamps", (b, v) -> b.infra(b.infra().withLamps(flag(v))));
        SETTERS.put("lamp", (b, v) -> b.infra(b.infra().withLamp(number(v))));
        SETTERS.put("end", (b, v) -> b.infra(b.infra().withEnd(parse(InfraOptions.End.class, v))));
        SETTERS.put("lights", (b, v) -> b.infra(b.infra().withLights(flag(v))));
        SETTERS.put("light", (b, v) -> b.infra(b.infra().withLight(number(v))));
        SETTERS.put("signs", (b, v) -> b.infra(b.infra().withSigns(flag(v))));
        SETTERS.put("sign", (b, v) -> b.infra(b.infra().withSign(number(v))));
        SETTERS.put("oneway", (b, v) -> b.infra(b.infra().withOneWay(flag(v))));
        SETTERS.put("arrows", (b, v) -> b.infra(b.infra().withArrows(flag(v))));
        SETTERS.put("bus", (b, v) -> b.infra(b.infra().withBus(flag(v))));
        SETTERS.put("drains", (b, v) -> b.infra(b.infra().withDrains(flag(v))));
        SETTERS.put("crosswalks", (b, v) -> b.infra(b.infra().withCrosswalks(flag(v))));
        SETTERS.put("laneline", (b, v) -> b.infra(b.infra().withLaneLine(parse(InfraOptions.LaneLine.class, v))));
        SETTERS.put("stop", (b, v) -> b.infra(b.infra().withStop(number(v))));
        SETTERS.put("traffic", (b, v) -> b.infra(b.infra().withTraffic(flag(v))));
        SETTERS.put("busboth", (b, v) -> b.infra(b.infra().withBusBoth(flag(v))));
        SETTERS.put("stopmat", (b, v) -> b.infra(b.infra().withStopMaterial(number(v))));
        SETTERS.put("lampgap", (b, v) -> b.infra(b.infra().withLampGap(number(v))));
        SETTERS.put("junction", (b, v) -> b.infra(b.infra().withStandalone(flag(v))));
        SETTERS.put("transport", (b, v) -> b.transport(b.transport().withKind(parse(dev.anti.transport.TransportKind.class, v))));
        SETTERS.put("vehicle", (b, v) -> b.transport(b.transport().withVehicle(v.toLowerCase(Locale.ROOT))));
        SETTERS.put("wagons", (b, v) -> b.transport(b.transport().withWagons(number(v))));
        SETTERS.put("cabs", (b, v) -> b.transport(b.transport().withCabs(number(v))));
        SETTERS.put("wagonmix", (b, v) -> b.transport(b.transport().withMix(flag(v))));
        SETTERS.put("tone", (b, v) -> b.transport(b.transport().withTone(parse(dev.anti.transport.VehicleScheme.Tone.class, v))));
        SETTERS.put("dye", (b, v) -> {
            String dye = v.toLowerCase(Locale.ROOT);
            if (!dye.equals("none") && !dev.anti.transport.VehicleScheme.DYES.contains(dye)) {
                throw new IllegalArgumentException("неизвестный цвет «" + v + "», допустимо: none, " + String.join(", ", dev.anti.transport.VehicleScheme.DYES));
            }
            b.transport(b.transport().withDye(dye.equals("none") ? "" : dye));
        });
        SETTERS.put("terrain", (b, v) -> b.terrain(parse(Terrain.class, v)));
        SETTERS.put("ramp", (b, v) -> b.ramp(Integer.parseInt(v.trim())));
        SETTERS.put("sculpt", (b, v) -> {
            Sculpt.parse(v);
            b.sculpt(v);
        });
        SETTERS.put("wall", (b, v) -> b.wallThickness(number(v)));
        SETTERS.put("cornerstyle", (b, v) -> b.cornerStyle(parse(CornerStyle.class, v)));
        SETTERS.put("cornerradius", (b, v) -> b.cornerRadius(number(v)));
        SETTERS.put("corners", (b, v) -> b.cornerMask(number(v)));
        SETTERS.put("floorheight", (b, v) -> b.floorHeight(number(v)));
        SETTERS.put("foundation", (b, v) -> b.foundationDepth(number(v)));
        SETTERS.put("interior", (b, v) -> b.interiorMode(parse(InteriorMode.class, v)));
        SETTERS.put("palette", (b, v) -> {
            // несколько палитр через запятую — по одной на секцию (подъезд) таунхауса
            java.util.List<String> ids = SectionPalettes.parse(v);
            if (ids.isEmpty() || ids.size() > 12) {
                throw new IllegalArgumentException("нужно от 1 до 12 палитр через запятую");
            }
            for (String id : ids) {
                if (!Palette.PALETTE_ID.matcher(id).matches()) {
                    throw new IllegalArgumentException("id палитры — строчные латинские буквы, цифры, «_» и «-»");
                }
            }
            b.paletteId(SectionPalettes.join(ids));
        });
    }

    static {
        CHOICES.put("balconies", names(BalconyPattern.class));
        CHOICES.put("ac", names(ElementDensity.class));
        CHOICES.put("decor", names(DecorStyle.class));
        CHOICES.put("facade", names(FacadeMode.class));
        CHOICES.put("roof", names(RoofShape.class));
        CHOICES.put("variability", names(Variability.class));
        CHOICES.put("buildingstyle", names(BuildingStyle.class));
        CHOICES.put("housestyle", names(HouseStyle.class));
        CHOICES.put("shape", names(FootprintShape.class));
        CHOICES.put("endwall", names(EndWall.class));
        CHOICES.put("glass", names(WindowGlass.class));
        CHOICES.put("complex", names(ComplexKind.class));
        CHOICES.put("center", names(InfraOptions.Center.class));
        CHOICES.put("fence", names(InfraOptions.Fence.class));
        CHOICES.put("lamps", List.of("true", "false"));
        CHOICES.put("end", names(InfraOptions.End.class));
        CHOICES.put("laneline", names(InfraOptions.LaneLine.class));
        CHOICES.put("lights", List.of("true", "false"));
        CHOICES.put("signs", List.of("true", "false"));
        for (String key : new String[] {"oneway", "arrows", "bus", "drains", "crosswalks", "junction", "busboth", "traffic"}) {
            CHOICES.put(key, List.of("true", "false"));
        }
        CHOICES.put("transport", names(dev.anti.transport.TransportKind.class));
        CHOICES.put("tone", names(dev.anti.transport.VehicleScheme.Tone.class));
        CHOICES.put("terrain", names(Terrain.class));
        CHOICES.put("interior", names(InteriorMode.class));
        CHOICES.put("lighting", List.of("on", "off"));
    }

    static {
        String[] keys = SETTERS.keySet().toArray(new String[0]);
        Arrays.sort(keys);
        KEYS = List.of(keys);
        KEYS_HINT = String.join(", ", keys);
        String[] withSeed = Arrays.copyOf(keys, keys.length + 1);
        withSeed[keys.length] = "seed";
        Arrays.sort(withSeed);
        SORTED_KEYS = withSeed;
    }

    private SpecOptions() {}

    private static <E extends Enum<E>> List<String> names(Class<E> type) {
        List<String> names = new ArrayList<>();
        for (E constant : type.getEnumConstants()) {
            names.add(constant.name().toLowerCase(Locale.ROOT));
        }
        return List.copyOf(names);
    }

    /** Допустимые значения ключа для подсказок (пусто для чисел и палитр). */
    public static List<String> choices(String key) {
        return CHOICES.getOrDefault(key.toLowerCase(Locale.ROOT), List.of());
    }

    public static List<String> keys() {
        return KEYS;
    }

    private static int number(String v) {
        try {
            return Integer.parseInt(v);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("ожидалось целое число, получено «" + v + "»");
        }
    }

    private static boolean flag(String v) {
        return switch (v.trim().toLowerCase(Locale.ROOT)) {
            case "true", "yes", "on", "1" -> true;
            case "false", "no", "off", "0" -> false;
            default -> throw new IllegalArgumentException("ожидалось true или false, получено «" + v + "»");
        };
    }

    private static <E extends Enum<E>> E parse(Class<E> type, String v) {
        String norm = v.trim().toUpperCase(Locale.ROOT).replace('-', '_');
        E found = type.cast(ENUM_NAMES.computeIfAbsent(type, SpecOptions::enumIndex).get(norm));
        if (found != null) {
            return found;
        }
        throw new IllegalArgumentException("неизвестное значение «" + v + "», допустимо: "
                + ENUM_HINTS.computeIfAbsent(type, SpecOptions::enumHint));
    }

    private static Map<String, Enum<?>> enumIndex(Class<?> type) {
        Map<String, Enum<?>> index = new HashMap<>();
        for (Object constant : type.getEnumConstants()) {
            Enum<?> e = (Enum<?>) constant;
            index.put(e.name(), e);
        }
        return index;
    }

    /** Список допустимых значений для текста ошибки: нижний регистр, порядок объявления — как раньше. */
    private static String enumHint(Class<?> type) {
        StringBuilder sb = new StringBuilder();
        for (Object constant : type.getEnumConstants()) {
            if (!sb.isEmpty()) {
                sb.append(", ");
            }
            sb.append(((Enum<?>) constant).name().toLowerCase(Locale.ROOT));
        }
        return sb.toString();
    }

    public static Result apply(BuildingSpec base, String text) {
        if (text == null || text.isBlank()) {
            return new Result(base, List.of());
        }
        return apply(base, List.of(WS.split(text.trim())));
    }

    /** Тот же разбор, но для уже разбитых токенов — чтобы не склеивать и не резать хвост команды вторично. */
    public static Result apply(BuildingSpec base, List<String> tokens) {
        if (tokens.isEmpty()) {
            return new Result(base, List.of());
        }
        BuildingSpec.Builder builder = base.toBuilder();
        List<String> errors = new ArrayList<>();
        for (String token : tokens) {
            int eq = token.indexOf('=');
            if (eq <= 0 || eq == token.length() - 1) {
                errors.add("Опция «" + token + "» должна иметь вид ключ=значение.");
                continue;
            }
            String key = token.substring(0, eq).toLowerCase(Locale.ROOT);
            String value = token.substring(eq + 1);
            Setter setter = SETTERS.get(key);
            if (setter == null) {
                errors.add("Неизвестная опция «" + key + "». Доступно: " + KEYS_HINT + ".");
                continue;
            }
            try {
                setter.apply(builder, value);
            } catch (IllegalArgumentException e) {
                errors.add("Опция " + key + ": " + e.getMessage() + ".");
            }
        }
        return new Result(builder.build(), List.copyOf(errors));
    }
}
