package dev.anti.architecture;

import dev.anti.config.BalconyPattern;
import dev.anti.config.BuildingSpec;
import dev.anti.config.BuildingType;
import dev.anti.config.InteriorMode;
import dev.anti.config.DecorStyle;
import dev.anti.config.ElementDensity;
import dev.anti.config.SpecValidator;
import dev.anti.config.Variability;
import dev.anti.core.BlockKind;
import dev.anti.core.BlockOp;
import dev.anti.core.BuildingPlan;
import dev.anti.core.Facing;
import dev.anti.core.Pos;
import dev.anti.core.Role;
import dev.anti.core.Rotation;
import dev.anti.core.Variant;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class FacadeTest {
    private static final PrivateHouseStrategy STRATEGY = new PrivateHouseStrategy();

    /** Дом 21x13 на 3 этажа: много окон по фасаду. */
    private static BuildingSpec base() {
        BuildingSpec s = BuildingSpec.defaultsFor(BuildingType.PRIVATE_HOUSE).toBuilder().interiorMode(InteriorMode.SHELL)
                .width(21).depth(13).floors(3).seed(0x2A).variability(Variability.MEDIUM)
                .balconies(BalconyPattern.NONE).acDensity(ElementDensity.NONE).decor(DecorStyle.NONE)
                .balconyChance(100).build(); // шанс 100: проверяем сам рисунок, прореживание тестируется отдельно
        assertEquals(s, SpecValidator.validate(s, 1000).spec());
        return s;
    }

    /** Над клеткой или рядом с ней на блок выше — окно. */
    private static boolean underWindow(Map<Pos, BlockOp> m, Pos p) {
        for (int[] d : new int[][] {{0, 0}, {1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            BlockOp above = m.get(new Pos(p.x() + d[0], p.y() + 1, p.z() + d[1]));
            if (above != null && above.role() == Role.WINDOW) {
                return true;
            }
        }
        return false;
    }

    private static Map<Pos, BlockOp> byPos(BuildingPlan plan) {
        Map<Pos, BlockOp> m = new HashMap<>();
        for (BlockOp op : plan.ops()) {
            assertTrue(m.put(op.pos(), op) == null, "две операции в одной клетке: " + op.pos());
        }
        return m;
    }

    private static List<BlockOp> balconyDoors(BuildingPlan plan) {
        return plan.ops().stream()
                .filter(op -> op.role() == Role.BALCONY_DOOR && op.variant() == Variant.DOOR_LOWER).toList();
    }

    private static int storeyOf(BuildingSpec s, BlockOp op) {
        return (op.pos().y() - s.foundationDepth() - 1) / s.floorHeight();
    }

    @Test
    void noBalconiesWhenPatternIsNone() {
        BuildingPlan plan = STRATEGY.plan(base());
        assertTrue(plan.ops().stream().noneMatch(op ->
                op.role() == Role.BALCONY_DOOR || op.role() == Role.BALCONY_FLOOR || op.role() == Role.BALCONY_RAILING));
    }

    @Test
    void balconiesAppearOnlyOnUpperStoreysOfFrontAndBackFacades() {
        BuildingSpec s = base().toBuilder().balconies(BalconyPattern.ALL).build();
        BuildingPlan plan = STRATEGY.plan(s);
        List<BlockOp> doors = balconyDoors(plan);
        assertFalse(doors.isEmpty());
        int m = plan.margin();
        for (BlockOp d : doors) {
            assertTrue(storeyOf(s, d) >= 1, "балкон на первом этаже: " + d.pos());
            int z = d.pos().z() - m;
            assertTrue(z == 0 || z == s.depth() - 1, "балкон не на переднем или заднем фасаде: " + d.pos());
        }
        Set<Integer> storeys = new HashSet<>();
        for (BlockOp d : doors) {
            storeys.add(storeyOf(s, d));
        }
        assertEquals(Set.of(1, 2), storeys);
    }

    @Test
    void checkerPatternAlternatesAcrossBaysAndStoreys() {
        BuildingSpec s = base().toBuilder().balconies(BalconyPattern.CHECKER).build();
        BuildingPlan plan = STRATEGY.plan(s);
        List<BlockOp> doors = balconyDoors(plan);
        assertFalse(doors.isEmpty());
        int m = plan.margin();
        // в одном столбце балконы не стоят подряд на соседних этажах
        for (BlockOp a : doors) {
            for (BlockOp b : doors) {
                if (a.pos().x() == b.pos().x() && a.pos().z() == b.pos().z()) {
                    assertFalse(Math.abs(storeyOf(s, a) - storeyOf(s, b)) == 1,
                            "балконы друг над другом на соседних этажах: " + a.pos());
                }
            }
        }
        // на одном этаже и фасаде между соседними балконами минимум один пролёт
        Map<String, List<Integer>> perRow = new HashMap<>();
        for (BlockOp d : doors) {
            perRow.computeIfAbsent(storeyOf(s, d) + ":" + (d.pos().z() - m), k -> new ArrayList<>()).add(d.pos().x());
        }
        for (List<Integer> xs : perRow.values()) {
            xs.sort(Integer::compare);
            for (int i = 1; i < xs.size(); i++) {
                assertTrue(xs.get(i) - xs.get(i - 1) >= 4, "балконы шахматки слишком близко: " + xs);
            }
        }
    }

    @Test
    void patternsOrderedByAmountAndRowsUseOddStoreysOnly() {
        int all = balconyDoors(STRATEGY.plan(base().toBuilder().balconies(BalconyPattern.ALL).build())).size();
        int checker = balconyDoors(STRATEGY.plan(base().toBuilder().balconies(BalconyPattern.CHECKER).build())).size();
        int columns = balconyDoors(STRATEGY.plan(base().toBuilder().balconies(BalconyPattern.COLUMNS).build())).size();
        assertTrue(all > checker && all > columns, all + " " + checker + " " + columns);
        assertTrue(checker > 0 && columns > 0);

        BuildingSpec rows = base().toBuilder().balconies(BalconyPattern.ROWS).build();
        for (BlockOp d : balconyDoors(STRATEGY.plan(rows))) {
            assertEquals(1, storeyOf(rows, d) % 2);
        }
    }

    @Test
    void randomBalconiesAreReproducibleAndDependOnSeed() {
        BuildingSpec s = base().toBuilder().balconies(BalconyPattern.RANDOM).balconyChance(30).build();
        assertEquals(STRATEGY.plan(s.toBuilder().seed(7).build()), STRATEGY.plan(s.toBuilder().seed(7).build()));
        Set<Set<Pos>> variants = new HashSet<>();
        for (int seed = 0; seed < 20; seed++) {
            Set<Pos> set = new HashSet<>();
            for (BlockOp d : balconyDoors(STRATEGY.plan(s.toBuilder().seed(seed).build()))) {
                set.add(d.pos());
            }
            variants.add(set);
        }
        assertTrue(variants.size() >= 5, "случайные балконы почти не меняются: " + variants.size());
    }

    @Test
    void strictModeIgnoresSeedForFacadeElements() {
        BuildingSpec s = base().toBuilder().variability(Variability.STRICT).balconies(BalconyPattern.RANDOM)
                .acDensity(ElementDensity.HIGH).decor(DecorStyle.FRAMES).build();
        assertEquals(STRATEGY.plan(s.toBuilder().seed(1).build()), STRATEGY.plan(s.toBuilder().seed(999).build()));
    }

    @Test
    void everyBalconyHasFloorDoorwayAndRailingBeforeTheDoor() {
        for (BalconyPattern pattern : new BalconyPattern[] {BalconyPattern.ALL, BalconyPattern.CHECKER, BalconyPattern.RANDOM}) {
            for (int depth : new int[] {2, 3}) {
                BuildingSpec s = base().toBuilder().balconies(pattern).balconyDepth(depth).build();
                BuildingPlan plan = STRATEGY.plan(s);
                Map<Pos, BlockOp> m = byPos(plan);
                for (BlockOp door : balconyDoors(plan)) {
                    Facing out = door.facing().opposite();
                    BlockOp upper = m.get(door.pos().add(0, 1, 0));
                    assertEquals(Variant.DOOR_UPPER, upper.variant());
                    for (int q = 1; q <= depth; q++) {
                        Pos floorPos = door.pos().add(out.dx * q, -1, out.dz * q);
                        BlockOp floor = m.get(floorPos);
                        assertTrue(floor != null && floor.role() == Role.BALCONY_FLOOR, "нет плиты балкона: " + floorPos);
                        assertEquals(Variant.SLAB_TOP, floor.variant());
                    }
                    // перед дверью свободно на высоту двух блоков (проход на балкон)
                    for (int dy = 0; dy <= 1; dy++) {
                        BlockOp stand = m.get(door.pos().add(out.dx, dy, out.dz));
                        assertTrue(stand == null || stand.role() == Role.AIR, "ограждение перед дверью: " + stand);
                    }
                    // ограждение по образцам игрока: на краю плиты или сразу за ним (люки, полки по кромке)
                    BlockOp edge = m.get(door.pos().add(out.dx * depth, 0, out.dz * depth));
                    BlockOp beyond = m.get(door.pos().add(out.dx * (depth + 1), 0, out.dz * (depth + 1)));
                    assertTrue(edge != null && KIT_RAILS.contains(edge.role()) || beyond != null && KIT_RAILS.contains(beyond.role()),
                            "нет ограждения по внешнему краю");
                }
            }
        }
    }

    /** Элементы ограждения балконов по образцам игрока (BalconyKit). */
    private static final Set<Role> KIT_RAILS = EnumSet.of(Role.BALCONY_RAILING, Role.INTERIOR_RAILING, Role.WALL_POST,
            Role.BALCONY_GATE, Role.WINDOW_PANE, Role.SHUTTER, Role.FRAME_SHELF, Role.FRAME_STAIRS, Role.SILL);

    @Test
    void railingConnectionsAreSymmetricAndMatchNeighbours() {
        // у дома с ограждением из соединяющихся блоков (прутья, забор, стекло, столбики)
        BuildingSpec s = null;
        for (int seed = 1; s == null; seed++) {
            BuildingSpec c = base().toBuilder().balconies(BalconyPattern.ALL).seed(seed).build();
            if (STRATEGY.plan(c).ops().stream().anyMatch(op -> op.variantKey() != 0 && op.role().kind() == BlockKind.CONNECTING)) {
                s = c;
            }
        }
        for (Rotation r : Rotation.values()) {
            List<BlockOp> world = STRATEGY.plan(s).placed(new Pos(-50, 70, 20), r);
            Map<Pos, BlockOp> m = new HashMap<>();
            for (BlockOp op : world) {
                m.put(op.pos(), op);
            }
            int railings = 0;
            for (BlockOp op : world) {
                if (op.role().kind() != BlockKind.CONNECTING) {
                    assertEquals(0, op.mask(), "маска у блока без соединений");
                    continue;
                }
                railings++;
                for (Facing side : Facing.values()) {
                    BlockOp n = m.get(op.pos().add(side.dx, 0, side.dz));
                    boolean should = n != null && (n.role().kind() == BlockKind.CONNECTING
                            || n.role().kind() == BlockKind.FULL_BLOCK || PlanGrid.gateAlong(n, side));
                    assertEquals(should, op.connects(side), "соединение " + side + " у " + op.pos() + " при " + r);
                    if (should && n.role().kind() == BlockKind.CONNECTING) {
                        assertTrue(n.connects(side.opposite()), "несимметричное соединение");
                    }
                }
            }
            assertTrue(railings > 0);
        }
    }

    @Test
    void balconiesAreReachableFromTheRoomBehindTheirDoorAtEveryRotation() {
        // лестниц нет, поэтому балкон проверяется изнутри: игрок стоит в комнате у двери своего этажа
        for (BalconyPattern pattern : new BalconyPattern[] {BalconyPattern.ALL, BalconyPattern.CHECKER}) {
            BuildingSpec s = base().toBuilder().balconies(pattern).build();
            BuildingPlan plan = STRATEGY.plan(s);
            for (Rotation r : Rotation.values()) {
                Pos origin = new Pos(400, 64, 400);
                List<BlockOp> world = plan.placed(origin, r);
                PlanWalker walker = new PlanWalker(world, origin.y() + s.foundationDepth());
                int rw = r.rotatedWidth(plan.sizeX(), plan.sizeZ());
                int rd = r.rotatedDepth(plan.sizeX(), plan.sizeZ());
                int checked = 0;
                for (BlockOp door : world) {
                    if (door.role() == Role.BALCONY_DOOR && door.variant() == Variant.DOOR_LOWER) {
                        Facing out = door.facing().opposite();
                        Pos inside = door.pos().add(door.facing().dx, 0, door.facing().dz);
                        Pos stand = door.pos().add(out.dx, 0, out.dz);
                        Set<Pos> seen = walker.explore(inside, origin.x() - 3, origin.x() + rw + 3,
                                origin.y(), origin.y() + plan.sizeY() + 2, origin.z() - 3, origin.z() + rd + 3);
                        assertTrue(seen.contains(stand), "балкон недостижим из комнаты: " + stand + ", " + pattern + ", " + r);
                        checked++;
                    }
                }
                assertTrue(checked > 0);
            }
        }
    }

    @Test
    void acUnitsHangOnSolidWallsAndNeverOnBalconiesDoorsOrWindows() {
        BuildingSpec s = base().toBuilder().acDensity(ElementDensity.HIGH).balconies(BalconyPattern.CHECKER)
                .balconyChance(40).build();
        BuildingPlan plan = STRATEGY.plan(s);
        Map<Pos, BlockOp> m = byPos(plan);
        int count = 0;
        for (BlockOp ac : plan.ops()) {
            if (ac.role() != Role.AC_UNIT) {
                continue;
            }
            count++;
            BlockOp vent = m.get(ac.pos().add(0, 1, 0));
            assertTrue(vent != null && vent.role() == Role.AC_VENT, "над блоком кондиционера нет люка: " + ac.pos());
            assertEquals(Variant.TRAPDOOR_BOTTOM, vent.variant());
            boolean attached = false;
            for (Facing side : Facing.values()) {
                BlockOp wall = m.get(ac.pos().add(side.dx, 0, side.dz));
                if (wall != null && wall.role().kind() == BlockKind.FULL_BLOCK && wall.role() != Role.WINDOW) {
                    attached = true;
                }
                assertTrue(wall == null || wall.role() != Role.BALCONY_DOOR,
                        "кондиционер перекрывает дверь балкона: " + ac.pos());
            }
            assertTrue(attached, "кондиционер висит в воздухе: " + ac.pos());
        }
        assertTrue(count > 0);
        long vents = plan.ops().stream().filter(op -> op.role() == Role.AC_VENT).count();
        assertEquals((long) count, vents, "у каждого блока кондиционера ровно один люк");
        assertEquals(BlockKind.FULL_BLOCK, Role.AC_UNIT.kind());
        assertEquals(BlockKind.TRAPDOOR, Role.AC_VENT.kind());
        assertEquals("minecraft:iron_block", Role.AC_UNIT.defaultBlockId());
        assertEquals("minecraft:iron_trapdoor", Role.AC_VENT.defaultBlockId());
    }

    @Test
    void acDensityScalesAndDoesNotMoveBalconiesWindowsOrDoor() {
        BuildingSpec low = base().toBuilder().acDensity(ElementDensity.LOW).balconies(BalconyPattern.CHECKER).build();
        BuildingSpec high = low.toBuilder().acDensity(ElementDensity.HIGH).build();
        BuildingPlan pl = STRATEGY.plan(low);
        BuildingPlan ph = STRATEGY.plan(high);
        long cl = pl.ops().stream().filter(op -> op.role() == Role.AC_UNIT).count();
        long ch = ph.ops().stream().filter(op -> op.role() == Role.AC_UNIT).count();
        assertTrue(ch > cl, cl + " < " + ch);
        Set<Role> stable = EnumSet.of(Role.WINDOW, Role.DOOR, Role.BALCONY_DOOR, Role.BALCONY_FLOOR, Role.BALCONY_RAILING);
        assertEquals(filter(pl, stable), filter(ph, stable));
        assertEquals(pl.sizeX(), ph.sizeX());
        assertEquals(pl.sizeY(), ph.sizeY());
    }

    private static Set<BlockOp> filter(BuildingPlan plan, Set<Role> roles) {
        Set<BlockOp> set = new HashSet<>();
        for (BlockOp op : plan.ops()) {
            if (roles.contains(op.role())) {
                set.add(op.withMask(0)); // соединения решёток зависят от соседних блоков (в том числе кондиционера)
            }
        }
        return set;
    }

    @Test
    void decorSillsAndLintelsSitOnWallsAndFramesAddLintels() {
        BuildingSpec sills = base().toBuilder().decor(DecorStyle.SILLS).build();
        BuildingSpec frames = base().toBuilder().decor(DecorStyle.FRAMES).build();
        BuildingPlan ps = STRATEGY.plan(sills);
        BuildingPlan pf = STRATEGY.plan(frames);
        long ns = ps.ops().stream().filter(op -> op.role() == Role.SILL).count();
        long nf = pf.ops().stream().filter(op -> op.role() == Role.SILL).count();
        assertTrue(ns > 0 && nf > ns, ns + " " + nf);
        // плиты входной группы (та же роль в образцах входов) есть и без декора и лежат как в образце: их не проверяем
        BuildingPlan plain = STRATEGY.plan(base());
        Set<Pos> porch = new HashSet<>();
        plain.ops().stream().filter(op -> op.role() == Role.SILL).forEach(op -> porch.add(op.pos()));
        assertTrue(ps.ops().stream().filter(op -> op.role() == Role.SILL && !porch.contains(op.pos())).allMatch(op -> op.variant() == Variant.SLAB_TOP));
        Map<Pos, BlockOp> m = byPos(pf);
        for (BlockOp sill : pf.ops()) {
            if (sill.role() != Role.SILL || porch.contains(sill.pos())) {
                continue;
            }
            boolean attached = false;
            for (Facing side : Facing.values()) {
                BlockOp wall = m.get(sill.pos().add(side.dx, 0, side.dz));
                if (wall != null && wall.role().kind() == BlockKind.FULL_BLOCK) {
                    attached = true;
                }
            }
            assertTrue(attached, "карниз или подоконник в воздухе: " + sill.pos());
        }
        Map<Pos, BlockOp> mp = byPos(plain);
        assertTrue(plain.ops().stream().noneMatch(op -> op.role() == Role.SILL && underWindow(mp, op.pos())));
    }

    @Test
    void facadeElementsNeverChangeBodyGeometryOrBreakConnectivity() {
        for (Variability v : Variability.values()) {
            for (int seed = 0; seed < 8; seed++) {
                BuildingSpec s = base().toBuilder().variability(v).seed(seed).balconies(BalconyPattern.RANDOM)
                        .acDensity(ElementDensity.MEDIUM).decor(DecorStyle.FRAMES).balconyDepth(2 + seed % 2).build();
                BuildingPlan plan = STRATEGY.plan(s);
                byPos(plan);
                for (BlockOp op : plan.ops()) {
                    Pos p = op.pos();
                    assertTrue(p.x() >= 0 && p.x() < plan.sizeX() && p.y() >= 0 && p.y() < plan.sizeY()
                            && p.z() >= 0 && p.z() < plan.sizeZ(), "вне границ: " + p + " " + op.role());
                }
                Pos origin = new Pos(0, 64, 0);
                PlanWalker walker = new PlanWalker(plan.placed(origin, Rotation.R0), origin.y() + s.foundationDepth());
                Set<Pos> seen = walker.explore(plan.entranceWorld(origin, Rotation.R0), -3, plan.sizeX() + 3,
                        origin.y(), origin.y() + plan.sizeY() + 2, -3, plan.sizeZ() + 3);
                // лестниц нет: от двери достижим первый этаж, на остальных центр комнаты свободен (3 блока воздуха)
                Map<Pos, BlockOp> ops = byPos(plan);
                for (int k = 0; k < s.floors(); k++) {
                    Pos c = new Pos(plan.margin() + s.width() / 2, origin.y() + s.foundationDepth() + k * s.floorHeight() + 1,
                            plan.margin() + s.depth() / 2);
                    if (k == 0) {
                        assertTrue(Near.contains(seen, c), "первый этаж недостижим, " + v + ", seed " + seed);
                    }
                    Pos local = new Pos(c.x(), c.y() - origin.y(), c.z());
                    for (int dy = 0; dy < 2; dy++) {
                        BlockOp op = ops.get(local.add(0, dy, 0));
                        assertTrue(op == null || op.role() == Role.AIR || op.role() == Role.STAIRS || op.role() == Role.FLOOR, "комната этажа " + (k + 1) + " занята: " + local);
                    }
                }
            }
        }
    }

    @Test
    void planMarginFollowsSpecNotSeed() {
        BuildingSpec s = base().toBuilder().balconies(BalconyPattern.ALL).balconyDepth(3).build();
        Set<Integer> margins = new HashSet<>();
        for (int seed = 0; seed < 10; seed++) {
            margins.add(STRATEGY.plan(s.toBuilder().seed(seed).build()).margin());
        }
        assertEquals(Set.of(4), margins);
        assertEquals(4, STRATEGY.plan(base().toBuilder().decor(DecorStyle.SILLS).roofOverhang(0).build()).margin()); // каменное крыльцо занимает 4 блока
    }

    private static long count(BuildingPlan plan, Role... roles) {
        Set<Role> set = EnumSet.copyOf(java.util.List.of(roles));
        return plan.ops().stream().filter(op -> set.contains(op.role())).count();
    }

    @Test
    void balconyChanceMakesBalconiesRareAndNeverCoversEveryWindow() {
        long rare = 0;
        long all = 0;
        for (int seed = 0; seed < 40; seed++) {
            BuildingSpec s = base().toBuilder().balconies(BalconyPattern.ALL).seed(seed).build();
            all += balconyDoors(STRATEGY.plan(s)).size();
            rare += balconyDoors(STRATEGY.plan(s.toBuilder().balconyChance(10).build())).size();
        }
        assertTrue(rare > 0, "при шансе 10% балконов нет вообще");
        assertTrue(rare * 4 < all, "балконы недостаточно редки: " + rare + " против " + all);
        assertTrue(rare * 20 > all, "балконы слишком редки: " + rare + " против " + all);
        assertEquals(0, balconyDoors(STRATEGY.plan(base().toBuilder().balconies(BalconyPattern.ALL).balconyChance(0).build())).size());
    }

    @Test
    void defaultAcFrequencyIsHalfOfTheDefaultBalconyFrequency() {
        BuildingSpec d = BuildingSpec.defaultsFor(BuildingType.PRIVATE_HOUSE).toBuilder().interiorMode(InteriorMode.SHELL).build();
        assertEquals(ElementDensity.LOW, d.acDensity());
        assertEquals(FacadeRates.balconyProbability(d.balconyChance()) / 2, FacadeRates.acProbability(d.acDensity()), 1e-9);
        assertTrue(FacadeRates.acProbability(ElementDensity.LOW) < FacadeRates.acProbability(ElementDensity.MEDIUM));
        assertTrue(FacadeRates.acProbability(ElementDensity.MEDIUM) < FacadeRates.acProbability(ElementDensity.HIGH));
    }

    @Test
    void everyBalconyHasOneSharedMaterialKeyAndOtherBlocksHaveNone() {
        BuildingSpec s = base().toBuilder().balconies(BalconyPattern.CHECKER).decor(DecorStyle.FRAMES)
                .acDensity(ElementDensity.MEDIUM).build();
        BuildingPlan plan = STRATEGY.plan(s);
        Map<Integer, Set<Role>> rolesByKey = new HashMap<>();
        Map<Integer, Set<Pos>> doorsByKey = new HashMap<>();
        for (BlockOp op : plan.ops()) {
            boolean always = op.role() == Role.BALCONY_FLOOR || op.role() == Role.BALCONY_DOOR;
            // ограждение по образцам игрока может быть из стекла, люков, столбиков: у них ключ только в составе балкона
            boolean balconyPart = always || op.variantKey() != 0;
            if (!balconyPart) {
                continue;
            }
            assertTrue(always || KIT_RAILS.contains(op.role()), "ключ у блока вне балкона: " + op.role());
            assertTrue(op.variantKey() != 0, "у блока балкона нет ключа");
            rolesByKey.computeIfAbsent(op.variantKey(), k -> EnumSet.noneOf(Role.class)).add(op.role());
            if (op.role() == Role.BALCONY_DOOR && op.variant() == Variant.DOOR_LOWER) {
                doorsByKey.computeIfAbsent(op.variantKey(), k -> new HashSet<>()).add(op.pos());
            }
        }
        assertFalse(rolesByKey.isEmpty());
        for (Map.Entry<Integer, Set<Pos>> e : doorsByKey.entrySet()) {
            assertEquals(1, e.getValue().size(), "у одного ключа несколько балконов");
        }
        assertEquals(rolesByKey.size(), doorsByKey.size());
        // ключи переживают поворот и при этом остаются теми же
        for (BlockOp op : plan.placed(new Pos(5, 60, 5), Rotation.R180)) {
            if (op.role() == Role.BALCONY_DOOR) {
                assertTrue(rolesByKey.containsKey(op.variantKey()));
            }
        }
    }

    @Test
    void inTwoWideBaysTheDoorTakesOneColumnAndTheOtherStaysAWindow() {
        Set<String> sides = new HashSet<>();
        int checked = 0;
        for (int seed = 0; seed < 60; seed++) {
            BuildingSpec s = base().toBuilder().width(16).depth(14).balconies(BalconyPattern.ALL).seed(seed).build();
            BuildingPlan plan = STRATEGY.plan(s);
            Map<Pos, BlockOp> m = byPos(plan);
            for (BlockOp door : balconyDoors(plan)) {
                boolean alongX = door.facing() == Facing.NORTH || door.facing() == Facing.SOUTH;
                Pos left = door.pos().add(alongX ? -1 : 0, 1, alongX ? 0 : -1);
                Pos right = door.pos().add(alongX ? 1 : 0, 1, alongX ? 0 : 1);
                boolean lw = m.get(left) != null && m.get(left).role() == Role.WINDOW;
                boolean rw = m.get(right) != null && m.get(right).role() == Role.WINDOW;
                if (lw != rw) { // пролёт шириной 2: рядом с дверью окно
                    sides.add(lw ? "окно слева" : "окно справа");
                    checked++;
                }
            }
        }
        assertTrue(checked > 10, "не нашлось пролётов шириной 2: " + checked);
        assertEquals(2, sides.size(), "дверь всегда с одной стороны пролёта: " + sides);
    }
}
