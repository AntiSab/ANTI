package dev.anti.transport;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.zip.GZIPInputStream;

/**
 * Библиотека техники по образцам игрока (ресурс anti_vehicles.txt.gz, делается tools/vehicle_converter.py из схем АВТОТЕХНИКА
 * и СПЕЦ ТЕХНИКА). Баннеры в неё не попали, табличек с текстом нет: у блоков только состояния.
 */
public final class VehicleLibrary {
    private static final Map<String, VehicleModel> ALL = new LinkedHashMap<>();

    static {
        try (InputStream raw = VehicleLibrary.class.getResourceAsStream("/anti_vehicles.txt.gz")) {
            if (raw != null) {
                load(new BufferedReader(new InputStreamReader(new GZIPInputStream(raw), StandardCharsets.UTF_8)));
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Не читается anti_vehicles.txt.gz", e);
        }
    }

    private VehicleLibrary() {}

    private static void load(BufferedReader in) throws IOException {
        List<String> palette = new ArrayList<>();
        String id = null;
        TransportKind kind = null;
        VehicleClass cls = null;
        int length = 0, width = 0, height = 0;
        String name = "";
        List<VehicleCell> cells = new ArrayList<>();
        String line;
        while ((line = in.readLine()) != null) {
            if (line.isBlank() || line.startsWith("#")) {
                continue;
            }
            switch (line.charAt(0)) {
                case 'P' -> palette.add(line.split(" ", 3)[2]);
                case 'V' -> {
                    if (id != null) {
                        ALL.put(id, new VehicleModel(id, kind, cls, length, width, height, name, cells));
                    }
                    String[] v = line.split(" ", 8);
                    id = v[1];
                    kind = TransportKind.valueOf(v[2]);
                    cls = VehicleClass.valueOf(v[3]);
                    length = Integer.parseInt(v[4]);
                    width = Integer.parseInt(v[5]);
                    height = Integer.parseInt(v[6]);
                    name = v.length > 7 ? v[7] : "";
                    cells = new ArrayList<>();
                }
                case 'c' -> {
                    String[] c = line.split(" ");
                    cells.add(new VehicleCell(Integer.parseInt(c[1]), Integer.parseInt(c[2]), Integer.parseInt(c[3]),
                            palette.get(Integer.parseInt(c[4]) - 1), VehiclePart.ofCode(c[5].charAt(0))));
                }
                default -> throw new IOException("Неизвестная строка: " + line);
            }
        }
        if (id != null) {
            ALL.put(id, new VehicleModel(id, kind, cls, length, width, height, name, cells));
        }
        ALL.putAll(CraneAssembly.build(ALL)); // краны из секций игрока: уровень — число ярусов мачты
        ALL.putAll(TrainComposer.derive(ALL)); // составы, разобранные на локомотив и вагон
    }

    public static List<VehicleModel> all() {
        return List.copyOf(ALL.values());
    }

    public static Optional<VehicleModel> get(String id) {
        return Optional.ofNullable(ALL.get(id));
    }

    public static List<VehicleModel> of(TransportKind kind) {
        return ALL.values().stream().filter(m -> m.kind() == kind).toList();
    }

    public static List<VehicleModel> of(VehicleClass cls) {
        return ALL.values().stream().filter(m -> m.vehicleClass() == cls).toList();
    }

    /** Машина подкатегории по seed: одна и та же при одном seed; null, если у подкатегории нет образцов. */
    public static VehicleModel pick(TransportKind kind, long seed) {
        List<VehicleModel> list = of(kind);
        return list.isEmpty() ? null : list.get((int) Math.floorMod((seed * 0x9E3779B97F4A7C15L) >>> 33, (long) list.size()));
    }
}
