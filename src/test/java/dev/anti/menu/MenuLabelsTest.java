package dev.anti.menu;

import dev.anti.config.BalconyPattern;
import dev.anti.config.DecorStyle;
import dev.anti.config.ElementDensity;
import dev.anti.config.FacadeMode;
import dev.anti.config.BuildingStyle;
import dev.anti.config.RoofShape;
import dev.anti.config.Variability;
import dev.anti.core.Role;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MenuLabelsTest {
    private static void check(Enum<?>[] values) {
        for (Enum<?> v : values) {
            assertTrue(MenuLabels.has(v), "нет русской подписи для " + v.getDeclaringClass().getSimpleName() + "." + v.name());
        }
    }

    @Test
    void everyValueShownInTheMenuHasARussianLabel() {
        check(RoofShape.values());
        check(FacadeMode.values());
        check(DecorStyle.values());
        check(BalconyPattern.values());
        check(ElementDensity.values());
        check(Variability.values());
        check(BuildingStyle.values());
        check(dev.anti.config.BuildingType.values());
        check(dev.anti.transport.TransportKind.values());
        check(dev.anti.transport.VehicleClass.values());
        check(dev.anti.transport.VehicleScheme.Tone.values());
    }

    @Test
    void everyRoleHasAPreviewColourAndAirIsTransparent() {
        for (Role r : Role.values()) {
            int argb = RoleColors.argb(r);
            if (r == Role.AIR) {
                assertEquals(0, argb >>> 24);
            } else {
                assertEquals(0xFF, argb >>> 24, r.name());
            }
        }
    }
}
