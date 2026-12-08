package dev.anti.architecture;

import dev.anti.config.*;
import dev.anti.core.BlockOp;
import dev.anti.core.BuildingPlan;
import dev.anti.core.Role;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SkyscraperShapesTest {
    private static BuildingSpec spec(BuildingStyle style, FootprintShape shape, int w, int d, int floors, RoofShape roof) {
        BuildingSpec raw = BuildingSpec.defaultsFor(BuildingType.MODERN_TOWER).toBuilder().buildingStyle(style).shape(shape)
                .width(w).depth(d).floors(floors).roofShape(roof).seed(11).build();
        ValidationResult r = SpecValidator.validate(raw, 1000);
        assertEquals(style, r.spec().buildingStyle(), style + " отвергнут валидатором");
        assertEquals(shape, r.spec().shape());
        return r.spec();
    }

    private static BuildingPlan plan(BuildingStyle style, int w, int d, int floors) {
        return new ModernTowerStrategy().plan(spec(style, FootprintShape.BOX, w, d, floors, RoofShape.FLAT));
    }

    @Test
    void everySkyscraperStyleBuildsGlassAtSeveralSizes() {
        int[][] sizes = {{14, 14, 5}, {24, 24, 20}, {40, 30, 45}};
        for (BuildingStyle style : BuildingStyle.forType(BuildingType.MODERN_TOWER)) {
            for (int[] s : sizes) {
                BuildingPlan p = plan(style, s[0], s[1], s[2]);
                long windows = p.ops().stream().filter(o -> o.role() == Role.WINDOW).count();
                assertTrue(windows > 0, style + " " + s[0] + "x" + s[1] + "x" + s[2] + ": нет остекления");
                assertTrue(p.ops().size() > 100, style + ": пустой план");
            }
        }
    }

    @Test
    void towersOfferOnlyTowerStylesAndOtherTypesNone() {
        for (BuildingStyle style : BuildingStyle.forType(BuildingType.MODERN_TOWER)) {
            assertTrue(style.isTower());
        }
        for (BuildingStyle style : BuildingStyle.forType(BuildingType.PANEL_BLOCK)) {
            assertFalse(style.isTower());
        }
        assertTrue(BuildingStyle.forType(BuildingType.MODERN_TOWER).length >= 17);
        // чужой стиль исправляется валидатором
        BuildingSpec raw = BuildingSpec.defaultsFor(BuildingType.MODERN_TOWER).toBuilder().buildingStyle(BuildingStyle.KHRUSHCHEV).build();
        assertTrue(SpecValidator.validate(raw, 1000).spec().buildingStyle().isTower());
    }

    @Test
    void oldFootprintShapesAndCrownRoofsStillWorkOnSkyscraperStyles() {
        java.util.List<FootprintShape> shapes = java.util.Arrays.asList(SpecValidator.shapesFor(BuildingType.MODERN_TOWER));
        assertTrue(shapes.contains(FootprintShape.PODIUM_TOWER) && shapes.contains(FootprintShape.TWO_TOWERS));
        for (BuildingStyle style : BuildingStyle.forType(BuildingType.MODERN_TOWER)) {
            for (RoofShape roof : new RoofShape[] {RoofShape.LANTERN, RoofShape.SPIRE, RoofShape.FRAME, RoofShape.HAT,
                    RoofShape.PETALS, RoofShape.TECH_FLOOR}) {
                BuildingSpec s = spec(style, FootprintShape.BOX, 30, 30, 24, roof);
                assertEquals(roof, s.roofShape(), style + " " + roof);
                assertTrue(new ModernTowerStrategy().plan(s).ops().size() > 100);
            }
            for (FootprintShape shape : new FootprintShape[] {FootprintShape.PODIUM_TOWER, FootprintShape.TWO_TOWERS}) {
                assertTrue(new ModernTowerStrategy().plan(spec(style, shape, 30, 24, 20, RoofShape.FLAT)).ops().size() > 100);
            }
        }
    }

    @Test
    void setbackTowerNarrowsWithHeight() {
        BuildingPlan p = plan(BuildingStyle.TOWER_SETBACKS, 30, 30, 40);
        int low = widthAt(p, 4), high = widthAt(p, p.sizeY() - 20);
        assertTrue(high < low, "уступы сужают башню: " + low + " -> " + high);
        assertTrue(widthAt(plan(BuildingStyle.TOWER_TWIN, 40, 24, 40), 4) > 0);
    }

    private static int widthAt(BuildingPlan p, int y) {
        int min = Integer.MAX_VALUE, max = Integer.MIN_VALUE;
        for (BlockOp o : p.ops()) {
            if (o.pos().y() == y) {
                min = Math.min(min, o.pos().x());
                max = Math.max(max, o.pos().x());
            }
        }
        return max < min ? 0 : max - min + 1;
    }
}
