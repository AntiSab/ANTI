package dev.anti.architecture;

import dev.anti.config.*;
import dev.anti.core.BlockOp;
import dev.anti.core.BuildingPlan;
import dev.anti.core.Pos;
import dev.anti.core.Role;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** Входные группы из образцов: столбы и прутья стоят на площадке, без зазора над полом. */
class EntranceGroundTest {
    @Test
    void entranceRailsAndPostsStandOnSomething() {
        for (int seed : java.util.stream.IntStream.concat(java.util.stream.IntStream.of(0xCCC089), java.util.stream.IntStream.rangeClosed(1, 60)).toArray()) {
            BuildingSpec spec = SpecValidator.validate(BuildingSpec.defaultsFor(BuildingType.PANEL_BLOCK).toBuilder()
                    .width(48).depth(12).floors(5).floorHeight(5).seed(seed).build(), 1000).spec();
            BuildingPlan p = new PanelBlockStrategy().plan(spec);
            int m = p.margin();
            Map<Pos, BlockOp> at = new HashMap<>();
            for (BlockOp o : p.ops()) {
                at.put(o.pos(), o);
            }
            int doorY = p.ops().stream().filter(o -> o.role() == Role.DOOR).mapToInt(o -> o.pos().y()).min().orElse(0);
            for (BlockOp o : p.ops()) {
                boolean rail = o.role() == Role.BALCONY_RAILING || o.role() == Role.WALL_POST || o.role() == Role.WINDOW_PANE;
                // перед фасадом на высоте первого этажа, не часть балкона
                if (!rail || o.variantKey() != 0 || o.pos().y() < doorY || o.pos().y() > doorY + 2 || o.pos().z() - m < spec.depth()) {
                    continue;
                }
                BlockOp below = at.get(o.pos().add(0, -1, 0));
                assertTrue(below != null && below.role() != Role.AIR,
                        "seed " + seed + ": " + o.role() + " входной группы висит над пустотой " + o.pos());
            }
        }
    }

    /** Перед входной дверью свободно на высоту двери: подоконники витрин и декор не перекрывают проход (seed игрока E73F46). */
    @Test
    void nothingBlocksTheEntranceDoor() {
        for (BuildingStyle style : BuildingStyle.values()) {
            if (style.isTower()) {
                continue;
            }
            for (int seed : new int[] {0xE73F46, 1, 2, 3, 4, 5}) {
                for (int fh : new int[] {4, 5}) {
                    BuildingSpec spec = SpecValidator.validate(BuildingSpec.defaultsFor(BuildingType.PANEL_BLOCK).toBuilder()
                            .buildingStyle(style).width(52).depth(23).floors(5).floorHeight(fh).facadeMode(FacadeMode.PLAIN)
                            .seed(seed).build(), 1000).spec();
                    BuildingPlan p = new PanelBlockStrategy().plan(spec);
                    Map<Pos, BlockOp> at = new HashMap<>();
                    for (BlockOp o : p.ops()) {
                        at.put(o.pos(), o);
                    }
                    for (BlockOp o : p.ops()) {
                        if (o.role() != Role.DOOR || o.variant() != dev.anti.core.Variant.DOOR_LOWER) {
                            continue;
                        }
                        var out = o.facing().opposite();
                        for (int dy = 0; dy <= 1; dy++) {
                            BlockOp c = at.get(o.pos().add(out.dx, dy, out.dz));
                            assertTrue(c == null || c.role() == Role.AIR || c.role() == Role.DOOR,
                                    style + " seed " + Integer.toHexString(seed) + " fh " + fh + ": перед дверью " + o.pos() + " стоит " + c);
                        }
                    }
                }
            }
        }
    }
}
