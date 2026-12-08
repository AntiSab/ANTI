package dev.anti.architecture;

import dev.anti.config.*;
import dev.anti.core.BlockOp;
import dev.anti.core.BuildingPlan;
import dev.anti.core.Role;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** Большой модерн-дом с внутренним двориком: во дворе нет комнат. */
class ModernCourtyardTest {
    private static final Set<Role> BUILT = EnumSet.of(Role.FURNITURE, Role.INTERIOR_DOOR, Role.FACADE_PRIMARY, Role.FACADE_SECONDARY,
            Role.STRUCTURE, Role.FLOOR, Role.ROOF_BLOCK, Role.DOOR, Role.WINDOW);

    @Test
    void courtyardStaysAYard() {
        int withCourt = 0;
        for (int size : new int[] {30, 34}) {
            for (int seed = 1; seed <= 8; seed++) {
                for (int floors = 2; floors <= 3; floors++) {
                    BuildingSpec s = SpecValidator.validate(BuildingSpec.defaultsFor(BuildingType.PRIVATE_HOUSE).toBuilder()
                            .houseStyle(HouseStyle.MODERN_CUBE).roofShape(RoofShape.FLAT).width(size).depth(size).floors(floors)
                            .floorHeight(5).seed(seed).build(), 1000).spec();
                    BuildingPlan p = new PrivateHouseStrategy().plan(s);
                    int f = s.foundationDepth(), fh = s.floorHeight();
                    String what = "дом " + size + "×" + size + ", " + floors + " эт., seed " + seed;
                    // колонки двора — трава на уровне земли f; на уровне первого этажа над ней нет ни стен, ни мебели (выше могут нависать верхние объёмы)
                    Set<Long> yard = new HashSet<>();
                    for (BlockOp o : p.ops()) {
                        if (o.role() == Role.YARD_GRASS && o.pos().y() == f) {
                            yard.add(((long) o.pos().x() << 32) ^ o.pos().z());
                        }
                    }
                    if (!yard.isEmpty()) {
                        withCourt++;
                    }
                    for (BlockOp o : p.ops()) {
                        if (yard.contains(((long) o.pos().x() << 32) ^ o.pos().z()) && o.pos().y() >= f && o.pos().y() < f + fh) {
                            assertTrue(!BUILT.contains(o.role()), what + ": во дворе " + o.role() + " " + o.pos());
                        }
                    }
                }
            }
        }
        assertTrue(withCourt >= 4, "домов с двориком в выборке: " + withCourt);
    }
}
