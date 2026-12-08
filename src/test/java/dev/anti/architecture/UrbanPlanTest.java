package dev.anti.architecture;

import dev.anti.config.BuildingSpec;
import dev.anti.config.BuildingType;
import dev.anti.core.BlockOp;
import dev.anti.core.BuildingPlan;
import dev.anti.core.Pos;
import dev.anti.core.Role;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class UrbanPlanTest {
    @Test
    void panelBlockIsRegisteredAndProducesValidPlan() {
        BuildingSpec s = BuildingSpec.defaultsFor(BuildingType.PANEL_BLOCK);
        BuildingPlan p = new PanelBlockStrategy().plan(s);
        assertTrue(p.solidCount() > 0);
        assertTrue(p.ops().stream().anyMatch(o -> o.role() == Role.WINDOW));
        assertTrue(p.ops().stream().anyMatch(o -> o.role() == Role.DOOR));
        assertInsideAndUnique(p);
    }

    @Test
    void panelBlockHasEntrancesEveryFifteenBlocks() {
        BuildingSpec s = BuildingSpec.defaultsFor(BuildingType.PANEL_BLOCK).toBuilder()
                .width(48).depth(12).floors(5).floorHeight(4).build();
        BuildingPlan p = new PanelBlockStrategy().plan(s);
        var lowerDoors = p.ops().stream()
                .filter(o -> o.role() == Role.DOOR && o.variant() == dev.anti.core.Variant.DOOR_LOWER)
                .toList();
        assertEquals(3, lowerDoors.size(), "48-block panel house should have three entrances");
        var xs = lowerDoors.stream().map(o -> o.pos().x()).sorted().toList();
        assertEquals(15, xs.get(1) - xs.get(0), "entrance spacing should be 15 blocks");
        assertEquals(15, xs.get(2) - xs.get(1), "entrance spacing should be 15 blocks");
        assertTrue(p.ops().stream().filter(o -> o.role() == Role.STAIRS && o.pos().z() < p.margin() + 12).count() >= 3 * 3 * 4,
                "each entrance has a stair flight inside");
        assertInsideAndUnique(p);
    }

    @Test
    void everyPanelEntranceHasPorchAndOptionalCanopy() {
        BuildingSpec s = BuildingSpec.defaultsFor(BuildingType.PANEL_BLOCK).toBuilder()
                .width(48).depth(12).floors(5).floorHeight(4).build();
        BuildingPlan p = new PanelBlockStrategy().plan(s);
        var doors = p.ops().stream()
                .filter(o -> o.role() == Role.DOOR && o.variant() == dev.anti.core.Variant.DOOR_LOWER)
                .toList();
        assertEquals(3, doors.size());
        for (var door : doors) {
            int cx = door.pos().x();
            int outsideZ = s.depth() + p.margin();
            // площадка по образцу игрока (кладка, плиты или ступени) либо прежняя плита-крыльцо
            assertTrue(p.ops().stream().anyMatch(o -> (o.role() == Role.BALCONY_FLOOR || o.role() == Role.FOUNDATION
                    || o.role() == Role.PORCH_STAIRS || o.role() == Role.MODERN_STAIRS || o.role() == Role.FACADE_PRIMARY
                    || o.role() == Role.WALL_POST || o.role() == Role.STRUCTURE)
                    && Math.abs(o.pos().x() - cx) <= 3
                    && o.pos().z() >= outsideZ - 1 && o.pos().z() <= outsideZ + 6),
                    "each first-floor entrance needs its own porch");
        }
        assertInsideAndUnique(p);
    }

    @Test
    void towerIsRegisteredAndProducesTallPlan() {
        BuildingSpec s = BuildingSpec.defaultsFor(BuildingType.MODERN_TOWER);
        BuildingPlan p = new ModernTowerStrategy().plan(s);
        assertTrue(p.sizeY() >= s.bodyHeight());
        assertTrue(p.ops().stream().anyMatch(o -> o.role() == Role.WINDOW));
        assertTrue(p.ops().stream().anyMatch(o -> o.role() == Role.ROOF_BLOCK));
        assertInsideAndUnique(p);
    }

    @Test
    void modernTowerFacadeIsMostlyGlass() {
        BuildingSpec s = BuildingSpec.defaultsFor(BuildingType.MODERN_TOWER).toBuilder().interiorMode(dev.anti.config.InteriorMode.SHELL).build();
        BuildingPlan p = new ModernTowerStrategy().plan(s);
        long facadeCells = p.ops().stream().filter(o -> o.role() == Role.WINDOW
                || o.role() == Role.FACADE_PRIMARY || o.role() == Role.FACADE_SECONDARY).count();
        long glassCells = p.ops().stream().filter(o -> o.role() == Role.WINDOW).count();
        assertTrue(facadeCells > 0);
        assertTrue(glassCells * 2 >= facadeCells, "at least half of facade-role blocks should be glass");
    }


    @Test
    void buildingStyleChangesFacadeGeometryAndTownhouseEntranceRhythm() {
        BuildingSpec base = BuildingSpec.defaultsFor(BuildingType.PANEL_BLOCK).toBuilder()
                .width(40).depth(12).floors(4).floorHeight(4).build();
        BuildingPlan classic = new PanelBlockStrategy().plan(base);
        BuildingPlan townhouses = new PanelBlockStrategy().plan(base.toBuilder()
                .buildingStyle(dev.anti.config.BuildingStyle.TOWNHOUSES).build());
        long classicDoors = classic.ops().stream().filter(o -> o.role() == Role.DOOR
                && o.variant() == dev.anti.core.Variant.DOOR_LOWER).count();
        long townhouseDoors = townhouses.ops().stream().filter(o -> o.role() == Role.DOOR
                && o.variant() == dev.anti.core.Variant.DOOR_LOWER).count();
        assertNotEquals(classicDoors, townhouseDoors, "townhouse style should generate repeated unit entrances");
        assertTrue(townhouses.ops().stream().anyMatch(o -> o.role() == Role.STRUCTURE),
                "townhouse style should add visible section dividers");
    }

    @Test
    void panelBlockHasBlindDecoratedEndWallsAndWindowsOnBothLongFacades() {
        BuildingSpec s = BuildingSpec.defaultsFor(BuildingType.PANEL_BLOCK);
        BuildingPlan p = new PanelBlockStrategy().plan(s);
        int margin = p.margin();
        int leftX = margin;
        int rightX = margin + s.width() - 1;
        assertFalse(p.ops().stream().anyMatch(o -> o.role() == Role.WINDOW
                && (o.pos().x() == leftX || o.pos().x() == rightX)), "panel end walls should have no windows");
        assertTrue(p.ops().stream().anyMatch(o -> o.role() == Role.WINDOW && o.pos().z() == margin));
        assertTrue(p.ops().stream().anyMatch(o -> o.role() == Role.WINDOW && o.pos().z() == margin + s.depth() - 1));
        assertTrue(p.ops().stream().anyMatch(o -> o.role() == Role.FACADE_SECONDARY
                && (o.pos().x() == leftX || o.pos().x() == rightX)), "end walls should have decorative panel pattern");
    }

    @Test
    void panelBalconiesHaveDoorsTopSlabsAndAppearOnFrontAndBack() {
        BuildingSpec s = BuildingSpec.defaultsFor(BuildingType.PANEL_BLOCK).toBuilder()
                .balconies(dev.anti.config.BalconyPattern.ALL).balconyChance(100).build();
        BuildingPlan p = new PanelBlockStrategy().plan(s);
        int margin = p.margin();
        assertTrue(p.ops().stream().anyMatch(o -> o.role() == Role.BALCONY_DOOR));
        assertTrue(p.ops().stream().anyMatch(o -> o.role() == Role.BALCONY_FLOOR
                && o.variant() == dev.anti.core.Variant.SLAB_TOP));
        assertTrue(p.ops().stream().anyMatch(o -> o.role() == Role.BALCONY_FLOOR && o.pos().z() < margin));
        assertTrue(p.ops().stream().anyMatch(o -> o.role() == Role.BALCONY_FLOOR && o.pos().z() >= margin + s.depth()));
    }

    @Test
    void modernTowerNeverGeneratesBalconies() {
        BuildingPlan p = new ModernTowerStrategy().plan(BuildingSpec.defaultsFor(BuildingType.MODERN_TOWER));
        assertFalse(p.ops().stream().anyMatch(o -> o.role() == Role.BALCONY_DOOR
                || o.role() == Role.BALCONY_FLOOR || o.role() == Role.BALCONY_RAILING));
    }

    @Test
    void bothStrategiesAreAvailableFromRegistry() {
        assertTrue(Strategies.forType(BuildingType.PANEL_BLOCK).isPresent());
        assertTrue(Strategies.forType(BuildingType.MODERN_TOWER).isPresent());
    }

    @Test
    void specialFootprintsDoNotProduceDuplicateOperations() {
        BuildingSpec panel = BuildingSpec.defaultsFor(BuildingType.PANEL_BLOCK).toBuilder()
                .shape(dev.anti.config.FootprintShape.L_SHAPE).width(30).depth(14)
                .roofShape(dev.anti.config.RoofShape.FLAT).build();
        BuildingSpec tower = BuildingSpec.defaultsFor(BuildingType.MODERN_TOWER).toBuilder()
                .shape(dev.anti.config.FootprintShape.PODIUM_TOWER).width(24).depth(24).floors(12).build();
        assertInsideAndUnique(new PanelBlockStrategy().plan(panel));
        assertInsideAndUnique(new ModernTowerStrategy().plan(tower));
    }

    private static void assertInsideAndUnique(BuildingPlan p) {
        Set<Pos> seen = new HashSet<>();
        for (BlockOp op : p.ops()) {
            assertTrue(seen.add(op.pos()), "duplicate operation at " + op.pos());
            assertTrue(op.pos().x() >= 0 && op.pos().x() < p.sizeX());
            assertTrue(op.pos().y() >= 0 && op.pos().y() < p.sizeY());
            assertTrue(op.pos().z() >= 0 && op.pos().z() < p.sizeZ());
        }
    }
}
