package dev.anti.transport;

import dev.anti.config.InfraOptions;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

/**
 * Раскладка машин по полосам: основа будущей генерации транспорта на дорогах. Работает по списку полос ({@link RoadLanes}) и
 * отрезку дороги вдоль z, ничего не зная про мир: детерминирована по seed, ставит только одно-полосные колёсные машины,
 * держит зазор между соседями и не ставит в автобусную полосу.
 */
public final class TrafficPlanner {
    /** Зазор между носом одной машины и хвостом следующей, блоков: от и до. */
    public static final int MIN_GAP = 3;
    public static final int MAX_GAP = 14;

    private TrafficPlanner() {}

    /**
     * @param lanes   полосы дороги
     * @param zFrom   первый z отрезка, где машины можно ставить
     * @param zTo     z за последним блоком отрезка
     * @param density доля занятой полосы, процентов (0 — пусто, 100 — почти впритык с зазором {@link #MIN_GAP})
     * @param seed    зерно: один seed — одна раскладка
     */
    public static List<VehicleSlot> plan(List<RoadLanes.Lane> lanes, int zFrom, int zTo, int density, long seed) {
        List<VehicleModel> pool = VehicleLibrary.of(TransportKind.WHEELED).stream().filter(m -> m.vehicleClass() != VehicleClass.UNKNOWN && m.bodyWidth() <= InfraOptions.LANE && m.lanesNeeded() == 1).toList();
        List<VehicleSlot> slots = new ArrayList<>();
        if (pool.isEmpty() || density <= 0) {
            return slots;
        }
        SplittableRandom rnd = new SplittableRandom(seed * 0x9E3779B97F4A7C15L + 0x2545F4914F6CDD1DL);
        for (RoadLanes.Lane lane : lanes) {
            if (lane.bus()) {
                continue;
            }
            int z = zFrom + rnd.nextInt(MAX_GAP);
            while (true) {
                // из образцов берутся только те, что по длине помещаются в остаток отрезка; ширина кузова по полосе проверена в пуле
                int from = z;
                List<VehicleModel> fitting = pool.stream().filter(m -> from + m.length() <= zTo).toList();
                if (fitting.isEmpty()) {
                    break;
                }
                VehicleModel model = fitting.get(rnd.nextInt(fitting.size()));
                VehicleScheme scheme = new VehicleScheme(VehicleScheme.Tone.values()[rnd.nextInt(3)],
                        rnd.nextInt(3) == 0 ? VehicleScheme.DYES.get(rnd.nextInt(VehicleScheme.DYES.size())) : null);
                VehicleSlot slot = new VehicleSlot(model, scheme, lane.heading(), lane.centerX() - model.width() / 2, z);
                // шины крайних рядов соседних полос (в 4 блоках друг от друга) делят столбец, поэтому машины рядом не ставятся
                if ((density >= 100 || rnd.nextInt(100) < density) && slots.stream().noneMatch(slot::overlaps)) {
                    slots.add(slot);
                }
                z += model.length() + MIN_GAP + rnd.nextInt((MAX_GAP - MIN_GAP + 1) * (101 - Math.min(density, 100)) / 100 + 1);
            }
        }
        return slots;
    }
}
