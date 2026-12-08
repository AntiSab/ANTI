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

/** Ступени перед входом японского дома стоят вплотную к помосту, а не отдельно от него с пустым блоком между ними. */
class JapaneseEntranceTest {
    @Test
    void stepsTouchTheDeck() {
        for (FootprintShape shape : new FootprintShape[] {FootprintShape.BOX, FootprintShape.L_SHAPE, FootprintShape.U_SHAPE}) {
            for (int[] size : new int[][] {{12, 9}, {16, 12}, {26, 20}}) {
                for (int floors = 1; floors <= 2; floors++) {
                    BuildingSpec raw = BuildingSpec.defaultsFor(BuildingType.PRIVATE_HOUSE).toBuilder().houseStyle(HouseStyle.JAPANESE)
                            .shape(shape).roofShape(RoofShape.HIP).width(size[0]).depth(size[1]).floors(floors).seed(11).build();
                    BuildingPlan p = new PrivateHouseStrategy().plan(SpecValidator.validate(raw, 1000).spec());
                    Map<Pos, BlockOp> at = new HashMap<>();
                    p.ops().forEach(o -> at.put(o.pos(), o));
                    int steps = 0;
                    for (BlockOp o : p.ops()) {
                        if (o.role() != Role.PORCH_STAIRS) {
                            continue;
                        }
                        steps++;
                        // ступень поднимается к дому: за ней по направлению подъёма стоит помост, ступень или стена
                        BlockOp behind = at.get(o.pos().add(o.facing().dx, 0, o.facing().dz));
                        String what = shape + " " + size[0] + "x" + size[1] + " " + floors + " эт.: ступень " + o.pos();
                        assertTrue(behind != null && behind.role() != Role.AIR, what + " оторвана от помоста");
                    }
                    assertTrue(steps >= 3, shape + " " + size[0] + "x" + size[1] + ": ступеней у входа нет");
                }
            }
        }
    }
}
