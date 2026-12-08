package dev.anti.transport;

import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Башенные краны из секций игрока, собранные по образцу его целого крана c00: уровень — число ярусов мачты и звеньев стрелы,
 * верх (платформа, кабина, контрконсоль с противовесом, оголовок) — как у c00, ни одна часть не висит в воздухе.
 */
class CraneAssemblyTest {
    private static VehicleModel crane(int level) {
        return VehicleLibrary.get(CraneAssembly.id(level)).orElseThrow();
    }

    private static Map<String, String> index(VehicleModel m) {
        Map<String, String> at = new HashMap<>();
        for (VehicleCell c : m.cells()) {
            at.put(c.x() + "," + c.y() + "," + c.z(), c.state());
        }
        return at;
    }

    private static String at(Map<String, String> m, int x, int y, int z) {
        return m.get(x + "," + y + "," + z);
    }

    @Test
    void everyLevelIsInTheLibraryAsASpecialCrane() {
        for (int level = 1; level <= CraneAssembly.MAX_LEVEL; level++) {
            VehicleModel m = crane(level);
            assertEquals(TransportKind.SPECIAL, m.kind());
            assertEquals(VehicleClass.CRANE, m.vehicleClass());
            assertTrue(m.label().contains(level + " яр."), m.label());
        }
    }

    @Test
    void eachLevelAddsAMastSectionAndTheJibGrowsBySegments() {
        int mast = VehicleLibrary.get("k02").orElseThrow().height();
        VehicleModel one = crane(1);
        for (int level = 2; level <= CraneAssembly.MAX_LEVEL; level++) {
            VehicleModel m = crane(level);
            assertEquals(one.height() + (level - 1) * mast, m.height(), "уровень " + level);
            assertEquals(23 + 18 * CraneAssembly.segments(level) + 1, m.length(), "стрела уровня " + level);
        }
        assertEquals(VehicleLibrary.get("c00").orElseThrow().length(), crane(CraneAssembly.MAX_LEVEL).length(),
                "самая длинная стрела — как у c00");
    }

    @Test
    void nothingHangsInTheAir() {
        for (int level = 1; level <= CraneAssembly.MAX_LEVEL; level++) {
            VehicleModel m = crane(level);
            Set<String> all = new HashSet<>(index(m).keySet());
            ArrayDeque<int[]> queue = new ArrayDeque<>();
            Set<String> seen = new HashSet<>();
            for (VehicleCell c : m.cells()) {
                if (c.y() == 0) {
                    queue.add(new int[] {c.x(), c.y(), c.z()});
                    seen.add(c.x() + "," + c.y() + "," + c.z());
                }
            }
            while (!queue.isEmpty()) {
                int[] p = queue.poll();
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dy = -1; dy <= 1; dy++) {
                        for (int dz = -1; dz <= 1; dz++) {
                            String k = (p[0] + dx) + "," + (p[1] + dy) + "," + (p[2] + dz);
                            if (all.contains(k) && seen.add(k)) {
                                queue.add(new int[] {p[0] + dx, p[1] + dy, p[2] + dz});
                            }
                        }
                    }
                }
            }
            all.removeAll(seen);
            assertTrue(all.isEmpty(), "уровень " + level + ": висят в воздухе " + all.size() + " блоков, например " + all.stream().limit(5).toList());
        }
    }

    @Test
    void mastHasNoEmptyLayersAndTheRingOfPostsIsClosed() {
        for (int level : new int[] {1, 3, 7}) {
            Map<String, String> m = index(crane(level));
            int top = CraneAssembly.mastHeight(level);
            for (int y = 5; y < top; y++) {
                for (int x = CraneAssembly.DX + 2; x <= CraneAssembly.DX + 6; x++) {
                    for (int z = 2; z <= 6; z++) {
                        if (x == CraneAssembly.DX + 2 || x == CraneAssembly.DX + 6 || z == 2 || z == 6) {
                            assertTrue(at(m, x, y, z) != null, "уровень " + level + ": дыра в мачте " + x + "," + y + "," + z);
                        }
                    }
                }
            }
        }
    }

    @Test
    void sectionJointsHaveFencePostsInTheCorners() {
        int base = VehicleLibrary.get("k00").orElseThrow().height(), mast = VehicleLibrary.get("k02").orElseThrow().height();
        for (int level : new int[] {1, 4}) {
            Map<String, String> m = index(crane(level));
            for (int y = base - 1; y < CraneAssembly.mastHeight(level); y += mast) {
                for (int x : new int[] {CraneAssembly.DX + 2, CraneAssembly.DX + 6}) {
                    for (int z : new int[] {2, 6}) {
                        String s = at(m, x, y, z);
                        assertTrue(s != null && s.startsWith("minecraft:bamboo_fence["),
                                "уровень " + level + ": на стыке секций в углу " + x + "," + y + "," + z + " — " + s);
                    }
                }
            }
        }
    }

    @Test
    void headIsTheTopOfThePlayersWholeCrane() {
        Map<String, String> whole = index(VehicleLibrary.get("c00").orElseThrow());
        for (int level : new int[] {1, 4, 7}) {
            Map<String, String> m = index(crane(level));
            int lift = CraneAssembly.mastHeight(level) - 70;
            // контрконсоль с противовесом, платформа, кабина и оголовок (x ≤ 22) — блок в блок как у c00
            int same = 0, total = 0;
            for (Map.Entry<String, String> e : whole.entrySet()) {
                String[] p = e.getKey().split(",");
                int x = Integer.parseInt(p[0]), y = Integer.parseInt(p[1]), z = Integer.parseInt(p[2]);
                if (y >= 70 && x <= 22) {
                    total++;
                    same += e.getValue().equals(at(m, x, y + lift, z)) ? 1 : 0;
                }
            }
            assertEquals(total, same, "уровень " + level + ": верх не совпал с c00");
            // противовес — на конце контрконсоли, а не над мачтой
            assertTrue(at(m, 4, 73 + lift, 4) != null, "уровень " + level + ": нет противовеса на контрконсоли");
        }
    }

    @Test
    void jibEndsWithTheTipAndTiesReachIt() {
        for (int level = 1; level <= CraneAssembly.MAX_LEVEL; level++) {
            VehicleModel crane = crane(level);
            Map<String, String> m = index(crane);
            int lift = CraneAssembly.mastHeight(level) - 70;
            int end = crane.length() - 1;
            assertTrue(at(m, end, 76 + lift, 4).startsWith("minecraft:bamboo_wall_sign"), "уровень " + level + ": нет наконечника");
            // растяжка: в каждом слое от вершины оголовка до стрелы есть стекло, последний отрезок — у конца стрелы
            for (int y = 78 + lift; y <= 93 + lift; y++) {
                int yy = y;
                assertTrue(crane.cells().stream().anyMatch(c -> c.y() == yy && c.z() == 4 && c.x() > 22
                        && c.state().startsWith("minecraft:gray_stained_glass_pane")), "уровень " + level + ": разрыв растяжки на y " + y);
            }
            assertTrue(at(m, end - 2, 78 + lift, 4).startsWith("minecraft:gray_stained_glass_pane"), "уровень " + level + ": растяжка не дошла");
        }
    }

    @Test
    void hookHangsAboveTheGround() {
        for (int level = 1; level <= CraneAssembly.MAX_LEVEL; level++) {
            VehicleModel m = crane(level);
            int lowest = m.cells().stream().filter(c -> c.x() > 30).mapToInt(VehicleCell::y).min().orElseThrow();
            int top = CraneAssembly.mastHeight(level);
            assertTrue(lowest > 2 && lowest < top, "уровень " + level + ": низ крюка на " + lowest);
            assertTrue(m.cells().stream().noneMatch(c -> c.state().contains("banner")));
        }
    }
}
