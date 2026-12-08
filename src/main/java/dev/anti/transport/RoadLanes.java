package dev.anti.transport;

import dev.anti.config.InfraOptions;
import dev.anti.core.Facing;

import java.util.ArrayList;
import java.util.List;

/**
 * Полосы дороги плана INFRASTRUCTURE в его локальных координатах: основа для машин на дорогах. Дорога идёт вдоль z, полосы
 * считаются от левого (западного) края плана вместе с тротуарами — так же, как рисуются стрелки движения
 * (InfrastructureStrategy.arrows): у двусторонней дороги левая половина едет на юг (от перекрёстка), правая — на север, у
 * односторонней все полосы едут на север.
 */
public final class RoadLanes {
    private RoadLanes() {}

    /**
     * Полоса: середина по x, направление движения (NORTH или SOUTH), номер полосы в своём направлении от тротуара
     * (0 — крайняя у левого края группы) и автобусная ли она (в ней обычные машины не ставят).
     */
    public record Lane(int centerX, Facing heading, int index, boolean bus) {}

    /** Все полосы дороги слева направо. */
    public static List<Lane> of(InfraOptions o) {
        List<Lane> lanes = new ArrayList<>();
        int groups = o.oneWay() ? 1 : 2;
        for (int group = 0; group < groups; group++) {
            int groupX = o.walkLeft() + group * (o.laneGroupWidth() + o.centerWidth());
            boolean north = o.oneWay() || group == 1;
            for (int lane = 0; lane < o.lanes(); lane++) {
                boolean bus = o.bus() && north && lane == o.lanes() - 1 || o.busLeft() && !north && lane == 0;
                lanes.add(new Lane(groupX + lane * (InfraOptions.LANE + 1) + 1, north ? Facing.NORTH : Facing.SOUTH, lane, bus));
            }
        }
        return lanes;
    }
}
