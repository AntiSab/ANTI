package dev.anti.architecture;

import dev.anti.config.*;
import dev.anti.core.BlockOp;
import dev.anti.core.BuildingPlan;
import dev.anti.core.Role;
import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;

class EntranceSameTypeTest {
    /** Профиль входной группы: клетки вокруг двери относительно неё. */
    private static Set<String> around(BuildingPlan p, BlockOp door, int margin, int depth) {
        Set<String> out = new TreeSet<>();
        for (BlockOp o : p.ops()) {
            boolean porch = o.role() == Role.FOUNDATION || o.role() == Role.FACADE_PRIMARY || o.role() == Role.PORCH_STAIRS || o.role() == Role.MODERN_STAIRS
                    || o.role() == Role.WINDOW_PANE || o.role() == Role.WINDOW || o.role() == Role.WALL_POST;
            if (porch && o.pos().z() > door.pos().z() && o.pos().z() <= door.pos().z() + 6 && Math.abs(o.pos().x() - door.pos().x()) <= 5
                    && o.pos().y() >= door.pos().y() - 2 && o.pos().y() < door.pos().y()) { // площадка и ступени: выше элементы могут занять кондиционеры и окна
                out.add((o.pos().x() - door.pos().x()) + "," + o.pos().y() + "," + (o.pos().z() - door.pos().z()) + "," + o.role() + o.variant());
            }
        }
        return out;
    }

    @Test
    void everyEntranceOfOneBuildingHasTheSameType() {
        for (int seed = 1; seed <= 6; seed++) {
            BuildingSpec raw = BuildingSpec.defaultsFor(BuildingType.PANEL_BLOCK).toBuilder().buildingStyle(BuildingStyle.EUROPEAN_PANEL)
                    .width(96).depth(14).floors(4).seed(seed).build();
            BuildingSpec s = SpecValidator.validate(raw, 1000).spec();
            BuildingPlan p = new PanelBlockStrategy().plan(s);
            var doors = p.ops().stream().filter(o -> o.role() == Role.DOOR && o.variant() == dev.anti.core.Variant.DOOR_LOWER).toList();
            Set<String> first = around(p, doors.get(0), p.margin(), s.depth());
            for (BlockOp door : doors) {
                assertEquals(first, around(p, door, p.margin(), s.depth()), "seed " + seed + ": входы разных типов");
            }
        }
    }
}
