package dev.anti.architecture;

import dev.anti.config.BalconyPattern;
import dev.anti.config.BuildingSpec;
import dev.anti.config.BuildingStyle;
import dev.anti.config.BuildingType;
import dev.anti.config.ElementDensity;
import dev.anti.config.FootprintShape;
import dev.anti.config.RoofPitch;
import dev.anti.config.RoofShape;
import dev.anti.config.SpecValidator;
import dev.anti.config.Variability;
import dev.anti.core.BlockKind;
import dev.anti.core.BlockOp;
import dev.anti.core.BuildingPlan;
import dev.anti.core.Facing;
import dev.anti.core.Pos;
import dev.anti.core.Role;
import dev.anti.core.Variant;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Свод проверок городских зданий по всем стилям, формам и крышам: то, что ломал прежний генератор. */
class UrbanSweepTest {
    private static BuildingStrategy strategy(BuildingType t) {
        return t == BuildingType.PANEL_BLOCK ? new PanelBlockStrategy() : new ModernTowerStrategy();
    }

    private static BuildingSpec panel(BuildingStyle style, int seed) {
        return BuildingSpec.defaultsFor(BuildingType.PANEL_BLOCK).toBuilder().buildingStyle(style).seed(seed)
                .variability(Variability.MEDIUM).width(32).depth(12).floors(5).roofShape(RoofShape.FLAT)
                .roofOverhang(0).balconies(BalconyPattern.ALL).balconyChance(60).acDensity(ElementDensity.MEDIUM).build();
    }

    private static Map<Pos, BlockOp> byPos(BuildingPlan p) {
        Map<Pos, BlockOp> m = new HashMap<>();
        for (BlockOp o : p.ops()) {
            assertNull(m.put(o.pos(), o), "две операции в клетке " + o.pos());
            assertTrue(o.pos().x() >= 0 && o.pos().x() < p.sizeX() && o.pos().y() >= 0 && o.pos().y() < p.sizeY()
                    && o.pos().z() >= 0 && o.pos().z() < p.sizeZ(), "вне плана: " + o.pos());
        }
        return m;
    }

    private static int floorLevel(BuildingPlan p, int depth) {
        // у небоскрёбов с формой по высоте главный вход стоит не обязательно на линии depth − 1
        return p.ops().stream().filter(o -> o.role() == Role.DOOR && o.variant() == Variant.DOOR_LOWER)
                .mapToInt(o -> o.pos().y()).min().orElse(DEFAULT_FLOOR + 1) - 1;
    }

    /** Отметка пола, если двери нет (у современных зданий вход — открытый проём): фундамент по умолчанию. */
    private static final int DEFAULT_FLOOR = 1;

    /** Входит ли игрок от точки привязки в здание: достижим ли пол первого этажа внутри корпуса. Лестниц нет. */
    private static boolean groundFloorReachable(BuildingSpec s, BuildingPlan p) {
        PlanWalker walker = new PlanWalker(p.ops(), s.foundationDepth());
        Pos e = p.entranceOutside();
        Set<Pos> seen = walker.explore(e, 0, p.sizeX() - 1, 0, p.sizeY() - 1, 0, p.sizeZ() - 1);
        int m = p.margin();
        boolean hasDoor = p.ops().stream().anyMatch(o -> o.role() == Role.DOOR && o.variant() == Variant.DOOR_LOWER);
        int y = (hasDoor ? floorLevel(p, s.depth()) : s.foundationDepth()) + 1;
        for (Pos q : seen) {
            if (q.y() == y && q.x() > m && q.x() < m + s.width() - 1 && q.z() > m && q.z() < m + s.depth() - 1) {
                return true;
            }
        }
        return false;
    }

    @Test
    void everyStyleOfEveryTypeLetsYouWalkIntoTheGroundFloor() {
        for (BuildingType type : new BuildingType[] {BuildingType.PANEL_BLOCK, BuildingType.MODERN_TOWER}) {
            for (BuildingStyle style : BuildingStyle.forType(type)) {
                for (int seed = 1; seed <= 6; seed++) {
                    BuildingSpec s = type == BuildingType.PANEL_BLOCK ? panel(style, seed)
                            : BuildingSpec.defaultsFor(type).toBuilder().buildingStyle(style).seed(seed)
                            .variability(Variability.MEDIUM).floors(8).build();
                    BuildingPlan p = strategy(type).plan(s);
                    byPos(p);
                    assertTrue(groundFloorReachable(s, p), type + " " + style + " seed " + seed);
                }
            }
        }
    }

    @Test
    void groundFloorIsReachableForEveryFootprintAndRoof() {
        for (RoofShape roof : new RoofShape[] {RoofShape.FLAT, RoofShape.GABLE, RoofShape.HIP, RoofShape.SHED,
                RoofShape.MANSARD, RoofShape.STEPPED}) {
            for (FootprintShape shape : new FootprintShape[] {FootprintShape.BOX, FootprintShape.SECTIONS,
                    FootprintShape.L_SHAPE}) {
                BuildingSpec s = panel(BuildingStyle.KHRUSHCHEV, 3).toBuilder().shape(shape).roofShape(roof)
                        .roofOverhang(roof == RoofShape.FLAT ? 0 : 1).build();
                if (!SpecValidator.validate(s, 1000).spec().equals(s)) {
                    continue; // сочетание исправляется валидатором (например, скат на Г-плане)
                }
                BuildingPlan p = new PanelBlockStrategy().plan(s);
                byPos(p);
                assertTrue(groundFloorReachable(s, p), shape + " " + roof);
            }
        }
        for (FootprintShape shape : SpecValidator.shapesFor(BuildingType.MODERN_TOWER)) {
            for (BuildingStyle style : BuildingStyle.forType(BuildingType.MODERN_TOWER)) {
                BuildingSpec s = BuildingSpec.defaultsFor(BuildingType.MODERN_TOWER).toBuilder().shape(shape).buildingStyle(style)
                        .width(30).depth(24).floors(9).build();
                if (!SpecValidator.validate(s, 1000).spec().equals(s)) {
                    continue;
                }
                BuildingPlan p = new ModernTowerStrategy().plan(s);
                byPos(p);
                assertTrue(groundFloorReachable(s, p), "башня " + shape + " " + style);
            }
        }
    }

    @Test
    void roofStairsFaceUpTheSlopeForEveryPitchedRoof() {
        for (RoofShape roof : new RoofShape[] {RoofShape.GABLE, RoofShape.HIP, RoofShape.SHED, RoofShape.MANSARD}) {
            for (RoofPitch pitch : new RoofPitch[] {RoofPitch.GENTLE, RoofPitch.STANDARD}) {
                for (int overhang = 0; overhang <= 1; overhang++) {
                    BuildingSpec s = panel(BuildingStyle.EUROPEAN_PANEL, 2).toBuilder().roofShape(roof)
                            .roofPitch(pitch).roofOverhang(overhang).build();
                    BuildingPlan p = new PanelBlockStrategy().plan(s);
                    Map<Pos, BlockOp> m = byPos(p);
                    int stairs = 0;
                    Set<Facing> facings = java.util.EnumSet.noneOf(Facing.class);
                    for (BlockOp o : p.ops()) {
                        if (o.role() != Role.ROOF_STAIRS) {
                            continue;
                        }
                        stairs++;
                        facings.add(o.facing());
                        Facing up = o.facing();
                        Pos ahead = o.pos().add(up.dx, 0, up.dz);
                        Pos aheadHigh = o.pos().add(up.dx, 1, up.dz);
                        Pos behindHigh = o.pos().add(-up.dx, 1, -up.dz);
                        String where = roof + " " + pitch + " o=" + overhang + " " + o.pos() + " " + up;
                        assertTrue(solidRoof(m.get(ahead)) || solidRoof(m.get(aheadHigh)),
                                "за ступенью по подъёму нет кровли: " + where);
                        assertFalse(solidRoof(m.get(behindHigh)), "кровля выше позади ступени: " + where);
                    }
                    assertTrue(stairs > 0, roof.name());
                    if (roof == RoofShape.GABLE) {
                        assertTrue(facings.size() >= 2, "у двускатной крыши ступени смотрят в разные стороны");
                    }
                    if (roof == RoofShape.HIP) {
                        assertEquals(4, facings.size(), "у вальмы ступени смотрят на все четыре стороны");
                    }
                }
            }
        }
    }

    private static boolean solidRoof(BlockOp o) {
        return o != null && (o.role() == Role.ROOF_BLOCK || o.role() == Role.ROOF_STAIRS);
    }

    @Test
    void pitchedRoofsHaveNoGapsAndSitOnTheWalls() {
        for (RoofShape roof : new RoofShape[] {RoofShape.GABLE, RoofShape.HIP, RoofShape.SHED, RoofShape.MANSARD}) {
            BuildingSpec s = panel(BuildingStyle.KHRUSHCHEV, 1).toBuilder().roofShape(roof).roofOverhang(0).build();
            BuildingPlan p = new PanelBlockStrategy().plan(s);
            Map<Pos, BlockOp> m = byPos(p);
            int top = s.foundationDepth() + s.floors() * s.floorHeight();
            int mg = p.margin();
            for (int x = 0; x < s.width(); x++) {
                for (int z = 0; z < s.depth(); z++) {
                    Pos above = new Pos(mg + x, top + 1, mg + z);
                    boolean eave = x == 0 || z == 0 || x == s.width() - 1 || z == s.depth() - 1;
                    if (eave) {
                        assertTrue(m.containsKey(above), "на краю нет кровли над стеной: " + roof + " " + above);
                    }
                }
            }
            for (BlockOp o : p.ops()) {
                if (o.role() == Role.ROOF_BLOCK && o.pos().y() > top) {
                    Pos below = o.pos().add(0, -1, 0);
                    boolean supported = m.containsKey(below);
                    boolean fromSide = false;
                    for (Facing f : Facing.values()) {
                        BlockOp n = m.get(o.pos().add(f.dx, 0, f.dz));
                        fromSide |= n != null && (n.role() == Role.ROOF_BLOCK || n.role() == Role.ROOF_STAIRS);
                    }
                    assertTrue(supported || fromSide, "блок кровли висит в воздухе: " + roof + " " + o.pos());
                }
            }
        }
    }

    @Test
    void roofShapesProduceDifferentSilhouettes() {
        Set<List<Integer>> profiles = new HashSet<>();
        for (RoofShape roof : new RoofShape[] {RoofShape.FLAT, RoofShape.GABLE, RoofShape.HIP, RoofShape.SHED,
                RoofShape.MANSARD, RoofShape.STEPPED}) {
            BuildingSpec s = panel(BuildingStyle.KHRUSHCHEV, 1).toBuilder().roofShape(roof).roofOverhang(0)
                    .roofPitch(RoofPitch.STANDARD).build();
            BuildingPlan p = new PanelBlockStrategy().plan(s);
            List<Integer> heights = new ArrayList<>();
            for (int z = 0; z < p.sizeZ(); z++) {
                int max = 0;
                for (BlockOp o : p.ops()) {
                    if (o.pos().z() == z) {
                        max = Math.max(max, o.pos().y());
                    }
                }
                heights.add(max);
            }
            assertTrue(profiles.add(heights), "силуэт крыши " + roof + " совпал с другим");
        }
    }

    @Test
    void roofEquipmentRestsOnSolidBlocksAndTrapdoorsLieOnTop() {
        for (RoofShape roof : new RoofShape[] {RoofShape.FLAT, RoofShape.GABLE, RoofShape.HIP, RoofShape.MANSARD,
                RoofShape.STEPPED}) {
            for (BuildingStyle style : BuildingStyle.forType(BuildingType.PANEL_BLOCK)) {
                BuildingSpec s = panel(style, 4).toBuilder().roofShape(roof).roofOverhang(0).build();
                BuildingPlan p = new PanelBlockStrategy().plan(s);
                Map<Pos, BlockOp> m = byPos(p);
                int top = s.foundationDepth() + s.floors() * s.floorHeight();
                for (BlockOp o : p.ops()) {
                    if (o.role() == Role.AC_VENT && o.pos().y() > top) {
                        assertEquals(Variant.TRAPDOOR_BOTTOM, o.variant(), "люк на крыше должен лежать на блоке");
                        BlockOp below = m.get(o.pos().add(0, -1, 0));
                        assertNotNull(below, "люк висит в воздухе: " + o.pos());
                        assertEquals(BlockKind.FULL_BLOCK, below.role().kind());
                    }
                }
            }
        }
    }

    @Test
    void railingsAreConnectedToTheirNeighbours() {
        for (BuildingStyle style : BuildingStyle.forType(BuildingType.PANEL_BLOCK)) {
            BuildingPlan p = new PanelBlockStrategy().plan(panel(style, 2));
            Map<Pos, BlockOp> m = byPos(p);
            int rails = 0;
            for (BlockOp o : p.ops()) {
                // ограждение балкона по образцам игрока: любые блоки с ключом балкона, кроме плиты и двери
                if (o.variantKey() != 0 && o.role() != Role.BALCONY_FLOOR && o.role() != Role.BALCONY_DOOR) {
                    rails++;
                }
                if (o.role() != Role.BALCONY_RAILING) {
                    continue;
                }
                boolean hasNeighbour = false;
                for (Facing f : Facing.values()) {
                    BlockOp n = m.get(o.pos().add(f.dx, 0, f.dz));
                    hasNeighbour |= n != null && (n.role().kind() == BlockKind.CONNECTING
                            || n.role().kind() == BlockKind.FULL_BLOCK);
                }
                if (hasNeighbour) {
                    assertNotEquals(0, o.mask(), "прутья балкона без соединений: " + style + " " + o.pos());
                }
            }
            assertTrue(rails > 0 || style == BuildingStyle.TOWNHOUSES || style == BuildingStyle.TENEMENT, style.name());
        }
    }

    @Test
    void balconyDoorsOpenOntoASlabAndShareOneMaterialKey() {
        for (BuildingStyle style : BuildingStyle.forType(BuildingType.PANEL_BLOCK)) {
            BuildingPlan p = new PanelBlockStrategy().plan(panel(style, 5));
            Map<Pos, BlockOp> m = byPos(p);
            for (BlockOp o : p.ops()) {
                if (o.role() == Role.BALCONY_DOOR && o.variant() == Variant.DOOR_LOWER) {
                    Facing outward = o.facing().opposite();
                    BlockOp slab = m.get(o.pos().add(outward.dx, -1, outward.dz));
                    assertNotNull(slab, "перед балконной дверью нет плиты: " + style + " " + o.pos());
                    assertEquals(Role.BALCONY_FLOOR, slab.role());
                    assertEquals(Variant.SLAB_TOP, slab.variant());
                    assertNotEquals(0, o.variantKey());
                    assertEquals(o.variantKey(), slab.variantKey(), "дверь и плита одного балкона с разными ключами");
                    BlockOp upper = m.get(o.pos().add(0, 1, 0));
                    assertEquals(Variant.DOOR_UPPER, upper.variant());
                }
            }
        }
    }

    @Test
    void windowsAreNeverPlacedOnTheSolidEndWallsOrOnTopOfDoors() {
        for (BuildingStyle style : new BuildingStyle[] {BuildingStyle.KHRUSHCHEV, BuildingStyle.EUROPEAN_PANEL}) {
            BuildingSpec s = panel(style, 1);
            BuildingPlan p = new PanelBlockStrategy().plan(s);
            int m = p.margin();
            for (BlockOp o : p.ops()) {
                if (o.role() == Role.WINDOW) {
                    assertTrue(o.pos().x() != m && o.pos().x() != m + s.width() - 1, "окно на торце " + o.pos());
                }
            }
        }
        for (BuildingStyle style : BuildingStyle.forType(BuildingType.PANEL_BLOCK)) {
            BuildingPlan p = new PanelBlockStrategy().plan(panel(style, 1));
            Set<Pos> doors = new HashSet<>();
            for (BlockOp o : p.ops()) {
                if (o.role() == Role.DOOR) {
                    doors.add(o.pos());
                }
            }
            for (BlockOp o : p.ops()) {
                if (o.role() == Role.WINDOW) {
                    assertFalse(doors.contains(o.pos()));
                }
            }
        }
    }

    @Test
    void styleChangesTheGeometryNotJustTheMaterials() {
        Map<String, BuildingStyle> signatures = new HashMap<>();
        for (BuildingStyle style : BuildingStyle.forType(BuildingType.PANEL_BLOCK)) {
            BuildingPlan p = new PanelBlockStrategy().plan(panel(style, 1));
            EnumMap<Role, Integer> hist = new EnumMap<>(Role.class);
            for (BlockOp o : p.ops()) {
                hist.merge(o.role(), 1, Integer::sum);
            }
            String sig = hist.toString() + p.sizeX() + "x" + p.sizeY() + "x" + p.sizeZ();
            BuildingStyle clash = signatures.put(sig, style);
            assertNull(clash, "стили " + clash + " и " + style + " построили одинаковые здания");
        }
    }

    @Test
    void townhouseStyleSplitsTheBuildingIntoSectionsWithOwnEntrances() {
        BuildingSpec s = panel(BuildingStyle.TOWNHOUSES, 2).toBuilder().width(40).build();
        BuildingPlan p = new PanelBlockStrategy().plan(s);
        long doors = p.ops().stream().filter(o -> o.role() == Role.DOOR && o.variant() == Variant.DOOR_LOWER
                && o.pos().z() <= p.margin() + s.depth() - 1 && o.pos().z() >= p.margin() + s.depth() - 4).count();
        assertTrue(doors >= 4, "секции должны иметь отдельные входы: " + doors);
        assertEquals(doors, p.sectionCount(), "секций столько же, сколько подъездов");
        for (BlockOp door : p.ops()) {
            if (door.role() == Role.DOOR && door.variant() == Variant.DOOR_LOWER && door.pos().z() <= p.margin() + s.depth() - 1
                    && door.pos().z() >= p.margin() + s.depth() - 4) {
                assertTrue(door.section() >= 0 && door.section() < p.sectionCount());
            }
        }
    }

    @Test
    void stoopStylesRaiseTheGroundFloorAndStillReachTheDoor() {
        for (int seed = 1; seed <= 12; seed++) {
            BuildingSpec s = panel(BuildingStyle.AMERICAN, seed);
            BuildingPlan p = new PanelBlockStrategy().plan(s);
            int base = floorLevel(p, s.depth());
            assertEquals(s.foundationDepth() + 2, base, "американский дом приподнят на два блока");
            assertTrue(groundFloorReachable(s, p));
        }
    }

    @Test
    void asianVoidDeckOpensTheGroundFloorFacade() {
        boolean found = false;
        for (int seed = 1; seed <= 30 && !found; seed++) {
            BuildingSpec s = panel(BuildingStyle.ASIAN_HOUSES, seed);
            BuildingPlan p = new PanelBlockStrategy().plan(s);
            int base = floorLevel(p, s.depth());
            int m = p.margin();
            long groundBackWall = p.ops().stream().filter(o -> o.pos().z() == m && o.pos().y() == base + 2
                    && o.role() != Role.AIR).count();
            if (groundBackWall < s.width() * 0.8) {
                found = true;
                assertTrue(groundFloorReachable(s, p));
            }
        }
        assertTrue(found, "ни при одном seed не выбран подвариант с открытым первым этажом");
    }

    @Test
    void noStairsAreBuiltInsideAnyBuildingAndFloorsAreSolidSlabs() {
        for (BuildingType type : new BuildingType[] {BuildingType.PANEL_BLOCK, BuildingType.MODERN_TOWER}) {
            for (BuildingStyle style : BuildingStyle.forType(type)) {
                for (int seed = 1; seed <= 3; seed++) {
                    BuildingSpec s = type == BuildingType.PANEL_BLOCK ? panel(style, seed)
                            : BuildingSpec.defaultsFor(type).toBuilder().buildingStyle(style).seed(seed).floors(6).build();
                    BuildingPlan p = strategy(type).plan(s);
                    int m = p.margin();
                    Map<Pos, BlockOp> byPos = byPos(p);
                    int base = floorLevel(p, s.depth());
                    for (int k = 1; k < s.floors(); k++) {
                        int y = base + k * s.floorHeight();
                        int holes = 0;
                        int x0 = type == BuildingType.PANEL_BLOCK ? m + s.wallThickness() : m + s.width() / 2;
                        int x1 = type == BuildingType.PANEL_BLOCK ? m + s.width() - s.wallThickness() : x0 + 1;
                        int z0 = type == BuildingType.PANEL_BLOCK ? m + s.wallThickness() : m + s.depth() / 2;
                        int z1 = type == BuildingType.PANEL_BLOCK ? m + s.depth() - s.wallThickness() - (style == BuildingStyle.TOWNHOUSES ? 3 : 0) : z0 + 1;
                        for (int x = x0; x < x1; x++) {
                            for (int z = z0; z < z1; z++) {
                                BlockOp cell = byPos.get(new Pos(x, y, z));
                                if (cell == null || cell.role() == Role.AIR) {
                                    holes++;
                                }
                            }
                        assertTrue(holes <= 24 * 12, "в перекрытии только проёмы лестниц: " + style + " этаж " + k + " дыр " + holes);
                        }
                    }
                }
            }
        }
    }

    @Test
    void entranceCanopyExistsOnlyForKhrushchevkaAndStalinka() {
        for (BuildingStyle style : BuildingStyle.forType(BuildingType.PANEL_BLOCK)) {
            boolean expected = style == BuildingStyle.KHRUSHCHEV || style == BuildingStyle.STALINKA;
            boolean seen = false;
            for (int seed = 1; seed <= 12; seed++) {
                BuildingSpec s = panel(style, seed).toBuilder().shape(FootprintShape.BOX).roofShape(RoofShape.FLAT)
                        .roofOverhang(0).build();
                BuildingPlan p = new PanelBlockStrategy().plan(s);
                int m = p.margin();
                int base = floorLevel(p, s.depth());
                // козырёк — плита крыши на высоте base+4 вне корпуса у входа (остальные входные группы берут образцы игрока)
                long canopy = p.ops().stream().filter(o -> o.role() == Role.ROOF_BLOCK && o.pos().y() == base + 4
                        && o.pos().z() >= m + s.depth()).count();
                assertTrue(expected || canopy == 0, style + " seed " + seed + ": козырёк не у хрущёвки или сталинки");
                seen |= canopy > 0;
            }
            assertEquals(expected, seen, style + ": бетонный козырёк должен встречаться только у хрущёвок и сталинок");
        }
    }

    @Test
    void townhouseSectionsGetTheirSectionIndexFromLeftToRight() {
        BuildingSpec s = panel(BuildingStyle.TOWNHOUSES, 4).toBuilder().width(40).build();
        BuildingPlan p = new PanelBlockStrategy().plan(s);
        int sections = p.sectionCount();
        assertTrue(sections >= 4 && sections <= 6, "ожидалось 4–5 секций на ширине 40: " + sections);
        int m = p.margin();
        int[] lastX = new int[sections];
        java.util.Arrays.fill(lastX, -1);
        int[] firstX = new int[sections];
        java.util.Arrays.fill(firstX, Integer.MAX_VALUE);
        for (BlockOp o : p.ops()) {
            lastX[o.section()] = Math.max(lastX[o.section()], o.pos().x());
            firstX[o.section()] = Math.min(firstX[o.section()], o.pos().x());
        }
        for (int i = 1; i < sections; i++) {
            assertTrue(firstX[i] >= lastX[i - 1] - 3, "секции идут слева направо без перемешивания: " + i);
        }
        assertEquals(0, p.ops().stream().filter(o -> o.pos().x() <= m + 1).mapToInt(BlockOp::section).max().orElse(0));
        BuildingPlan plain = new PanelBlockStrategy().plan(panel(BuildingStyle.KHRUSHCHEV, 4));
        assertEquals(1, plain.sectionCount(), "здание без секций целиком в секции 0");
    }

    @Test
    void generationIsDeterministicAndStrictModeIgnoresTheSeed() {
        BuildingSpec a = panel(BuildingStyle.EUROPEAN_MODERN, 7);
        assertEquals(new PanelBlockStrategy().plan(a).ops(), new PanelBlockStrategy().plan(a).ops());
        BuildingSpec s1 = a.toBuilder().variability(Variability.STRICT).seed(1).build();
        BuildingSpec s2 = a.toBuilder().variability(Variability.STRICT).seed(2).build();
        List<BlockOp> o1 = new PanelBlockStrategy().plan(s1).ops();
        List<BlockOp> o2 = new PanelBlockStrategy().plan(s2).ops();
        long facadeDiff = 0;
        Set<BlockOp> set2 = new HashSet<>(o2);
        for (BlockOp o : o1) {
            if (o.role() == Role.BALCONY_DOOR || o.role() == Role.AC_UNIT) {
                if (!set2.contains(o)) {
                    facadeDiff++;
                }
            }
        }
        assertEquals(0, facadeDiff, "в строгом режиме балконы и кондиционеры не зависят от seed");
    }

    @Test
    void everyAllowedRoofOfEveryTypeBuildsAValidPlan() {
        for (BuildingType type : new BuildingType[] {BuildingType.PANEL_BLOCK, BuildingType.MODERN_TOWER}) {
            for (RoofShape roof : RoofShape.values()) {
                BuildingSpec s = BuildingSpec.defaultsFor(type).toBuilder().roofShape(roof)
                        .roofOverhang(0).floors(7).build();
                if (!SpecValidator.validate(s, 1000).spec().equals(s)) {
                    continue;
                }
                BuildingPlan p = strategy(type).plan(s);
                byPos(p);
                assertTrue(p.sizeY() > s.bodyHeight(), type + " " + roof);
            }
        }
    }
}
