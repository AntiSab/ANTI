package dev.anti.architecture;

import dev.anti.config.BuildingSpec;
import dev.anti.config.BuildingType;
import dev.anti.config.ComplexKind;
import dev.anti.config.SpecValidator;
import dev.anti.core.BlockOp;
import dev.anti.core.BuildingPlan;
import dev.anti.core.Role;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Стройплощадка: краны из секций (самый короткий — 42 блока), техника, бытовка, проезд от ворот остаётся свободным. */
class ComplexConstructionTest {
    private static BuildingSpec spec(int w, int d, int seed) {
        return SpecValidator.validate(BuildingSpec.forComplex(BuildingSpec.defaultsFor(BuildingType.COMPLEX), ComplexKind.CONSTRUCTION).toBuilder()
                .width(w).depth(d).seed(seed).build(), 1000).spec();
    }

    private static boolean literal(BlockOp o, String prefix) {
        return o.role() == Role.FURNITURE && o.variantKey() > 0 && RoomTemplates.state(o.variantKey()).startsWith(prefix);
    }

    @Test
    void siteHasACraneThatReachesWellAboveTheGroundAndFencesTheEdge() {
        int withCrane = 0;
        for (int seed = 1; seed <= 8; seed++) {
            BuildingSpec s = spec(60, 40, seed);
            BuildingPlan p = new ComplexStrategy().plan(s);
            withCrane += p.sizeY() > s.foundationDepth() + 28 ? 1 : 0;
            assertTrue(p.ops().stream().anyMatch(o -> o.role() == Role.YARD_FENCE), "нет ограды");
            assertTrue(p.ops().stream().anyMatch(o -> literal(o, "minecraft:sand") || literal(o, "minecraft:bricks")
                    || literal(o, "minecraft:gravel") && o.pos().y() > s.foundationDepth() + 2 * 0 + 1), "нет штабелей");
        }
        assertTrue(withCrane >= 6, "кран есть только на " + withCrane + " участках из 8");
    }

    @Test
    void theLaneFromTheGateStaysFree() {
        for (int seed = 1; seed <= 12; seed++) {
            BuildingSpec s = spec(64, 44, seed);
            BuildingPlan p = new ComplexStrategy().plan(s);
            int mid = p.margin() + s.width() / 2, ground = s.foundationDepth();
            for (BlockOp o : p.ops()) {
                // у земли: стрела крана может висеть над проездом, ему мешает только основание и то, что стоит на земле
                if (Math.abs(o.pos().x() - mid) <= 2 && o.pos().y() > ground && o.pos().y() <= ground + 8 && o.pos().z() >= p.margin() && o.pos().z() < p.margin() + s.depth()
                        && o.role() != Role.AIR && o.role() != Role.YARD_FENCE) { // северная ограда проезд пересекает
                    throw new AssertionError("seed " + seed + ": проезд занят " + o);
                }
            }
        }
    }

    @Test
    void smallSiteStillGetsAFenceAndNoCrane() {
        BuildingSpec s = spec(ComplexKind.CONSTRUCTION.minWidth, ComplexKind.CONSTRUCTION.minDepth, 3);
        BuildingPlan p = new ComplexStrategy().plan(s);
        assertTrue(p.sizeY() < s.foundationDepth() + 15, "кран на малом участке: " + p.sizeY());
        assertTrue(p.ops().stream().anyMatch(o -> o.role() == Role.YARD_FENCE));
    }

    @Test
    void sameSpecGivesSamePlan() {
        BuildingSpec s = spec(48, 32, 9);
        assertEquals(new ComplexStrategy().plan(s).ops(), new ComplexStrategy().plan(s).ops());
    }
}
