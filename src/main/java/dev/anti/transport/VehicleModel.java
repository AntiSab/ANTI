package dev.anti.transport;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Машина по образцу: габариты, класс и блоки с частями. Нос — на +x, ось колёс — вдоль z, низ колёс — y = 0.
 *
 * @param id     номер образца, например «w03» (первая буква — категория, дальше номер отсека витрины)
 * @param length длина (x), блоков
 * @param width  ширина (z) вместе с шинами по бокам
 * @param height высота (y)
 * @param name   название от игрока («Камаз», «Фура с трактором»); пусто — не названа, «(?)» — не разобрана
 */
public record VehicleModel(String id, TransportKind kind, VehicleClass vehicleClass, int length, int width, int height,
                           String name, List<VehicleCell> cells) {
    /** Ширина полосы дороги, блоков (как InfraOptions.LANE). */
    private static final int LANE = 3;

    public VehicleModel {
        name = name == null ? "" : name;
        cells = Collections.unmodifiableList(new ArrayList<>(cells));
    }

    /** Подпись в интерфейсе: название, а если его нет — номер образца. */
    public String label() {
        return name.isEmpty() ? id : name;
    }

    public List<VehicleCell> part(VehiclePart part) {
        List<VehicleCell> out = new ArrayList<>();
        for (VehicleCell c : cells) {
            if (c.part() == part) {
                out.add(c);
            }
        }
        return out;
    }

    /** Есть ли у машины колёса. */
    public boolean wheeled() {
        return !part(VehiclePart.WHEEL).isEmpty();
    }

    /** Самое длинное колесо — столько столбцов вдоль x; всё, что шире, — шина вдоль борта, где колёса отмечают ступицы. */
    private static final int MAX_WHEEL = 5;

    /**
     * Оси колёс: x, по возрастанию. Колёса — группы подряд идущих столбцов с блоками части WHEEL, колёса двух бортов стоят на
     * одной оси и считаются вместе. Если шина тянется вдоль всего борта (группа шире {@link #MAX_WHEEL}), ось задаёт каждая
     * ступица — кнопка в этой группе.
     */
    public List<Integer> axles() {
        TreeSet<Integer> hubs = new TreeSet<>();
        TreeSet<Integer> columns = new TreeSet<>();
        for (VehicleCell c : cells) {
            if (c.part() == VehiclePart.WHEEL) {
                columns.add(c.x());
                if (c.state().contains("_button")) {
                    hubs.add(c.x());
                }
            }
        }
        List<Integer> axles = new ArrayList<>();
        int start = Integer.MIN_VALUE;
        int prev = Integer.MIN_VALUE;
        for (int x : columns) {
            if (start != Integer.MIN_VALUE && x > prev + 1) {
                addRun(axles, start, prev, hubs);
                start = x;
            } else if (start == Integer.MIN_VALUE) {
                start = x;
            }
            prev = x;
        }
        if (start != Integer.MIN_VALUE) {
            addRun(axles, start, prev, hubs);
        }
        return axles;
    }

    private static void addRun(List<Integer> axles, int from, int to, TreeSet<Integer> hubs) {
        if (to - from + 1 <= MAX_WHEEL || hubs.subSet(from, true, to, true).isEmpty()) {
            axles.add((from + to) / 2);
            return;
        }
        axles.addAll(hubs.subSet(from, true, to, true));
    }

    /** Ширина без шин: шины стоят в крайних рядах z = 0 и z = width − 1, и кузов уже. */
    public int bodyWidth() {
        boolean sides = false;
        for (VehicleCell c : cells) {
            if (c.part() == VehiclePart.WHEEL && (c.z() == 0 || c.z() == width - 1)) {
                sides = true;
                break;
            }
        }
        return sides ? width - 2 : width;
    }

    /** Сколько полос дороги занимает машина: кузов и белая разметка между полосами (по блоку на полосу). */
    public int lanesNeeded() {
        return Math.max(1, (bodyWidth() + 1 + LANE) / (LANE + 1));
    }

    /**
     * Цвет кузова: самый частый из ярких красителей среди блоков кузова (бетон, порошок, шерсть, ковёр, терракота, шалкер,
     * цветное стекло). У нейтральной машины (белой, серой, чёрной) это самый частый нейтральный краситель кузова, чтобы выбор
     * цвета перекрашивал и её. Его и заменяет {@link VehicleScheme}; null — в кузове нет окрашиваемых блоков.
     */
    public String accentDye() {
        String bright = dominantBodyDye(true);
        return bright != null ? bright : dominantBodyDye(false);
    }

    /**
     * Красители, которые перекрашивает выбор цвета. У колёсных машин и спецтехники — один, {@link #accentDye()}. У самолётов, судов
     * и поездов кузов делится между белым и серым (а яркая полоса — пара блоков), поэтому берутся все красители, что занимают не
     * меньше {@code SHARE} процентов окрашиваемых блоков кузова, и самый частый из них; чёрный (стёкла, шасси) — только если он
     * единственный. Пусто, если в кузове нет красящихся блоков (дерево, камень): такая модель цвет не меняет.
     */
    public Set<String> accentDyes() {
        if (kind == TransportKind.WHEELED || kind == TransportKind.SPECIAL) {
            String accent = accentDye();
            return accent == null ? Set.of() : Set.of(accent);
        }
        Map<String, Integer> counts = new HashMap<>();
        int total = 0;
        for (VehicleCell c : cells) {
            String dye = c.part() == VehiclePart.BODY ? VehicleScheme.dyeOf(c.state()) : null;
            if (dye != null) {
                counts.merge(dye, 1, Integer::sum);
                total++;
            }
        }
        if (counts.isEmpty()) {
            return Set.of();
        }
        Set<String> out = new java.util.TreeSet<>();
        int best = 0;
        String bestDye = null;
        for (Map.Entry<String, Integer> e : counts.entrySet()) {
            if (!e.getKey().equals("black") && (e.getValue() > best || e.getValue() == best && e.getKey().compareTo(bestDye) < 0)) {
                best = e.getValue();
                bestDye = e.getKey();
            }
        }
        if (bestDye == null) {
            return Set.of("black");
        }
        for (Map.Entry<String, Integer> e : counts.entrySet()) {
            if (!e.getKey().equals("black") && e.getValue() * 100 >= SHARE * total) {
                out.add(e.getKey());
            }
        }
        out.add(bestDye);
        return out;
    }

    /** Доля окрашиваемых блоков кузова, %, с которой краситель самолёта, судна или поезда перекрашивается вместе с главным. */
    private static final int SHARE = 12;

    private String dominantBodyDye(boolean chromatic) {
        Map<String, Integer> counts = new HashMap<>();
        for (VehicleCell c : cells) {
            if (c.part() == VehiclePart.BODY) {
                String dye = VehicleScheme.dyeOf(c.state());
                if (dye != null && VehicleScheme.isChromatic(dye) == chromatic) {
                    counts.merge(dye, 1, Integer::sum);
                }
            }
        }
        String best = null;
        for (Map.Entry<String, Integer> e : counts.entrySet()) {
            if (best == null || e.getValue() > counts.get(best) || e.getValue().equals(counts.get(best)) && e.getKey().compareTo(best) < 0) {
                best = e.getKey();
            }
        }
        return best;
    }
}
