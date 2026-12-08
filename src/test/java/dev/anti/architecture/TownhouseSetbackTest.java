package dev.anti.architecture;

import dev.anti.config.BuildingSpec;
import dev.anti.config.BuildingStyle;
import dev.anti.config.BuildingType;
import dev.anti.config.RoofShape;
import dev.anti.config.SpecValidator;
import dev.anti.core.BlockOp;
import dev.anti.core.BuildingPlan;
import dev.anti.core.Pos;
import dev.anti.core.Role;
import dev.anti.core.Variant;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.*;

/** Секции таунхауса отступают назад на 1–2 блока через одну при любой толщине стен. */
class TownhouseSetbackTest {
    private static final PanelBlockStrategy STRATEGY = new PanelBlockStrategy();

    private static BuildingSpec spec(int wall, int seed, RoofShape roof) {
        BuildingSpec s = BuildingSpec.defaultsFor(BuildingType.PANEL_BLOCK).toBuilder()
                .buildingStyle(BuildingStyle.TOWNHOUSES).width(40).depth(12).floors(3).wallThickness(wall)
                .roofShape(roof).roofOverhang(0).seed(seed).build();
        return SpecValidator.validate(s, 1000).spec();
    }

    private static Set<Integer> doorRows(BuildingPlan p) {
        Set<Integer> rows = new TreeSet<>();
        for (BlockOp o : p.ops()) {
            if (o.role() == Role.DOOR && o.variant() == Variant.DOOR_LOWER) {
                rows.add(o.pos().z() - p.margin());
            }
        }
        return rows;
    }

    @Test
    void thickWallsStepEverySecondSectionBack() {
        for (int wall = 2; wall <= 3; wall++) {
            for (int seed = 1; seed <= 6; seed++) {
                for (RoofShape roof : new RoofShape[] {RoofShape.FLAT, RoofShape.GABLE}) {
                    BuildingSpec s = spec(wall, seed, roof);
                    BuildingPlan p = STRATEGY.plan(s);
                    Set<Integer> rows = doorRows(p);
                    assertTrue(rows.size() >= 2, "ожидались разные линии входов: " + rows + " wall " + wall + " seed " + seed);
                    int front = s.depth() - 1;
                    for (int z : rows) {
                        assertTrue(z <= front && z >= front - 5, "отступ больше 3 блоков и ниши: " + z);
                    }
                    Set<Pos> seen = new HashSet<>();
                    for (BlockOp o : p.ops()) {
                        assertTrue(seen.add(o.pos()), "дубль клетки " + o.pos());
                    }
                    PlanWalker walker = new PlanWalker(p.ops(), s.foundationDepth());
                    Set<Pos> reach = walker.explore(p.entranceOutside(), 0, p.sizeX() - 1, 0, p.sizeY() - 1, 0, p.sizeZ() - 1);
                    int y = s.foundationDepth() + 1;
                    assertTrue(reach.stream().anyMatch(q -> q.y() == y && q.z() > p.margin() && q.z() < p.margin() + s.depth() - 1
                            && q.x() > p.margin() && q.x() < p.margin() + s.width() - 1), "первый этаж недостижим, wall " + wall + " seed " + seed);
                }
            }
        }
    }

    @Test
    void setbacksAlsoApplyToThinWalls() {
        for (int seed = 1; seed <= 6; seed++) {
            assertTrue(doorRows(STRATEGY.plan(spec(1, seed, RoofShape.GABLE))).size() >= 2, "seed " + seed);
        }
    }
}
