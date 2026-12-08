package dev.anti.transport;

import dev.anti.config.InfraOptions;
import dev.anti.core.BlockOp;
import dev.anti.core.BuildingPlan;
import dev.anti.core.Facing;
import dev.anti.core.Pos;
import dev.anti.core.Rotation;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VehicleLibraryTest {
    @Test
    void libraryHoldsBothSampleFiles() {
        assertEquals("(?)", VehicleClass.UNKNOWN.label());
        assertTrue(VehicleLibrary.of(TransportKind.WHEELED).size() >= 50, "колёсных образцов");
        assertTrue(VehicleLibrary.of(TransportKind.SPECIAL).size() >= 30, "образцов спецтехники");
        assertTrue(VehicleLibrary.get("s21").isEmpty() && VehicleLibrary.get("s36").isEmpty(), "удалённые игроком образцы");
        assertEquals("Камаз", VehicleLibrary.get("s01").orElseThrow().name());
        assertEquals(VehicleClass.CRANE, VehicleLibrary.get("s34").orElseThrow().vehicleClass());
        assertTrue(VehicleLibrary.get("s29a").isPresent() && VehicleLibrary.get("s29b").isPresent(), "две тачки из отсека s29");
        // у каждой подкатегории есть образцы; их id — по файлам: f, p — пожарные и полицейские, a — самолёты, v — суда, r — ЖД,
        // k и c — секции и целые краны
        for (TransportKind kind : TransportKind.values()) {
            assertFalse(VehicleLibrary.of(kind).isEmpty(), "нет образцов подкатегории " + kind);
            assertNotNull(VehicleLibrary.pick(kind, 1));
        }
        assertEquals(TransportKind.AIR, VehicleLibrary.get("a07").orElseThrow().kind());
        assertEquals(VehicleClass.TRAIN, VehicleLibrary.get("r09").orElseThrow().vehicleClass());
        assertEquals(VehicleClass.CRANE, VehicleLibrary.get("c00").orElseThrow().vehicleClass());
        assertEquals(VehicleClass.POLICE, VehicleLibrary.get("p03").orElseThrow().vehicleClass());
        for (VehicleClass cls : VehicleClass.values()) {
            assertFalse(VehicleLibrary.of(cls).isEmpty(), "нет машин класса " + cls);
        }
    }

    @Test
    void noBannersAndNoSignTextSurvive() {
        for (VehicleModel m : VehicleLibrary.all()) {
            for (VehicleCell c : m.cells()) {
                assertFalse(c.state().contains("banner"), m.id() + ": баннер " + c.state());
                // у блока остаётся только состояние: текст табличек живёт в блок-сущностях, в ресурс не попадает
                assertFalse(c.state().contains("text") || c.state().contains("messages"), m.id() + ": " + c.state());
            }
        }
    }

    @Test
    void cellsLieInsideTheirBoxWithoutDuplicates() {
        for (VehicleModel m : VehicleLibrary.all()) {
            Set<Pos> seen = new HashSet<>();
            int low = Integer.MAX_VALUE;
            for (VehicleCell c : m.cells()) {
                assertTrue(c.x() >= 0 && c.x() < m.length() && c.z() >= 0 && c.z() < m.width() && c.y() >= 0 && c.y() < m.height(),
                        m.id() + ": клетка вне габарита " + c);
                assertTrue(seen.add(new Pos(c.x(), c.y(), c.z())), m.id() + ": две клетки в одной точке");
                low = Math.min(low, c.y());
            }
            assertEquals(0, low, m.id() + ": низ колёс должен лежать на y = 0");
        }
    }

    @Test
    void mostCarsWithVisibleTyresHaveThemOnBothSidesAndOnTwoAxles() {
        int withWheels = 0;
        int twoAxles = 0;
        for (VehicleModel m : VehicleLibrary.of(TransportKind.WHEELED)) {
            List<VehicleCell> wheels = m.part(VehiclePart.WHEEL);
            // у части образцов (низкопольные автобусы, трамваи) шин нет совсем, у части они спрятаны в корпус: проверяются
            // только машины, где колёса различимы
            if (wheels.size() < 6 || m.vehicleClass() == VehicleClass.UNKNOWN) {
                continue;
            }
            withWheels++;
            boolean left = false, right = false;
            for (VehicleCell w : wheels) {
                assertTrue(w.y() <= 3, m.id() + ": колесо выше трёх блоков");
                left |= w.z() == 0;
                right |= w.z() == m.width() - 1;
            }
            assertTrue(left && right, m.id() + ": колёса не с обоих бортов");
            twoAxles += m.axles().size() >= 2 ? 1 : 0;
            assertEquals(1, m.lanesNeeded(), m.id() + ": легковая машина занимает одну полосу");
        }
        assertTrue(withWheels >= 40, "машин с различимыми колёсами: " + withWheels);
        // разбор колёс эвристический: у редких конструкций (шина вдоль всего борта, колесо без кнопки) оси слипаются
        assertTrue(twoAxles * 10 >= withWheels * 8, "две оси у " + twoAxles + " из " + withWheels);
    }

    @Test
    void trucksRideOnHopperAxles() {
        long withAxles = VehicleLibrary.of(VehicleClass.TRUCK).stream().filter(m -> m.wheeled()).count();
        assertTrue(withAxles >= 8, "грузовиков и прицепов с осями: " + withAxles);
    }

    @Test
    void recolorSwapsAccentDyeAndToneButKeepsBlockProperties() {
        VehicleScheme red = new VehicleScheme(VehicleScheme.Tone.ORIGINAL, "red");
        assertEquals("minecraft:red_concrete", red.apply("minecraft:yellow_concrete_powder", "yellow"), "порошок не падает");
        assertEquals("minecraft:black_concrete", VehicleScheme.ORIGINAL.apply("minecraft:black_concrete_powder", null));
        assertEquals("minecraft:red_carpet", red.apply("minecraft:yellow_carpet", "yellow"));
        assertEquals("minecraft:blue_wool", red.apply("minecraft:blue_wool", "yellow"), "чужой цвет остаётся");
        VehicleScheme light = new VehicleScheme(VehicleScheme.Tone.LIGHT, null);
        assertEquals("minecraft:polished_diorite_stairs[facing=east,half=bottom]",
                light.apply("minecraft:polished_deepslate_stairs[facing=east,half=bottom]", null));
        assertEquals("minecraft:birch_wall_sign[facing=north]", light.apply("minecraft:dark_oak_wall_sign[facing=north]", null));
        VehicleScheme dark = new VehicleScheme(VehicleScheme.Tone.DARK, null);
        assertEquals("minecraft:black_wool", dark.apply("minecraft:white_wool", null));
        assertEquals("minecraft:iron_bars", dark.apply("minecraft:iron_bars", null));
        // яркий цвет образца находится
        VehicleModel yellow = VehicleLibrary.of(TransportKind.WHEELED).stream().filter(m -> "yellow".equals(m.accentDye())).findFirst()
                .orElseThrow();
        assertNotNull(yellow);
    }

    @Test
    void signsAndButtonsOnTheBottomLayerAreNotPlaced() {
        int dropped = 0;
        for (VehicleModel m : VehicleLibrary.all()) {
            BuildingPlan plan = VehiclePlans.plan(m);
            for (BlockOp op : plan.ops()) {
                String state = dev.anti.architecture.RoomTemplates.state(op.variantKey());
                assertFalse(op.pos().y() == 0 && (state.contains("_sign") || state.contains("_button")), m.id() + ": " + state);
            }
            dropped += m.cells().size() - plan.solidCount();
        }
        assertTrue(dropped > 100, "снято блоков: " + dropped);
    }

    @Test
    void vehiclePlanKeepsEveryBlockAndTurnsToTheRoad() {
        VehicleModel m = VehicleLibrary.of(TransportKind.WHEELED).get(0);
        BuildingPlan plan = VehiclePlans.plan(m);
        assertEquals(VehiclePlans.blockCount(m), plan.solidCount());
        assertTrue(plan.solidCount() <= m.cells().size());
        assertEquals(m.length(), plan.sizeX());
        assertEquals(m.width(), plan.sizeZ());
        assertEquals(Facing.EAST, plan.front());
        for (Facing heading : new Facing[] {Facing.NORTH, Facing.EAST, Facing.SOUTH, Facing.WEST}) {
            VehicleSlot slot = new VehicleSlot(m, VehicleScheme.ORIGINAL, heading, 0, 0);
            Rotation r = slot.rotation();
            // нос плана (+x) после поворота смотрит туда, куда едет машина
            assertEquals(heading, Facing.EAST.rotate(r));
            for (BlockOp op : plan.placed(slot.origin(0), r)) {
                assertTrue(op.pos().x() >= 0 && op.pos().x() < slot.sizeX() && op.pos().z() >= 0 && op.pos().z() < slot.sizeZ());
            }
        }
    }

    @Test
    void roadLanesFollowTheArrowLayoutOfTheRoadPlan() {
        List<RoadLanes.Lane> lanes = RoadLanes.of(InfraOptions.DEFAULT);
        assertEquals(2, lanes.size());
        assertEquals(Facing.SOUTH, lanes.get(0).heading());
        assertEquals(Facing.NORTH, lanes.get(1).heading());
        // левый тротуар 3, полоса 3 шириной: середина — 4; затем разделитель в 1 блок и вторая полоса
        assertEquals(4, lanes.get(0).centerX());
        assertEquals(8, lanes.get(1).centerX());
    }

    @Test
    void trafficIsDeterministicInsideTheRoadAndNeverOverlaps() {
        List<RoadLanes.Lane> lanes = RoadLanes.of(InfraOptions.DEFAULT);
        List<VehicleSlot> a = TrafficPlanner.plan(lanes, 10, 160, 70, 42);
        List<VehicleSlot> b = TrafficPlanner.plan(lanes, 10, 160, 70, 42);
        assertEquals(a, b);
        assertFalse(a.isEmpty());
        for (int i = 0; i < a.size(); i++) {
            VehicleSlot s = a.get(i);
            assertTrue(s.z() >= 10 && s.z() + s.sizeZ() <= 160, "машина вышла за отрезок");
            for (int j = i + 1; j < a.size(); j++) {
                assertFalse(s.overlaps(a.get(j)), "машины пересеклись");
            }
        }
        assertTrue(TrafficPlanner.plan(lanes, 10, 160, 0, 42).isEmpty());
        assertTrue(a.size() < TrafficPlanner.plan(lanes, 10, 160, 100, 42).size() + 1);
    }
}
