package dev.anti.architecture;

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

/**
 * Образцы инфраструктуры игрока (ресурс anti_infra.txt, делается tools/InfraConverter.java): семь фонарей и восемнадцать
 * покрытий тротуара. Блоки образцов — точные состояния: люки, заборы и лампы не красятся палитрой и не меняются.
 *
 * Фонарь записан со стрелой на юг (+z) и основанием стойки в нуле; при постановке поворачивается стрелой к дороге.
 */
final class InfraSamples {
    private InfraSamples() {}

    /** Блок фонаря относительно основания стойки. */
    record Cell(int dx, int y, int dz, String state) {}

    /** Фонарь образца: номер 1…7, высота в блоках, блоки. */
    record Lamp(int number, int height, List<Cell> cells) {}

    /** Подушка остановки: клетка относительно середины и задней стенки, доли внутри клетки, направление спинки и цвет. */
    record Cushion(int dx, int y, int dz, double fx, double fy, double fz, String facing, String color) {}

    /**
     * Автобусная остановка: ширина вдоль дороги, глубина от задней стенки (север образца, dz = 0) к дороге (юг, dz = глубина − 1);
     * dx от середины ширины, y от тротуара.
     */
    record Stop(int number, String name, int width, int depth, List<Cell> cells, List<Cushion> cushions) {}

    private static final Map<Integer, Stop> STOPS = new LinkedHashMap<>();
    private static final Map<Integer, Lamp> LAMPS = new LinkedHashMap<>();
    /** Светофоры (1…3) и дорожные знаки (4…5): та же форма, что у фонарей, основание в нуле, лампы и таблички видны с севера и юга. */
    private static final Map<Integer, Lamp> FIXTURES = new LinkedHashMap<>();
    /** Ливнёвки тротуара (1…2): три блока вдоль оси x образца, котлы с водой (y = 0) под ступенями и плитой (y = 1). */
    private static final Map<Integer, Lamp> DRAINS = new LinkedHashMap<>();
    private static final Map<Integer, String[][]> PAVINGS = new LinkedHashMap<>();

    static {
        try (InputStream raw = InfraSamples.class.getResourceAsStream("/anti_infra.txt")) {
            if (raw != null) {
                load(new BufferedReader(new InputStreamReader(raw, StandardCharsets.UTF_8)));
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Не читается anti_infra.txt", e);
        }
    }

    private static Map<Integer, Lamp> target;
    private static int stopNumber, stopWidth, stopDepth;
    private static String stopName;
    private static List<Cushion> stopCushions = new ArrayList<>();
    private static int number, height;
    private static List<Cell> cells = new ArrayList<>();

    private static void load(BufferedReader in) throws IOException {
        String line;
        String[][] tile = null;
        while ((line = in.readLine()) != null) {
            if (line.isBlank() || line.startsWith("#")) {
                continue;
            }
            String[] p = line.split(" ");
            switch (p[0]) {
                case "S" -> {
                    flush();
                    flushStop();
                    stopNumber = Integer.parseInt(p[1]);
                    stopName = p[2];
                    stopWidth = Integer.parseInt(p[3]);
                    stopDepth = Integer.parseInt(p[4]);
                    cells = new ArrayList<>();
                    stopCushions = new ArrayList<>();
                }
                case "E" -> stopCushions.add(new Cushion(Integer.parseInt(p[1]), Integer.parseInt(p[2]), Integer.parseInt(p[3]),
                        Double.parseDouble(p[4]), Double.parseDouble(p[5]), Double.parseDouble(p[6]), p[7], p[8]));
                case "T", "F", "R" -> {
                    flush();
                    flushStop();
                    target = p[0].equals("T") ? LAMPS : p[0].equals("F") ? FIXTURES : DRAINS;
                    number = Integer.parseInt(p[1]);
                    height = Integer.parseInt(p[2]);
                    cells = new ArrayList<>();
                }
                case "L" -> cells.add(new Cell(Integer.parseInt(p[1]), Integer.parseInt(p[2]), Integer.parseInt(p[3]), p[4]));
                case "P" -> {
                    flush();
                    flushStop();
                    tile = new String[3][5];
                    PAVINGS.put(Integer.parseInt(p[1]), tile);
                }
                case "Q" -> tile[Integer.parseInt(p[2])][Integer.parseInt(p[1])] = p[3];
                default -> { }
            }
        }
        flush();
        flushStop();
    }

    private static void flushStop() {
        if (stopNumber > 0) {
            STOPS.put(stopNumber, new Stop(stopNumber, stopName, stopWidth, stopDepth, List.copyOf(cells), List.copyOf(stopCushions)));
            stopNumber = 0;
        }
    }

    private static void flush() {
        if (target != null) {
            target.put(number, new Lamp(number, height, List.copyOf(cells)));
            target = null;
        }
    }

    static Lamp lamp(int number) {
        return LAMPS.get(number);
    }

    static Stop stop(int number) {
        return STOPS.get(number);
    }

    static int stopCount() {
        return STOPS.size();
    }

    static Lamp drain(int number) {
        return DRAINS.get(number);
    }

    static int drainCount() {
        return DRAINS.size();
    }

    static Lamp fixture(int number) {
        return FIXTURES.get(number);
    }

    static int lampCount() {
        return LAMPS.size();
    }

    /** Покрытие 1…18: 3 ряда (поперёк дороги) по 5 блоков (вдоль). */
    static String[][] paving(int number) {
        return PAVINGS.get(number);
    }

    static int pavingCount() {
        return PAVINGS.size();
    }

    /**
     * Состояние блока, повёрнутое на quarter четвертей по часовой стрелке: стороны (north/east/south/west у заборов и стен),
     * направление facing и ось axis. Остальные свойства не меняются.
     */
    static String turn(String state, int quarter) {
        int q = Math.floorMod(quarter, 4);
        int open = state.indexOf('[');
        if (q == 0 || open < 0) {
            return state;
        }
        String[] sides = {"north", "east", "south", "west"};
        StringBuilder out = new StringBuilder(state.substring(0, open + 1));
        String[] props = state.substring(open + 1, state.length() - 1).split(",");
        for (int i = 0; i < props.length; i++) {
            String[] kv = props[i].split("=", 2);
            String key = kv[0], value = kv[1];
            int side = indexOf(sides, key);
            if (side >= 0) {
                key = sides[(side + q) & 3];
            } else if (key.equals("facing") && indexOf(sides, value) >= 0) {
                value = sides[(indexOf(sides, value) + q) & 3];
            } else if (key.equals("axis") && (q & 1) == 1) {
                value = value.equals("x") ? "z" : value.equals("z") ? "x" : value;
            }
            out.append(i == 0 ? "" : ",").append(key).append('=').append(value);
        }
        return out.append(']').toString();
    }

    private static int indexOf(String[] a, String v) {
        for (int i = 0; i < a.length; i++) {
            if (a[i].equals(v)) {
                return i;
            }
        }
        return -1;
    }
}
