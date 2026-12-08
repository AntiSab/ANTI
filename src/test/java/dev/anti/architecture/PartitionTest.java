package dev.anti.architecture;

import dev.anti.config.*;
import dev.anti.core.BuildingPlan;
import dev.anti.core.Role;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

class PartitionTest {
    @Test
    void entrancesOfAPanelHouseAreSeparatedByAnInnerWall() {
        BuildingSpec s = SpecValidator.validate(BuildingSpec.defaultsFor(BuildingType.PANEL_BLOCK).toBuilder()
                .width(48).depth(12).floors(5).seed(2).build(), 1000).spec();
        BuildingPlan p = new PanelBlockStrategy().plan(s);
        List<Integer> doorsX = p.ops().stream().filter(o -> o.role() == Role.DOOR && o.variant() == dev.anti.core.Variant.DOOR_LOWER)
                .map(o -> o.pos().x()).sorted().toList();
        assertTrue(doorsX.size() >= 2);
        int mid = (doorsX.get(0) + doorsX.get(1)) / 2;
        int m = p.margin();
        // в середине между входами стоит сплошная стена от фасада до задней стены на втором этаже
        long wall = p.ops().stream().filter(o -> o.pos().x() == mid && o.pos().y() == s.foundationDepth() + s.floorHeight() + 2
                && o.pos().z() > m + 2 && o.pos().z() < m + s.depth() - 3).count();
        assertTrue(wall >= s.depth() - 7, "внутренняя стена между подъездами: " + wall);
    }
}
