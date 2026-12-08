package dev.anti.architecture;

import dev.anti.config.*;
import dev.anti.core.BuildingPlan;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class EndWallTest {
    private static long muralBlocks(EndWall mode) {
        BuildingSpec raw = BuildingSpec.defaultsFor(BuildingType.PANEL_BLOCK).toBuilder().endWall(mode).seed(7).build();
        BuildingPlan plan = new PanelBlockStrategy().plan(SpecValidator.validate(raw, 1000).spec());
        return plan.ops().stream().filter(o -> o.role().name().startsWith("MURAL")).count();
    }

    @Test
    void plainEndWallHasNoPaintingAndOthersDo() {
        assertEquals(0, muralBlocks(EndWall.PLAIN));
        assertTrue(muralBlocks(EndWall.MURAL) > 0);
        assertTrue(muralBlocks(EndWall.DIGIT) > 0);
    }

    @Test
    void optionTravelsInCommand() {
        var r = SpecOptions.apply(BuildingSpec.defaultsFor(BuildingType.PANEL_BLOCK), "endwall=plain");
        assertTrue(r.ok());
        assertEquals(EndWall.PLAIN, r.spec().endWall());
    }
}
