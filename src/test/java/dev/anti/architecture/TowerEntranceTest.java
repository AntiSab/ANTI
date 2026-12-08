package dev.anti.architecture;

import dev.anti.config.*;
import dev.anti.core.*;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** У современного дома любой формы один подъезд на весь дом: одна лестница (группа нижних ступеней). */
class TowerEntranceTest {
    @Test
    void oneEntranceForTheWholeModernHouse() {
        for (FootprintShape shape : new FootprintShape[] {FootprintShape.BOX, FootprintShape.L_SHAPE, FootprintShape.U_SHAPE,
                FootprintShape.T_SHAPE, FootprintShape.H_SHAPE, FootprintShape.TWO_TOWERS, FootprintShape.PODIUM_TOWER}) {
            for (int seed = 1; seed <= 3; seed++) {
                BuildingSpec s = SpecValidator.validate(BuildingSpec.defaultsFor(BuildingType.MODERN_TOWER).toBuilder().shape(shape).width(40)
                        .depth(34).floors(8).seed(seed).build(), 1000).spec();
                BuildingPlan p = new ModernTowerStrategy().plan(s);
                int low = p.ops().stream().filter(o -> o.role() == Role.STAIRS).mapToInt(o -> o.pos().y()).min().orElse(0);
                Set<Long> steps = new HashSet<>();
                for (BlockOp o : p.ops()) {
                    if (o.role() == Role.STAIRS && o.pos().y() == low) {
                        steps.add(((long) o.pos().x() << 32) ^ o.pos().z());
                    }
                }
                // группы соседних ступеней нижнего ряда
                int groups = 0;
                Set<Long> seen = new HashSet<>();
                for (long c : steps) {
                    if (!seen.add(c)) {
                        continue;
                    }
                    groups++;
                    java.util.ArrayDeque<Long> q = new java.util.ArrayDeque<>(java.util.List.of(c));
                    while (!q.isEmpty()) {
                        long a = q.poll();
                        for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                            long n = (((long) ((int) (a >> 32) + d[0])) << 32) ^ ((int) a + d[1]);
                            if (steps.contains(n) && seen.add(n)) {
                                q.add(n);
                            }
                        }
                    }
                }
                assertEquals(1, groups, shape + " seed " + seed + ": лестниц первого этажа " + groups);
            }
        }
    }
}
