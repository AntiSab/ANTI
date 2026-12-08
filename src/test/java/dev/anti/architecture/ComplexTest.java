package dev.anti.architecture;

import dev.anti.config.*;
import dev.anti.core.BlockOp;
import dev.anti.core.BuildingPlan;
import dev.anti.core.Pos;
import dev.anti.core.Role;
import dev.anti.core.Variant;
import dev.anti.menu.MenuLabels;
import dev.anti.menu.MenuModel;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Комплексы: каждая подкатегория строится на любом допустимом участке, узнаётся по своим элементам, входы свободны. */
class ComplexTest {
    private static BuildingSpec spec(ComplexKind kind, int w, int d, int floors, RoofShape roof, int seed) {
        BuildingSpec raw = BuildingSpec.forComplex(BuildingSpec.defaultsFor(BuildingType.COMPLEX), kind).toBuilder()
                .width(w).depth(d).floors(floors).roofShape(roof).seed(seed).build();
        return SpecValidator.validate(raw, 1000).spec();
    }

    private static Map<Pos, BlockOp> index(BuildingPlan p) {
        Map<Pos, BlockOp> at = new HashMap<>();
        for (BlockOp o : p.ops()) {
            at.put(o.pos(), o);
        }
        return at;
    }

    private static long count(BuildingPlan p, Role role) {
        return p.ops().stream().filter(o -> o.role() == role).count();
    }

    @Test
    void everyKindBuildsOnMinimalDefaultAndLargeLotsWithFreeEntrance() {
        for (ComplexKind kind : ComplexKind.values()) {
            int[][] sizes = {{kind.minWidth, kind.minDepth, 1}, {kind.width, kind.depth, kind.floors},
                    {Math.min(100, kind.width + 17), Math.min(100, kind.depth + 11), kind.maxFloors}};
            for (int[] sz : sizes) {
                for (RoofShape roof : new RoofShape[] {kind.roof, RoofShape.FLAT, RoofShape.GABLE}) {
                    for (int seed = 1; seed <= 4; seed++) {
                        BuildingSpec s = spec(kind, sz[0], sz[1], sz[2], roof, seed);
                        String what = kind + " " + s.width() + "×" + s.depth() + "×" + s.floors() + " " + roof + " seed " + seed;
                        BuildingPlan p = new ComplexStrategy().plan(s);
                        assertTrue(p.solidCount() > 30, what + ": почти пусто");
                        Map<Pos, BlockOp> at = index(p);
                        BlockOp front = at.get(p.entranceOutside());
                        assertTrue(front == null || front.role() == Role.AIR, what + ": точка входа занята " + front);
                        doorsAreFree(p, at, what);
                    }
                }
            }
        }
    }

    /** У каждой двери проход с обеих сторон на её высоту. */
    private static void doorsAreFree(BuildingPlan p, Map<Pos, BlockOp> at, String what) {
        Set<Role> passable = EnumSet.of(Role.AIR, Role.DOOR);
        for (BlockOp o : p.ops()) {
            if (o.role() != Role.DOOR || o.variant() != Variant.DOOR_LOWER) {
                continue;
            }
            for (int sign : new int[] {1, -1}) {
                for (int dy = 0; dy <= 1; dy++) {
                    BlockOp c = at.get(o.pos().add(o.facing().dx * sign, dy, o.facing().dz * sign));
                    assertTrue(c == null || passable.contains(c.role()), what + ": дверь " + o.pos() + " заперта блоком " + c);
                }
            }
        }
    }

    @Test
    void kindsHaveTheirCharacteristicElements() {
        Map<ComplexKind, Role[]> marks = new HashMap<>();
        marks.put(ComplexKind.BATHHOUSE, new Role[] {Role.YARD_LOG, Role.DOOR, Role.FRAME_SLAB});
        marks.put(ComplexKind.WAREHOUSE, new Role[] {Role.GATE_PANEL, Role.MURAL_SUN, Role.DOOR});
        marks.put(ComplexKind.SHOP, new Role[] {Role.AWNING, Role.WINDOW, Role.DOOR, Role.FRAME_SHELF});
        marks.put(ComplexKind.KIOSK, new Role[] {Role.SILL, Role.WINDOW, Role.MURAL_WHITE});
        marks.put(ComplexKind.PARK, new Role[] {Role.WATER, Role.PATH, Role.TREE_CROWN, Role.TREE_TRUNK, Role.LAMP, Role.PLANT});
        marks.put(ComplexKind.FIRE_STATION, new Role[] {Role.MURAL_RED, Role.BRICK_WALL, Role.CABINET, Role.LADDER});
        marks.put(ComplexKind.HOSPITAL, new Role[] {Role.MURAL_RED, Role.MURAL_SUN, Role.STRUCTURE, Role.STAIRS});
        marks.put(ComplexKind.MALL, new Role[] {Role.WINDOW, Role.INTERIOR_RAILING, Role.DOOR});
        marks.put(ComplexKind.MARKET_ROWS, new Role[] {Role.PORCH_STAIRS, Role.DOOR, Role.WINDOW});
        marks.put(ComplexKind.MARKET, new Role[] {Role.FRAME_SHELF, Role.STRUCTURE, Role.YARD_FENCE});
        marks.put(ComplexKind.GARAGES, new Role[] {Role.GATE_PANEL, Role.ROOF_BLOCK});
        marks.put(ComplexKind.GAS_STATION, new Role[] {Role.MURAL_RED, Role.SILL, Role.DOOR, Role.FRAME_SHELF});
        marks.put(ComplexKind.SCHOOL, new Role[] {Role.YARD_FENCE, Role.MURAL_BLUE, Role.DOOR, Role.YARD_GRASS,
                Role.LAMP, Role.WATER});
        marks.put(ComplexKind.POWER_PLANT, new Role[] {Role.MURAL_RED, Role.MURAL_WHITE, Role.FACADE_SECONDARY, Role.BRICK_WALL,
                Role.INSULATOR, Role.AC_UNIT, Role.DOOR, Role.WALL_POST});
        marks.put(ComplexKind.TRANSFORMER, new Role[] {Role.INSULATOR, Role.AC_UNIT, Role.AC_VENT, Role.BALCONY_RAILING, Role.MURAL_SUN});
        marks.put(ComplexKind.CAFE,new Role[] {Role.AWNING, Role.INTERIOR_RAILING, Role.STAIRS});
        marks.put(ComplexKind.PARKING, new Role[] {Role.FURNITURE, Role.YARD_LEAVES, Role.LAMP});
        marks.put(ComplexKind.YARD, new Role[] {Role.FURNITURE, Role.YARD_GRASS});
        marks.put(ComplexKind.DRIVEWAY, new Role[] {Role.FURNITURE});
        marks.put(ComplexKind.COURTYARD, new Role[] {Role.PATH, Role.YARD_GRASS, Role.LAMP, Role.LADDER, Role.FURNITURE, Role.TRASH_BIN});
        marks.put(ComplexKind.PARKING_DECK, new Role[] {Role.FURNITURE, Role.LAMP, Role.WALL_POST});
        marks.put(ComplexKind.PLAYGROUND, new Role[] {Role.PATH, Role.LAMP, Role.LADDER, Role.FURNITURE});
        marks.put(ComplexKind.SPORTS_GROUND, new Role[] {Role.PATH, Role.LAMP, Role.FURNITURE});
        marks.put(ComplexKind.GARDEN, new Role[] {Role.PATH, Role.YARD_GRASS, Role.PLANT, Role.LAMP});
        marks.put(ComplexKind.POLICE_STATION, new Role[] {Role.MURAL_BLUE, Role.MURAL_RED, Role.DOOR, Role.WINDOW, Role.STAIRS});
        marks.put(ComplexKind.CONSTRUCTION, new Role[] {Role.FURNITURE, Role.YARD_FENCE, Role.LAMP});
        marks.put(ComplexKind.LAKE, new Role[] {Role.WATER, Role.YARD_GRASS, Role.PATH, Role.FURNITURE, Role.LAMP});
        for (ComplexKind kind : ComplexKind.values()) {
            BuildingPlan p = new ComplexStrategy().plan(spec(kind, kind.width, kind.depth, kind.floors, kind.roof, 7));
            for (Role r : marks.get(kind)) {
                assertTrue(count(p, r) > 0, kind + ": нет " + r);
            }
            assertTrue(MenuLabels.has(kind), "нет подписи для " + kind);
        }
    }

    @Test
    void parkingDeckHasStallsOnBothLevelsAndARampBetweenThem() {
        for (int[] sz : new int[][] {{ComplexKind.PARKING_DECK.minWidth, ComplexKind.PARKING_DECK.minDepth},
                {ComplexKind.PARKING_DECK.width, ComplexKind.PARKING_DECK.depth}}) {
            BuildingSpec s = spec(ComplexKind.PARKING_DECK, sz[0], sz[1], 2, RoofShape.FLAT, 5);
            BuildingPlan p = new ComplexStrategy().plan(s);
            int f = s.foundationDepth();
            java.util.function.IntPredicate stalls = y -> p.ops().stream().anyMatch(o -> o.pos().y() == y && o.variantKey() > 0
                    && RoomTemplates.state(o.variantKey()).equals("minecraft:white_concrete"));
            assertTrue(stalls.test(f), "места внизу");
            assertTrue(stalls.test(f + 4), "места на втором ярусе");
            long slabs = p.ops().stream().filter(o -> o.variantKey() > 0
                    && RoomTemplates.state(o.variantKey()).startsWith("minecraft:smooth_stone_slab")).count();
            assertTrue(slabs >= 4 * 4, "пандус из полублоков: " + slabs);
        }
    }

    /** У школы нет флага (красного блока) и игрового поля — перед ней сквер. */
    @Test
    void schoolHasAParkInsteadOfFlagAndField() {
        for (int seed = 1; seed <= 5; seed++) {
            BuildingPlan p = new ComplexStrategy().plan(spec(ComplexKind.SCHOOL, 40, 28, 3, RoofShape.HIP, seed));
            assertEquals(0, count(p, Role.MURAL_RED), "флаг или беговая дорожка");
        }
    }

    /** Формы плана у комплексов с корпусом: двор вырезан, вход есть и свободен; у ларьков и т.п. план прямоугольный. */
    @Test
    void shapedComplexesKeepAnEntrance() {
        for (ComplexKind kind : ComplexKind.values()) {
            for (FootprintShape shape : new FootprintShape[] {FootprintShape.L_SHAPE, FootprintShape.U_SHAPE, FootprintShape.T_SHAPE,
                    FootprintShape.H_SHAPE, FootprintShape.COURTYARD, FootprintShape.X_SHAPE}) {
                BuildingSpec raw = BuildingSpec.forComplex(BuildingSpec.defaultsFor(BuildingType.COMPLEX), kind).toBuilder()
                        .width(Math.max(kind.width, 30)).depth(Math.max(kind.depth, 30)).shape(shape).seed(3).build();
                var v = SpecValidator.validate(raw, 1000);
                BuildingSpec s = v.spec();
                assertEquals(kind.shaped() ? shape : FootprintShape.BOX, s.shape(), kind + " " + shape);
                BuildingPlan p = new ComplexStrategy().plan(s);
                String what = kind + " " + shape;
                Map<Pos, BlockOp> at = index(p);
                BlockOp front = at.get(p.entranceOutside());
                assertTrue(front == null || front.role() == Role.AIR, what + ": точка входа занята " + front);
                doorsAreFree(p, at, what);
                if (kind.shaped() && !kind.open()) {
                    assertTrue(count(p, Role.DOOR) > 0, what + ": нет двери");
                    // двор вырезан: внутри габарита корпуса появился газон
                    BuildingPlan box = new ComplexStrategy().plan(s.toBuilder().shape(FootprintShape.BOX).build());
                    assertTrue(count(p, Role.YARD_GRASS) > count(box, Role.YARD_GRASS), what + ": форма не применилась");
                }
            }
        }
    }

    @Test
    void upperFloorsAreReachableByStairs() {
        for (ComplexKind kind : ComplexKind.values()) {
            if (kind.maxFloors < 2 || kind.open()) {
                continue;
            }
            BuildingSpec s = spec(kind, Math.max(kind.width, 20), Math.max(kind.depth, 14), 2, RoofShape.FLAT, 3);
            BuildingPlan p = new ComplexStrategy().plan(s);
            long steps = p.ops().stream().filter(o -> o.role() == Role.STAIRS && o.pos().y() > s.foundationDepth() + 1).count();
            // марш: fh ступеней от пола первого этажа до перекрытия, все кроме нижней выше уровня входа
            assertTrue(steps >= s.floorHeight() - 1, kind + ": нет марша на второй этаж (" + steps + ")");
        }
    }

    @Test
    void validatorKeepsKindLimitsAndMenuCommandMatchesPreview() {
        var r = SpecValidator.validate(BuildingSpec.defaultsFor(BuildingType.COMPLEX).toBuilder()
                .complexKind(ComplexKind.MALL).width(10).depth(10).floors(9).build(), 1000);
        assertEquals(ComplexKind.MALL.minWidth, r.spec().width());
        assertEquals(ComplexKind.MALL.minDepth, r.spec().depth());
        assertEquals(ComplexKind.MALL.maxFloors, r.spec().floors());

        MenuModel m = MenuModel.defaults();
        m.setType(BuildingType.COMPLEX);
        m.setComplexKind(ComplexKind.PARK);
        assertEquals(ComplexKind.PARK.width, m.width);
        String cmd = m.commandText(true);
        assertTrue(cmd.startsWith("anti build complex "), cmd);
        String[] parts = cmd.split(" ", 6);
        BuildingSpec base = BuildingSpec.defaultsFor(BuildingType.COMPLEX).toBuilder().width(Integer.parseInt(parts[3]))
                .depth(Integer.parseInt(parts[4])).floors(Integer.parseInt(parts[5].split(" ")[0])).build();
        String opts = parts[5].contains(" ") ? parts[5].substring(parts[5].indexOf(' ') + 1) : "";
        // seed команда разбирает отдельно от опций
        String seed = opts.replaceAll(".*seed=(\\w+).*", "$1");
        base = base.toBuilder().seed(dev.anti.core.SeedCode.parse(seed).orElseThrow()).build();
        opts = opts.replaceAll("\\s*seed=\\w+", "");
        SpecOptions.Result parsed = SpecOptions.apply(base, opts);
        assertEquals(java.util.List.of(), parsed.errors());
        BuildingSpec fromCommand = SpecValidator.validate(parsed.spec(), 1000).spec();
        BuildingSpec fromMenu = SpecValidator.validate(m.rawSpec(), 1000).spec();
        assertEquals(fromMenu, fromCommand);
    }
}
