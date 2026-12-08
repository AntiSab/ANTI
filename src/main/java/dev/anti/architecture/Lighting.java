package dev.anti.architecture;

import dev.anti.core.BlockKind;
import dev.anti.core.BlockOp;
import dev.anti.core.BuildingPlan;
import dev.anti.core.Facing;
import dev.anti.core.Pos;
import dev.anti.core.Role;
import dev.anti.core.Variant;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Освещение здания при постройке в мире (настройка «Освещение», опция lighting): в комнатах квартир, коридорах и подъездах —
 * фонари под потолком (в подъездах ещё и невидимый свет над маршами, где потолка нет), у окон без деталей —
 * невидимый свет снаружи перед стеклом, если там пусто. План для предпросмотра, голограмм и проверок не меняется: свет
 * добавляется только к плану, который ставится в мир (и по которому дом сносят при перестройке).
 *
 * Помещение — связная по горизонтали группа клеток воздуха под потолком (над клеткой — блок или полублок перекрытия,
 * под ней — тоже воздух, то есть высота не меньше двух блоков).
 */
public final class Lighting {
    private Lighting() {}

    private static final int LANTERN = RoomTemplates.intern("minecraft:lantern[hanging=true,waterlogged=false]");
    private static final int LIGHT = RoomTemplates.intern("minecraft:light[level=15,waterlogged=false]");
    private static final int WINDOW_LIGHT = RoomTemplates.intern("minecraft:light[level=12,waterlogged=false]");
    /** Шаг фонарей в комнате и в подъезде: не густо, но и не редко (один на 4×4 клетки). */
    private static final int LANTERN_STEP = 4;
    private static final int STAIR_STEP = 4;
    /** Как глубоко под потолком искать марш, чтобы считать помещение подъездом. */
    private static final int STAIR_SEARCH = 7;

    public static BuildingPlan apply(BuildingPlan plan) {
        Map<Pos, BlockOp> at = new HashMap<>();
        for (BlockOp o : plan.ops()) {
            at.put(o.pos(), o);
        }
        Map<Pos, BlockOp> lights = new HashMap<>();
        rooms(at, lights);
        stairwells(plan, at, lights);
        windows(plan, at, lights);
        if (lights.isEmpty()) {
            return plan;
        }
        List<BlockOp> ops = new ArrayList<>(plan.ops().size() + lights.size());
        for (BlockOp o : plan.ops()) {
            BlockOp l = lights.remove(o.pos());
            ops.add(l != null ? l : o);
        }
        ops.addAll(lights.values()); // свет у окон — в пустых клетках снаружи
        return new BuildingPlan(plan.sizeX(), plan.sizeY(), plan.sizeZ(), List.copyOf(ops), plan.entranceOutside(),
                plan.front(), plan.margin(), plan.entities(), plan.steps());
    }

    private static boolean air(Map<Pos, BlockOp> at, Pos p) {
        BlockOp o = at.get(p);
        return o != null && o.role() == Role.AIR;
    }

    /** Клетка под потолком: воздух, над ней блок или полублок, под ней тоже воздух. */
    private static boolean underCeiling(Map<Pos, BlockOp> at, Pos p) {
        if (!air(at, p) || !air(at, p.add(0, -1, 0))) {
            return false;
        }
        BlockOp above = at.get(p.add(0, 1, 0));
        return above != null && above.role() != Role.AIR
                && (above.role().kind() == BlockKind.FULL_BLOCK || above.role().kind() == BlockKind.SLAB);
    }

    private static void rooms(Map<Pos, BlockOp> at, Map<Pos, BlockOp> lights) {
        Set<Pos> seen = new HashSet<>();
        for (Pos start : at.keySet()) {
            if (seen.contains(start) || !underCeiling(at, start)) {
                continue;
            }
            List<Pos> room = new ArrayList<>();
            ArrayDeque<Pos> q = new ArrayDeque<>();
            q.add(start);
            seen.add(start);
            while (!q.isEmpty()) {
                Pos c = q.poll();
                room.add(c);
                for (Facing f : Facing.values()) {
                    Pos n = c.add(f.dx, 0, f.dz);
                    if (!seen.contains(n) && underCeiling(at, n)) {
                        seen.add(n);
                        q.add(n);
                    }
                }
            }
            if (room.size() < 2) {
                continue; // щель, а не помещение
            }
            boolean stairs = room.stream().anyMatch(p -> stairsBelow(at, p));
            int step = stairs ? STAIR_STEP : LANTERN_STEP;
            int minX = room.stream().mapToInt(Pos::x).min().orElse(0), minZ = room.stream().mapToInt(Pos::z).min().orElse(0);
            List<Pos> picks = new ArrayList<>();
            for (Pos p : room) {
                if (Math.floorMod(p.x() - minX, step) == step / 2 && Math.floorMod(p.z() - minZ, step) == step / 2) {
                    picks.add(p);
                }
            }
            if (picks.isEmpty()) { // маленькая комната: одна точка ближе всех к середине
                double cx = room.stream().mapToInt(Pos::x).average().orElse(0), cz = room.stream().mapToInt(Pos::z).average().orElse(0);
                Pos best = room.get(0);
                for (Pos p : room) {
                    if (Math.hypot(p.x() - cx, p.z() - cz) < Math.hypot(best.x() - cx, best.z() - cz)) {
                        best = p;
                    }
                }
                picks.add(best);
            }
            for (Pos p : picks) {
                lights.put(p, new BlockOp(p, Role.FURNITURE, Facing.NORTH, Variant.NONE, 0, LANTERN));
            }
        }
    }

    /**
     * Подъезды: лестничная клетка — открытая шахта (потолка над маршами нет), поэтому невидимый свет ставится прямо над
     * маршами — над каждой третьей ступенью, выше головы идущего (три блока над ступенью, если там воздух, иначе два).
     */
    private static void stairwells(BuildingPlan plan, Map<Pos, BlockOp> at, Map<Pos, BlockOp> lights) {
        for (BlockOp o : plan.ops()) {
            if (o.role() != Role.STAIRS || Math.floorMod(o.pos().x() + o.pos().z() + o.pos().y(), 3) != 0) {
                continue;
            }
            for (int dy : new int[] {3, 2}) {
                Pos q = o.pos().add(0, dy, 0);
                if (air(at, q) && air(at, q.add(0, -1, 0))) {
                    lights.putIfAbsent(q, new BlockOp(q, Role.FURNITURE, Facing.NORTH, Variant.NONE, 0, LIGHT));
                    break;
                }
            }
        }
    }

    /** Под клеткой (в пределах этажа) — ступень лестничного марша. */
    private static boolean stairsBelow(Map<Pos, BlockOp> at, Pos p) {
        for (int dy = 1; dy <= STAIR_SEARCH; dy++) {
            BlockOp o = at.get(p.add(0, -dy, 0));
            if (o == null) {
                return false;
            }
            if (o.role() == Role.STAIRS || o.role() == Role.LADDER) {
                return true;
            }
            if (o.role() != Role.AIR && o.role().kind() == BlockKind.FULL_BLOCK) {
                return false; // перекрытие этажа ниже
            }
        }
        return false;
    }

    /**
     * Свет у окон: перед нижней клеткой каждого столбца окна снаружи, если там ничего нет (ни подоконника, ни балкона, ни
     * другой детали), а за окном — воздух помещения.
     */
    private static void windows(BuildingPlan plan, Map<Pos, BlockOp> at, Map<Pos, BlockOp> lights) {
        for (BlockOp o : plan.ops()) {
            if (o.role() != Role.WINDOW && o.role() != Role.WINDOW_PANE) {
                continue;
            }
            BlockOp below = at.get(o.pos().add(0, -1, 0));
            if (below != null && (below.role() == Role.WINDOW || below.role() == Role.WINDOW_PANE)) {
                continue; // одна точка света на столбец окна
            }
            for (Facing f : Facing.values()) {
                Pos out = o.pos().add(f.dx, 0, f.dz);
                Pos in = o.pos().add(-f.dx, 0, -f.dz);
                boolean free = !at.containsKey(out) && !lights.containsKey(out) && !at.containsKey(out.add(0, -1, 0))
                        && !at.containsKey(out.add(0, 1, 0));
                if (free && air(at, in) && inside(plan, out)) {
                    lights.put(out, new BlockOp(out, Role.FURNITURE, Facing.NORTH, Variant.NONE, 0, WINDOW_LIGHT));
                    break;
                }
            }
        }
    }

    private static boolean inside(BuildingPlan plan, Pos p) {
        return p.x() >= 0 && p.y() >= 0 && p.z() >= 0 && p.x() < plan.sizeX() && p.y() < plan.sizeY() && p.z() < plan.sizeZ();
    }
}
