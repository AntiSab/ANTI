package dev.anti.architecture;

import dev.anti.config.BuildingSpec;
import dev.anti.config.BuildingType;
import dev.anti.config.SpecValidator;
import dev.anti.core.BlockOp;
import dev.anti.core.BuildingPlan;
import dev.anti.core.Role;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Недостроенные дома: достроенные этажи, каркас следующего, ни крыши, ни окон выше, леса у стены. */
class UnfinishedTest {
    private static BuildingSpec spec(BuildingType type, int floors, int built, int seed) {
        return SpecValidator.validate(BuildingSpec.defaultsFor(type).toBuilder().floors(floors).built(built).seed(seed).build(), 1000).spec();
    }

    private static BuildingPlan plan(BuildingSpec s) {
        return Strategies.forType(s.type()).orElseThrow().plan(s);
    }

    private static final BuildingType[] HOUSES = {BuildingType.PRIVATE_HOUSE, BuildingType.PANEL_BLOCK, BuildingType.MODERN_TOWER};

    @Test
    void finishedHouseIsUntouched() {
        for (BuildingType t : HOUSES) {
            BuildingSpec done = spec(t, 4, 100, 3);
            assertFalse(Unfinished.applies(done));
            assertTrue(plan(done).ops().stream().anyMatch(o -> o.role() == Role.ROOF_BLOCK || o.role() == Role.ROOF_STAIRS || o.role() == Role.ROOF_TRIM),
                    t + ": у готового дома нет крыши");
        }
    }

    @Test
    void unfinishedHouseHasNoRoofAndNothingAboveTheFrame() {
        for (BuildingType t : HOUSES) {
            BuildingSpec s = spec(t, 5, 50, 7);
            BuildingPlan p = plan(s);
            int deck = s.foundationDepth() + Unfinished.finishedFloors(s) * s.floorHeight();
            int top = deck + s.floorHeight() - 1;
            assertTrue(p.ops().stream().noneMatch(o -> o.role() == Role.ROOF_BLOCK || o.role() == Role.ROOF_STAIRS || o.role() == Role.ROOF_TRIM),
                    t + ": крыша на стройке");
            for (BlockOp o : p.ops()) {
                assertTrue(o.pos().y() <= top + 1, t + ": блок выше каркаса " + o);
                if (o.pos().y() > deck && o.role() != Role.AIR && o.role() != Role.FURNITURE) {
                    assertTrue(o.role() != Role.WINDOW && o.role() != Role.DOOR && o.role() != Role.BALCONY_FLOOR, t + ": на каркасе " + o.role());
                }
            }
            assertTrue(p.solidCount() < plan(spec(t, 5, 100, 7)).solidCount(), t + ": стройка не легче готового дома");
        }
    }

    @Test
    void moreBuiltMeansMoreFinishedFloorsButNeverAllOfThem() {
        BuildingSpec low = spec(BuildingType.PANEL_BLOCK, 6, 10, 1), mid = spec(BuildingType.PANEL_BLOCK, 6, 50, 1),
                high = spec(BuildingType.PANEL_BLOCK, 6, 99, 1);
        assertEquals(0, Unfinished.finishedFloors(low));
        assertEquals(3, Unfinished.finishedFloors(mid));
        assertEquals(5, Unfinished.finishedFloors(high), "последний этаж всегда недостроен");
        assertEquals(0, Unfinished.finishedFloors(spec(BuildingType.PRIVATE_HOUSE, 1, 60, 1)));
    }

    @Test
    void frameHasPillarsEveryFourthBlockAndScaffoldingStandsOnTheGround() {
        BuildingSpec s = spec(BuildingType.PANEL_BLOCK, 5, 40, 11);
        BuildingPlan p = plan(s);
        int deck = s.foundationDepth() + Unfinished.finishedFloors(s) * s.floorHeight();
        long frame = p.ops().stream().filter(o -> o.pos().y() > deck + 1 && o.role() == Role.FACADE_PRIMARY).count();
        assertTrue(frame > 0, "нет столбов каркаса");
        for (BlockOp o : p.ops()) {
            if (o.pos().y() > deck + 1 && o.role() == Role.FACADE_PRIMARY) {
                assertEquals(0, (o.pos().x() ^ o.pos().z()) & 3, "столб не на своём месте " + o.pos());
            }
        }
        long scaffold = p.ops().stream().filter(o -> o.role() == Role.FURNITURE && o.variantKey() > 0
                && RoomTemplates.state(o.variantKey()).startsWith("minecraft:scaffolding")).count();
        assertTrue(scaffold >= s.floorHeight(), "нет лесов: " + scaffold);
        assertTrue(p.ops().stream().anyMatch(o -> o.role() == Role.FURNITURE && o.variantKey() > 0
                && RoomTemplates.state(o.variantKey()).contains("bottom=true")), "нижний блок лесов должен стоять на земле");
    }

    @Test
    void sameSpecGivesSamePlan() {
        BuildingSpec s = spec(BuildingType.MODERN_TOWER, 8, 60, 21);
        assertEquals(plan(s).ops(), plan(s).ops());
    }
}
