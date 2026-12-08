package dev.anti.architecture;

import dev.anti.config.BuildingSpec;
import dev.anti.config.BuildingType;
import dev.anti.config.HouseStyle;
import dev.anti.config.RoofShape;
import dev.anti.config.SpecValidator;
import dev.anti.core.BlockOp;
import dev.anti.core.BuildingPlan;
import dev.anti.core.Pos;
import dev.anti.core.Role;
import dev.anti.core.Rotation;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Языки частных домов и формы крыш: каждая комбинация строится целиком, вход достижим, крыша существует. */
class HouseStyleSweepTest {
    private static final PrivateHouseStrategy STRATEGY = new PrivateHouseStrategy();
    private static final int[][] SIZES = {{12, 10, 2}, {16, 9, 1}, {9, 14, 3}, {21, 13, 2}};

    private static BuildingSpec spec(HouseStyle style, RoofShape roof, int[] size, int seed) {
        BuildingSpec s = BuildingSpec.defaultsFor(BuildingType.PRIVATE_HOUSE).toBuilder()
                .width(size[0]).depth(size[1]).floors(size[2]).houseStyle(style).roofShape(roof)
                .roofOverhang(style.preferredOverhang()).seed(seed).build();
        return SpecValidator.validate(s, 1000).spec();
    }

    @Test
    void everyStyleAndRoofShapeBuildsAValidReachablePlan() {
        for (HouseStyle style : HouseStyle.values()) {
            for (RoofShape roof : SpecValidator.roofsFor(BuildingType.PRIVATE_HOUSE)) {
                for (int[] size : SIZES) {
                    for (int seed = 1; seed <= 3; seed++) {
                        BuildingSpec s = spec(style, roof, size, seed);
                        assertEquals(roof, s.roofShape(), "форма крыши не должна корректироваться: " + roof);
                        String tag = style + " " + roof + " " + size[0] + "x" + size[1] + " seed " + seed;
                        BuildingPlan plan = STRATEGY.plan(s);
                        Set<Pos> seen = new HashSet<>();
                        for (BlockOp op : plan.ops()) {
                            Pos p = op.pos();
                            assertTrue(seen.add(p), "две операции в одной клетке: " + tag + " " + p);
                            assertTrue(p.x() >= 0 && p.x() < plan.sizeX() && p.y() >= 0 && p.y() < plan.sizeY()
                                    && p.z() >= 0 && p.z() < plan.sizeZ(), "вне границ: " + tag + " " + p);
                        }
                        if (roof != RoofShape.FLAT) {
                            assertTrue(plan.ops().stream().anyMatch(o -> o.role() == Role.ROOF_STAIRS), "нет ската: " + tag);
                        }
                        Pos origin = new Pos(0, 64, 0);
                        PlanWalker walker = new PlanWalker(plan.placed(origin, Rotation.R0),
                                origin.y() + s.foundationDepth());
                        Set<Pos> reach = walker.explore(plan.entranceWorld(origin, Rotation.R0), -3, plan.sizeX() + 3,
                                origin.y(), origin.y() + plan.sizeY() + 2, -3, plan.sizeZ() + 3);
                        Pos c = new Pos(plan.margin() + s.width() / 2, origin.y() + s.foundationDepth() + 1,
                                plan.margin() + s.depth() / 2);
                        assertTrue(Near.contains(reach, c), "первый этаж недостижим: " + tag);
                    }
                }
            }
        }
    }

    @Test
    void villaWithThickWallsHasADeepLoggiaAndReachableDoor() {
        for (int wall = 2; wall <= 3; wall++) {
            for (int[] size : SIZES) {
                BuildingSpec s = spec(HouseStyle.MEDITERRANEAN, RoofShape.HIP, size, 2).toBuilder().wallThickness(wall).build();
                s = SpecValidator.validate(s, 1000).spec();
                BuildingPlan plan = STRATEGY.plan(s);
                int m = plan.margin();
                int frontZ = m + s.depth() - 1;
                int doorZ = -1;
                for (BlockOp o : plan.ops()) {
                    if (o.role() == Role.DOOR && o.variant() == dev.anti.core.Variant.DOOR_LOWER) {
                        doorZ = o.pos().z();
                    }
                }
                if (!MediterraneanVilla.suits(s) && size[0] >= 2 * wall + 9) {
                    assertEquals(frontZ - wall, doorZ, "дверь должна стоять в глубине лоджии");
                }
                Pos origin = new Pos(0, 64, 0);
                PlanWalker walker = new PlanWalker(plan.placed(origin, Rotation.R0), origin.y() + s.foundationDepth());
                Set<Pos> reach = walker.explore(plan.entranceWorld(origin, Rotation.R0), -3, plan.sizeX() + 3,
                        origin.y(), origin.y() + plan.sizeY() + 2, -3, plan.sizeZ() + 3);
                Pos c = new Pos(m + s.width() / 2, origin.y() + s.foundationDepth() + 1, m + s.depth() / 2);
                boolean near = false;
                for (int dx = -2; dx <= 2 && !near; dx++) {
                    for (int dz = -2; dz <= 2; dz++) {
                        near |= reach.contains(new Pos(c.x() + dx, c.y(), c.z() + dz));
                    }
                }
                assertTrue(near, "первый этаж виллы недостижим, стена " + wall + " " + size[0]);
            }
        }
    }

    @Test
    void hipRoofWithOverhangSitsOnTheWalls() {
        for (RoofShape roof : new RoofShape[] {RoofShape.HIP, RoofShape.MANSARD, RoofShape.GABLE}) {
            BuildingSpec s = spec(HouseStyle.JAPANESE, roof, SIZES[0], 1);
            BuildingPlan plan = STRATEGY.plan(s);
            int m = plan.margin();
            java.util.Map<Pos, BlockOp> cells = new java.util.HashMap<>();
            for (BlockOp o : plan.ops()) {
                cells.put(o.pos(), o);
            }
            int top = s.foundationDepth() + s.floors() * s.floorHeight();
            for (BlockOp o : plan.ops()) {
                boolean roofBlock = o.role() == Role.ROOF_STAIRS || o.role() == Role.ROOF_BLOCK;
                int bx = o.pos().x() - m, bz = o.pos().z() - m;
                boolean onWall = bx >= 0 && bx < s.width() && bz >= 0 && bz < s.depth()
                        && (bx == 0 || bx == s.width() - 1 || bz == 0 || bz == s.depth() - 1);
                if (roofBlock && onWall && o.pos().y() > top + 1) {
                    BlockOp below = cells.get(o.pos().add(0, -1, 0));
                    assertTrue(below != null && below.role() != Role.AIR, "кровля висит над стеной " + roof + " " + o.pos());
                }
            }
        }
    }

    @Test
    void modernHouseIsAComposedMassingThatDependsOnTheSeed() {
        Set<Integer> shapes = new HashSet<>();
        for (int seed = 1; seed <= 24; seed++) {
            BuildingSpec s = spec(HouseStyle.MODERN_CUBE, RoofShape.FLAT, new int[] {20, 12, 2}, seed).toBuilder()
                    .variability(dev.anti.config.Variability.HIGH).build();
            BuildingPlan plan = STRATEGY.plan(s);
            shapes.add(plan.ops().hashCode());
            Pos origin = new Pos(0, 64, 0);
            PlanWalker walker = new PlanWalker(plan.placed(origin, Rotation.R0), origin.y() + s.foundationDepth());
            Set<Pos> reach = walker.explore(plan.entranceWorld(origin, Rotation.R0), -4, plan.sizeX() + 4,
                    origin.y(), origin.y() + plan.sizeY() + 2, -4, plan.sizeZ() + 4);
            int m = plan.margin();
            boolean inside = reach.stream().anyMatch(q -> q.y() == origin.y() + s.foundationDepth() + 1
                    && q.x() > m && q.x() < m + s.width() - 1 && q.z() > m && q.z() < m + s.depth() - 1);
            assertTrue(inside, "в современный дом нельзя войти, seed " + seed);
            assertTrue(plan.ops().stream().anyMatch(o -> o.role() == Role.DOOR), "нет двери, seed " + seed);
        }
        assertTrue(shapes.size() >= 12, "ожидалось разнообразие домов от seed: " + shapes.size());
    }

    @Test
    void bigModernHousesAreMadeOfModulesAndVeryBigOnesGetAGreenCourtyard() {
        for (int[] size : new int[][] {{28, 16, 2}, {26, 22, 3}, {35, 34, 3}, {40, 32, 3}}) {
            for (int seed = 1; seed <= 4; seed++) {
                BuildingSpec s = spec(HouseStyle.MODERN_CUBE, RoofShape.FLAT, size, seed).toBuilder()
                        .variability(dev.anti.config.Variability.HIGH).build();
                s = SpecValidator.validate(s, 1000000).spec();
                final BuildingSpec fs = s;
                BuildingPlan plan = STRATEGY.plan(s);
                String tag = size[0] + "x" + size[1] + " seed " + seed;
                Set<Pos> seen = new HashSet<>();
                for (BlockOp o : plan.ops()) {
                    assertTrue(seen.add(o.pos()), "дубль " + tag);
                    Pos p = o.pos();
                    assertTrue(p.x() >= 0 && p.x() < plan.sizeX() && p.y() >= 0 && p.y() < plan.sizeY()
                            && p.z() >= 0 && p.z() < plan.sizeZ(), "вне границ " + tag + " " + p);
                }
                assertTrue(plan.ops().stream().anyMatch(o -> o.role() == Role.YARD_LEAVES), "нет зелени " + tag);
                int f = s.foundationDepth();
                long lawn = plan.ops().stream().filter(o -> o.role() == Role.YARD_GRASS && o.pos().y() == f - 1).count();
                if (size[0] >= 28 && size[1] >= 24) {
                    assertTrue(lawn > 20, "нет внутреннего дворика " + tag);
                    long doors = plan.ops().stream().filter(o -> o.role() == Role.DOOR
                            && o.variant() == dev.anti.core.Variant.DOOR_LOWER).count();
                    assertTrue(doors >= 2, "нет двери во дворик " + tag);
                }
                Pos origin = new Pos(0, 64, 0);
                PlanWalker walker = new PlanWalker(plan.placed(origin, Rotation.R0), origin.y() + f);
                Set<Pos> reach = walker.explore(plan.entranceWorld(origin, Rotation.R0), -4, plan.sizeX() + 4,
                        origin.y(), origin.y() + plan.sizeY() + 2, -4, plan.sizeZ() + 4);
                int m = plan.margin();
                assertTrue(reach.stream().anyMatch(q -> q.y() == origin.y() + f + 1 && q.x() > m + 1
                        && q.x() < m + fs.width() - 2 && q.z() > m + 1 && q.z() < m + fs.depth() - 2), "нельзя войти " + tag);
            }
        }
    }

    @Test
    void courtyardsOfBigModernHousesAreOpenToTheOutside() {
        for (int[] size : new int[][] {{35, 34, 2}, {40, 32, 1}, {30, 13, 2}, {22, 22, 1}}) {
            for (int seed = 1; seed <= 6; seed++) {
                BuildingSpec s = spec(HouseStyle.MODERN_CUBE, RoofShape.FLAT, size, seed).toBuilder()
                        .variability(dev.anti.config.Variability.HIGH).build();
                s = SpecValidator.validate(s, 1000000).spec();
                BuildingPlan plan = STRATEGY.plan(s);
                java.util.List<BlockOp> sealed = new java.util.ArrayList<>();
                for (BlockOp o : plan.ops()) {
                    sealed.add(o.role() == Role.DOOR ? new BlockOp(o.pos(), Role.FACADE_PRIMARY, o.facing(), dev.anti.core.Variant.NONE) : o);
                }
                int f = s.foundationDepth();
                PlanWalker walker = new PlanWalker(sealed, f);
                Set<Pos> reach = walker.explore(plan.entranceOutside(), 0, plan.sizeX() - 1, 0, plan.sizeY() - 1, 0, plan.sizeZ() - 1);
                boolean court = plan.ops().stream().anyMatch(o -> o.role() == Role.YARD_GRASS && o.pos().y() == f - 1);
                assertTrue(court, "нет двора " + size[0] + "x" + size[1] + " seed " + seed);
                boolean reached = plan.ops().stream().anyMatch(o -> o.role() == Role.YARD_GRASS && o.pos().y() == f - 1
                        && reach.contains(new Pos(o.pos().x(), f + 1, o.pos().z())));
                assertTrue(reached, "во двор нельзя попасть снаружи без дверей " + size[0] + "x" + size[1] + " seed " + seed);
            }
        }
    }

    @Test
    void stylesProduceDifferentBuildings() {
        Set<String> signatures = new HashSet<>();
        for (HouseStyle style : HouseStyle.values()) {
            BuildingPlan p = STRATEGY.plan(spec(style, style.preferredRoof(), SIZES[0], 1));
            signatures.add(p.ops().stream().map(o -> o.role().name()).sorted().reduce("", (a, b) -> a + b.charAt(0) + b.length())
                    + p.sizeX() + "x" + p.sizeY() + "x" + p.sizeZ());
        }
        assertEquals(HouseStyle.values().length, signatures.size(), "каждый язык дома должен давать свой облик");
    }

    @Test
    void roofShapesGiveDifferentSilhouettes() {
        Set<String> shapes = new HashSet<>();
        for (RoofShape roof : SpecValidator.roofsFor(BuildingType.PRIVATE_HOUSE)) {
            BuildingPlan p = STRATEGY.plan(spec(HouseStyle.SIDING, roof, SIZES[3], 1));
            StringBuilder sb = new StringBuilder();
            for (BlockOp o : p.ops()) {
                if (o.role() == Role.ROOF_STAIRS || o.role() == Role.ROOF_BLOCK) {
                    sb.append(o.pos());
                }
            }
            shapes.add(sb.toString());
        }
        assertEquals(SpecValidator.roofsFor(BuildingType.PRIVATE_HOUSE).length, shapes.size());
    }
}
