package dev.anti.architecture;

import dev.anti.config.*;
import dev.anti.core.*;
import org.junit.jupiter.api.Test;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class ShapesTest {
    private static final RoofShape[] ROOFS = {RoofShape.GABLE, RoofShape.HIP, RoofShape.TENT, RoofShape.PYRAMID,
            RoofShape.CONE, RoofShape.BARREL, RoofShape.DOME, RoofShape.SHED, RoofShape.MANSARD, RoofShape.FLAT,
            RoofShape.MULTI_GABLE, RoofShape.HALF_HIP_GABLE};

    private static BuildingSpec house(FootprintShape shape, int w, int d, RoofShape roof, int wall, int seed) {
        BuildingSpec raw = BuildingSpec.defaultsFor(BuildingType.PRIVATE_HOUSE).toBuilder().shape(shape).width(w).depth(d)
                .roofShape(roof).wallThickness(wall).seed(seed).houseStyle(HouseStyle.SIDING).build();
        return SpecValidator.validate(raw, 1000).spec();
    }

    private static void assertSane(BuildingPlan p, String what) {
        Set<Pos> seen = new HashSet<>();
        for (BlockOp o : p.ops()) {
            assertTrue(seen.add(o.pos()), what + " дубль " + o.pos());
        }
        assertTrue(p.ops().stream().filter(o -> o.role() == Role.DOOR).count() >= 2, what + ": нет двери");
        assertTrue(p.ops().stream().filter(o -> o.role() == Role.WINDOW).count() > 4, what + ": нет окон");
    }

    @Test
    void everyLetterPlanBuildsAHouseWithEveryRoof() {
        for (FootprintShape shape : FootprintShape.values()) {
            if (!shape.isLetter()) continue;
            for (int[] size : new int[][] {{26, 24}, {32, 26}}) {
                for (RoofShape roof : ROOFS) {
                    for (int wall = 1; wall <= 2; wall++) {
                        BuildingSpec s = house(shape, size[0], size[1], roof, wall, 3);
                        assertEquals(shape, s.shape(), "форма сохранилась " + shape);
                        BuildingPlan p = new PrivateHouseStrategy().plan(s);
                        assertSane(p, shape + " " + roof + " " + size[0] + "x" + size[1] + " стена " + wall);
                    }
                }
            }
        }
    }

    @Test
    void letterHousesAreReachableFromTheEntrance() {
        for (FootprintShape shape : FootprintShape.values()) {
            if (!shape.isLetter()) continue;
            BuildingSpec s = house(shape, 28, 22, RoofShape.GABLE, 1, 5);
            BuildingPlan plan = new PrivateHouseStrategy().plan(s);
            Pos origin = new Pos(0, 64, 0);
            PlanWalker walker = new PlanWalker(plan.placed(origin, Rotation.R0), origin.y() + s.foundationDepth());
            Set<Pos> reach = walker.explore(plan.entranceWorld(origin, Rotation.R0), -3, plan.sizeX() + 3,
                    origin.y(), origin.y() + plan.sizeY() + 2, -3, plan.sizeZ() + 3);
            long inside = reach.stream().filter(q -> q.y() == origin.y() + s.foundationDepth() + 1
                    && q.x() > plan.margin() + 1 && q.z() > plan.margin() + 1).count();
            assertTrue(inside > 20, shape + ": первый этаж недостижим, клеток " + inside);
        }
    }

    @Test
    void shapesDiffer() {
        Set<String> sigs = new HashSet<>();
        for (FootprintShape shape : FootprintShape.values()) {
            if (!shape.isLetter()) continue;
            BuildingPlan p = new PrivateHouseStrategy().plan(house(shape, 28, 22, RoofShape.FLAT, 1, 1));
            StringBuilder sb = new StringBuilder();
            p.ops().stream().filter(o -> o.role() == Role.FOUNDATION && o.pos().y() == 0).forEach(o -> sb.append(o.pos()));
            sigs.add(sb.toString());
        }
        assertEquals(12, sigs.size(), "каждая буква даёт свой контур");
    }

    @Test
    void panelsAndTowersAcceptLetterPlansWithFlatRoofs() {
        for (FootprintShape shape : FootprintShape.values()) {
            if (!shape.isLetter() || shape == FootprintShape.L_SHAPE) continue;
            for (BuildingType type : new BuildingType[] {BuildingType.PANEL_BLOCK, BuildingType.MODERN_TOWER}) {
                BuildingSpec raw = BuildingSpec.defaultsFor(type).toBuilder().shape(shape)
                        .width(type == BuildingType.PANEL_BLOCK ? 64 : 40).depth(type == BuildingType.PANEL_BLOCK ? 18 : 40)
                        .floors(6).build();
                BuildingSpec s = SpecValidator.validate(raw, 1000).spec();
                if (s.shape() != shape) continue; // слишком узкий габарит — проверка вернула прямоугольник
                BuildingPlan p = (type == BuildingType.PANEL_BLOCK ? new PanelBlockStrategy() : new ModernTowerStrategy()).plan(s);
                assertTrue(type == BuildingType.MODERN_TOWER || p.ops().stream().anyMatch(o -> o.role() == Role.DOOR), type + " " + shape + ": нет двери");
                assertTrue(p.ops().stream().filter(o -> o.role() == Role.WINDOW).count() > 20, type + " " + shape + ": мало окон");
            }
        }
    }

    @Test
    void muralsAreOnlyOnOuterEndWallsNotInsideTheCourtyard() {
        BuildingSpec raw = BuildingSpec.defaultsFor(BuildingType.PANEL_BLOCK).toBuilder().shape(FootprintShape.U_SHAPE)
                .width(64).depth(18).floors(5).seed(2).build();
        BuildingSpec s = SpecValidator.validate(raw, 1000).spec();
        assertEquals(FootprintShape.U_SHAPE, s.shape());
        BuildingPlan p = new PanelBlockStrategy().plan(s);
        int m = p.margin();
        for (BlockOp o : p.ops()) {
            if (o.role().name().startsWith("MURAL")) {
                int x = o.pos().x() - m;
                assertTrue(x == 0 || x == s.width() - 1, "рисунок во дворе: x=" + x);
            }
        }
    }

    @Test
    void courtyardPlanHasAnArchThroughTheFrontOnTheGroundFloorOnly() {
        for (FootprintShape shape : new FootprintShape[] {FootprintShape.COURTYARD, FootprintShape.B_SHAPE})
        for (BuildingType type : new BuildingType[] {BuildingType.PRIVATE_HOUSE, BuildingType.PANEL_BLOCK}) {
            BuildingSpec raw = BuildingSpec.defaultsFor(type).toBuilder().shape(shape)
                    .width(type == BuildingType.PANEL_BLOCK ? 60 : 31).depth(type == BuildingType.PANEL_BLOCK ? 40 : 29).floors(3).seed(2).build();
            BuildingSpec s = SpecValidator.validate(raw, 1000).spec();
            assertEquals(shape, s.shape(), type.name());
            BuildingPlan p = (type == BuildingType.PANEL_BLOCK ? new PanelBlockStrategy() : new PrivateHouseStrategy()).plan(s);
            Map<Pos, BlockOp> by = new HashMap<>();
            p.ops().forEach(o -> by.put(o.pos(), o));
            int m = p.margin();
            int cx = m + (s.width() - 1) / 2;
            int zMid = m + s.depth() - 3;
            int y0 = s.foundationDepth();
            for (int dy = 1; dy <= 2; dy++) {
                BlockOp o = by.get(new Pos(cx, y0 + dy, zMid));
                assertTrue(o == null || o.role() == Role.AIR, type + ": проезд свободен на уровне " + dy);
            }
            BlockOp ceiling = by.get(new Pos(cx, y0 + s.floorHeight(), zMid));
            assertTrue(ceiling != null && ceiling.role() != Role.AIR, type + ": над аркой перекрытие");
        }
    }

    @Test
    void everyTypeBuildsAtTheMaximumSize() {
        for (BuildingType type : BuildingType.values()) {
            if (type == BuildingType.TRANSPORT) {
                continue; // габариты машины задаёт образец, размеры не растягиваются
            }
            BuildingSpec raw = BuildingSpec.defaultsFor(type).toBuilder().width(100).depth(100).floors(3).build();
            BuildingSpec s = SpecValidator.validate(raw, 1000).spec();
            // у дороги ширину задают полосы, а длина кратна трём: 100 → 99
            boolean road = type == BuildingType.INFRASTRUCTURE;
            assertEquals(road ? s.infra().totalWidth() : 100, s.width(), type.name());
            assertEquals(road ? 99 : 100, s.depth(), type.name());
            BuildingPlan p = Strategies.forType(type).orElseThrow().plan(s);
            assertTrue(p.ops().size() > 1000, type.name());
        }
    }

    @Test
    void insetChangesTheArmWidthAndInnerSpace() {
        int[] interior = new int[2];
        int i = 0;
        for (int inset : new int[] {6, 10}) {
            BuildingSpec s = SpecValidator.validate(BuildingSpec.defaultsFor(BuildingType.PRIVATE_HOUSE).toBuilder()
                    .shape(FootprintShape.U_SHAPE).width(36).depth(30).inset(inset).seed(1).build(), 1000).spec();
            assertEquals(inset, s.inset());
            BuildingPlan p = new PrivateHouseStrategy().plan(s);
            final int slabY = s.foundationDepth() + s.floorHeight();
            interior[i++] = (int) p.ops().stream().filter(o -> o.role() == Role.FLOOR && o.pos().y() == slabY).count();
        }
        assertTrue(interior[0] < interior[1], "шире рука — больше застроенных клеток: " + interior[0] + " vs " + interior[1]);
        var r = SpecOptions.apply(BuildingSpec.defaultsFor(BuildingType.PRIVATE_HOUSE), "inset=7");
        assertTrue(r.ok());
        assertEquals(7, r.spec().inset());
    }

    @Test
    void insetAlsoShapesTheLPlanOfPanelBlocks() {
        int[] slab = new int[2];
        int i = 0;
        for (int inset : new int[] {8, 14}) {
            BuildingSpec s = SpecValidator.validate(BuildingSpec.defaultsFor(BuildingType.PANEL_BLOCK).toBuilder()
                    .shape(FootprintShape.L_SHAPE).width(48).depth(54).floors(3).inset(inset).seed(1).build(), 1000).spec();
            BuildingPlan p = new PanelBlockStrategy().plan(s);
            final int y = s.foundationDepth() + s.floorHeight();
            slab[i++] = (int) p.ops().stream().filter(o -> o.role() == Role.FLOOR && o.pos().y() == y).count();
        }
        assertTrue(slab[0] < slab[1], "шире рука — больше площадь: " + slab[0] + " vs " + slab[1]);
    }

    @Test
    void insetResizesZigzagAndSteppedPlansToo() {
        for (FootprintShape shape : new FootprintShape[] {FootprintShape.ZIGZAG, FootprintShape.STEPPED_PLAN}) {
            int[] area = new int[2];
            int i = 0;
            for (int inset : new int[] {6, 12}) {
                BuildingSpec s = SpecValidator.validate(BuildingSpec.defaultsFor(BuildingType.PRIVATE_HOUSE).toBuilder()
                        .shape(shape).width(40).depth(36).inset(inset).seed(1).build(), 1000).spec();
                assertEquals(shape, s.shape());
                final int y = s.foundationDepth() + s.floorHeight();
                BuildingPlan p = new PrivateHouseStrategy().plan(s);
                area[i++] = (int) p.ops().stream().filter(o -> o.role() == Role.FLOOR && o.pos().y() == y).count();
            }
            assertTrue(area[0] < area[1], shape + ": " + area[0] + " vs " + area[1]);
        }
    }
}
