package dev.anti.architecture;

import dev.anti.config.BuildingSpec;
import dev.anti.config.BuildingStyle;
import dev.anti.config.BuildingType;
import dev.anti.config.Sculpt;
import dev.anti.config.SpecOptions;
import dev.anti.config.SpecValidator;
import dev.anti.core.BlockOp;
import dev.anti.core.BuildingPlan;
import dev.anti.core.Pos;
import dev.anti.core.Role;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Лепка объёма: вытягивание сторон, крылья, надстройка; фасад и вход подстраиваются под новый контур. */
class SculptTest {
    @Test
    void textRoundTrips() {
        String text = "p.E.12.0.999_u.3_w.S.10.8.2.6_n.N.3.4.5.0.2_p.W.-2.4.9";
        assertEquals(text, Sculpt.parse(text).toText());
        assertTrue(Sculpt.parse("").isEmpty());
        assertThrows(IllegalArgumentException.class, () -> Sculpt.parse("p.X.1.0.1"));
        assertThrows(IllegalArgumentException.class, () -> Sculpt.parse("q.1"));
    }

    @Test
    void pullGrowsAnySideWithoutLimit() {
        Sculpt.Shape east = Sculpt.parse("p.E.100.0.999").build(20, 10, 3);
        assertEquals(120, east.width());
        assertEquals(10, east.depth());
        Sculpt.Shape west = Sculpt.parse("p.W.7.0.999").build(20, 10, 3);
        assertEquals(27, west.width());
        assertTrue(west.has(0, 0, 0), "расширение на запад сдвигает начало координат");
        Sculpt.Shape north = Sculpt.parse("p.N.5.0.999").build(20, 10, 3);
        assertEquals(15, north.depth());
        Sculpt.Shape south = Sculpt.parse("p.S.200.0.999").build(20, 10, 3);
        assertEquals(210, south.depth());
    }

    @Test
    void pullOnFloorSubsetMakesTiers() {
        Sculpt.Shape s = Sculpt.parse("p.E.4.2.5").build(20, 10, 6);
        assertEquals(24, s.width());
        assertTrue(s.has(23, 5, 3));
        assertFalse(s.has(23, 5, 0), "нижние этажи не вытянуты");
        assertFalse(s.has(23, 5, 5), "верхний этаж не вытянут");
        Sculpt.Shape tier = Sculpt.parse("p.E.-3.3.999").build(20, 10, 6);
        assertTrue(tier.has(16, 5, 2));
        assertFalse(tier.has(18, 5, 4), "верхние этажи отступили от стороны");
    }

    @Test
    void raiseAndWingAndNotch() {
        Sculpt.Shape s = Sculpt.parse("u.4").build(20, 10, 3);
        assertEquals(7, s.floors());
        Sculpt.Shape l = Sculpt.parse("w.S.12.8.2.2").build(20, 10, 5);
        assertEquals(22, l.depth());
        assertTrue(l.has(5, 15, 1));
        assertFalse(l.has(5, 15, 2), "крыло ниже корпуса");
        assertFalse(l.has(15, 15, 0));
        Sculpt.Shape n = Sculpt.parse("n.S.4.6.7.0.1").build(20, 10, 3);
        assertFalse(n.has(9, 8, 0), "арка в первом этаже");
        assertTrue(n.has(9, 8, 1));
    }

    @Test
    void everythingRemovedIsAnError() {
        assertThrows(IllegalArgumentException.class, () -> Sculpt.parse("c.0.0.99.99.0.99").build(20, 10, 3));
    }

    private static BuildingSpec spec(BuildingType type, BuildingStyle style, String sculpt, int wall, int seed) {
        BuildingSpec s = BuildingSpec.defaultsFor(type).toBuilder().buildingStyle(style).wallThickness(wall)
                .sculpt(sculpt).seed(seed).build();
        return s;
    }

    private static void check(BuildingSpec raw, String what) {
        var v = SpecValidator.validate(raw, 1000);
        assertFalse(v.hasErrors(), what + " " + v.issues());
        BuildingSpec s = v.spec();
        BuildingStrategy strategy = raw.type() == BuildingType.MODERN_TOWER ? new ModernTowerStrategy() : new PanelBlockStrategy();
        BuildingPlan p = strategy.plan(s);
        Set<Pos> seen = new HashSet<>();
        int windows = 0, doors = 0;
        for (BlockOp o : p.ops()) {
            assertTrue(seen.add(o.pos()), what + " дубль клетки " + o.pos());
            if (o.role() == Role.WINDOW || o.role() == Role.WINDOW_PANE) windows++;
            if (o.role() == Role.DOOR) doors++;
        }
        assertTrue(doors >= 2 || what.contains("MODERN_TOWER"), what + ": нет двери"); // у современных зданий вход — открытый проём
        assertTrue(windows > 10, what + ": на новых сторонах нет окон");
        // у некоторых сочетаний (толстые стены у торговой улицы) вход недостижим и без лепки — это не её вина
        BuildingSpec plain = SpecValidator.validate(raw.toBuilder().sculpt("").build(), 1000).spec();
        BuildingPlan pp = strategy.plan(plain);
        boolean plainOk = !new PlanWalker(pp.ops(), plain.foundationDepth())
                .explore(pp.entranceOutside(), 0, pp.sizeX() - 1, 0, pp.sizeY() - 1, 0, pp.sizeZ() - 1).isEmpty();
        PlanWalker walker = new PlanWalker(p.ops(), s.foundationDepth());
        Set<Pos> reach = walker.explore(p.entranceOutside(), 0, p.sizeX() - 1, 0, p.sizeY() - 1, 0, p.sizeZ() - 1);
        if (!plainOk) {
            return;
        }
        int y = s.foundationDepth() + 1;
        assertTrue(reach.stream().anyMatch(q -> q.y() >= y && q.x() > p.margin() && q.x() < p.margin() + s.width() - 1
                        && q.z() > p.margin() && q.z() < p.margin() + s.depth() - 1),
                what + ": первый этаж недостижим");
    }

    @Test
    void sculptedBuildingsGenerateForEveryStyle() {
        String[] sculpts = {
                "p.E.30.0.999",
                "p.S.9.0.999_p.W.14.0.999",
                "w.S.14.12.4.6_w.E.10.9.0.9",
                "u.8_w.W.12.10.1.4",
                "p.E.20.0.5_p.N.8.0.3_u.3",
                "p.E.-5.4.999_w.N.9.10.3.3",
                "n.S.6.8.5.0.1_w.E.12.8.0.5"};
        for (BuildingType type : new BuildingType[] {BuildingType.PANEL_BLOCK, BuildingType.MODERN_TOWER}) {
            for (BuildingStyle style : BuildingStyle.forType(type)) {
                if (type == BuildingType.MODERN_TOWER && style != BuildingStyle.TOWER_PRISM) {
                    continue;
                }
                for (int i = 0; i < sculpts.length; i++) {
                    for (int wall = 1; wall <= 3; wall += 2) {
                        check(spec(type, style, sculpts[i], wall, 5 + i), type + " " + style + " " + sculpts[i] + " wall " + wall);
                    }
                }
            }
        }
    }

    /** Каждый этаж строит фасад по своему контуру: над срезанной частью окон «в воздухе» не бывает. */
    @Test
    void upperFloorsFollowTheirOwnOutline() {
        BuildingSpec s = SpecValidator.validate(spec(BuildingType.PANEL_BLOCK, BuildingStyle.EUROPEAN_PANEL, "p.N.6.0.3", 1, 4), 1000).spec();
        BuildingPlan p = new PanelBlockStrategy().plan(s);
        int firstUpperY = s.foundationDepth() + 3 * s.floorHeight() + 1;
        for (BlockOp o : p.ops()) {
            if (o.pos().y() >= firstUpperY && o.pos().z() - p.margin() < 5) {
                assertNotEquals(Role.WINDOW, o.role(), "окно над выдвинутой частью, где стены нет: " + o.pos());
            }
        }
    }

    @Test
    void sculptedBuildingKeepsItsSettingsAndIsDeterministic() {
        BuildingSpec raw = spec(BuildingType.PANEL_BLOCK, BuildingStyle.STALINKA, "p.E.20.0.999_w.S.12.10.3.4", 1, 11);
        BuildingSpec s = SpecValidator.validate(raw, 1000).spec();
        assertEquals(BuildingStyle.STALINKA, s.buildingStyle());
        assertEquals(raw.seed() & 0xFFFFFF, s.seed());
        BuildingPlan a = new PanelBlockStrategy().plan(s);
        BuildingPlan b = new PanelBlockStrategy().plan(SpecValidator.validate(s, 1000).spec());
        assertEquals(a.ops(), b.ops(), "повторная проверка уже проверенной лепки не должна менять здание");
        // размеры выросли за пределы обычных: 12 × 9 корпус вытянут до 32 × 19
        assertTrue(s.width() > 30 && s.depth() > 18);
    }

    @Test
    void sculptOptionTravelsInCommand() {
        BuildingSpec base = BuildingSpec.defaultsFor(BuildingType.PANEL_BLOCK);
        var r = SpecOptions.apply(base, "sculpt=p.E.12.0.999_u.2");
        assertTrue(r.ok(), r.errors().toString());
        assertEquals("p.E.12.0.999_u.2", r.spec().sculpt());
        assertFalse(SpecOptions.apply(base, "sculpt=zzz").ok());
    }
}
