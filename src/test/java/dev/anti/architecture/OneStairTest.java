package dev.anti.architecture;

import dev.anti.config.*;
import dev.anti.core.*;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Небольшой частный дом — одна лестница (или скоба) между этажами, сколько бы в нём ни было дверей. */
class OneStairTest {
    @Test
    void smallPrivateHousesHaveASingleStair() {
        for (HouseStyle hs : HouseStyle.values()) {
            for (int[] size : new int[][] {{12, 10}, {14, 11}, {16, 12}, {19, 11}}) {
                for (int seed = 1; seed <= 4; seed++) {
                    BuildingSpec s = SpecValidator.validate(BuildingSpec.defaultsFor(BuildingType.PRIVATE_HOUSE).toBuilder().houseStyle(hs)
                            .roofShape(hs.preferredRoof()).width(size[0]).depth(size[1]).floors(2).seed(seed * 7919 + 0xECF3B6).build(), 1000).spec();
                    BuildingPlan p = new PrivateHouseStrategy().plan(s);
                    // клетки (x, z) колонок, где стоит нижний ряд ступеней или скоб первого этажа
                    int low = p.ops().stream().filter(o -> o.role() == Role.STAIRS || o.role() == Role.LADDER).mapToInt(o -> o.pos().y()).min().orElse(0);
                    Set<Long> cols = new HashSet<>();
                    for (BlockOp o : p.ops()) {
                        if ((o.role() == Role.STAIRS || o.role() == Role.LADDER) && o.pos().y() == low) {
                            cols.add(((long) o.pos().x() << 32) ^ o.pos().z());
                        }
                    }
                    // у марша шириной в блок нижняя ступень одна, у разворота — несколько соседних; клетки слитно
                    int groups = 0;
                    Set<Long> seen = new HashSet<>();
                    for (long c : cols) {
                        if (!seen.add(c)) {
                            continue;
                        }
                        groups++;
                        java.util.ArrayDeque<Long> q = new java.util.ArrayDeque<>(java.util.List.of(c));
                        while (!q.isEmpty()) {
                            long a = q.poll();
                            for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                                long n = (((long) ((int) (a >> 32) + d[0])) << 32) ^ ((int) a + d[1]);
                                if (cols.contains(n) && seen.add(n)) {
                                    q.add(n);
                                }
                            }
                        }
                    }
                    assertEquals(1, groups, hs + " " + size[0] + "x" + size[1] + " seed " + seed + ": лестниц " + groups);
                }
            }
        }
    }
}
