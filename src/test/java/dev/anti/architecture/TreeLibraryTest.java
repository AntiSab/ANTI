package dev.anti.architecture;

import dev.anti.config.*;
import dev.anti.core.BlockOp;
import dev.anti.core.BuildingPlan;
import dev.anti.core.Pos;
import dev.anti.core.Role;
import dev.anti.core.Variant;
import dev.anti.materials.Palette;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;
import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Деревья из образцов игрока: библиотека читается, деревья стоят на стволе, поворачиваются, растут в парках и у домов. */
class TreeLibraryTest {
    @Test
    void libraryHoldsAllSpeciesWithValidBlocks() {
        assertEquals(181, TreeLibrary.all().size());
        Set<String> species = new HashSet<>();
        for (TreeLibrary.Tree t : TreeLibrary.all()) {
            species.add(t.species());
            boolean trunkAtBase = false;
            for (int c : t.cells()) {
                String id = TreeLibrary.blockId(c >>> 16);
                assertNotNull(id);
                assertTrue(Palette.isValidId(id), id);
                int x = c & 31, y = (c >> 5) & 31, z = (c >> 10) & 31;
                trunkAtBase |= y == 0 && Math.abs(x - t.ox()) <= 1 && Math.abs(z - t.oz()) <= 1
                        && (id.endsWith("_log") || id.endsWith("_wood"));
            }
            assertTrue(trunkAtBase, "дерево " + t.number() + " не стоит на стволе");
        }
        assertTrue(species.containsAll(Set.of("oak", "spruce", "birch", "jungle", "dark_oak", "acacia", "cherry")), species.toString());
    }

    @Test
    void pickRespectsLimitsAndRotationKeepsTheTrunk() {
        SplittableRandom rnd = new SplittableRandom(1);
        for (int i = 0; i < 100; i++) {
            TreeLibrary.Tree t = TreeLibrary.pick(rnd, 4, 14, Set.of());
            assertTrue(t.radius() <= 4 && t.height() <= 14 && !t.species().equals("dead"));
        }
        assertNull(TreeLibrary.pick(rnd, 0, 3, Set.of()));
        TreeLibrary.Tree t = TreeLibrary.pick(rnd, 6, 18, Set.of("spruce"));
        assertEquals("spruce", t.species());
        for (int rot = 0; rot < 4; rot++) {
            PlanGrid g = new PlanGrid(10, 10, 10);
            TreeLibrary.place(g, t, 5, 0, 5, rot, 0);
            assertEquals(t.cells().length, g.cells.size(), "клетки потерялись при повороте " + rot);
            long trunkBase = g.cells.values().stream().filter(o -> o.role() == Role.TREE_TRUNK && o.pos().y() == 0).count();
            assertTrue(trunkBase > 0);
        }
    }

    @Test
    void lyingLogsSwapAxisWhenTurned() {
        TreeLibrary.Tree lying = TreeLibrary.all().stream().filter(tr -> {
            for (int c : tr.cells()) {
                if (TreeLibrary.blockId(c >>> 16).endsWith("_log") && ((c >> 5) & 31) > 0) {
                    return true;
                }
            }
            return false;
        }).findFirst().orElseThrow();
        PlanGrid a = new PlanGrid(10, 10, 12), b = new PlanGrid(10, 10, 12);
        TreeLibrary.place(a, lying, 5, 0, 5, 0, 0);
        TreeLibrary.place(b, lying, 5, 0, 5, 1, 0);
        long ax = a.cells.values().stream().filter(o -> o.variant() == Variant.AXIS_X).count();
        long bz = b.cells.values().stream().filter(o -> o.variant() == Variant.AXIS_Z).count();
        assertEquals(ax, bz);
    }

    @Test
    void parksAndModernHousesGrowSampleTrees() {
        Set<Integer> kinds = new HashSet<>();
        for (int seed = 1; seed <= 6; seed++) {
            BuildingSpec s = SpecValidator.validate(BuildingSpec.forComplex(BuildingSpec.defaultsFor(BuildingType.COMPLEX),
                    ComplexKind.PARK).toBuilder().width(48).depth(44).seed(seed).build(), 1000).spec();
            BuildingPlan p = new ComplexStrategy().plan(s);
            long trunks = p.ops().stream().filter(o -> o.role() == Role.TREE_TRUNK && o.pos().y() == s.foundationDepth() + 1).count();
            assertTrue(trunks >= 6, "seed " + seed + ": деревьев мало (" + trunks + ")");
            p.ops().stream().filter(o -> o.role() == Role.TREE_CROWN).forEach(o -> kinds.add(o.variantKey()));
        }
        assertTrue(kinds.size() >= 4, "кроны одной породы: " + kinds);
        BuildingSpec house = SpecValidator.validate(BuildingSpec.defaultsFor(BuildingType.PRIVATE_HOUSE).toBuilder()
                .houseStyle(HouseStyle.MODERN_CUBE).roofShape(RoofShape.FLAT).width(18).depth(14).seed(3).build(), 1000).spec();
        BuildingPlan hp = new PrivateHouseStrategy().plan(house);
        assertTrue(hp.ops().stream().anyMatch(o -> o.role() == Role.TREE_CROWN), "у модерн-дома нет деревьев из образцов");
        // крона не обрезана краем плана: у всех клеток дерева есть место в плане
        for (BlockOp o : hp.ops()) {
            Pos q = o.pos();
            assertTrue(q.x() >= 0 && q.z() >= 0 && q.x() < hp.sizeX() && q.z() < hp.sizeZ());
        }
    }
}
