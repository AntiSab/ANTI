package dev.anti.architecture;

import dev.anti.config.*;
import dev.anti.core.BuildingPlan;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CornerRoundingTest {
    private static int blocks(BuildingType type, CornerStyle style, int radius, int mask) {
        BuildingSpec raw = BuildingSpec.defaultsFor(type).toBuilder().width(30).depth(30).floors(6)
                .cornerStyle(style).cornerRadius(radius).cornerMask(mask).interiorMode(InteriorMode.SHELL).seed(3).build();
        BuildingSpec s = SpecValidator.validate(raw, 1000).spec();
        assertEquals(style, s.cornerStyle());
        BuildingPlan p = (type == BuildingType.MODERN_TOWER ? new ModernTowerStrategy() : new PanelBlockStrategy()).plan(s);
        return p.ops().size();
    }

    @Test
    void roundingRemovesBlocksAndMoreCornersRemoveMore() {
        for (BuildingType type : new BuildingType[] {BuildingType.MODERN_TOWER, BuildingType.PANEL_BLOCK}) {
            int straight = blocks(type, CornerStyle.STRAIGHT, 0, 15);
            int one = blocks(type, CornerStyle.ROUNDED, 5, CornerSet.NW.mask());
            int two = blocks(type, CornerStyle.ROUNDED, 5, CornerSet.NW_NE.mask());
            int three = blocks(type, CornerStyle.ROUNDED, 5, CornerSet.NO_SW.mask());
            int four = blocks(type, CornerStyle.ROUNDED, 5, CornerSet.ALL.mask());
            assertTrue(one < straight && two < one && three < two && four < three, type + ": " + straight + " " + one + " " + two + " " + three + " " + four);
            assertTrue(blocks(type, CornerStyle.CHAMFER, 5, 15) < straight);
        }
    }

    @Test
    void cutOnlyAffectsTheChosenCorner() {
        assertTrue(CornerCut.removed(0, 0, 20, 20, CornerStyle.ROUNDED, 5, CornerSet.NW.mask()));
        assertFalse(CornerCut.removed(19, 0, 20, 20, CornerStyle.ROUNDED, 5, CornerSet.NW.mask()));
        assertFalse(CornerCut.removed(10, 10, 20, 20, CornerStyle.ROUNDED, 5, CornerSet.ALL.mask()));
    }
}
