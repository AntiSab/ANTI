package dev.anti.architecture;

import dev.anti.config.*;
import dev.anti.core.BuildingPlan;
import dev.anti.core.Role;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

class WindowTrimTest {
    private static long accent(BuildingPlan p, Role role) {
        return p.ops().stream().filter(o -> o.role() == role).count();
    }

    @Test
    void trimAddsFramesAroundWindowsForHousesAndPanels() {
        for (int seed = 1; seed <= 8; seed++) {
            BuildingSpec house = SpecValidator.validate(BuildingSpec.defaultsFor(BuildingType.PRIVATE_HOUSE).toBuilder()
                    .houseStyle(HouseStyle.BRICK).decor(DecorStyle.TRIM).width(16).depth(12).floors(2).seed(seed).build(), 1000).spec();
            BuildingSpec plain = house.toBuilder().decor(DecorStyle.NONE).build();
            BuildingPlan with = new PrivateHouseStrategy().plan(house), without = new PrivateHouseStrategy().plan(plain);
            assertTrue(with.ops().size() > without.ops().size() + 20, "дом, seed " + seed + ": наличников нет");
            BuildingSpec panel = SpecValidator.validate(BuildingSpec.defaultsFor(BuildingType.PANEL_BLOCK).toBuilder()
                    .decor(DecorStyle.TRIM).seed(seed).build(), 1000).spec();
            BuildingPlan pp = new PanelBlockStrategy().plan(panel), pn = new PanelBlockStrategy().plan(panel.toBuilder().decor(DecorStyle.NONE).build());
            assertTrue(pp.ops().size() > pn.ops().size() + 20, "панелька, seed " + seed + ": наличников нет");
        }
    }
}
