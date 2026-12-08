package dev.anti.build;

import dev.anti.AntiMod;
import dev.anti.materials.DefaultPalettes;
import dev.anti.materials.Palette;
import dev.anti.materials.PaletteJson;
import dev.anti.materials.PaletteParser;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * Палитры из папки config/anti/palettes/*.json. При первом запуске туда копируются палитры по умолчанию.
 * Встроенная палитра «default» всегда доступна и не переопределяется.
 */
public final class PaletteStore {
    private static final Map<String, Palette> PALETTES = new LinkedHashMap<>();
    private static List<String> messages = List.of();
    // UI зовёт all() на каждый пересчёт предпросмотра и саггест: снимок неизменяемый и пересобирается
    // только в конце reload(), копировать 223 палитры на каждый вызов не за чем.
    private static List<Palette> snapshot = List.of();

    private PaletteStore() {}

    public static Path directory() {
        return FabricLoader.getInstance().getConfigDir().resolve("anti").resolve("palettes");
    }

    public static synchronized void reload() {
        Map<String, Palette> loaded = new LinkedHashMap<>();
        Map<String, String> origin = new LinkedHashMap<>();
        List<String> notes = new ArrayList<>();
        Palette builtin = Palette.defaults();
        loaded.put(builtin.id(), builtin);
        origin.put(builtin.id(), "встроенная");

        Path dir = directory();
        try {
            Files.createDirectories(dir);
            String shipped = readShipped();
            Path shippedFile = dir.resolve("default_palettes.json");
            if (shipped == null) {
                notes.add("В моде нет файла палитр по умолчанию.");
            } else if (!Files.exists(shippedFile)) {
                // Раньше файл появлялся только в полностью пустой папке: свой палитрный json, созданный
                // до первого запуска (или удаление поставляемого файла), навсегда лишал палитр из мода.
                Files.writeString(shippedFile, shipped, StandardCharsets.UTF_8);
                notes.add("Восстановлен default_palettes.json из мода (версия " + DefaultPalettes.version(shipped) + ").");
            } else if (DefaultPalettes.shouldRefresh(Files.readString(shippedFile, StandardCharsets.UTF_8), shipped)) {
                Files.writeString(shippedFile, shipped, StandardCharsets.UTF_8);
                notes.add("default_palettes.json обновлён до версии " + DefaultPalettes.version(shipped)
                        + ". Свои палитры храните в других файлах.");
            }
            List<Path> files;
            try (Stream<Path> stream = Files.list(dir)) {
                // поставляемый файл читается первым, чтобы палитры игрока с тем же id заменяли встроенные
                files = stream.filter(p -> p.getFileName().toString().toLowerCase().endsWith(".json"))
                        .sorted(Comparator
                                .comparing((Path p) -> !p.getFileName().toString().equals("default_palettes.json"))
                                .thenComparing(p -> p.getFileName().toString()))
                        .toList();
            }
            for (Path file : files) {
                String name = file.getFileName().toString();
                PaletteParser.Result result = PaletteParser.parse(Files.readString(file, StandardCharsets.UTF_8), name);
                notes.addAll(result.messages());
                for (Palette p : result.palettes()) {
                    if (p.id().equals(builtin.id())) {
                        notes.add(name + ": id «default» зарезервирован, палитра пропущена.");
                        continue;
                    }
                    String previous = origin.put(p.id(), name);
                    if (previous != null) {
                        notes.add("Палитра «" + p.id() + "» из " + name + " заменила одноимённую из " + previous + ".");
                    }
                    loaded.put(p.id(), p);
                }
            }
        } catch (IOException e) {
            notes.add("Не удалось прочитать папку палитр " + dir + ": " + e.getMessage());
        }
        PALETTES.clear();
        PALETTES.putAll(loaded);
        snapshot = List.copyOf(loaded.values());
        messages = List.copyOf(notes);
        for (String note : notes) {
            AntiMod.LOGGER.warn("Палитры: {}", note);
        }
        AntiMod.LOGGER.info("Палитры загружены: {}", String.join(", ", PALETTES.keySet()));
    }

    private static String readShipped() throws IOException {
        try (InputStream in = PaletteStore.class.getResourceAsStream("/anti_palettes_default.json")) {
            return in == null ? null : new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    /** Сохраняет палитру в файл config/anti/palettes/<id>.json и перечитывает все палитры. */
    public static synchronized Path save(Palette palette) throws IOException {
        if (!Palette.PALETTE_ID.matcher(palette.id()).matches() || palette.id().equals(Palette.defaults().id())) {
            throw new IOException("Недопустимый id палитры: " + palette.id());
        }
        Path dir = directory();
        Files.createDirectories(dir);
        Path file = dir.resolve(palette.id() + ".json");
        Files.writeString(file, PaletteJson.toJson(palette), StandardCharsets.UTF_8);
        reload();
        return file;
    }

    public static synchronized Optional<Palette> get(String id) {
        if (PALETTES.isEmpty()) {
            reload();
        }
        return Optional.ofNullable(PALETTES.get(id));
    }

    public static synchronized List<Palette> all() {
        if (PALETTES.isEmpty()) {
            reload();
        }
        return snapshot;
    }

    public static synchronized List<String> messages() {
        return messages;
    }
}
