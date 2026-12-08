package dev.anti.build;

import dev.anti.AntiMod;
import dev.anti.config.BuildingType;
import dev.anti.core.Pos;
import dev.anti.materials.Json;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Реестр построенных модом домов: по какой команде, где и как повёрнут, рамка в мире. Хранится в папке мира
 * (anti_houses.json), поэтому редактор F8 перестраивает генератором и дома прошлых сессий. Дом попадает сюда, когда
 * постройка закончена, и уходит при её отмене; замена дома (replace=) убирает старую запись и добавляет новую.
 */
public final class BuiltHouses {
    /** Дом: id в реестре, измерение, команда (BuildRequest#text), место (Placement#text) и рамка всех блоков. */
    public record Entry(int id, String dimension, String command, String at, Pos min, Pos max) {
        public Entry withId(int next) {
            return new Entry(next, dimension, command, at, min, max);
        }

        public Entry withCommand(String next) {
            return new Entry(id, dimension, next, at, min, max);
        }

        public boolean contains(Pos p) {
            return p.x() >= min.x() && p.x() <= max.x() && p.y() >= min.y() && p.y() <= max.y()
                    && p.z() >= min.z() && p.z() <= max.z();
        }

        long volume() {
            return (long) (max.x() - min.x() + 1) * (max.y() - min.y() + 1) * (max.z() - min.z() + 1);
        }
    }

    /**
     * Запись реестра с предвычисленными данными: поиск по клетке идёт на каждую операцию постановки, поэтому рамка
     * разложена в числа, а объём и признак «жилой дом» (тот же предикат, что был в {@link #neighbours} и считался
     * там на каждую запись) считаются один раз при загрузке.
     */
    private static final class Row {
        final Entry entry;
        final int id;
        final int x0, y0, z0, x1, y1, z1;
        final long volume;
        final boolean house;

        Row(Entry e) {
            entry = e;
            id = e.id();
            x0 = e.min().x();
            y0 = e.min().y();
            z0 = e.min().z();
            x1 = e.max().x();
            y1 = e.max().y();
            z1 = e.max().z();
            volume = e.volume();
            house = residential(e.command());
        }

        /** Клетка внутри рамки (та же граница включительно, что у Entry#contains). */
        boolean holds(int x, int y, int z) {
            return x >= x0 && x <= x1 && y >= y0 && y <= y1 && z >= z0 && z <= z1;
        }

        /** Рамка накрывает постройку [min..max] по X/Z — значит это её благоустройство участка. */
        boolean covers(int minX, int minZ, int maxX, int maxZ) {
            return x0 <= minX && z0 <= minZ && x1 >= maxX && z1 >= maxZ;
        }
    }

    /** Жилой дом или комплекс (кроме благоустройства участка и въезда): их рамки считаются соседями. */
    private static boolean residential(String command) {
        return BuildRequest.parse(command)
                .map(r -> r.type() != BuildingType.INFRASTRUCTURE && !r.hasOption("complex")
                        || r.hasOption("complex") && !r.rest().contains("complex=yard")
                        && !r.rest().contains("complex=driveway"))
                .orElse(false);
    }

    private static final Map<Integer, Row> HOUSES = new LinkedHashMap<>();
    /** Записи по измерениям: горячий цикл не должен сравнивать строку измерения на каждую клетку. */
    private static final Map<String, List<Row>> BY_DIMENSION = new HashMap<>();
    /**
     * Чанковые корзины записей измерения (чанк → записи, чья рамка его накрывает): {@link #foreign},
     * {@link #hosting} и {@link #at} спрашивают одну клетку на каждую операцию постановки и сноса,
     * и обход всех домов измерения на каждую клетку давал десятки тысяч сравнений на здание.
     */
    private static final Map<String, Map<Long, List<Row>>> BY_CHUNK = new HashMap<>();
    private static final List<Row> NO_ROWS = List.of();
    private static Path file;
    private static int nextId = 1;
    /** Реестр пишется на диск раз в столько тиков: квартал — это десятки add/remove подряд, файл целиком каждый раз. */
    private static final int SAVE_TICKS = 100;
    private static boolean dirty;
    private static int ticksSinceSave;

    private BuiltHouses() {}

    /** Мир открыт: реестр читается из его папки. */
    public static void load(Path worldDir) {
        flush(); // накопленное до перезагрузки должно уйти на диск раньше, чем мы начнём читать файл
        HOUSES.clear();
        BY_DIMENSION.clear();
        BY_CHUNK.clear();
        nextId = 1;
        dirty = false;
        ticksSinceSave = 0;
        file = worldDir.resolve("anti_houses.json");
        if (!Files.exists(file)) {
            return;
        }
        try {
            for (Entry e : parse(Files.readString(file, StandardCharsets.UTF_8))) {
                put(new Row(e));
                nextId = Math.max(nextId, e.id() + 1);
            }
        } catch (IOException | RuntimeException e) {
            AntiMod.LOGGER.error("Не удалось прочитать реестр домов {}", file, e);
        }
    }

    /** Мир закрыт: реестр больше не пишется в его папку. */
    public static void unload() {
        flush();
        HOUSES.clear();
        BY_DIMENSION.clear();
        BY_CHUNK.clear();
        file = null;
    }

    /** Добавляет дом; без id (≤ 0) он получает новый. */
    public static Entry add(Entry e) {
        Entry stored = e.id() > 0 ? e : e.withId(nextId);
        nextId = Math.max(nextId, stored.id() + 1);
        put(new Row(stored));
        dirty = true;
        return stored;
    }

    public static void remove(int id) {
        Row removed = HOUSES.remove(id);
        if (removed == null) {
            return;
        }
        unindex(removed);
        List<Row> rows = BY_DIMENSION.get(removed.entry.dimension());
        if (rows != null) {
            rows.remove(removed);
            if (rows.isEmpty()) {
                BY_DIMENSION.remove(removed.entry.dimension());
            }
        }
        dirty = true;
    }

    public static Optional<Entry> get(int id) {
        Row row = HOUSES.get(id);
        return row == null ? Optional.empty() : Optional.of(row.entry);
    }

    /**
     * Клетка чужая для постройки с рамкой [min..max] (не её id): лежит в рамке другой постройки реестра, которая саму
     * постройку не охватывает. Так перекрёсток при сносе и перестройке не трогает углы соседних участков (их благоустройство
     * и угловые дома), а дом внутри благоустройства своего участка трогать свои клетки может.
     */
    public static boolean foreign(String dimension, int selfId, Pos min, Pos max, Pos p) {
        int x = p.x(), y = p.y(), z = p.z();
        int minX = min.x(), minZ = min.z(), maxX = max.x(), maxZ = max.z();
        for (Row r : rowsAt(dimension, x, z)) {
            if (r.id != selfId && r.holds(x, y, z) && !r.covers(minX, minZ, maxX, maxZ)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Рамки домов реестра (жилые дома и комплексы, кроме благоустройства и въездов; дороги — нет) в измерении, которые не
     * охватывают постройку [min..max]: их блоки постройка не трогает, так дома квартала не сносят друг друга.
     */
    public static List<Entry> neighbours(String dimension, int selfId, Pos min, Pos max) {
        List<Entry> out = new ArrayList<>();
        int minX = min.x(), minZ = min.z(), maxX = max.x(), maxZ = max.z();
        for (Row r : rows(dimension)) {
            if (r.id != selfId && r.house && !r.covers(minX, minZ, maxX, maxZ)) {
                out.add(r.entry);
            }
        }
        return out;
    }

    /** Клетка лежит в другой постройке реестра, которая охватывает постройку [min..max] (её благоустройство участка). */
    public static boolean hosting(String dimension, int selfId, Pos min, Pos max, Pos p) {
        int x = p.x(), y = p.y(), z = p.z();
        int minX = min.x(), minZ = min.z(), maxX = max.x(), maxZ = max.z();
        for (Row r : rowsAt(dimension, x, z)) {
            if (r.id != selfId && r.holds(x, y, z) && r.covers(minX, minZ, maxX, maxZ)) {
                return true;
            }
        }
        return false;
    }

    /** Дом, в рамку которого попадает клетка; из вложенных — самый маленький. */
    public static Optional<Entry> at(String dimension, Pos p) {
        Row best = null;
        int x = p.x(), y = p.y(), z = p.z();
        for (Row r : rowsAt(dimension, x, z)) {
            if (r.holds(x, y, z) && (best == null || r.volume < best.volume)) {
                best = r;
            }
        }
        return best == null ? Optional.empty() : Optional.of(best.entry);
    }

    /**
     * Ставит запись в общий порядок и в список измерения: списки обходятся на каждую клетку, поэтому идут
     * в том же порядке, что и реестр (из вложенных {@link #at} выбирается первый наименьший).
     */
    private static void put(Row row) {
        Row replaced = HOUSES.put(row.id, row);
        if (replaced != null) {
            List<Row> rows = BY_DIMENSION.get(replaced.entry.dimension());
            if (rows != null) {
                rows.remove(replaced);
            }
            unindex(replaced);
        }
        BY_DIMENSION.computeIfAbsent(row.entry.dimension(), k -> new ArrayList<>()).add(row);
        index(row);
    }

    private static List<Row> rows(String dimension) {
        List<Row> rows = BY_DIMENSION.get(dimension);
        return rows == null ? NO_ROWS : rows;
    }

    /** Записи чанка, в котором стоит клетка: в него попадают все рамки, способные её накрыть. */
    private static List<Row> rowsAt(String dimension, int x, int z) {
        Map<Long, List<Row>> chunks = BY_CHUNK.get(dimension);
        if (chunks == null) {
            return NO_ROWS;
        }
        List<Row> rows = chunks.get(chunkKey(x >> 4, z >> 4));
        return rows == null ? NO_ROWS : rows;
    }

    /** Ключ чанка: те же столбцы 16×16, что у мира, но без зависимости от Minecraft (реестр тестуем без него). */
    private static long chunkKey(int chunkX, int chunkZ) {
        return ((long) chunkX << 32) ^ (chunkZ & 0xFFFFFFFFL);
    }

    /** Раскладывает рамку по чанковым корзинам; порядок внутри корзины — порядок реестра. */
    private static void index(Row row) {
        Map<Long, List<Row>> chunks = BY_CHUNK.computeIfAbsent(row.entry.dimension(), k -> new HashMap<>());
        for (int cx = row.x0 >> 4; cx <= row.x1 >> 4; cx++) {
            for (int cz = row.z0 >> 4; cz <= row.z1 >> 4; cz++) {
                chunks.computeIfAbsent(chunkKey(cx, cz), k -> new ArrayList<>()).add(row);
            }
        }
    }

    /** Снимает запись с корзин; пустые корзины вычищаются, иначе реестра квартала хватит, чтобы разрастись. */
    private static void unindex(Row row) {
        Map<Long, List<Row>> chunks = BY_CHUNK.get(row.entry.dimension());
        if (chunks == null) {
            return;
        }
        for (int cx = row.x0 >> 4; cx <= row.x1 >> 4; cx++) {
            for (int cz = row.z0 >> 4; cz <= row.z1 >> 4; cz++) {
                long key = chunkKey(cx, cz);
                List<Row> bucket = chunks.get(key);
                if (bucket != null) {
                    bucket.remove(row);
                    if (bucket.isEmpty()) {
                        chunks.remove(key);
                    }
                }
            }
        }
        if (chunks.isEmpty()) {
            BY_CHUNK.remove(row.entry.dimension());
        }
    }

    /** Тик сервера: файл реестра перетекстовывается пачкой раз в SAVE_TICKS тиков, а не на каждый add/remove. */
    static void tickSave() {
        if (dirty && ++ticksSinceSave >= SAVE_TICKS) {
            flush();
        }
    }

    /** Явный сброс: нужен там, где файл читают заново или мир закрывают. */
    static void flush() {
        if (!dirty) {
            return;
        }
        dirty = false;
        ticksSinceSave = 0;
        save();
    }

    private static void save() {
        if (file == null) {
            return;
        }
        List<Entry> entries = new ArrayList<>(HOUSES.size());
        for (Row r : HOUSES.values()) {
            entries.add(r.entry);
        }
        try {
            Files.writeString(file, format(entries), StandardCharsets.UTF_8);
        } catch (IOException e) {
            AntiMod.LOGGER.error("Не удалось сохранить реестр домов {}", file, e);
        }
    }

    static String format(Iterable<Entry> entries) {
        StringBuilder sb = new StringBuilder("{\n  \"houses\": [");
        boolean first = true;
        for (Entry e : entries) {
            sb.append(first ? "\n" : ",\n").append("    {\"id\": ").append(e.id())
                    .append(", \"dimension\": ").append(Json.quote(e.dimension()))
                    .append(", \"command\": ").append(Json.quote(e.command()))
                    .append(", \"at\": ").append(Json.quote(e.at()))
                    .append(", \"min\": [").append(e.min().x()).append(", ").append(e.min().y()).append(", ").append(e.min().z()).append(']')
                    .append(", \"max\": [").append(e.max().x()).append(", ").append(e.max().y()).append(", ").append(e.max().z()).append("]}");
            first = false;
        }
        return sb.append(first ? "]\n}\n" : "\n  ]\n}\n").toString();
    }

    static List<Entry> parse(String text) {
        List<Entry> out = new ArrayList<>();
        if (!(Json.parse(text) instanceof Map<?, ?> root) || !(root.get("houses") instanceof List<?> list)) {
            return out;
        }
        for (Object o : list) {
            if (o instanceof Map<?, ?> m && m.get("id") instanceof Double id && m.get("command") instanceof String command
                    && m.get("at") instanceof String at && m.get("dimension") instanceof String dim
                    && m.get("min") instanceof List<?> min && m.get("max") instanceof List<?> max) {
                out.add(new Entry(id.intValue(), dim, command, at, pos(min), pos(max)));
            }
        }
        return out;
    }

    private static Pos pos(List<?> xyz) {
        return new Pos(((Double) xyz.get(0)).intValue(), ((Double) xyz.get(1)).intValue(), ((Double) xyz.get(2)).intValue());
    }
}
