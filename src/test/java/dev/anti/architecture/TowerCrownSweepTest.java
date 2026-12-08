package dev.anti.architecture;

import dev.anti.config.BuildingSpec;
import dev.anti.config.BuildingType;
import dev.anti.config.FacadeMode;
import dev.anti.config.RoofShape;
import dev.anti.config.SpecValidator;
import dev.anti.core.BlockOp;
import dev.anti.core.BuildingPlan;
import dev.anti.core.Pos;
import dev.anti.core.Role;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Короны башен и типы стен башен: каждая комбинация строится целиком и даёт свой облик. */
class TowerCrownSweepTest {
    private static final ModernTowerStrategy STRATEGY = new ModernTowerStrategy();

    private static BuildingSpec spec(RoofShape roof, FacadeMode facade, int size) {
        BuildingSpec s = BuildingSpec.defaultsFor(BuildingType.MODERN_TOWER).toBuilder()
                .width(size).depth(size).floors(12).roofShape(roof).facadeMode(facade).build();
        return SpecValidator.validate(s, 1000).spec();
    }

    @Test
    void everyRoofAndFacadeBuildsAValidPlan() {
        for (RoofShape roof : SpecValidator.roofsFor(BuildingType.MODERN_TOWER)) {
            for (FacadeMode facade : SpecValidator.facadesFor(BuildingType.MODERN_TOWER)) {
                for (int size : new int[] {16, 24, 31}) {
                    BuildingSpec s = spec(roof, facade, size);
                    assertEquals(roof, s.roofShape());
                    assertEquals(facade, s.facadeMode());
                    BuildingPlan plan = STRATEGY.plan(s);
                    Set<Pos> seen = new HashSet<>();
                    for (BlockOp op : plan.ops()) {
                        Pos p = op.pos();
                        assertTrue(seen.add(p), "дубль клетки " + roof + " " + facade + " " + p);
                        assertTrue(p.x() >= 0 && p.x() < plan.sizeX() && p.y() >= 0 && p.y() < plan.sizeY()
                                && p.z() >= 0 && p.z() < plan.sizeZ(), "вне границ " + roof + " " + facade + " " + p);
                    }
                }
            }
        }
    }

    @Test
    void crownsAndWallTypesLookDifferent() {
        Set<String> crowns = new HashSet<>();
        for (RoofShape roof : SpecValidator.roofsFor(BuildingType.MODERN_TOWER)) {
            BuildingPlan p = STRATEGY.plan(spec(roof, FacadeMode.PLAIN, 24));
            crowns.add(p.sizeY() + ":" + p.ops().size() + ":" + p.ops().stream().filter(o -> o.role() == Role.WINDOW).count());
        }
        assertEquals(SpecValidator.roofsFor(BuildingType.MODERN_TOWER).length, crowns.size());
        Set<Long> walls = new HashSet<>();
        for (FacadeMode facade : SpecValidator.facadesFor(BuildingType.MODERN_TOWER)) {
            BuildingPlan p = STRATEGY.plan(spec(RoofShape.FLAT, facade, 24));
            walls.add(p.ops().stream().filter(o -> o.role() == Role.WINDOW).count() * 1000
                    + p.ops().stream().filter(o -> o.role() == Role.STRUCTURE).count());
        }
        assertTrue(walls.size() >= SpecValidator.facadesFor(BuildingType.MODERN_TOWER).length - 1);
    }
}
