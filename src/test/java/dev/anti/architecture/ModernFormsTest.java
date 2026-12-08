package dev.anti.architecture;

import dev.anti.config.*;
import dev.anti.core.BlockOp;
import dev.anti.core.BuildingPlan;
import dev.anti.core.Pos;
import dev.anti.core.Role;
import dev.anti.core.Variant;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** Модерн по образцам игрока: наружная лестница на террасу и башенка-акцент над кровлей встречаются и не ломают дом. */
class ModernFormsTest {
    private static BuildingPlan plan(int seed, int w, int d, int floors) {
        BuildingSpec raw = BuildingSpec.defaultsFor(BuildingType.PRIVATE_HOUSE).toBuilder().width(w).depth(d).floors(floors)
                .floorHeight(5).houseStyle(HouseStyle.MODERN_CUBE).roofShape(RoofShape.FLAT).seed(seed).build();
        return new PrivateHouseStrategy().plan(SpecValidator.validate(raw, 1000).spec());
    }

    @Test
    void exteriorStairsAndTowersAppearAndStairsAreWalkable() {
        int stairs = 0, towers = 0;
        for (int seed = 1; seed <= 40; seed++) {
            BuildingPlan p = plan(seed, 18 + seed % 6, 14 + seed % 4, 2 + seed % 2);
            Map<Pos, BlockOp> at = new HashMap<>();
            for (BlockOp o : p.ops()) {
                at.put(o.pos(), o);
            }
            boolean hasStair = false;
            for (BlockOp o : p.ops()) {
                if (o.role() != Role.MODERN_STAIRS || o.variant() != Variant.NONE) {
                    continue;
                }
                hasStair = true;
                for (int dy = 1; dy <= 2; dy++) {
                    BlockOp above = at.get(new Pos(o.pos().x(), o.pos().y() + dy, o.pos().z()));
                    assertTrue(above == null || above.role() == Role.AIR || above.role() == Role.MODERN_STAIRS,
                            "seed " + seed + ": над ступенью " + o.pos() + " стоит " + above);
                }
            }
            if (hasStair) {
                stairs++;
            }
            int roofY = 5 * (2 + seed % 2) + 2; // перекрытие над верхним этажом (фундамент не выше двух блоков)
            long towerGlass = p.ops().stream().filter(o -> o.role() == Role.WINDOW && o.pos().y() > roofY).count();
            if (towerGlass > 0) {
                towers++;
            }
        }
        assertTrue(stairs >= 3, "наружных лестниц: " + stairs);
        assertTrue(towers >= 3, "башенок: " + towers);
    }
}
