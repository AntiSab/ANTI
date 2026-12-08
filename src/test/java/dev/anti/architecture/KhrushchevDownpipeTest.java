package dev.anti.architecture;

import dev.anti.config.*;
import dev.anti.core.BlockOp;
import dev.anti.core.BuildingPlan;
import dev.anti.core.Pos;
import dev.anti.core.Role;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Хрущёвка: редкие водосточные трубы из каменной ограды — сплошные от земли до крыши, не перед окнами. */
class KhrushchevDownpipeTest {
    @Test
    void rarePipesFromGroundToRoof() {
        for (int seed = 1; seed <= 10; seed++) {
            for (int width : new int[] {40, 85}) {
                BuildingSpec spec = SpecValidator.validate(BuildingSpec.defaultsFor(BuildingType.PANEL_BLOCK).toBuilder()
                        .buildingStyle(BuildingStyle.KHRUSHCHEV).width(width).depth(12).floors(5).floorHeight(5)
                        .decor(DecorStyle.SILLS).seed(seed).build(), 1000).spec();
                BuildingPlan p = new PanelBlockStrategy().plan(spec);
                Map<Pos, BlockOp> at = new HashMap<>();
                Map<Long, Integer> columns = new HashMap<>();
                for (BlockOp o : p.ops()) {
                    at.put(o.pos(), o);
                    if (o.role() == Role.WALL_POST && o.variantKey() == 0) { // трубы; столбики балконов — с ключом балкона
                        columns.merge(((long) o.pos().x() << 32) | (o.pos().z() & 0xffffffffL), 1, Integer::sum);
                    }
                }
                // столбики козырьков входных групп (та же роль и ключ) — короче этажа, это не трубы
                columns.values().removeIf(h -> h < spec.floorHeight());
                assertTrue(columns.size() >= 4, "seed " + seed + " w" + width + ": труб " + columns.size());
                assertTrue(columns.size() <= width / 8, "seed " + seed + " w" + width + ": труб слишком много: " + columns.size());
                int height = columns.values().iterator().next();
                for (int h : columns.values()) {
                    assertEquals(height, h, "seed " + seed + ": трубы разной высоты, где-то разрыв");
                }
                for (BlockOp o : p.ops()) {
                    if (o.role() != Role.WALL_POST || o.variantKey() != 0
                            || !columns.containsKey(((long) o.pos().x() << 32) | (o.pos().z() & 0xffffffffL))) {
                        continue;
                    }
                    for (int[] n : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                        BlockOp side = at.get(new Pos(o.pos().x() + n[0], o.pos().y(), o.pos().z() + n[1]));
                        assertTrue(side == null || side.role() != Role.WINDOW && side.role() != Role.BALCONY_DOOR,
                                "seed " + seed + ": труба " + o.pos() + " перед проёмом");
                    }
                }
            }
        }
    }
}
