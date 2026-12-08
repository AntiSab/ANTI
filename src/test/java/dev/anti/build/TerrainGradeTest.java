package dev.anti.build;

import dev.anti.core.Role;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.function.IntBinaryOperator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Планировка участка с небольшим перепадом: покрытие идёт за рельефом без обрывов, крутой склон не планируется. */
class TerrainGradeTest {
    private static final int GROUND = 70;
    private static final java.util.Set<Role> SOIL = EnumSet.of(Role.YARD_GRASS, Role.PATH);

    /** Местность с заданной высотой земли в каждом столбце. */
    static TerrainFit.Probe hillside(IntBinaryOperator height) {
        return new TerrainFit.Probe() {
            public boolean hollow(int x, int y, int z) { return y > height.applyAsInt(x, z); }
            public boolean natural(int x, int y, int z) { return y <= height.applyAsInt(x, z); }
            public boolean ground(int x, int y, int z) { return y <= height.applyAsInt(x, z); }
            public boolean isOutsideBuildHeight(int y) { return y < -64 || y > 319; }
        };
    }

    private static long key(int x, int z) {
        return ((long) x << 32) | (z & 0xffffffffL);
    }

    /** Участок w×d: корпус (не покрытие) в квадрате body, остальное — газон. */
    private static Map<Long, int[]> site(int w, int d, int bx0, int bz0, int bx1, int bz1) {
        Map<Long, int[]> columns = new HashMap<>();
        for (int x = 0; x < w; x++) {
            for (int z = 0; z < d; z++) {
                boolean body = x >= bx0 && x <= bx1 && z >= bz0 && z <= bz1;
                columns.put(key(x, z), new int[] {GROUND, (body ? Role.FOUNDATION : Role.YARD_GRASS).ordinal()});
            }
        }
        return columns;
    }

    /** Полотно дороги шириной 5 вдоль z длиной len. */
    private static Map<Long, int[]> road(int len) {
        Map<Long, int[]> road = new HashMap<>();
        for (int x = 0; x < 5; x++) {
            for (int z = 0; z < len; z++) {
                road.put(key(x, z), new int[] {GROUND, Role.FLOOR.ordinal()});
            }
        }
        return road;
    }

    /** Высота полотна в полублоках: блоки профиля и плита поверх на нечётных. */
    private static int half(TerrainGrade g, int x, int z) {
        return 2 * g.dy(x, z, Role.FLOOR) + (g.halfStep(x, z) ? 1 : 0);
    }

    @Test
    void aRoadOnASteepSlopeRisesByHalfBlocksNoMoreOftenThanTheCityRule() {
        // склон блок на 4 блока — круче правила города (полблока на 6): полотно поднимается так часто, как можно
        TerrainGrade g = TerrainGrade.of(hillside((x, z) -> GROUND + Math.floorDiv(z, 4)), road(60), GROUND, Map.of(), true, SOIL,
                dev.anti.core.Facing.NORTH); // игрок у подножия (z = 0)
        assertNotNull(g);
        int lastChange = -RoadProfile.STEP;
        for (int z = 0; z < 60; z++) {
            for (int x = 1; x < 5; x++) {
                assertEquals(half(g, 0, z), half(g, x, z), "поперёк дороги не ровно на z=" + z);
            }
            if (z > 0 && half(g, 0, z) != half(g, 0, z - 1)) {
                assertEquals(1, Math.abs(half(g, 0, z) - half(g, 0, z - 1)), "ступень больше полублока на z=" + z);
                assertTrue(z - lastChange >= RoadProfile.STEP, "ступени чаще, чем раз в " + RoadProfile.STEP + " блоков, на z=" + z);
                lastChange = z;
            }
        }
        assertTrue(half(g, 0, 59) - half(g, 0, 0) >= 8, "дорога не поднялась на склон");
    }

    @Test
    void aRoadOnAGentleSlopeStaysOnTheGround() {
        // склон блок на 16 блоков — положе правила: полотно не уходит от земли больше чем на блок
        TerrainGrade g = TerrainGrade.of(hillside((x, z) -> GROUND + Math.floorDiv(z, 16)), road(64), GROUND, Map.of(), true, SOIL,
                dev.anti.core.Facing.NORTH);
        assertNotNull(g);
        for (int z = 0; z < 64; z++) {
            assertTrue(Math.abs(half(g, 2, z) - 2 * Math.floorDiv(z, 16)) <= 2, "дорога ушла от земли на z=" + z);
        }
    }

    @Test
    void aBumpyGroundAcrossTheRoadDoesNotTiltIt() {
        // кочки поперёк дороги (через столбец на блок выше): полотно остаётся ровным поперёк
        TerrainGrade g = TerrainGrade.of(hillside((x, z) -> GROUND + (x % 2)), road(30), GROUND, Map.of(), true, SOIL, null);
        assertNotNull(g);
        for (int z = 0; z < 30; z++) {
            for (int x = 1; x < 5; x++) {
                assertEquals(half(g, 0, z), half(g, x, z), "поперёк дороги не ровно на z=" + z);
            }
        }
    }

    @Test
    void aCliffAcrossTheRoadIsCutNotClimbed() {
        Map<Long, int[]> road = new HashMap<>();
        for (int x = 0; x < 3; x++) {
            for (int z = 0; z < 25; z++) {
                road.put(key(x, z), new int[] {GROUND, Role.FLOOR.ordinal()});
            }
        }
        // отвесная стена в 20 блоков посреди дороги: полотно не лезет на неё круче блока на блок
        // игрок стоит у дальнего от стены конца (z = 0): полотно начинается на уровне его земли и в стену врезается
        TerrainGrade g = TerrainGrade.of(hillside((x, z) -> z < 10 ? GROUND : GROUND + 20), road, GROUND, Map.of(), true, SOIL,
                dev.anti.core.Facing.NORTH);
        assertNotNull(g);
        for (int z = 0; z < 24; z++) {
            assertTrue(Math.abs(g.dy(1, z, Role.FLOOR) - g.dy(1, z + 1, Role.FLOOR)) <= 1, "обрыв в полотне на z=" + z);
        }
        assertTrue(g.dy(1, 24, Role.FLOOR) < 20, "дорога залезла на отвесную стену");
    }

    @Test
    void aSiteWithAnOverSevenBlockDropIsNotGraded() {
        Map<Long, int[]> house = site(6, 6, 1, 1, 4, 4);
        assertNotNull(TerrainGrade.of(hillside((x, z) -> GROUND + x), house, GROUND, Map.of(), false, SOIL), "перепад 5 блоков подстраивается");
        // ровно семь блоков — ещё подстраивается, восемь — уже срезается
        assertNotNull(TerrainGrade.of(hillside((x, z) -> GROUND + (x == 5 ? 7 : 0)), house, GROUND, Map.of(), false, SOIL));
        assertNull(TerrainGrade.of(hillside((x, z) -> GROUND + (x == 5 ? 8 : 0)), house, GROUND, Map.of(), false, SOIL));
        // земля ниже уровня постройки считается так же: уровень земли входит в перепад
        assertNull(TerrainGrade.of(hillside((x, z) -> GROUND - 8), house, GROUND, Map.of(), false, SOIL));
    }

    @Test
    void theBodyStaysAndTheYardAndTheSlopeMeetTheTerrainWithoutCliffs() {
        // дом на склоне в 1 блок на блок: корпус на уровне земли, вокруг — газон и откос
        IntBinaryOperator terrain = (x, z) -> GROUND + x - 2;
        Map<Long, int[]> house = site(6, 6, 1, 1, 4, 4);
        TerrainGrade g = TerrainGrade.of(hillside(terrain), house, GROUND, Map.of(), false, SOIL);
        assertNotNull(g);
        Map<Long, Integer> top = new HashMap<>();
        for (int x = -TerrainGrade.RING; x < 6 + TerrainGrade.RING; x++) {
            for (int z = -TerrainGrade.RING; z < 6 + TerrainGrade.RING; z++) {
                top.put(key(x, z), terrain.applyAsInt(x, z));
            }
        }
        for (int x = 0; x < 6; x++) {
            for (int z = 0; z < 6; z++) {
                boolean body = x >= 1 && x <= 4 && z >= 1 && z <= 4;
                Role role = body ? Role.FOUNDATION : Role.YARD_GRASS;
                if (body) {
                    assertEquals(0, g.dy(x, z, role), "корпус сдвинулся на " + x + "," + z);
                }
                top.put(key(x, z), GROUND + g.dy(x, z, role));
            }
        }
        for (int[] r : g.ring()) {
            top.put(key(r[0], r[1]), r[3]);
        }
        // между соседними столбцами рядом с участком нет уступа выше блока
        for (int x = -TerrainGrade.RING; x < 6 + TerrainGrade.RING - 1; x++) {
            for (int z = -TerrainGrade.RING; z < 6 + TerrainGrade.RING - 1; z++) {
                assertTrue(Math.abs(top.get(key(x, z)) - top.get(key(x + 1, z))) <= 1, "обрыв по x на " + x + "," + z);
                assertTrue(Math.abs(top.get(key(x, z)) - top.get(key(x, z + 1))) <= 1, "обрыв по z на " + x + "," + z);
            }
        }
        assertTrue(!g.ring().isEmpty(), "вокруг участка нет откоса");
    }

    @Test
    void flatTerrainAtTheBuildingLevelChangesNothing() {
        TerrainGrade g = TerrainGrade.of(hillside((x, z) -> GROUND), site(6, 6, 1, 1, 4, 4), GROUND, Map.of(), false, SOIL);
        assertNotNull(g);
        assertTrue(g.ring().isEmpty());
        for (int x = 0; x < 6; x++) {
            for (int z = 0; z < 6; z++) {
                assertEquals(0, g.dy(x, z, Role.YARD_GRASS));
            }
        }
    }
}
