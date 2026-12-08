package dev.anti.architecture;

import dev.anti.config.*;
import dev.anti.core.*;
import org.junit.jupiter.api.Test;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class StairsTest {
    private static boolean topFloorReachable(BuildingPlan plan, BuildingSpec s) {
        Pos origin = new Pos(0, 64, 0);
        PlanWalker walker = new PlanWalker(plan.placed(origin, Rotation.R0), origin.y() + s.foundationDepth());
        Set<Pos> reach = walker.explore(plan.entranceWorld(origin, Rotation.R0), -3, plan.sizeX() + 3,
                origin.y(), origin.y() + plan.sizeY() + 2, -3, plan.sizeZ() + 3);
        int topFeet = origin.y() + s.foundationDepth() + (s.floors() - 1) * s.floorHeight() + 1;
        return reach.stream().anyMatch(p -> p.y() == topFeet && p.x() > plan.margin() && p.z() > plan.margin());
    }

    @Test
    void privateHouseUpperFloorsAreReachableByStairs() {
        for (int floors = 2; floors <= 3; floors++) {
            for (int fh = 4; fh <= 8; fh += 2) {
                BuildingSpec raw = BuildingSpec.defaultsFor(BuildingType.PRIVATE_HOUSE).toBuilder()
                        .houseStyle(HouseStyle.BRICK).width(14).depth(12).floors(floors).floorHeight(fh).seed(3).build();
                BuildingSpec s = SpecValidator.validate(raw, 1000).spec();
                BuildingPlan p = new PrivateHouseStrategy().plan(s);
                assertTrue(p.ops().stream().anyMatch(o -> o.role() == Role.STAIRS || o.role() == Role.STAIR_SNOW), "лестница " + floors + "/" + fh);
                assertTrue(topFloorReachable(p, s), "верхний этаж достижим " + floors + " эт., высота " + fh);
            }
        }
    }

    @Test
    void panelEntrancesHaveStairFlightsBetweenAllFloors() {
        BuildingSpec raw = BuildingSpec.defaultsFor(BuildingType.PANEL_BLOCK).toBuilder()
                .width(48).depth(12).floors(5).floorHeight(5).seed(1).build();
        BuildingSpec s = SpecValidator.validate(raw, 1000).spec();
        BuildingPlan p = new PanelBlockStrategy().plan(s);
        long stairs = p.ops().stream().filter(o -> o.role() == Role.STAIRS && o.variant() != dev.anti.core.Variant.STAIRS_TOP && o.pos().z() < p.margin() + s.depth()).count();
        assertTrue(stairs >= 3L * (s.floors() - 1) * s.floorHeight(), "по маршу на этаж в каждом из трёх подъездов: " + stairs);
        assertTrue(topFloorReachable(p, s), "верхний этаж достижим по лестнице");
    }

    @Test
    void villaAndLetterHousesHaveReachableUpperFloors() {
        BuildingSpec villa = SpecValidator.validate(BuildingSpec.defaultsFor(BuildingType.PRIVATE_HOUSE).toBuilder()
                .houseStyle(HouseStyle.MEDITERRANEAN).width(31).depth(16).floors(2).seed(4).build(), 1000).spec();
        assertTrue(topFloorReachable(new PrivateHouseStrategy().plan(villa), villa), "вилла");
        for (FootprintShape shape : new FootprintShape[] {FootprintShape.U_SHAPE, FootprintShape.T_SHAPE, FootprintShape.SH_SHAPE}) {
            BuildingSpec s = SpecValidator.validate(BuildingSpec.defaultsFor(BuildingType.PRIVATE_HOUSE).toBuilder()
                    .shape(shape).width(28).depth(24).floors(2).seed(4).build(), 1000).spec();
            assertTrue(topFloorReachable(new PrivateHouseStrategy().plan(s), s), "форма " + shape);
        }
    }

    @Test
    void privateHouseStairIsASingleNarrowFlight() {
        BuildingSpec s = SpecValidator.validate(BuildingSpec.defaultsFor(BuildingType.PRIVATE_HOUSE).toBuilder()
                .houseStyle(HouseStyle.BRICK).width(14).depth(12).floors(2).seed(3).build(), 1000).spec();
        BuildingPlan p = new PrivateHouseStrategy().plan(s);
        long stairs = p.ops().stream().filter(o -> o.role() == Role.STAIRS && o.variant() != dev.anti.core.Variant.STAIRS_TOP).count();
        assertEquals(s.floorHeight(), stairs, "один марш шириной в блок");
    }

    @Test
    void everyFloorHeightGetsAStairInPrivateHousesAndPanels() {
        for (int fh = 4; fh <= 8; fh++) {
            BuildingSpec h = SpecValidator.validate(BuildingSpec.defaultsFor(BuildingType.PRIVATE_HOUSE).toBuilder()
                    .houseStyle(HouseStyle.BRICK).width(14).depth(12).floors(2).floorHeight(fh).seed(3).build(), 1000).spec();
            assertTrue(topFloorReachable(new PrivateHouseStrategy().plan(h), h), "частный дом, высота этажа " + fh);
            BuildingSpec p = SpecValidator.validate(BuildingSpec.defaultsFor(BuildingType.PANEL_BLOCK).toBuilder()
                    .width(48).depth(12).floors(3).floorHeight(fh).seed(1).build(), 1000).spec();
            assertTrue(topFloorReachable(new PanelBlockStrategy().plan(p), p), "панелька, высота этажа " + fh);
        }
    }

    @Test
    void panelStairsStandAgainstTheBackWallAtTheEntranceAxis() {
        BuildingSpec s = SpecValidator.validate(BuildingSpec.defaultsFor(BuildingType.PANEL_BLOCK).toBuilder()
                .width(48).depth(14).floors(3).floorHeight(5).seed(1).build(), 1000).spec();
        BuildingPlan p = new PanelBlockStrategy().plan(s);
        int m = p.margin();
        int backWall = m + 1;
        int minZ = Integer.MAX_VALUE;
        for (BlockOp o : p.ops()) {
            if (o.role() == Role.STAIRS && o.pos().z() < m + s.depth() - 2) {
                minZ = Math.min(minZ, o.pos().z());
            }
        }
        assertTrue(minZ <= backWall + 3, "лестница у задней стены, а не в середине зала: z=" + (minZ - m));
    }

    @Test
    void panelFlightsTurnBy180DegreesWithTwoWideMarches() {
        BuildingSpec s = SpecValidator.validate(BuildingSpec.defaultsFor(BuildingType.PANEL_BLOCK).toBuilder()
                .width(48).depth(14).floors(3).floorHeight(5).seed(1).build(), 1000).spec();
        BuildingPlan p = new PanelBlockStrategy().plan(s);
        long stairs = p.ops().stream().filter(o -> o.role() == Role.STAIRS && o.variant() != dev.anti.core.Variant.STAIRS_TOP && o.pos().z() < p.margin() + s.depth()).count();
        assertEquals(3L * 2 * 2 * s.floorHeight(), stairs, "два марша шириной 2 на этаж в каждом из трёх подъездов");
        boolean south = p.ops().stream().anyMatch(o -> o.role() == Role.STAIRS && o.facing() == Facing.SOUTH);
        assertTrue(south, "обратный марш идёт на юг");
    }

    @Test
    void spiralStairsFromSamplesHaveOneSnowAndCarpetOnTheGroundFloorAndAreWalkable() {
        for (int seed : new int[] {3, 9}) {
            BuildingSpec raw = BuildingSpec.defaultsFor(BuildingType.PRIVATE_HOUSE).toBuilder()
                    .houseStyle(HouseStyle.BRICK).width(16).depth(14).floors(3).floorHeight(4).seed(seed).build();
            BuildingSpec s = SpecValidator.validate(raw, 1000).spec();
            BuildingPlan p = new PrivateHouseStrategy().plan(s);
            assertEquals(1, p.ops().stream().filter(o -> o.role() == Role.STAIR_SNOW).count(), "снег только на первом этаже, seed " + seed);
            assertEquals(1, p.ops().stream().filter(o -> o.role() == Role.STAIR_CARPET).count(), "ковёр один, seed " + seed);
            assertTrue(topFloorReachable(p, s), "по винтовой лестнице можно подняться, seed " + seed);
        }
    }
}
