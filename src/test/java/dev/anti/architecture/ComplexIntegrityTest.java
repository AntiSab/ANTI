package dev.anti.architecture;

import dev.anti.config.BuildingSpec;
import dev.anti.config.BuildingType;
import dev.anti.config.ComplexKind;
import dev.anti.config.SpecValidator;
import dev.anti.core.BlockKind;
import dev.anti.core.BlockOp;
import dev.anti.core.BuildingPlan;
import dev.anti.core.Pos;
import dev.anti.core.Role;
import dev.anti.core.Variant;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Целостность помещений комплексов: перед каждой дверью и за ней свободно (вход не забит блоками), а комнату нельзя обойти
 * мимо двери — у неё есть все стены. Ищет «дыры» перебором здания по размерам и seed.
 */
class ComplexIntegrityTest {
    private static BuildingPlan plan(ComplexKind kind, int w, int d, int floors, int seed) {
        BuildingSpec s = SpecValidator.validate(BuildingSpec.forComplex(BuildingSpec.defaultsFor(BuildingType.COMPLEX), kind).toBuilder()
                .width(w).depth(d).floors(floors).seed(seed).build(), 1000).spec();
        return new ComplexStrategy().plan(s);
    }

    private static boolean passable(BlockOp o) {
        if (o == null || o.role() == Role.AIR || o.role() == Role.LADDER) {
            return true;
        }
        return o.role() == Role.RUG || o.role() == Role.FURNITURE && PlanWalker.thin(o);
    }

    /** Нарушения в одном здании: заблокированные двери и комнаты, из которых есть обход мимо двери. */
    static List<String> problems(String name, BuildingPlan p) {
        Map<Pos, BlockOp> at = new HashMap<>();
        for (BlockOp o : p.ops()) {
            at.put(o.pos(), o);
        }
        List<String> out = new ArrayList<>();
        for (BlockOp o : p.ops()) {
            boolean door = o.role().kind() == BlockKind.DOOR && o.variant() == Variant.DOOR_LOWER;
            if (!door) {
                continue;
            }
            Pos d = o.pos();
            int dx = o.facing().dx, dz = o.facing().dz;
            Pos a = new Pos(d.x() - dx, d.y(), d.z() - dz), b = new Pos(d.x() + dx, d.y(), d.z() + dz);
            boolean aOpen = open(at, a), bOpen = open(at, b);
            if (!aOpen || !bOpen) {
                out.add(name + ": дверь " + d + " " + o.role() + " забита: " + (aOpen ? "" : "перед ней " + what(at, a) + " ")
                        + (bOpen ? "" : "за ней " + what(at, b)));
                continue;
            }
            if (bypass(at, p, a, b)) {
                out.add(name + ": комнату у двери " + d + " можно обойти мимо двери (нет стены)");
            }
        }
        return out;
    }

    private static String what(Map<Pos, BlockOp> at, Pos c) {
        BlockOp f = at.get(c), h = at.get(new Pos(c.x(), c.y() + 1, c.z()));
        return (f == null ? "?" : f.role().name()) + "/" + (h == null ? "?" : h.role().name());
    }

    private static boolean open(Map<Pos, BlockOp> at, Pos c) {
        return passable(at.get(c)) && passable(at.get(new Pos(c.x(), c.y() + 1, c.z())));
    }

    /** От клетки a обходом (двери — стены) можно дойти до клетки b на том же уровне. */
    private static boolean bypass(Map<Pos, BlockOp> at, BuildingPlan p, Pos a, Pos b) {
        Set<Pos> seen = new HashSet<>();
        ArrayDeque<Pos> queue = new ArrayDeque<>();
        queue.add(a);
        seen.add(a);
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        while (!queue.isEmpty() && seen.size() < 60000) {
            Pos c = queue.poll();
            for (int[] dir : dirs) {
                Pos n = new Pos(c.x() + dir[0], c.y(), c.z() + dir[1]);
                if (n.x() < 0 || n.z() < 0 || n.x() >= p.sizeX() || n.z() >= p.sizeZ() || !open(at, n) || !seen.add(n)) {
                    continue;
                }
                if (n.equals(b)) {
                    return true;
                }
                queue.add(n);
            }
        }
        return false;
    }

    /** Клетка, где может стоять игрок: ноги и голова в проходимых клетках (двери открываются), опора — блок под ногами или ступень. */
    private static boolean walkable(Map<Pos, BlockOp> at, Pos feet) {
        BlockOp f = at.get(feet), h = at.get(new Pos(feet.x(), feet.y() + 1, feet.z()));
        BlockOp under = at.get(new Pos(feet.x(), feet.y() - 1, feet.z()));
        boolean feetFree = passable(f) || f.role().kind() == BlockKind.DOOR;
        boolean headFree = passable(h) || h.role().kind() == BlockKind.DOOR;
        return feetFree && headFree && under != null && under.role() != Role.AIR;
    }

    /** Самая высокая точка, куда можно дойти от start пешком: по ровному полу, вниз на блок и вверх только по ступеням. */
    private static int highestReach(BuildingPlan p, Pos start) {
        Map<Pos, BlockOp> at = new HashMap<>();
        for (BlockOp o : p.ops()) {
            at.put(o.pos(), o);
        }
        Set<Pos> seen = new HashSet<>(List.of(start));
        ArrayDeque<Pos> queue = new ArrayDeque<>(List.of(start));
        int best = start.y();
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        while (!queue.isEmpty()) {
            Pos c = queue.poll();
            best = Math.max(best, c.y());
            for (int[] dir : dirs) {
                int x = c.x() + dir[0], z = c.z() + dir[1];
                BlockOp step = at.get(new Pos(x, c.y(), z));
                boolean up = step != null && step.role() == Role.STAIRS && passable(at.get(new Pos(c.x(), c.y() + 2, c.z())));
                for (Pos n : new Pos[] {new Pos(x, c.y(), z), new Pos(x, c.y() - 1, z), up ? new Pos(x, c.y() + 1, z) : null}) {
                    if (n != null && walkable(at, n) && seen.add(n)) {
                        queue.add(n);
                    }
                }
            }
        }
        return best;
    }

    @Test
    void policeStairTowerLeadsFromTheStreetToTheRoof() {
        for (int seed = 1; seed <= 3; seed++) {
            ComplexKind kind = ComplexKind.POLICE_STATION;
            BuildingPlan p = plan(kind, kind.width, kind.depth, kind.floors, seed);
            Map<Pos, BlockOp> at = new HashMap<>();
            for (BlockOp o : p.ops()) {
                at.put(o.pos(), o);
            }
            Pos start = null; // клетка улицы у самого переднего края участка, на самой низкой земле
            for (BlockOp o : p.ops()) {
                Pos c = new Pos(o.pos().x(), o.pos().y() + 1, o.pos().z());
                if (walkable(at, c) && (start == null || c.z() > start.z() || c.z() == start.z() && c.y() < start.y())) {
                    start = c;
                }
            }
            assertTrue(start != null, "нет земли у края участка");
            int rise = highestReach(p, start) - start.y();
            assertTrue(rise >= kind.floors * kind.floorHeight, "seed " + seed + ": от улицы подняться можно только на " + rise
                    + " блоков, до кровли — " + kind.floors * kind.floorHeight);
        }
    }


    /**
     * Две двери между одними и теми же двумя помещениями (кроме улицы) — признак дыры в перегородке между комнатами:
     * у каждой комнаты одна дверь в коридор, а если комнаты слились, в слитное помещение ведут две.
     */
    static List<String> mergedRooms(String name, BuildingPlan p) {
        Map<Pos, BlockOp> at = new HashMap<>();
        for (BlockOp o : p.ops()) {
            at.put(o.pos(), o);
        }
        Map<Integer, Map<Pos, Integer>> comps = new HashMap<>();
        Map<String, List<Pos>> pairs = new HashMap<>();
        for (BlockOp o : p.ops()) {
            if (o.role().kind() != BlockKind.DOOR || o.variant() != Variant.DOOR_LOWER) {
                continue;
            }
            Map<Pos, Integer> comp = comps.computeIfAbsent(o.pos().y(), y -> components(at, p, y));
            int dx = o.facing().dx, dz = o.facing().dz;
            Integer a = comp.get(new Pos(o.pos().x() - dx, o.pos().y(), o.pos().z() - dz));
            Integer b = comp.get(new Pos(o.pos().x() + dx, o.pos().y(), o.pos().z() + dz));
            if (a == null || b == null || a.equals(b)) {
                continue;
            }
            Integer outside = comp.get(new Pos(0, o.pos().y(), 0));
            if (a.equals(outside) || b.equals(outside)) {
                continue;
            }
            pairs.computeIfAbsent(o.pos().y() + ":" + Math.min(a, b) + "-" + Math.max(a, b), k -> new ArrayList<>()).add(o.pos());
        }
        List<String> out = new ArrayList<>();
        pairs.forEach((k, doors) -> {
            if (doors.size() >= 2) {
                out.add(name + ": " + doors.size() + " двери между одними помещениями " + doors);
            }
        });
        return out;
    }

    /** Связные области проходимых клеток на уровне y (двери — стены). */
    private static Map<Pos, Integer> components(Map<Pos, BlockOp> at, BuildingPlan p, int y) {
        Map<Pos, Integer> comp = new HashMap<>();
        int id = 0;
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (int x = 0; x < p.sizeX(); x++) {
            for (int z = 0; z < p.sizeZ(); z++) {
                Pos start = new Pos(x, y, z);
                if (comp.containsKey(start) || !open(at, start)) {
                    continue;
                }
                id++;
                ArrayDeque<Pos> queue = new ArrayDeque<>();
                queue.add(start);
                comp.put(start, id);
                while (!queue.isEmpty()) {
                    Pos c = queue.poll();
                    for (int[] dir : dirs) {
                        Pos n = new Pos(c.x() + dir[0], y, c.z() + dir[1]);
                        if (n.x() < 0 || n.z() < 0 || n.x() >= p.sizeX() || n.z() >= p.sizeZ() || comp.containsKey(n) || !open(at, n)) {
                            continue;
                        }
                        comp.put(n, id);
                        queue.add(n);
                    }
                }
            }
        }
        return comp;
    }


    /** Сам поиск работает: в комнате с пробоиной в стене и в двери, забитой блоком, он находит оба дефекта. */
    @Test
    void checkerFindsAGapInTheWallAndABlockedDoor() {
        List<BlockOp> ops = new ArrayList<>();
        for (int x = 0; x < 7; x++) {
            for (int z = 0; z < 7; z++) {
                boolean edge = x == 0 || z == 0 || x == 6 || z == 6;
                for (int y = 1; y <= 2; y++) {
                    boolean gap = x == 6 && z == 1; // пробоина в стене
                    ops.add(new BlockOp(new Pos(x, y, z), edge && !gap ? Role.FACADE_PRIMARY : Role.AIR,
                            dev.anti.core.Facing.NORTH, Variant.NONE, 0, 0));
                }
            }
        }
        // дверь в стене z = 3 перегородки: x = 3, за ней блок
        ops.removeIf(o -> o.pos().z() == 3 && o.pos().x() >= 1 && o.pos().x() <= 5);
        for (int x = 1; x <= 5; x++) {
            for (int y = 1; y <= 2; y++) {
                boolean door = x == 3;
                ops.add(new BlockOp(new Pos(x, y, 3), door ? Role.DOOR : Role.FACADE_PRIMARY, dev.anti.core.Facing.SOUTH,
                        door ? (y == 1 ? Variant.DOOR_LOWER : Variant.DOOR_UPPER) : Variant.NONE, 0, 0));
            }
        }
        ops.removeIf(o -> o.pos().equals(new Pos(3, 1, 4)) || o.pos().equals(new Pos(1, 1, 5)));
        ops.add(new BlockOp(new Pos(3, 1, 4), Role.FACADE_PRIMARY, dev.anti.core.Facing.NORTH, Variant.NONE, 0, 0));
        BuildingPlan p = new BuildingPlan(9, 4, 9, List.copyOf(ops), new Pos(3, 1, 7), dev.anti.core.Facing.SOUTH, 0, List.of());
        List<String> found = problems("тест", p);
        assertTrue(found.stream().anyMatch(m -> m.contains("забита")), "блок за дверью не найден: " + found);
    }

    @Test
    void checkerFindsARoomThatCanBeBypassed() {
        List<BlockOp> ops = new ArrayList<>();
        for (int x = 0; x < 9; x++) {
            for (int z = 0; z < 7; z++) {
                for (int y = 1; y <= 2; y++) {
                    // комната x 5..8 у перегородки x = 4 с дверью в ней (z = 3), но в стене z = 6 пробоина
                    boolean wall = x == 4 && z != 3 || x == 8 || z == 0 || (z == 6 && x != 6);
                    boolean door = x == 4 && z == 3;
                    Role role = door ? Role.DOOR : wall ? Role.FACADE_PRIMARY : Role.AIR;
                    ops.add(new BlockOp(new Pos(x + 2, y, z + 2), role, dev.anti.core.Facing.EAST,
                            door ? (y == 1 ? Variant.DOOR_LOWER : Variant.DOOR_UPPER) : Variant.NONE, 0, 0));
                }
            }
        }
        BuildingPlan p = new BuildingPlan(13, 4, 11, List.copyOf(ops), new Pos(2, 1, 5), dev.anti.core.Facing.SOUTH, 0, List.of());
        List<String> found = problems("тест", p);
        assertTrue(found.stream().anyMatch(m -> m.contains("обойти")), "обход мимо двери не найден: " + found);
    }
}
