package dev.anti.architecture;

import dev.anti.config.*;
import dev.anti.core.BuildingPlan;
import dev.anti.core.Role;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

class ShapedHouseDecorTest {
    private static BuildingPlan plan(FootprintShape shape, DecorStyle decor, BalconyPattern balconies, ElementDensity ac) {
        BuildingSpec raw = BuildingSpec.defaultsFor(BuildingType.PRIVATE_HOUSE).toBuilder().shape(shape).width(34).depth(45)
                .floors(2).floorHeight(5).decor(decor).balconies(balconies).balconyChance(100).acDensity(ac).seed(5).build();
        return new PrivateHouseStrategy().plan(SpecValidator.validate(raw, 1000).spec());
    }

    private static long count(BuildingPlan p, Role role) {
        return p.ops().stream().filter(o -> o.role() == role).count();
    }

    @Test
    void letterHousesKeepFacadeDecor() {
        for (FootprintShape shape : new FootprintShape[] {FootprintShape.L_SHAPE, FootprintShape.U_SHAPE, FootprintShape.T_SHAPE}) {
            assertTrue(count(plan(shape, DecorStyle.SILLS, BalconyPattern.NONE, ElementDensity.NONE), Role.SILL) > 0, "подоконники " + shape);
            assertTrue(count(plan(shape, DecorStyle.NONE, BalconyPattern.ALL, ElementDensity.NONE), Role.BALCONY_FLOOR) > 0, "балконы " + shape);
            assertTrue(count(plan(shape, DecorStyle.NONE, BalconyPattern.NONE, ElementDensity.HIGH), Role.AC_UNIT) > 0, "кондиционеры " + shape);
        }
    }
}
