package dev.anti.transport;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;

/**
 * Составы «Поезд 1», «Поезд 9» и «Поезд 10» из схемы ЖД техники, разобранные на локомотив и вагон: из них собирается состав с нужным
 * числом вагонов, с кабиной машиниста с одной или двух сторон и с вагонами одинаковыми или вперемешку из всех вагонов. Локомотивы
 * (кабины) стоят только по краям состава, посередине — одни вагоны.
 *
 * <p>Границы вагонов взяты из самих образцов: у «Поезда 1» вагоны по 15 блоков со сцепкой по краям и один локомотив впереди (у
 * него кабины с другого конца нет — зеркальная копия берётся, когда нужна вторая кабина); у «Поезда 9» и «Поезда 10» по пять вагонов
 * с обтекателями на обоих концах, у среднего вагона по одной пустой колонке-переходу в конце.</p>
 *
 * <p>Части лежат в библиотеке отдельными образцами: локомотив (номер поезда + «l»), задняя кабина (+ «r», только у «Поезда 9» и «Поезда 10»)
 * и вагон (+ «w»); сами составы остаются как есть, пока их не правят.</p>
 */
public final class TrainComposer {
    /** Самый длинный состав по вагонам: длиннее мир не держит. */
    public static final int MAX_WAGONS = 24;

    /**
     * Границы частей образца по x (включительно).
     *
     * @param rearFrom  задняя кабина или -1, если её нет в образце
     * @param wagons    сколько вагонов в самом образце
     * @param cabs      сколько кабин в самом образце (1 или 2)
     */
    private record Layout(String train, int rearFrom, int rearTo, int wagonFrom, int wagonTo, int frontFrom, int frontTo, int wagons, int cabs) {}

    private static final List<Layout> LAYOUTS = List.of(
            new Layout("r00", -1, -1, 0, 14, 120, 137, 8, 1),
            new Layout("r08", 0, 25, 26, 53, 110, 134, 3, 2),
            new Layout("r09", 0, 27, 28, 55, 112, 138, 3, 2));

    private TrainComposer() {}

    private static Layout layout(String id) {
        for (Layout l : LAYOUTS) {
            if (l.train().equals(id)) {
                return l;
            }
        }
        return null;
    }

    /** Состав ли это: его вагоны и кабины можно править. */
    public static boolean isTrain(VehicleModel model) {
        return model != null && layout(model.id()) != null;
    }

    /** Сколько вагонов в образце состава (по умолчанию для настройки); 0 — не состав. */
    public static int sampleWagons(VehicleModel model) {
        Layout l = model == null ? null : layout(model.id());
        return l == null ? 0 : l.wagons();
    }

    /** Сколько кабин в образце состава; 0 — не состав. */
    public static int sampleCabs(VehicleModel model) {
        Layout l = model == null ? null : layout(model.id());
        return l == null ? 0 : l.cabs();
    }

    /** Части составов для библиотеки: локомотив, задняя кабина и вагон каждого. */
    static Map<String, VehicleModel> derive(Map<String, VehicleModel> library) {
        Map<String, VehicleModel> out = new LinkedHashMap<>();
        for (Layout l : LAYOUTS) {
            VehicleModel train = library.get(l.train());
            if (train == null) {
                continue;
            }
            String tail = " (" + train.name() + ")";
            out.put(l.train() + "l", part(train, l.frontFrom(), l.frontTo(), l.train() + "l", VehicleClass.LOCOMOTIVE, "Локомотив" + tail));
            if (l.rearFrom() >= 0) {
                out.put(l.train() + "r", part(train, l.rearFrom(), l.rearTo(), l.train() + "r", VehicleClass.LOCOMOTIVE, "Задняя кабина" + tail));
            }
            out.put(l.train() + "w", part(train, l.wagonFrom(), l.wagonTo(), l.train() + "w", VehicleClass.WAGON, "Вагон" + tail));
        }
        return out;
    }

    /** Колонки x0…x1 модели как отдельная модель с началом в x = 0. */
    private static VehicleModel part(VehicleModel src, int x0, int x1, String id, VehicleClass cls, String name) {
        List<VehicleCell> cells = new ArrayList<>();
        int height = 0;
        for (VehicleCell c : src.cells()) {
            if (c.x() >= x0 && c.x() <= x1) {
                cells.add(new VehicleCell(c.x() - x0, c.y(), c.z(), c.state(), c.part()));
                height = Math.max(height, c.y() + 1);
            }
        }
        return new VehicleModel(id, TransportKind.RAIL, cls, x1 - x0 + 1, src.width(), height, name, cells);
    }

    /**
     * Состав по образцу с правками. wagons == 0 и cabs == 0 и без перемешивания — образец как есть. Иначе: задняя кабина (если
     * кабин две), вагоны и локомотив впереди (+x). Вагоны — копии вагона образца или, при перемешивании, случайные из всех вагонов
     * (вагоны разобранных составов и отдельные вагоны схемы), одни и те же при одном seed.
     *
     * @param wagons число вагонов, от 1; 0 — как в образце
     * @param cabs   кабин машиниста: 1 или 2; 0 — как в образце
     */
    public static VehicleModel compose(VehicleModel train, int wagons, int cabs, boolean mix, long seed) {
        Layout l = train == null ? null : layout(train.id());
        if (l == null || wagons == 0 && cabs == 0 && !mix) {
            return train;
        }
        int count = Math.max(1, Math.min(MAX_WAGONS, wagons <= 0 ? l.wagons() : wagons));
        int ends = cabs <= 0 ? l.cabs() : Math.max(1, Math.min(2, cabs));
        VehicleModel front = VehicleLibrary.get(l.train() + "l").orElse(null);
        VehicleModel wagon = VehicleLibrary.get(l.train() + "w").orElse(null);
        if (front == null || wagon == null) {
            return train;
        }
        List<VehicleModel> parts = new ArrayList<>();
        if (ends == 2) {
            parts.add(VehicleLibrary.get(l.train() + "r").orElseGet(() -> mirror(front)));
        }
        List<VehicleModel> pool = mix ? wagonPool() : List.of(wagon);
        // seed прогоняется через генератор: соседние seed иначе давали бы почти одинаковые последовательности
        SplittableRandom rnd = new SplittableRandom(new SplittableRandom(seed ^ 0x7A11L).nextLong());
        for (int i = 0; i < count; i++) {
            parts.add(mix ? pool.get(rnd.nextInt(pool.size())) : wagon);
        }
        parts.add(front);
        List<VehicleCell> cells = new ArrayList<>();
        int x = 0, height = 0, width = train.width();
        for (VehicleModel p : parts) {
            for (VehicleCell c : p.cells()) {
                cells.add(new VehicleCell(c.x() + x, c.y(), c.z(), c.state(), c.part()));
            }
            x += p.length();
            height = Math.max(height, p.height());
            width = Math.max(width, p.width());
        }
        return new VehicleModel(train.id(), TransportKind.RAIL, VehicleClass.TRAIN, x, width, height, train.name(), cells);
    }

    /** Все вагоны, из которых набирается перемешанный состав: вагоны разобранных составов и отдельные вагоны схемы. */
    private static List<VehicleModel> wagonPool() {
        List<VehicleModel> pool = new ArrayList<>();
        for (VehicleModel m : VehicleLibrary.of(TransportKind.RAIL)) {
            if (m.vehicleClass() == VehicleClass.WAGON || m.vehicleClass() == VehicleClass.RAILCAR) {
                pool.add(m);
            }
        }
        return pool;
    }

    /**
     * Зеркало вдоль состава: колонки идут в обратную сторону, а у блоков меняются восток и запад (поворот, ограды и стёкла, вид
     * соединения ступеней, петли). Нужно, чтобы поставить локомотив носом назад, когда у образца нет задней кабины.
     */
    static VehicleModel mirror(VehicleModel src) {
        List<VehicleCell> cells = new ArrayList<>();
        for (VehicleCell c : src.cells()) {
            cells.add(new VehicleCell(src.length() - 1 - c.x(), c.y(), c.z(), mirrorState(c.state()), c.part()));
        }
        return new VehicleModel(src.id(), src.kind(), src.vehicleClass(), src.length(), src.width(), src.height(), src.name(), cells);
    }

    static String mirrorState(String state) {
        int bracket = state.indexOf('[');
        if (bracket < 0) {
            return state;
        }
        StringBuilder out = new StringBuilder(state.substring(0, bracket)).append('[');
        List<String> swapped = new ArrayList<>();
        for (String prop : state.substring(bracket + 1, state.length() - 1).split(",")) {
            String[] kv = prop.split("=", 2);
            String key = kv[0], value = kv.length > 1 ? kv[1] : "";
            if (key.equals("east")) {
                key = "west";
            } else if (key.equals("west")) {
                key = "east";
            } else if (key.equals("facing")) {
                value = value.equals("east") ? "west" : value.equals("west") ? "east" : value;
            } else if (key.equals("shape")) {
                value = swap(value, "left", "right");
            } else if (key.equals("hinge")) {
                value = swap(value, "left", "right");
            }
            swapped.add(key + "=" + value);
        }
        java.util.Collections.sort(swapped); // свойства в образцах идут по алфавиту, после обмена порядок нарушается
        return out.append(String.join(",", swapped)).append(']').toString();
    }

    private static String swap(String value, String a, String b) {
        return value.endsWith(a) ? value.substring(0, value.length() - a.length()) + b
                : value.endsWith(b) ? value.substring(0, value.length() - b.length()) + a : value;
    }
}
