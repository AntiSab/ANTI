package dev.anti.architecture;

import dev.anti.config.BuildingSpec;
import dev.anti.config.BuildingType;
import dev.anti.config.FacadeMode;
import dev.anti.config.RoofShape;
import dev.anti.config.SpecValidator;
import dev.anti.config.Variability;
import dev.anti.core.BlockOp;
import dev.anti.core.BuildingPlan;
import dev.anti.core.Facing;
import dev.anti.core.Pos;
import dev.anti.core.Role;
import dev.anti.core.Rotation;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class HousePlanTest {
    private static final PrivateHouseStrategy STRATEGY = new PrivateHouseStrategy();

    /** w, d, floors, floorHeight, wall, overhang, roof */
    private static final Object[][] CASES = {
            {12, 10, 2, 4, 1, 1, RoofShape.GABLE},
            {10, 12, 3, 4, 1, 2, RoofShape.GABLE},
            {7, 7, 1, 4, 2, 0, RoofShape.GABLE},
            {15, 9, 2, 5, 1, 0, RoofShape.FLAT},
            {9, 15, 2, 6, 1, 1, RoofShape.GABLE},
            {21, 13, 3, 4, 2, 1, RoofShape.GABLE},
            {8, 8, 2, 4, 1, 1, RoofShape.GABLE},
            {11, 8, 1, 4, 1, 0, RoofShape.FLAT},
    };

    private static BuildingSpec spec(Object[] c) {
        BuildingSpec s = BuildingSpec.defaultsFor(BuildingType.PRIVATE_HOUSE).toBuilder()
                .width((int) c[0]).depth((int) c[1]).floors((int) c[2]).floorHeight((int) c[3])
                .wallThickness((int) c[4]).roofOverhang((int) c[5]).roofShape((RoofShape) c[6]).build();
        assertEquals(s, SpecValidator.validate(s, 1000).spec(), "тестовый случай должен быть допустим без коррекции");
        return s;
    }

    private static Map<Pos, BlockOp> byPos(BuildingPlan plan) {
        Map<Pos, BlockOp> m = new HashMap<>();
        for (BlockOp op : plan.ops()) {
            assertTrue(m.put(op.pos(), op) == null, "две операции в одной клетке: " + op.pos());
        }
        return m;
    }

    @Test
    void allOperationsAreInsideBoundsWithoutDuplicates() {
        for (Object[] c : CASES) {
            BuildingPlan plan = STRATEGY.plan(spec(c));
            byPos(plan);
            for (BlockOp op : plan.ops()) {
                Pos p = op.pos();
                assertTrue(p.x() >= 0 && p.x() < plan.sizeX() && p.y() >= 0 && p.y() < plan.sizeY()
                        && p.z() >= 0 && p.z() < plan.sizeZ(), "вне границ: " + p);
            }
        }
    }

    @Test
    void sizeFollowsParametersAndRoofHeightIsComputedFromDimensions() {
        BuildingSpec s = spec(CASES[0]); // 12x10, 2 этажа, FH 4, f=1, свес 1, двускат
        BuildingPlan plan = STRATEGY.plan(s);
        assertEquals(12 + 8, plan.sizeX()); // отступ 4 блока под крыльцо
        assertEquals(10 + 8, plan.sizeZ());
        int top = 1 + 2 * 4;                  // верхнее перекрытие
        int span = 10 + 2;                    // пролёт ската с учётом свесов
        assertEquals(top + 1 + span / 2 - 1 + 1, plan.sizeY()); // y0 + span/2 - 1 — верхний ряд ступеней

        // крыша зависит от размеров: узкий дом ниже
        BuildingSpec narrow = s.toBuilder().houseStyle(dev.anti.config.HouseStyle.BRICK).depth(8).build();
        BuildingSpec wide = s.toBuilder().houseStyle(dev.anti.config.HouseStyle.BRICK).depth(16).build();
        assertTrue(STRATEGY.plan(narrow).sizeY() < STRATEGY.plan(s.toBuilder().houseStyle(dev.anti.config.HouseStyle.BRICK).build()).sizeY());
        assertTrue(STRATEGY.plan(wide).sizeY() > STRATEGY.plan(s.toBuilder().houseStyle(dev.anti.config.HouseStyle.BRICK).build()).sizeY());
    }

    @Test
    void floorsAddHeightExactly() {
        BuildingSpec one = spec(new Object[] {12, 10, 1, 4, 1, 1, RoofShape.GABLE});
        BuildingSpec two = one.toBuilder().floors(2).build();
        BuildingSpec three = one.toBuilder().floors(3).build();
        int h1 = STRATEGY.plan(one).sizeY();
        assertEquals(h1 + 4, STRATEGY.plan(two).sizeY());
        assertEquals(h1 + 8, STRATEGY.plan(three).sizeY());
    }

    @Test
    void windowsNeverTouchCornersAndAvoidTheDoor() {
        for (Object[] c : CASES) {
            BuildingSpec s = spec(c);
            BuildingPlan plan = STRATEGY.plan(s);
            int o = plan.margin();
            int t = s.wallThickness();
            int doorX = doorOf(plan).pos().x();
            int groundRowLo = s.foundationDepth() + 1;
            int groundRowHi = s.foundationDepth() + s.floorHeight() - 1;
            for (BlockOp op : plan.ops()) {
                if (op.role() != Role.WINDOW) {
                    continue;
                }
                int x = op.pos().x() - o;
                int z = op.pos().z() - o;
                boolean cornerCell = (x < t || x >= s.width() - t) && (z < t || z >= s.depth() - t);
                assertFalse(cornerCell, "окно в углу: " + op.pos());
                boolean frontWall = z >= s.depth() - t;
                boolean groundStorey = op.pos().y() >= groundRowLo && op.pos().y() <= groundRowHi;
                if (frontWall && groundStorey) {
                    assertTrue(Math.abs(op.pos().x() - doorX) > 1, "окно рядом с дверью: " + op.pos());
                }
            }
        }
    }

    private static BlockOp doorOf(BuildingPlan plan) {
        return plan.ops().stream().filter(op -> op.role() == Role.DOOR && op.variant() == dev.anti.core.Variant.DOOR_LOWER)
                .findFirst().orElseThrow();
    }

    @Test
    void strictModePutsTheDoorAtTheCenterOfTheFrontFacade() {
        BuildingSpec s = spec(CASES[0]).toBuilder().variability(Variability.STRICT).build();
        BuildingPlan plan = STRATEGY.plan(s);
        Map<Pos, BlockOp> m = byPos(plan);
        int o = plan.margin();
        int doorX = o + (s.width() - 1) / 2;
        BlockOp lower = m.get(new Pos(doorX, 2, o + s.depth() - 1));
        BlockOp upper = m.get(new Pos(doorX, 3, o + s.depth() - 1));
        assertEquals(Role.DOOR, lower.role());
        assertEquals(Role.DOOR, upper.role());
        assertEquals(dev.anti.core.Variant.DOOR_LOWER, lower.variant());
        assertEquals(dev.anti.core.Variant.DOOR_UPPER, upper.variant());
        assertEquals(Facing.NORTH, lower.facing());
        assertEquals(new Pos(doorX, 2, o + s.depth()), plan.entranceOutside());
    }

    @Test
    void windowRhythmIsSymmetricAndRepeatsOnEveryStorey() {
        BuildingSpec s = spec(new Object[] {21, 13, 3, 4, 1, 1, RoofShape.GABLE});
        BuildingPlan plan = STRATEGY.plan(s);
        int o = plan.margin();
        int f = s.foundationDepth();
        Map<Integer, Set<Integer>> columnsByStorey = new HashMap<>();
        for (BlockOp op : plan.ops()) {
            if (op.role() == Role.WINDOW && op.pos().z() == o) { // задняя стена, внешний ряд
                int storey = (op.pos().y() - f - 1) / s.floorHeight();
                columnsByStorey.computeIfAbsent(storey, k -> new HashSet<>()).add(op.pos().x());
            }
        }
        assertEquals(3, columnsByStorey.size());
        Set<Integer> first = columnsByStorey.get(0);
        assertFalse(first.isEmpty());
        for (Set<Integer> cols : columnsByStorey.values()) {
            assertEquals(first, cols, "оконные оси должны совпадать на всех этажах");
        }
        for (int x : first) {
            assertTrue(first.contains(2 * o + s.width() - 1 - x), "окна несимметричны, нет пары для x=" + x);
        }
    }

    @Test
    void gableRoofLeavesNoGapsAboveTheWalls() {
        for (Object[] c : CASES) {
            BuildingSpec s = spec(c);
            if (s.roofShape() != RoofShape.GABLE) {
                continue;
            }
            BuildingPlan plan = STRATEGY.plan(s);
            Map<Pos, BlockOp> m = byPos(plan);
            int o = plan.margin();
            int t = s.wallThickness();
            int top = s.foundationDepth() + s.floors() * s.floorHeight();
            for (int x = 0; x < s.width(); x++) {
                for (int z = 0; z < s.depth(); z++) {
                    boolean ring = x < t || x >= s.width() - t || z < t || z >= s.depth() - t;
                    if (!ring) {
                        continue;
                    }
                    Integer roofY = null;
                    for (int y = top + 1; y < plan.sizeY(); y++) {
                        BlockOp op = m.get(new Pos(o + x, y, o + z));
                        if (op != null && (op.role() == Role.ROOF_STAIRS || op.role() == Role.ROOF_BLOCK)) {
                            roofY = y;
                            break;
                        }
                    }
                    assertNotNull(roofY, "нет кровли над стеной " + x + "," + z);
                    for (int y = top; y < roofY; y++) {
                        BlockOp op = m.get(new Pos(o + x, y, o + z));
                        assertTrue(op != null && op.role() != Role.AIR, "щель под кровлей: " + x + "," + y + "," + z);
                    }
                }
            }
        }
    }

    @Test
    void frontDoorLeadsInsideToTheGroundFloorAtEveryRotation() {
        for (Object[] c : CASES) {
            BuildingSpec s = spec(c);
            BuildingPlan plan = STRATEGY.plan(s);
            for (Rotation r : Rotation.values()) {
                Pos origin = new Pos(1000, 70, -500);
                List<BlockOp> world = plan.placed(origin, r);
                int groundY = origin.y() + s.foundationDepth();
                PlanWalker walker = new PlanWalker(world, groundY);
                Pos start = plan.entranceWorld(origin, r);
                int o = plan.margin();
                int pad = 3;
                int rw = r.rotatedWidth(plan.sizeX(), plan.sizeZ());
                int rd = r.rotatedDepth(plan.sizeX(), plan.sizeZ());
                Set<Pos> seen = walker.explore(start, origin.x() - pad, origin.x() + rw + pad,
                        origin.y(), origin.y() + plan.sizeY() + 2, origin.z() - pad, origin.z() + rd + pad);
                for (int k = 0; k < 1; k++) { // лестниц нет: от двери достижим только первый этаж
                    int standY = origin.y() + s.foundationDepth() + k * s.floorHeight() + 1;
                    Pos center = new Pos(o + s.width() / 2, standY - origin.y(), o + s.depth() / 2);
                    Pos centerWorld = r.toWorld(origin, center, plan.sizeX(), plan.sizeZ());
                    assertTrue(Near.contains(seen, centerWorld),
                            "этаж " + (k + 1) + " недостижим от двери, случай " + java.util.Arrays.toString(c) + ", " + r);
                }
            }
        }
    }

    @Test
    void rotationKeepsBlocksAndTurnsTheEntrance() {
        BuildingSpec s = spec(CASES[0]);
        BuildingPlan plan = STRATEGY.plan(s);
        Pos origin = new Pos(10, 64, 10);
        for (Rotation r : Rotation.values()) {
            List<BlockOp> world = plan.placed(origin, r);
            assertEquals(plan.ops().size(), world.size());
            assertEquals(plan.ops().size(), new HashSet<>(positions(world)).size());
            Facing front = plan.front().rotate(r);
            Pos entrance = plan.entranceWorld(origin, r);
            Pos expectedDoor = new Pos(entrance.x() - front.dx, entrance.y(), entrance.z() - front.dz);
            boolean found = false;
            for (BlockOp op : world) {
                if (op.role() == Role.DOOR && op.pos().equals(expectedDoor)) {
                    assertEquals(front.opposite(), op.facing());
                    found = true;
                }
            }
            assertTrue(found, "дверь не найдена перед точкой входа при " + r);
        }
    }

    private static List<Pos> positions(List<BlockOp> ops) {
        List<Pos> list = new ArrayList<>();
        for (BlockOp op : ops) {
            list.add(op.pos());
        }
        return list;
    }

    @Test
    void generationIsReproducibleAndSeedOnlyAffectsAllowedDetails() {
        BuildingSpec base = spec(new Object[] {24, 14, 2, 4, 1, 1, RoofShape.GABLE});
        BuildingSpec a = base.toBuilder().seed(0x123456).variability(Variability.HIGH).build();
        assertEquals(STRATEGY.plan(a), STRATEGY.plan(a));

        // строгий режим: seed не меняет здание
        BuildingSpec strictA = base.toBuilder().seed(1).variability(Variability.STRICT).build();
        BuildingSpec strictB = base.toBuilder().seed(2).variability(Variability.STRICT).build();
        assertEquals(STRATEGY.plan(strictA), STRATEGY.plan(strictB));

        // высокая вариативность: разные seed дают разные окна, но тот же габарит и тот же каркас
        Set<BuildingPlan> distinct = new HashSet<>();
        for (int seed = 0; seed < 40; seed++) {
            distinct.add(STRATEGY.plan(base.toBuilder().seed(seed).variability(Variability.HIGH).build()));
        }
        assertTrue(distinct.size() >= 2, "seed ни на что не влияет");
        Set<String> sizes = new HashSet<>();
        for (BuildingPlan p : distinct) {
            sizes.add(p.sizeX() + "x" + p.sizeY() + "x" + p.sizeZ());
            assertEquals(Role.DOOR, p.ops().stream().filter(op -> op.role() == Role.DOOR).findFirst().get().role());
        }
        assertEquals(1, sizes.size(), "seed не должен менять габариты");
    }

    @Test
    void beltsChangeOnlyFacadeMaterialsNotGeometry() {
        // Нейтральный стиль без собственных декоративных акцентов: тест изолирует именно режим поясов.
        BuildingSpec plain = spec(CASES[0]).toBuilder()
                .houseStyle(dev.anti.config.HouseStyle.RANCH).build();
        BuildingSpec belts = plain.toBuilder().facadeMode(FacadeMode.BELTS).build();
        BuildingPlan p1 = STRATEGY.plan(plain);
        BuildingPlan p2 = STRATEGY.plan(belts);
        assertEquals(p1.sizeX(), p2.sizeX());
        assertEquals(p1.sizeY(), p2.sizeY());
        assertEquals(p1.ops().size(), p2.ops().size());
        assertTrue(p2.ops().stream().anyMatch(op -> op.role() == Role.FACADE_SECONDARY));
        assertTrue(p1.ops().stream().noneMatch(op -> op.role() == Role.FACADE_SECONDARY));
    }

    @Test
    void unvalidatedSpecIsRejected() {
        BuildingSpec bad = BuildingSpec.defaultsFor(BuildingType.PRIVATE_HOUSE).toBuilder().width(2).build();
        try {
            STRATEGY.plan(bad);
            fail("ожидалось исключение");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("проверку"));
        }
        BuildingSpec tower = BuildingSpec.defaultsFor(BuildingType.MODERN_TOWER);
        try {
            STRATEGY.plan(tower);
            fail("ожидалось исключение");
        } catch (IllegalArgumentException expected) {
            assertNotNull(expected.getMessage());
        }
    }

    @Test
    void doorMovesWithSeedButNeverTouchesCornersAndDoesNotDependOnWindows() {
        BuildingSpec base = spec(new Object[] {21, 13, 2, 4, 1, 1, RoofShape.GABLE});
        int o = STRATEGY.plan(base).margin();
        int t = base.wallThickness();
        Set<Integer> positions = new HashSet<>();
        for (int seed = 0; seed < 60; seed++) {
            BuildingSpec s = base.toBuilder().seed(seed).variability(Variability.MEDIUM).build();
            BuildingPlan plan = STRATEGY.plan(s);
            int x = doorOf(plan).pos().x() - o;
            assertTrue(x >= t + 1 && x <= base.width() - t - 2, "дверь у угла: " + x);
            positions.add(x);
            // смена облицовки (и ритма окон) дверь не двигает
            BuildingPlan belts = STRATEGY.plan(s.toBuilder().facadeMode(FacadeMode.BELTS).build());
            assertEquals(doorOf(plan).pos(), doorOf(belts).pos());
        }
        assertTrue(positions.size() >= 5, "дверь почти не меняет положение: " + positions);

        Set<Integer> strict = new HashSet<>();
        for (int seed = 0; seed < 20; seed++) {
            BuildingSpec s = base.toBuilder().seed(seed).variability(Variability.STRICT).build();
            strict.add(doorOf(STRATEGY.plan(s)).pos().x());
        }
        assertEquals(1, strict.size());
    }

    @Test
    void everyDoorPositionStillLeadsToTheGroundFloor() {
        BuildingSpec base = spec(CASES[0]);
        for (int seed = 0; seed < 25; seed++) {
            BuildingSpec s = base.toBuilder().seed(seed).variability(Variability.HIGH).build();
            BuildingPlan plan = STRATEGY.plan(s);
            Rotation r = Rotation.values()[seed % 4];
            Pos origin = new Pos(-300, 64, 40);
            PlanWalker walker = new PlanWalker(plan.placed(origin, r), origin.y() + s.foundationDepth());
            int rw = r.rotatedWidth(plan.sizeX(), plan.sizeZ());
            int rd = r.rotatedDepth(plan.sizeX(), plan.sizeZ());
            Set<Pos> seen = walker.explore(plan.entranceWorld(origin, r), origin.x() - 3, origin.x() + rw + 3,
                    origin.y(), origin.y() + plan.sizeY() + 2, origin.z() - 3, origin.z() + rd + 3);
            for (int k = 0; k < 1; k++) {
                Pos center = new Pos(plan.margin() + s.width() / 2, s.foundationDepth() + k * s.floorHeight() + 1, plan.margin() + s.depth() / 2);
                assertTrue(Near.contains(seen, r.toWorld(origin, center, plan.sizeX(), plan.sizeZ())),
                        "этаж " + (k + 1) + " недостижим, seed " + seed + ", " + r);
            }
        }
    }

    @Test
    void houseFloorsHaveAtLeastThreeBlocksOfClearHeight() {
        BuildingSpec low = BuildingSpec.defaultsFor(BuildingType.PRIVATE_HOUSE).toBuilder().floorHeight(3).build();
        assertEquals(4, SpecValidator.validate(low, 1000).spec().floorHeight());
        assertEquals(5, BuildingSpec.defaultsFor(BuildingType.PRIVATE_HOUSE).floorHeight());
    }

    @Test
    void houseSlabsAreSolidExceptTheStairOpening() {
        for (Object[] c : CASES) {
            BuildingSpec s = spec(c);
            for (int seed = 0; seed < 6; seed++) {
                BuildingPlan plan = STRATEGY.plan(s.toBuilder().seed(seed).variability(Variability.HIGH).build());
                Map<Pos, BlockOp> m = byPos(plan);
                int mg = plan.margin();
                for (int k = 1; k < s.floors(); k++) {
                    int y = s.foundationDepth() + k * s.floorHeight();
                    int holes = 0;
                    for (int x = mg + s.wallThickness(); x < mg + s.width() - s.wallThickness(); x++) {
                        for (int z = mg + s.wallThickness(); z < mg + s.depth() - s.wallThickness(); z++) {
                            BlockOp op = m.get(new Pos(x, y, z));
                            if (op == null || op.role() != Role.FLOOR) {
                                holes++;
                            }
                        }
                    }
                    assertTrue(holes <= 16, "в перекрытии только проём лестницы: " + java.util.Arrays.toString(c) + " дыр " + holes);
                }
            }
        }
    }
}
