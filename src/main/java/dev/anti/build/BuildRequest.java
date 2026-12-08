package dev.anti.build;

import dev.anti.architecture.BuildingStrategy;
import dev.anti.architecture.Strategies;
import dev.anti.config.BuildArgs;
import dev.anti.config.BuildingSpec;
import dev.anti.config.BuildingType;
import dev.anti.config.SpecOptions;
import dev.anti.config.SpecValidator;
import dev.anti.config.ValidationResult;
import dev.anti.core.BuildingPlan;
import dev.anti.core.SeedCode;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Команда постройки в виде данных: «anti build тип ширина глубина этажи [seed=…] [ключ=значение …]». Реестр домов хранит
 * её для каждого дома, редактор F8 меняет в ней размеры и по ней перестраивает дом тем же генератором, с той же палитрой,
 * seed и опциями. Место (at=), замена (replace=) и номер квартала (group=) в rest не входят.
 */
public record BuildRequest(String typeName, BuildingType type, int width, int depth, int floors, String rest) {
    public static final Map<String, BuildingType> TYPES = Map.of(
            "house", BuildingType.PRIVATE_HOUSE,
            "panel", BuildingType.PANEL_BLOCK,
            "tower", BuildingType.MODERN_TOWER,
            "complex", BuildingType.COMPLEX,
            "infra", BuildingType.INFRASTRUCTURE,
            "transport", BuildingType.TRANSPORT);

    /** Параметры, план и итог проверки; plan == null — с такими параметрами дом не строится. */
    public record Planned(BuildingSpec spec, ValidationResult validation, BuildingPlan plan) {}

    /** Разделитель токенов команды: одна скомпилированная регулярная строка вместо split("\\s+") на каждый разбор. */
    private static final Pattern WS = Pattern.compile("\\s+");
    private static final String[] NO_TOKENS = new String[0];

    /** Разбор команды (с «anti build» в начале или без); at=, replace= и group= отбрасываются. */
    public static Optional<BuildRequest> parse(String command) {
        String[] t = WS.split(command.trim());
        int i = 0;
        if (t.length > 0 && t[0].equals("anti")) {
            i++;
        }
        if (t.length > i && t[i].equals("build")) {
            i++;
        }
        if (t.length < i + 4) {
            return Optional.empty();
        }
        BuildingType type = TYPES.get(t[i].toLowerCase(Locale.ROOT));
        if (type == null) {
            return Optional.empty();
        }
        try {
            int w = Integer.parseInt(t[i + 1]);
            int d = Integer.parseInt(t[i + 2]);
            int f = Integer.parseInt(t[i + 3]);
            List<String> rest = new ArrayList<>();
            for (int k = i + 4; k < t.length; k++) {
                String key = key(t[k]);
                if (!key.equals("at") && !key.equals("replace") && !key.equals("group")) {
                    rest.add(t[k]);
                }
            }
            return Optional.of(new BuildRequest(t[i].toLowerCase(Locale.ROOT), type, w, d, f, String.join(" ", rest)));
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }

    private static String key(String token) {
        int eq = token.indexOf('=');
        return eq < 0 ? "" : token.substring(0, eq).toLowerCase(Locale.ROOT);
    }

    public String text() {
        return "anti build " + typeName + " " + width + " " + depth + " " + floors + (rest.isEmpty() ? "" : " " + rest);
    }

    public BuildRequest withSize(int w, int d, int f) {
        return new BuildRequest(typeName, type, w, d, f, rest);
    }

    /** Опция ключ=значение: заменяется, если уже есть, иначе дописывается. */
    public BuildRequest withOption(String key, String value) {
        List<String> out = new ArrayList<>();
        boolean replaced = false;
        for (String token : rest.isEmpty() ? NO_TOKENS : WS.split(rest)) {
            if (key(token).equals(key)) {
                out.add(key + "=" + value);
                replaced = true;
            } else {
                out.add(token);
            }
        }
        if (!replaced) {
            out.add(key + "=" + value);
        }
        return new BuildRequest(typeName, type, width, depth, floors, String.join(" ", out));
    }

    public BuildRequest withoutOption(String key) {
        List<String> out = new ArrayList<>();
        for (String token : rest.isEmpty() ? NO_TOKENS : WS.split(rest)) {
            if (!key(token).equals(key)) {
                out.add(token);
            }
        }
        return new BuildRequest(typeName, type, width, depth, floors, String.join(" ", out));
    }

    /** Та же постройка другого вида размеров: глубина (у дороги — длина) и тип не меняются. */
    public BuildRequest withDepth(int d) {
        return new BuildRequest(typeName, type, width, d, floors, rest);
    }

    public boolean hasOption(String key) {
        for (String token : rest.isEmpty() ? NO_TOKENS : WS.split(rest)) {
            if (key(token).equals(key)) {
                return true;
            }
        }
        return false;
    }

    /** Параметры дома по команде; seed в команде должен быть задан (в реестре он всегда записан). */
    public Optional<BuildingSpec> spec() {
        BuildArgs args = BuildArgs.parse(rest);
        if (!args.errors().isEmpty() || args.randomSeed()) {
            return Optional.empty();
        }
        Optional<Integer> seed = SeedCode.parse(args.seedText());
        if (seed.isEmpty()) {
            return Optional.empty();
        }
        BuildingSpec base = BuildingSpec.defaultsFor(type).toBuilder().width(width).depth(depth).floors(floors).seed(seed.get()).build();
        SpecOptions.Result r = SpecOptions.apply(base, args.options());
        return r.ok() ? Optional.of(r.spec()) : Optional.empty();
    }

    /** Проверка и план, как при постройке; availableHeight — сколько блоков есть над землёй. */
    public Optional<Planned> plan(int availableHeight) {
        Optional<BuildingSpec> requested = spec();
        Optional<BuildingStrategy> strategy = Strategies.forType(type);
        if (requested.isEmpty() || strategy.isEmpty()) {
            return Optional.empty();
        }
        ValidationResult v = SpecValidator.validate(requested.get(), availableHeight);
        if (v.hasErrors()) {
            return Optional.of(new Planned(v.spec(), v, null));
        }
        return Optional.of(new Planned(v.spec(), v, strategy.get().plan(v.spec())));
    }
}
