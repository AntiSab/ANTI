package dev.anti.architecture;

import dev.anti.config.BuildingSpec;
import dev.anti.config.BuildingType;
import dev.anti.config.ComplexKind;
import dev.anti.config.SpecValidator;
import dev.anti.core.BlockOp;
import dev.anti.core.Role;
import dev.anti.transport.TransportKind;
import dev.anti.transport.VehicleClass;
import dev.anti.transport.VehicleLibrary;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Пожарные машины w03 и w04 названы и стоят в залах пожарных частей. */
class FireStationTrucksTest {
    @Test
    void fireTrucksAreNamedAndParkedInTheHall() {
        assertEquals("Пожарная машина", VehicleLibrary.get("w04").orElseThrow().label());
        assertEquals(VehicleClass.FIRE, VehicleLibrary.get("w03").orElseThrow().vehicleClass());
        // к w03 и w04 добавились три машины из схемы «пожарные машины» (f00–f02)
        assertEquals(5, VehicleLibrary.of(TransportKind.WHEELED).stream().filter(m -> m.vehicleClass() == VehicleClass.FIRE).count());
        int withTrucks = 0;
        for (int seed = 1; seed <= 12; seed++) {
            BuildingSpec s = SpecValidator.validate(BuildingSpec.defaultsFor(BuildingType.COMPLEX).toBuilder()
                    .complexKind(ComplexKind.FIRE_STATION).width(40).depth(26).seed(seed).build(), 1000).spec();
            long literals = new ComplexStrategy().plan(s).ops().stream()
                    .filter((BlockOp o) -> o.role() == Role.FURNITURE && o.variantKey() > 0 && o.pos().y() > 0).count();
            withTrucks += literals > 100 ? 1 : 0;
        }
        assertTrue(withTrucks >= 6, "машин в залах мало: " + withTrucks + " из 12");
    }
}
