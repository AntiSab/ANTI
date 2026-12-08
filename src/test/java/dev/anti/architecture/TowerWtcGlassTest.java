package dev.anti.architecture;

import dev.anti.config.*;
import dev.anti.core.BlockOp;
import dev.anti.core.BuildingPlan;
import dev.anti.core.Role;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** Квадрат в восьмигранник (1 WTC): стены этажей целиком стеклянные, без бетонных стоек на скошенных гранях. */
class TowerWtcGlassTest {
    @Test
    void wtcWallsAreAllGlass() {
        BuildingSpec raw = BuildingSpec.defaultsFor(BuildingType.MODERN_TOWER).toBuilder().interiorMode(dev.anti.config.InteriorMode.SHELL).buildingStyle(BuildingStyle.TOWER_WTC)
                .width(25).depth(25).floors(20).floorHeight(4).seed(5).build();
        BuildingSpec spec = SpecValidator.validate(raw, 1000).spec();
        BuildingPlan p = new ModernTowerStrategy().plan(spec);
        int glass = 0, solid = 0;
        // средние этажи (без входной группы и венчания), клетки между перекрытиями
        for (BlockOp o : p.ops()) {
            int y = o.pos().y();
            int rel = y - spec.foundationDepth();
            if (rel < 3 * 4 || rel > 15 * 4 || rel % 4 == 0) {
                continue;
            }
            if (o.role() == Role.WINDOW) {
                glass++;
            } else if (o.role() == Role.STRUCTURE || o.role() == Role.FACADE_PRIMARY || o.role() == Role.FACADE_SECONDARY) {
                solid++;
            }
        }
        assertTrue(glass > 0 && solid * 20 < glass, "стекла " + glass + ", глухих блоков " + solid);
    }
}
