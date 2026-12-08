package dev.anti.architecture;

import dev.anti.config.BuildingSpec;
import dev.anti.config.BuildingType;
import dev.anti.config.SpecOptions;
import dev.anti.config.SpecValidator;
import dev.anti.core.BlockOp;
import dev.anti.core.BuildingPlan;
import dev.anti.core.Pos;
import dev.anti.core.Role;
import dev.anti.menu.MenuModel;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Освещение при постройке: фонари в комнатах, невидимый свет в подъездах и у окон, настройка вкл/выкл. */
class LightingTest {
    private static long count(BuildingPlan p, String state) {
        return p.ops().stream().filter(o -> o.role() == Role.FURNITURE && o.variantKey() > 0
                && RoomTemplates.state(o.variantKey()).startsWith(state)).count();
    }

    @Test
    void panelBlockGetsLanternsStairwellLightsAndWindowLightsWithoutReplacingBlocks() {
        BuildingSpec s = SpecValidator.validate(BuildingSpec.defaultsFor(BuildingType.PANEL_BLOCK).toBuilder().seed(4).build(), 1000).spec();
        BuildingPlan plan = new PanelBlockStrategy().plan(s);
        BuildingPlan lit = Lighting.apply(plan);
        assertTrue(count(lit, "minecraft:lantern[hanging=true") >= 10, "мало фонарей в комнатах");
        assertTrue(count(lit, "minecraft:light[level=15") >= 4, "нет невидимого света в подъездах");
        assertTrue(count(lit, "minecraft:light[level=12") >= 10, "нет света у окон");
        Map<Pos, BlockOp> before = new HashMap<>();
        plan.ops().forEach(o -> before.put(o.pos(), o));
        for (BlockOp o : lit.ops()) {
            if (o.role() != Role.FURNITURE || o.variantKey() == 0) {
                continue;
            }
            String st = RoomTemplates.state(o.variantKey());
            if (!st.startsWith("minecraft:lantern[hanging") && !st.startsWith("minecraft:light[")) {
                continue;
            }
            BlockOp old = before.get(o.pos());
            assertTrue(old == null || old.role() == Role.AIR, "свет заменил блок здания: " + old);
            if (st.startsWith("minecraft:lantern")) {
                BlockOp above = before.get(o.pos().add(0, 1, 0));
                assertTrue(above != null && above.role() != Role.AIR, "фонарь висит не под потолком " + o.pos());
            }
        }
        assertEquals(plan.solidCount() + count(lit, "minecraft:lantern") + count(lit, "minecraft:light["), lit.solidCount());
    }

    /** Свет на всех этажах многоэтажного дома, а не только у земли: в каждом поясе высоты есть фонари. */
    @Test
    void everyFloorOfATallBuildingIsLit() {
        for (BuildingType type : new BuildingType[] {BuildingType.PANEL_BLOCK, BuildingType.MODERN_TOWER}) {
            BuildingSpec s = SpecValidator.validate(BuildingSpec.defaultsFor(type).toBuilder().floors(9).seed(4).build(), 1000).spec();
            BuildingPlan lit = Lighting.apply(Strategies.forType(type).orElseThrow().plan(s));
            for (int floor = 1; floor <= s.floors(); floor++) {
                int lo = s.foundationDepth() + (floor - 1) * s.floorHeight(), hi = lo + s.floorHeight();
                long lanterns = lit.ops().stream().filter(o -> o.role() == Role.FURNITURE && o.variantKey() > 0 && o.pos().y() > lo && o.pos().y() <= hi
                        && RoomTemplates.state(o.variantKey()).startsWith("minecraft:lantern[hanging=true")).count();
                assertTrue(lanterns > 0, type + ": на этаже " + floor + " нет фонарей");
            }
        }
    }

    @Test
    void lightingIsAnOptionOnByDefault() {
        BuildingSpec d = BuildingSpec.defaultsFor(BuildingType.PANEL_BLOCK);
        assertTrue(d.lighting());
        assertFalse(SpecOptions.apply(d, "lighting=off").spec().lighting());
        MenuModel m = MenuModel.defaults();
        assertFalse(m.commandText(true).contains("lighting"));
        m.lighting = false;
        assertTrue(m.commandText(true).contains("lighting=off"), m.commandText(true));
        assertFalse(m.rawSpec().lighting());
    }
}
