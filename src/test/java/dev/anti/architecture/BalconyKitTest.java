package dev.anti.architecture;

import dev.anti.config.*;
import dev.anti.core.BlockOp;
import dev.anti.core.BuildingPlan;
import dev.anti.core.Pos;
import dev.anti.core.Role;
import dev.anti.core.Variant;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Балконы по образцам игрока: у панелек и частных домов — «алмазный» набор, у современных — «золотой»; выход свободен. */
class BalconyKitTest {
    @Test
    void everyDiamondStyleIsUsedAndModernUsesGold() {
        Set<BalconyKit.Style> seen = EnumSet.noneOf(BalconyKit.Style.class);
        for (int seed = 1; seed <= 200; seed++) {
            BalconyKit.Style st = BalconyKit.Style.pick(seed, false);
            assertTrue(Set.of(BalconyKit.Style.DIAMOND).contains(st));
            seen.add(st);
            assertTrue(Set.of(BalconyKit.Style.GOLD).contains(BalconyKit.Style.pick(seed, true)));
        }
        assertEquals(BalconyKit.Style.DIAMOND.length, seen.size(), "не все стили балконов встречаются: " + seen);
    }

    @Test
    void panelBalconiesHaveFloorAndFreeExit() {
        for (int seed = 1; seed <= 20; seed++) {
            BuildingSpec spec = SpecValidator.validate(BuildingSpec.defaultsFor(BuildingType.PANEL_BLOCK).toBuilder()
                    .width(40).depth(12).floors(5).floorHeight(5).balconies(BalconyPattern.ALL).balconyChance(100)
                    .balconyDepth(2).seed(seed).build(), 1000).spec();
            checkDoors(new PanelBlockStrategy().plan(spec), "панелька seed " + seed, true);
        }
    }

    @Test
    void modernHousesGetGoldBalconies() {
        int houses = 0;
        for (int seed = 1; seed <= 40; seed++) {
            BuildingSpec raw = BuildingSpec.defaultsFor(BuildingType.PRIVATE_HOUSE).toBuilder().width(20).depth(16).floors(3)
                    .floorHeight(5).houseStyle(HouseStyle.MODERN_CUBE).roofShape(RoofShape.FLAT).seed(seed).build();
            BuildingSpec spec = SpecValidator.validate(raw, 1000).spec();
            BuildingPlan p = new PrivateHouseStrategy().plan(spec);
            if (p.ops().stream().anyMatch(o -> o.role() == Role.BALCONY_DOOR)) {
                houses++;
            }
            checkDoors(p, "модерн seed " + seed,
                    BalconyKit.Style.pick(seed, true) != BalconyKit.Style.GLASS_TALL);
        }
        assertTrue(houses >= 5, "балконы у современных домов: " + houses);
    }

    /** У хрущёвок, сталинок и брутализма часть балконов (около 15 %) другого вида; у остальных стилей вид один на дом. */
    @Test
    void someKhrushchevBalconiesDiffer() {
        int mixed = 0;
        for (BuildingStyle style : new BuildingStyle[] {BuildingStyle.KHRUSHCHEV, BuildingStyle.STALINKA, BuildingStyle.BRUTALIST,
                BuildingStyle.EUROPEAN_PANEL}) {
            for (int seed = 1; seed <= 10; seed++) {
                BuildingSpec spec = SpecValidator.validate(BuildingSpec.defaultsFor(BuildingType.PANEL_BLOCK).toBuilder()
                        .buildingStyle(style).width(48).depth(12).floors(5).floorHeight(5).balconies(BalconyPattern.CHECKER)
                        .balconyChance(100).seed(seed).build(), 1000).spec();
                BuildingPlan p = new PanelBlockStrategy().plan(spec);
                // набор ролей ограждения у каждого балкона (по ключу)
                Map<Integer, Set<Role>> rails = new HashMap<>();
                for (BlockOp o : p.ops()) {
                    if (o.variantKey() != 0 && o.role() != Role.BALCONY_FLOOR && o.role() != Role.BALCONY_DOOR
                            && o.role() != Role.WINDOW_PANE && o.role() != Role.SHUTTER) {
                        rails.computeIfAbsent(o.variantKey(), k -> EnumSet.noneOf(Role.class)).add(o.role());
                    }
                }
                boolean differs = rails.values().stream().distinct().count() > 1;
                if (style == BuildingStyle.EUROPEAN_PANEL) {
                    continue; // у французских балконов ограждение одно, проверять нечего
                }
                if (differs) {
                    mixed++;
                }
            }
        }
        assertTrue(mixed >= 8, "домов с балконами разного вида: " + mixed + " из 30");
    }

    /** Соседние балконы сливаются в одну площадку: внутри неё нет столбиков и боковин, ограждение только по краю. */
    @Test
    void noRailingInsideMergedBalconies() {
        for (int seed = 1; seed <= 30; seed++) {
            for (BalconyPattern pattern : new BalconyPattern[] {BalconyPattern.ALL, BalconyPattern.CHECKER, BalconyPattern.COLUMNS}) {
                BuildingSpec panel = SpecValidator.validate(BuildingSpec.defaultsFor(BuildingType.PANEL_BLOCK).toBuilder()
                        .width(40).depth(12).floors(4).floorHeight(5).balconies(pattern).balconyChance(100).seed(seed).build(), 1000).spec();
                checkPerimeter(new PanelBlockStrategy().plan(panel), "панелька seed " + seed);
                BuildingSpec house = SpecValidator.validate(BuildingSpec.defaultsFor(BuildingType.PRIVATE_HOUSE).toBuilder()
                        .width(16).depth(12).floors(2).floorHeight(5).houseStyle(HouseStyle.BRICK).balconies(pattern)
                        .balconyChance(100).seed(seed).build(), 1000).spec();
                checkPerimeter(new PrivateHouseStrategy().plan(house), "частный дом seed " + seed);
            }
        }
    }

    private static final Set<Role> MASS = EnumSet.of(Role.BALCONY_FLOOR, Role.FACADE_PRIMARY, Role.FACADE_SECONDARY, Role.STRUCTURE,
            Role.FLOOR, Role.FOUNDATION, Role.BRICK_WALL);

    private static void checkPerimeter(BuildingPlan p, String what) {
        Map<Pos, BlockOp> at = new HashMap<>();
        for (BlockOp o : p.ops()) {
            at.put(o.pos(), o);
        }
        for (BlockOp o : p.ops()) {
            if (o.variantKey() == 0 || o.role() == Role.BALCONY_FLOOR || o.role() == Role.BALCONY_DOOR) {
                continue;
            }
            BlockOp below = at.get(o.pos().add(0, -1, 0));
            if (below == null || below.role() != Role.BALCONY_FLOOR) {
                continue; // стоит не на площадке (ряд за кромкой, крыша, верхние ряды стекла)
            }
            boolean onEdge = false;
            for (int[] n : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                BlockOp side = at.get(new Pos(o.pos().x() + n[0], o.pos().y() - 1, o.pos().z() + n[1]));
                // снаружи площадки: пусто или что-то, кроме плиты балкона и массы стены (например, водосточная труба в зазоре)
                onEdge |= side == null || !MASS.contains(side.role());
            }
            assertTrue(onEdge, what + ": " + o.role() + " посреди площадки балкона " + o.pos());
        }
    }

    /** У каждой балконной двери пол балкона перед ней; при глубине ≥ 2 — свободный проход на высоту двери. */
    private static void checkDoors(BuildingPlan p, String what, boolean walkable) {
        Map<Pos, BlockOp> at = new HashMap<>();
        for (BlockOp o : p.ops()) {
            at.put(o.pos(), o);
        }
        for (BlockOp o : p.ops()) {
            if (o.role() != Role.BALCONY_DOOR || o.variant() != Variant.DOOR_LOWER) {
                continue;
            }
            var out = o.facing().opposite();
            // первая клетка перед дверью наружу от стены (с учётом ниши толстой стены — ищем пол на 3 клетки)
            boolean floor = false;
            for (int q = 1; q <= 3 && !floor; q++) {
                BlockOp f = at.get(new Pos(o.pos().x() + out.dx * q, o.pos().y() - 1, o.pos().z() + out.dz * q));
                floor = f != null && (f.role() == Role.BALCONY_FLOOR || f.role() == Role.SHUTTER);
            }
            assertTrue(floor, what + ": у двери " + o.pos() + " нет пола балкона");
            if (walkable) {
                for (int dy = 0; dy <= 1; dy++) {
                    BlockOp c = at.get(new Pos(o.pos().x() + out.dx, o.pos().y() + dy, o.pos().z() + out.dz));
                    assertTrue(c == null || c.role() == Role.AIR, what + ": перед дверью " + o.pos() + " стоит " + c);
                }
            }
        }
    }
}
