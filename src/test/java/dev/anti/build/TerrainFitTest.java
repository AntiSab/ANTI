package dev.anti.build;

import dev.anti.architecture.ComplexStrategy;
import dev.anti.architecture.PrivateHouseStrategy;
import dev.anti.config.*;
import dev.anti.core.BlockOp;
import dev.anti.core.BuildingPlan;
import dev.anti.core.Facing;
import dev.anti.core.Pos;
import dev.anti.core.Role;
import dev.anti.core.Rotation;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Посадка на рельеф на вымышленной местности: ровная земля на высоте h (всё ниже — грунт). */
class TerrainFitTest {
    private static TerrainFit.Probe flatGround(int h) {
        return new TerrainFit.Probe() {
            public boolean hollow(int x, int y, int z) { return y > h; }
            public boolean natural(int x, int y, int z) { return y <= h; }
            public boolean ground(int x, int y, int z) { return y <= h; }
            public boolean isOutsideBuildHeight(int y) { return y < -64 || y > 319; }
        };
    }

    private static final int GROUND = 70;

    private static List<BlockOp> fit(BuildingPlan p, BuildingSpec s, int terrain, Rotation rot) {
        // как в команде: земля постройки на GROUND, клетка у входа на GROUND + 1
        Pos e = p.entranceOutside();
        Pos origin = new Pos(0, GROUND + 1 - e.y(), 0);
        return TerrainFit.apply(flatGround(terrain), p.placed(origin, rot), GROUND, p.entranceWorld(origin, rot),
                p.front().rotate(rot));
    }

    private static Map<Pos, BlockOp> index(List<BlockOp> ops) {
        Map<Pos, BlockOp> at = new HashMap<>();
        ops.forEach(o -> at.put(o.pos(), o));
        return at;
    }

    @Test
    void lowlandIsFilledUnderTheHouseAndStepsLeadDown() {
        BuildingSpec s = SpecValidator.validate(BuildingSpec.defaultsFor(BuildingType.PRIVATE_HOUSE).toBuilder().seed(3).build(), 1000).spec();
        BuildingPlan p = new PrivateHouseStrategy().plan(s);
        for (Rotation rot : Rotation.values()) {
            List<BlockOp> ops = fit(p, s, GROUND - 6, rot);
            Map<Pos, BlockOp> at = index(ops);
            // под каждым блоком уровня земли — сплошной столб до грунта
            for (BlockOp o : ops) {
                if (o.pos().y() != GROUND || o.role() == Role.AIR) {
                    continue;
                }
                for (int y = GROUND - 1; y > GROUND - 6; y--) {
                    BlockOp below = at.get(new Pos(o.pos().x(), y, o.pos().z()));
                    assertTrue(below != null && below.role() != Role.AIR, rot + ": под " + o.pos() + " пусто на высоте " + y);
                }
            }
            // ступени вниз от входа, смотрят к дому
            Facing out = p.front().rotate(rot);
            long steps = ops.stream().filter(o -> o.role() == Role.PORCH_STAIRS && o.facing() == out.opposite()
                    && o.pos().y() < GROUND).count();
            assertTrue(steps >= 5 * 3 - 3, rot + ": ступеней к входу мало (" + steps + ")");
            for (int i = 1; i < ops.size(); i++) {
                assertTrue(ops.get(i - 1).pos().y() <= ops.get(i).pos().y(), "операции не снизу вверх");
            }
        }
    }

    @Test
    void aRoadOnASlopeGetsHalfBlockSlabsOnTopOfItsSurface() {
        BuildingSpec s = SpecValidator.validate(BuildingSpec.defaultsFor(BuildingType.INFRASTRUCTURE).toBuilder().depth(48).seed(3).build(), 1000).spec();
        BuildingPlan p = new dev.anti.architecture.InfrastructureStrategy().plan(s);
        Placement at = new Placement(new Pos(0, GROUND + 1, 0), Facing.NORTH);
        // склон по обеим осям — какой бы стороной ни легла дорога, вдоль неё земля поднимается на блок за 8
        TerrainFit.Probe slope = new TerrainFit.Probe() {
            int h(int x, int z) { return GROUND + Math.floorDiv(Math.abs(x) + Math.abs(z), 8); }
            public boolean hollow(int x, int y, int z) { return y > h(x, z); }
            public boolean natural(int x, int y, int z) { return y <= h(x, z); }
            public boolean ground(int x, int y, int z) { return y <= h(x, z); }
            public boolean isOutsideBuildHeight(int y) { return y < -64 || y > 319; }
            public String slabOf(String state) { return "minecraft:smooth_stone_slab"; }
        };
        List<BlockOp> ops = at.ops(p, slope);
        Map<Pos, BlockOp> byPos = index(ops);
        long slabs = 0;
        for (BlockOp o : ops) {
            if (o.role() != Role.FURNITURE || !"minecraft:smooth_stone_slab".equals(dev.anti.architecture.RoomTemplates.state(o.variantKey()))) {
                continue;
            }
            slabs++;
            BlockOp below = byPos.get(o.pos().add(0, -1, 0));
            assertTrue(below != null && below.role() != Role.AIR, "плита " + o.pos() + " висит в воздухе");
        }
        assertTrue(slabs > 0, "на склоне у дороги нет полублочных ступеней");
    }

    @Test
    void aRoadOnLowlandGetsNoStepsAndSinksToTheTerrain() {
        BuildingSpec s = SpecValidator.validate(BuildingSpec.defaultsFor(BuildingType.INFRASTRUCTURE).toBuilder().depth(30).seed(3).build(), 1000).spec();
        BuildingPlan p = new dev.anti.architecture.InfrastructureStrategy().plan(s);
        Placement at = new Placement(new Pos(0, GROUND + 1, 0), Facing.NORTH);
        List<BlockOp> flat = at.ops(p, flatGround(GROUND));
        List<BlockOp> low = at.ops(p, flatGround(GROUND - 6));
        assertEquals(0, low.stream().filter(o -> o.role() == Role.PORCH_STAIRS).count(), "дорога ложится без лестницы");
        // дорога идёт за рельефом: полотно опускается на шесть блоков вместе с землёй, подсыпка не нужна
        assertEquals(flat.stream().mapToInt(o -> o.pos().y()).max().getAsInt() - 6,
                low.stream().mapToInt(o -> o.pos().y()).max().getAsInt(), "дорога осталась висеть над низиной");
        assertTrue(low.stream().noneMatch(o -> o.role() == Role.TERRAIN_FILL), "подсыпка под дорогой не нужна");
    }

    @Test
    void aRoadBeyondTheSteepLimitStillFollowsTheSlope() {
        BuildingSpec s = SpecValidator.validate(BuildingSpec.defaultsFor(BuildingType.INFRASTRUCTURE).toBuilder().depth(30).seed(3).build(), 1000).spec();
        BuildingPlan p = new dev.anti.architecture.InfrastructureStrategy().plan(s);
        Placement at = new Placement(new Pos(0, GROUND + 1, 0), Facing.NORTH);
        // склон в 12 блоков вдоль участка: у дороги предела перепада нет
        List<BlockOp> ops = at.ops(p, TerrainGradeTest.hillside((x, z) -> GROUND + Math.floorDiv(x + z, 3)));
        assertTrue(ops.stream().noneMatch(o -> o.role() == Role.PORCH_STAIRS));
        int[] minMax = {Integer.MAX_VALUE, Integer.MIN_VALUE};
        ops.stream().filter(o -> o.role() != Role.AIR).forEach(o -> {
            minMax[0] = Math.min(minMax[0], o.pos().y());
            minMax[1] = Math.max(minMax[1], o.pos().y());
        });
        assertTrue(minMax[1] - minMax[0] > 12, "полотно не поднимается по склону");
    }

    @Test
    void parkLawnIsFilledWithSoilAndHillIsCut() {
        BuildingSpec s = SpecValidator.validate(BuildingSpec.forComplex(BuildingSpec.defaultsFor(BuildingType.COMPLEX), ComplexKind.PARK)
                .toBuilder().seed(2).build(), 1000).spec();
        BuildingPlan p = new ComplexStrategy().plan(s);
        List<BlockOp> low = fit(p, s, GROUND - 9, Rotation.R0);
        assertTrue(low.stream().anyMatch(o -> o.role() == Role.TERRAIN_FILL), "под газоном нет подсыпки");
        List<BlockOp> high = fit(p, s, GROUND + 9, Rotation.R0);
        Map<Pos, BlockOp> at = index(high);
        int cut = 0;
        for (BlockOp o : high) {
            if (o.pos().y() == GROUND && o.role() == Role.YARD_GRASS) {
                for (int y = GROUND + 1; y <= GROUND + 9; y++) {
                    BlockOp c = at.get(new Pos(o.pos().x(), y, o.pos().z()));
                    assertTrue(c != null, "холм над газоном не срезан " + o.pos() + " y " + y);
                    cut++;
                }
            }
        }
        assertTrue(cut > 1000);
        // на крутом склоне (перепад больше семи блоков) полотно стоит на уровне земли, а всё выше срезано отвесно
        // проход к входу в склоне
        Pos e = p.entranceWorld(new Pos(0, GROUND + 1 - p.entranceOutside().y(), 0), Rotation.R0);
        BlockOp door = at.get(e.add(0, 0, 3));
        assertTrue(door != null && door.role() == Role.AIR, "к входу нет прохода в склоне");
    }

    @Test
    void flatGroundChangesNothingButTheCut() {
        BuildingSpec s = SpecValidator.validate(BuildingSpec.defaultsFor(BuildingType.PANEL_BLOCK).toBuilder().seed(1).build(), 1000).spec();
        BuildingPlan p = new dev.anti.architecture.PanelBlockStrategy().plan(s);
        List<BlockOp> ops = fit(p, s, GROUND, Rotation.R0);
        long fill = ops.stream().filter(o -> o.role() == Role.TERRAIN_FILL).count();
        long stairsBelow = ops.stream().filter(o -> o.role() == Role.PORCH_STAIRS && o.pos().y() < GROUND).count();
        assertEquals(0, fill);
        assertEquals(0, stairsBelow);
    }

    /** Ровная земля h, кроме кроны дерева (листва) на соседней клетке и холма посреди двора. */
    private static TerrainFit.Probe withTreeAndHill(int h, java.util.function.BiPredicate<Integer, Integer> hill, int treeX, int treeZ) {
        return new TerrainFit.Probe() {
            public boolean hollow(int x, int y, int z) { return y > h && !hill.test(x, z) && !leaf(x, y, z); }
            public boolean natural(int x, int y, int z) { return y <= h || hill.test(x, z) && y <= h + 9 || leaf(x, y, z); }
            public boolean ground(int x, int y, int z) { return y <= h || hill.test(x, z) && y <= h + 9; }
            public boolean foliage(int x, int y, int z) { return leaf(x, y, z); }
            public boolean isOutsideBuildHeight(int y) { return y < -64 || y > 319; }

            private boolean leaf(int x, int y, int z) {
                return Math.abs(x - treeX) <= 2 && Math.abs(z - treeZ) <= 2 && y >= h + 4 && y <= h + 8;
            }
        };
    }

    @Test
    void neighbourTreeCrownsAndYardHillsAreCut() {
        BuildingSpec s = SpecValidator.validate(BuildingSpec.defaultsFor(BuildingType.PRIVATE_HOUSE).toBuilder()
                .houseStyle(HouseStyle.MODERN_CUBE).roofShape(RoofShape.FLAT).width(30).depth(30).floors(2).seed(3).build(), 1000).spec();
        BuildingPlan p = new dev.anti.architecture.PrivateHouseStrategy().plan(s);
        Pos e = p.entranceOutside();
        Pos origin = new Pos(0, GROUND + 1 - e.y(), 0);
        List<BlockOp> placed = p.placed(origin, Rotation.R0);
        // двор — колонки с травой на уровне земли; холм подымает землю в двух блоках от двора
        java.util.Set<Long> yard = new java.util.HashSet<>();
        for (BlockOp o : placed) {
            if (o.role() == Role.YARD_GRASS && o.pos().y() == GROUND) {
                yard.add(((long) o.pos().x() << 32) ^ o.pos().z());
            }
        }
        assertTrue(!yard.isEmpty(), "у дома есть двор");
        java.util.function.BiPredicate<Integer, Integer> hill = (x, z) -> yard.contains(((long) x << 32) ^ z);
        BlockOp any = placed.stream().filter(o -> o.role() == Role.FOUNDATION).findFirst().orElseThrow();
        int treeX = any.pos().x() - 2, treeZ = any.pos().z();
        List<BlockOp> ops = TerrainFit.apply(withTreeAndHill(GROUND, hill, treeX, treeZ), placed, GROUND, p.entranceWorld(origin, Rotation.R0),
                p.front());
        Map<Pos, BlockOp> at = index(ops);
        java.util.Set<Pos> original = new java.util.HashSet<>();
        placed.forEach(o -> original.add(o.pos()));
        // холм во дворе срезан до уровня травы (кроме того, что поставил сам план: деревья и кусты двора)
        for (long k : yard) {
            for (int y = GROUND + 1; y <= GROUND + 9; y++) {
                BlockOp o = at.get(new Pos((int) (k >> 32), y, (int) k));
                assertTrue(o == null || o.role() == Role.AIR || original.contains(o.pos()),
                        "во дворе остался холм на " + o);
            }
        }
        // листва в двух блоках от стены убрана
        boolean cut = false;
        for (BlockOp o : ops) {
            cut |= o.role() == Role.AIR && o.pos().x() == treeX && o.pos().y() >= GROUND + 4 && o.pos().y() <= GROUND + 8;
        }
        assertTrue(cut, "крона соседнего дерева срезана");
    }
}
