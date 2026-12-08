package dev.anti.transport;

import dev.anti.architecture.TransportStrategy;
import dev.anti.config.BuildingSpec;
import dev.anti.config.BuildingType;
import dev.anti.config.TransportOptions;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Составы, разобранные на локомотив и вагон: число вагонов, кабины с одной или двух сторон, вагоны вперемешку, локомотивы по краям. */
class TrainComposerTest {
    private static VehicleModel get(String id) {
        return VehicleLibrary.get(id).orElseThrow(() -> new AssertionError("нет образца " + id));
    }

    private static Set<String> cellsOf(VehicleModel m) {
        Set<String> out = new HashSet<>();
        for (VehicleCell c : m.cells()) {
            out.add(c.x() + "," + c.y() + "," + c.z() + "," + c.state());
        }
        return out;
    }

    @Test
    void trainsAreSplitIntoLocomotiveAndWagon() {
        assertEquals(18, get("r00l").length());
        assertEquals(15, get("r00w").length());
        assertEquals(25, get("r08l").length());
        assertEquals(26, get("r08r").length());
        assertEquals(28, get("r08w").length());
        assertEquals(27, get("r09l").length());
        assertEquals(28, get("r09r").length());
        assertEquals(28, get("r09w").length());
        assertEquals(VehicleClass.LOCOMOTIVE, get("r00l").vehicleClass());
        assertEquals(VehicleClass.WAGON, get("r09w").vehicleClass());
        assertTrue(VehicleLibrary.get("r00r").isEmpty(), "у «Поезда 1» задней кабины в образце нет");
        for (String id : new String[] {"r00", "r08", "r09"}) {
            assertTrue(TrainComposer.isTrain(get(id)));
        }
        assertTrue(!TrainComposer.isTrain(get("r01")) && !TrainComposer.isTrain(get("r00w")));
    }

    @Test
    void untouchedSettingsGiveTheSampleItself() {
        VehicleModel train = get("r08");
        assertSame(train, TrainComposer.compose(train, 0, 0, false, 5));
        assertSame(get("w00"), TrainComposer.compose(get("w00"), 3, 2, true, 5));
    }

    @Test
    void sampleSettingsRebuildTheSampleTrainBlockForBlock() {
        // у «Поезда 10» вагоны одинаковые, и состав из частей совпадает с образцом блок в блок; у «Поезда 9» средние вагоны чуть разные
        VehicleModel ten = get("r09");
        VehicleModel same = TrainComposer.compose(ten, TrainComposer.sampleWagons(ten), TrainComposer.sampleCabs(ten), false, 1);
        assertEquals(ten.length(), same.length());
        assertEquals(cellsOf(ten), cellsOf(same), "состав из частей отличается от образца");
        VehicleModel nine = get("r08");
        assertEquals(nine.length(), TrainComposer.compose(nine, 3, 2, false, 1).length());
        VehicleModel first = get("r00");
        assertEquals(first.length(), TrainComposer.compose(first, 8, 1, false, 1).length());
    }

    @Test
    void wagonCountIsFreeFromOneAndLengthFollowsIt() {
        VehicleModel t = get("r00");
        for (int n : new int[] {1, 2, 5, TrainComposer.MAX_WAGONS}) {
            assertEquals(15 * n + 18, TrainComposer.compose(t, n, 1, false, 1).length(), n + " вагонов");
        }
        assertEquals(15 + 18, TrainComposer.compose(t, 1, 1, false, 1).length(), "один вагон — минимальный состав");
        assertEquals(15 * TrainComposer.MAX_WAGONS + 18, TrainComposer.compose(t, 999, 1, false, 1).length(), "слишком много вагонов обрезается");
    }

    @Test
    void cabAtOneOrBothEnds() {
        VehicleModel one = TrainComposer.compose(get("r00"), 4, 1, false, 1), two = TrainComposer.compose(get("r00"), 4, 2, false, 1);
        assertEquals(15 * 4 + 18, one.length());
        assertEquals(15 * 4 + 18 + 18, two.length(), "вторая кабина — зеркальный локомотив сзади");
        VehicleModel loco = get("r00l");
        // у зеркальной кабины у каждого блока есть зеркальный двойник среди колонок начала состава
        assertEquals(loco.cells().size(), two.cells().stream().filter(c -> c.x() < 18).count());
        VehicleModel r08one = TrainComposer.compose(get("r08"), 2, 1, false, 1), r08two = TrainComposer.compose(get("r08"), 2, 2, false, 1);
        assertEquals(28 * 2 + 25, r08one.length());
        assertEquals(26 + 28 * 2 + 25, r08two.length());
    }

    @Test
    void locomotivesStandOnlyAtTheEndsEvenWithMixedWagons() {
        for (int seed = 1; seed <= 8; seed++) {
            VehicleModel m = TrainComposer.compose(get("r08"), 7, 2, true, seed);
            int rear = get("r08r").length(), front = get("r08l").length();
            Set<String> rearCells = cellsOf(get("r08r")), frontCells = new HashSet<>();
            for (VehicleCell c : get("r08l").cells()) {
                frontCells.add((c.x() + m.length() - front) + "," + c.y() + "," + c.z() + "," + c.state());
            }
            Set<String> all = cellsOf(m);
            assertTrue(all.containsAll(rearCells), "seed " + seed + ": нет задней кабины");
            assertTrue(all.containsAll(frontCells), "seed " + seed + ": нет локомотива впереди");
            // посередине кабин нет: столько колонок, сколько вагонов, и в них нет блоков, что есть только у локомотива
            Set<String> locoOnly = new HashSet<>();
            for (VehicleCell c : get("r08l").cells()) {
                locoOnly.add(c.state());
            }
            for (String id : new String[] {"r08w", "r09w", "r00w"}) {
                for (VehicleCell c : get(id).cells()) {
                    locoOnly.remove(c.state());
                }
            }
            for (VehicleCell c : m.cells()) {
                if (c.x() >= rear && c.x() < m.length() - front) {
                    assertTrue(!locoOnly.contains(c.state()), "seed " + seed + ": в середине блок локомотива " + c);
                }
            }
        }
    }

    @Test
    void mixedWagonsAreRepeatableAndComeFromTheWholePool() {
        VehicleModel a = TrainComposer.compose(get("r00"), 10, 1, true, 3), b = TrainComposer.compose(get("r00"), 10, 1, true, 3);
        assertEquals(cellsOf(a), cellsOf(b), "один seed — один состав");
        Set<Integer> lengths = new HashSet<>();
        for (int seed = 1; seed <= 12; seed++) {
            lengths.add(TrainComposer.compose(get("r00"), 10, 1, true, seed).length());
        }
        assertTrue(lengths.size() >= 4, "вагоны не перемешиваются: длины " + lengths);
        assertNotEquals(cellsOf(TrainComposer.compose(get("r00"), 10, 1, false, 3)), cellsOf(a), "перемешанный состав не отличается от обычного");
    }

    @Test
    void mirrorSwapsEastAndWest() {
        assertEquals("minecraft:oak_stairs[facing=west,half=bottom,shape=inner_right,waterlogged=false]",
                TrainComposer.mirrorState("minecraft:oak_stairs[facing=east,half=bottom,shape=inner_left,waterlogged=false]"));
        assertEquals("minecraft:iron_bars[east=false,north=true,south=false,waterlogged=false,west=true]",
                TrainComposer.mirrorState("minecraft:iron_bars[east=true,north=true,south=false,waterlogged=false,west=false]"));
        assertEquals("minecraft:stone", TrainComposer.mirrorState("minecraft:stone"));
    }

    @Test
    void strategyAppliesTheOptionsAndTheColorStillWorks() {
        TransportOptions opts = new TransportOptions(TransportKind.RAIL, "r00", VehicleScheme.Tone.ORIGINAL, "red", 3, 2, false);
        BuildingSpec s = BuildingSpec.defaultsFor(BuildingType.TRANSPORT).toBuilder().transport(opts).build();
        VehicleModel m = TransportStrategy.model(s);
        assertEquals(15 * 3 + 18 + 18, m.length());
        var plan = VehiclePlans.plan(m, opts.scheme());
        assertTrue(plan.ops().stream().anyMatch(o -> o.variantKey() > 0 && dev.anti.architecture.RoomTemplates.state(o.variantKey()).startsWith("minecraft:red_")),
                "красный цвет не применился к составу");
    }
}
