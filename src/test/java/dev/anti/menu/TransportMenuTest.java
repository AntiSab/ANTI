package dev.anti.menu;

import dev.anti.build.BuildRequest;
import dev.anti.config.BuildingType;
import dev.anti.config.TransportOptions;
import dev.anti.transport.TransportKind;
import dev.anti.transport.VehicleLibrary;
import dev.anti.transport.VehicleModel;
import dev.anti.transport.VehicleScheme;
import org.junit.jupiter.api.Test;

import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TransportMenuTest {
    private static MenuModel transportMenu() {
        MenuModel m = MenuModel.defaults();
        m.setType(BuildingType.TRANSPORT);
        return m;
    }

    @Test
    void chosenVehicleSetsSizeAndBuildsItsPlan() {
        MenuModel m = transportMenu();
        VehicleModel v = VehicleLibrary.get("w14").orElseThrow();
        m.setTransport(m.transport.withVehicle("w14"));
        assertEquals(v.length(), m.width);
        assertEquals(v.width(), m.depth);
        assertEquals(v.height(), m.floors);
        MenuModel.Evaluation e = m.evaluate(256);
        assertTrue(e.buildable(), String.join("\n", e.lines()));
        assertEquals(dev.anti.transport.VehiclePlans.blockCount(v), e.plan().solidCount());
    }

    @Test
    void commandRoundTripsThroughBuildRequest() {
        MenuModel m = transportMenu();
        m.setTransport(new TransportOptions(TransportKind.WHEELED, "w14", VehicleScheme.Tone.LIGHT, "red"));
        String text = m.commandText(true);
        assertTrue(text.contains(" transport ") && text.contains("vehicle=w14") && text.contains("tone=light") && text.contains("dye=red"), text);
        BuildRequest r = BuildRequest.parse(text).orElseThrow();
        assertEquals(BuildingType.TRANSPORT, r.type());
        TransportOptions t = r.spec().orElseThrow().transport();
        assertEquals("w14", t.vehicle());
        assertEquals(VehicleScheme.Tone.LIGHT, t.tone());
        assertEquals("red", t.dye());
        assertNotNull(r.plan(256).orElseThrow().plan());
    }

    @Test
    void vehicleFromAnotherKindIsIgnoredAndReplacedBySeedPick() {
        MenuModel m = transportMenu();
        m.setTransport(new TransportOptions(TransportKind.SPECIAL, "w14", VehicleScheme.Tone.ORIGINAL, ""));
        MenuModel.Evaluation special = m.evaluate(256);
        assertTrue(special.buildable(), "образец другой подкатегории заменяется подобранным по seed");
        for (TransportKind kind : TransportKind.values()) {
            m.setTransport(m.transport.withKind(kind));
            assertTrue(m.evaluate(256).buildable(), "подкатегория без образца: " + kind);
        }
    }

    @Test
    void everyLibraryVehicleBuildsFromTheMenu() {
        for (VehicleModel v : VehicleLibrary.all()) {
            MenuModel m = transportMenu();
            m.setTransport(new TransportOptions(v.kind(), v.id(), VehicleScheme.Tone.ORIGINAL, ""));
            MenuModel.Evaluation e = m.evaluate(256);
            assertTrue(e.buildable(), v.id() + ": " + String.join("; ", e.lines()));
            assertEquals(dev.anti.transport.VehiclePlans.blockCount(v), e.plan().solidCount(), v.id());
        }
    }

    @Test
    void snapshotKeepsTransportSettings() {
        MenuModel m = transportMenu();
        m.setTransport(new TransportOptions(TransportKind.SPECIAL, "s16", VehicleScheme.Tone.DARK, "blue"));
        Properties p = MenuSnapshot.capture(m);
        MenuModel other = MenuModel.defaults();
        MenuSnapshot.restore(other, p);
        assertEquals(m.transport, other.transport);
        assertEquals(BuildingType.TRANSPORT, other.type);
    }
}
