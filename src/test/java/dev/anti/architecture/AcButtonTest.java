package dev.anti.architecture;

import dev.anti.config.BuildingSpec;
import dev.anti.config.BuildingType;
import dev.anti.config.ElementDensity;
import dev.anti.config.SpecValidator;
import dev.anti.core.BlockOp;
import dev.anti.core.BuildingPlan;
import dev.anti.core.Facing;
import dev.anti.core.Pos;
import dev.anti.core.Role;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Решётка кондиционера панельного дома (кнопка): прижата к самому блоку и не поворачивается при постройке второй раз. */
class AcButtonTest {
    @Test
    void buttonSitsOnTheFrontOfTheAcUnit() {
        int buttons = 0;
        for (int seed = 1; seed <= 4; seed++) {
            BuildingSpec s = SpecValidator.validate(BuildingSpec.defaultsFor(BuildingType.PANEL_BLOCK).toBuilder()
                    .acDensity(ElementDensity.HIGH).seed(seed).build(), 1000).spec();
            BuildingPlan p = new PanelBlockStrategy().plan(s);
            Map<Pos, BlockOp> at = new HashMap<>();
            p.ops().forEach(o -> at.put(o.pos(), o));
            for (BlockOp o : p.ops()) {
                if (o.role() != Role.FURNITURE || o.variantKey() == 0 || !RoomTemplates.state(o.variantKey()).startsWith("minecraft:polished_blackstone_button[")) {
                    continue;
                }
                buttons++;
                // точный блок поворачивается на сторону клетки: у кнопки она северная, сторона — в самом состоянии
                assertEquals(Facing.NORTH, o.facing(), "кнопка повернётся при постройке ещё раз");
                String st = RoomTemplates.state(o.variantKey());
                Facing face = Facing.valueOf(st.replaceAll(".*facing=([a-z]+).*", "$1").toUpperCase(Locale.ROOT));
                BlockOp behind = at.get(o.pos().add(-face.dx, 0, -face.dz));
                assertTrue(behind != null && behind.role() == Role.AC_UNIT, "кнопка не на кондиционере: " + o.pos() + " " + st);
            }
        }
        assertTrue(buttons > 0, "нет решёток на кондиционерах");
    }
}
