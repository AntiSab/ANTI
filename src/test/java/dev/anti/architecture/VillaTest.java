package dev.anti.architecture;

import dev.anti.config.*;
import dev.anti.core.*;
import org.junit.jupiter.api.Test;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class VillaTest {
    private static BuildingSpec spec(int w, int d, int floors, int seed, Variability v, RoofShape roof) {
        BuildingSpec raw = BuildingSpec.defaultsFor(BuildingType.PRIVATE_HOUSE).toBuilder().interiorMode(dev.anti.config.InteriorMode.SHELL).houseStyle(HouseStyle.MEDITERRANEAN)
                .width(w).depth(d).floors(floors).floorHeight(4).wallThickness(1).roofShape(roof).seed(seed).variability(v).build();
        return SpecValidator.validate(raw, 1000).spec();
    }

    private static BuildingPlan plan(BuildingSpec s) {
        return new PrivateHouseStrategy().plan(s);
    }

    /** Карта сверху: роль самого верхнего блока в клетке, для проверки зеркальности. */
    private static boolean mirrored(BuildingPlan p, int w) {
        int m = p.margin();
        Map<Pos, Role> by = new HashMap<>();
        for (BlockOp o : p.ops()) by.put(o.pos(), o.role());
        for (BlockOp o : p.ops()) {
            int x = o.pos().x() - m;
            if (x < 0 || x >= w) continue;
            if (o.role() == Role.STAIRS || o.role() == Role.FLOOR || o.role() == Role.AIR) continue; // лестница стоит с одной стороны
            Pos mirror = new Pos(m + (w - 1 - x), o.pos().y(), o.pos().z());
            Role r = by.get(mirror);
            if (r != o.role()) return false;
        }
        return true;
    }

    @Test
    void strictVillasAreMirrorSymmetricAndHaveDoorAndWindows() {
        for (int[] z : new int[][] {{31, 16, 2}, {25, 14, 2}, {41, 18, 3}, {21, 12, 1}}) {
            BuildingSpec s = spec(z[0], z[1], z[2], 5, Variability.STRICT, RoofShape.HIP);
            BuildingPlan p = plan(s);
            long doors = p.ops().stream().filter(o -> o.role() == Role.DOOR).count();
            long windows = p.ops().stream().filter(o -> o.role() == Role.WINDOW).count();
            assertTrue(doors >= 2, "дверь " + Arrays.toString(z));
            assertTrue(windows > 10, "окна " + Arrays.toString(z));
            assertTrue(mirrored(p, s.width() % 2 == 0 ? s.width() - 1 : s.width()), "симметрия " + Arrays.toString(z));
        }
    }

    @Test
    void aboutHalfOfNormalVillasAreSymmetric() {
        int sym = 0, n = 60;
        for (int seed = 0; seed < n; seed++) {
            BuildingSpec s = spec(31, 16, 2, seed * 7919 + 1, Variability.MEDIUM, RoofShape.HIP);
            if (mirrored(plan(s), 31)) sym++;
        }
        assertTrue(sym > n * 0.3 && sym < n * 0.7, "симметричных " + sym + " из " + n);
    }

    @Test
    void everyShapeAndSizeGenerates() {
        for (RoofShape roof : new RoofShape[] {RoofShape.HIP, RoofShape.GABLE, RoofShape.FLAT, RoofShape.TENT, RoofShape.CONE, RoofShape.DOME, RoofShape.BARREL, RoofShape.MANSARD, RoofShape.SHED, RoofShape.PYRAMID}) {
            for (int[] z : new int[][] {{16, 10, 1}, {19, 12, 2}, {24, 14, 2}, {40, 20, 3}, {64, 24, 2}}) {
                for (int seed = 0; seed < 6; seed++) {
                    for (int wall = 1; wall <= 3; wall++) {
                    BuildingPlan p = plan(spec(z[0], z[1], z[2], seed, Variability.HIGH, roof).toBuilder().wallThickness(wall).build());
                    Set<Pos> seen = new HashSet<>();
                    for (BlockOp o : p.ops()) assertTrue(seen.add(o.pos()), "дубль " + o.pos());
                    }
                }
            }
        }
    }

    @Test
    void thickWallVillasStillHaveLowerWings() {
        for (int wall = 2; wall <= 3; wall++) {
            BuildingSpec s = spec(31, 16, 2, 5, Variability.STRICT, RoofShape.HIP).toBuilder().wallThickness(wall).build();
            BuildingPlan p = plan(s);
            int m = p.margin();
            int wingTop = 0, centreTop = 0;
            for (BlockOp o : p.ops()) {
                int x = o.pos().x() - m;
                if (x >= 0 && x < 4) wingTop = Math.max(wingTop, o.pos().y());
                if (x >= 14 && x <= 16) centreTop = Math.max(centreTop, o.pos().y());
            }
            assertTrue(wingTop < centreTop, "крыло ниже центра, стена " + wall + ": " + wingTop + " vs " + centreTop);
        }
    }
}
