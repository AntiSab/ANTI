package dev.anti.menu;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Библиотека сохранений игрока: каждый набор параметров меню — отдельный файл {@code *.properties} в папке библиотеки
 * (в игре это {@code config/anti/presets}). Имя набора хранится внутри файла, поэтому оно может быть любым, а имя файла
 * из него получается безопасным для файловой системы. Файлы можно переносить и пересылать.
 */
public final class PresetStore {
    /** Ключ с именем набора в файле. */
    public static final String NAME_KEY = "presetName";
    public static final String SAVED_KEY = "presetSaved";
    public static final int MAX_NAME = 40;
    private static final String EXTENSION = ".properties";
    private static final String THUMBNAIL_EXTENSION = ".png";
    private static final Set<String> RESERVED = Set.of("con", "prn", "aux", "nul", "com1", "com2", "com3", "com4", "com5",
            "com6", "com7", "com8", "com9", "lpt1", "lpt2", "lpt3", "lpt4", "lpt5", "lpt6", "lpt7", "lpt8", "lpt9");

    /** Сохранение: имя, файл, параметры меню и время записи файла. */
    public record Preset(String name, String fileName, Properties values, long modified) {}

    private final Path directory;

    public PresetStore(Path directory) {
        this.directory = directory;
    }

    public Path directory() {
        return directory;
    }

    /** Имя набора для показа: пробелы по краям убраны, подряд идущие склеены, не длиннее {@link #MAX_NAME}. */
    public static String cleanName(String name) {
        String s = name == null ? "" : name.replaceAll("\\s+", " ").trim();
        s = s.codePoints().filter(c -> !Character.isISOControl(c)).collect(StringBuilder::new,
                StringBuilder::appendCodePoint, StringBuilder::append).toString();
        return s.length() > MAX_NAME ? s.substring(0, MAX_NAME).trim() : s;
    }

    /** Имя файла по имени набора: буквы и цифры (любой алфавит), пробел, «-», «_»; остальное становится «_». */
    public static String slug(String name) {
        StringBuilder b = new StringBuilder();
        for (int c : cleanName(name).codePoints().toArray()) {
            b.appendCodePoint(Character.isLetterOrDigit(c) || c == '-' || c == '_' ? c : '_');
        }
        String s = b.toString().replaceAll("_+", "_");
        s = s.replaceAll("^[_.]+|[_.]+$", "");
        if (s.isEmpty()) {
            s = "preset";
        }
        if (RESERVED.contains(s.toLowerCase(Locale.ROOT))) {
            s = s + "_";
        }
        return s.toLowerCase(Locale.ROOT);
    }

    /** Все сохранения по алфавиту; нечитаемые файлы пропускаются. */
    public List<Preset> list() {
        List<Preset> found = new ArrayList<>();
        if (!Files.isDirectory(directory)) {
            return found;
        }
        try (Stream<Path> files = Files.list(directory)) {
            files.filter(f -> f.getFileName().toString().endsWith(EXTENSION)).forEach(f -> read(f, found));
        } catch (IOException e) {
            System.err.println("[ANTI] Не удалось прочитать библиотеку сохранений " + directory + ": " + e.getMessage());
        }
        found.sort(Comparator.comparing((Preset p) -> p.name().toLowerCase(Locale.ROOT)).thenComparing(Preset::fileName));
        return found;
    }

    private void read(Path file, List<Preset> into) {
        Properties p = new Properties();
        try (InputStream in = Files.newInputStream(file)) {
            p.load(new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8));
            String fileName = file.getFileName().toString();
            String base = fileName.substring(0, fileName.length() - EXTENSION.length());
            String name = cleanName(p.getProperty(NAME_KEY, base));
            into.add(new Preset(name.isEmpty() ? base : name, fileName, p, Files.getLastModifiedTime(file).toMillis()));
        } catch (IOException | RuntimeException e) {
            // битый файл не мешает остальным
        }
    }

    public boolean exists(String name) {
        return Files.isRegularFile(directory.resolve(slug(name) + EXTENSION));
    }

    /** Записывает набор под именем; набор с тем же именем заменяется. */
    public Preset save(String name, Properties values) throws IOException {
        String clean = cleanName(name);
        if (clean.isEmpty()) {
            throw new IllegalArgumentException("empty name");
        }
        Properties out = new Properties();
        out.putAll(values);
        out.setProperty(NAME_KEY, clean);
        out.setProperty(SAVED_KEY, Instant.now().toString());
        Files.createDirectories(directory);
        Path target = directory.resolve(slug(clean) + EXTENSION);
        Path temp = directory.resolve(slug(clean) + EXTENSION + ".tmp");
        try (OutputStream o = Files.newOutputStream(temp)) {
            out.store(new java.io.OutputStreamWriter(o, java.nio.charset.StandardCharsets.UTF_8), "ANTI saved parameters");
        }
        Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
        return new Preset(clean, target.getFileName().toString(), out, Files.getLastModifiedTime(target).toMillis());
    }

    public boolean delete(Preset preset) {
        try {
            Files.deleteIfExists(thumbnailPath(preset));
            return Files.deleteIfExists(directory.resolve(preset.fileName()));
        } catch (IOException e) {
            return false;
        }
    }

    /** Превью дома: квадратик ARGB-пикселей {@code width×height}. */
    public record Thumbnail(int width, int height, int[] argb) {}

    private Path thumbnailPath(Preset preset) {
        String file = preset.fileName();
        return directory.resolve(file.substring(0, file.length() - EXTENSION.length()) + THUMBNAIL_EXTENSION);
    }

    /** Кладёт рядом с сохранением картинку-превью (PNG); сохранение без картинки в библиотеке показывается пустой плиткой. */
    public void saveThumbnail(Preset preset, Thumbnail thumbnail) throws IOException {
        java.awt.image.BufferedImage image = new java.awt.image.BufferedImage(thumbnail.width(), thumbnail.height(),
                java.awt.image.BufferedImage.TYPE_INT_ARGB);
        image.setRGB(0, 0, thumbnail.width(), thumbnail.height(), thumbnail.argb(), 0, thumbnail.width());
        Files.createDirectories(directory);
        Path target = thumbnailPath(preset);
        Path temp = target.resolveSibling(target.getFileName() + ".tmp");
        try (OutputStream o = Files.newOutputStream(temp)) {
            javax.imageio.ImageIO.write(image, "png", o);
        }
        Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
    }

    /** Превью сохранения или {@code null}, если картинки нет или она не читается. */
    public Thumbnail loadThumbnail(Preset preset) {
        Path file = thumbnailPath(preset);
        if (!Files.isRegularFile(file)) {
            return null;
        }
        try (InputStream in = Files.newInputStream(file)) {
            java.awt.image.BufferedImage image = javax.imageio.ImageIO.read(in);
            if (image == null) {
                return null;
            }
            int w = image.getWidth();
            int h = image.getHeight();
            return new Thumbnail(w, h, image.getRGB(0, 0, w, h, null, 0, w));
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /**
     * Меняет имя набора. Если набор с новым именем уже есть, бросает {@link IllegalStateException}: чужое сохранение
     * молча не затирается.
     */
    public Preset rename(Preset preset, String newName) throws IOException {
        String clean = cleanName(newName);
        if (clean.isEmpty()) {
            throw new IllegalArgumentException("empty name");
        }
        String targetFile = slug(clean) + EXTENSION;
        if (!targetFile.equals(preset.fileName()) && Files.exists(directory.resolve(targetFile))) {
            throw new IllegalStateException("exists");
        }
        Preset saved = save(clean, preset.values());
        if (!saved.fileName().equals(preset.fileName())) {
            Thumbnail picture = loadThumbnail(preset);
            if (picture != null) {
                saveThumbnail(saved, picture);
            }
            delete(preset);
        }
        return saved;
    }
}
