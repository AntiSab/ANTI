package dev.anti.architecture;

import dev.anti.config.BuildingSpec;
import dev.anti.config.BuildingType;
import dev.anti.config.ComplexKind;
import dev.anti.config.SpecValidator;
import dev.anti.core.BlockOp;
import dev.anti.core.BuildingPlan;
import dev.anti.core.Pos;
import dev.anti.core.Role;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Озеро участка: вода лежит в земле на песчаном дне и не может растечься по участку. */
class ComplexLakeTest {
    private static BuildingPlan plan(int w, int d, int foundation, int seed) {
        BuildingSpec s = SpecValidator.validate(BuildingSpec.forComplex(BuildingSpec.defaultsFor(BuildingType.COMPLEX), ComplexKind.LAKE).toBuilder()
                .width(w).depth(d).foundationDepth(foundation).seed(seed).build(), 1000).spec();
        return new ComplexStrategy().plan(s);
    }

    private static Map<Pos, BlockOp> index(BuildingPlan p) {
        Map<Pos, BlockOp> at = new HashMap<>();
        p.ops().forEach(o -> at.put(o.pos(), o));
        return at;
    }

    private static boolean sand(BlockOp o) {
        return o != null && o.role() == Role.FURNITURE && o.variantKey() > 0 && RoomTemplates.state(o.variantKey()).equals("minecraft:sand");
    }

    @Test
    void waterSitsBelowTheLawnOnSandAndIsFencedByLand() {
        for (int seed = 1; seed <= 6; seed++) {
            BuildingPlan p = plan(40, 30, 4, seed);
            Map<Pos, BlockOp> at = index(p);
            int deepest = 0, water = 0;
            for (BlockOp o : p.ops()) {
                if (o.role() != Role.WATER) {
                    continue;
                }
                water++;
                BlockOp under = at.get(o.pos().add(0, -1, 0));
                assertTrue(under != null && (under.role() == Role.WATER || sand(under)), "seed " + seed + ": вода без дна " + o.pos());
                if (o.pos().y() == 4) { // уровень земли: у воды нет открытой стороны
                    for (int[] n : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                        BlockOp side = at.get(o.pos().add(n[0], 0, n[1]));
                        assertTrue(side != null && side.role() != Role.AIR, "seed " + seed + ": вода растечётся у " + o.pos());
                    }
                }
                deepest = Math.max(deepest, 4 - o.pos().y() + 1);
            }
            assertTrue(water > 100, "seed " + seed + ": мало воды " + water);
            assertTrue(deepest >= 3 && deepest <= 4, "seed " + seed + ": глубина " + deepest);
        }
    }

    @Test
    void shallowFoundationGivesAShallowLakeAndNoFoundationStillWorks() {
        for (int foundation : new int[] {1, 0}) {
            BuildingPlan p = plan(30, 24, foundation, 3);
            assertTrue(p.ops().stream().anyMatch(o -> o.role() == Role.WATER), "без воды при фундаменте " + foundation);
            assertTrue(p.ops().stream().allMatch(o -> o.pos().y() >= 0), "блок ниже плана");
        }
    }

    @Test
    void sameSpecGivesSamePlan() {
        assertEquals(plan(36, 28, 4, 9).ops(), plan(36, 28, 4, 9).ops());
    }
}
