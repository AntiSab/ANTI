package dev.anti.architecture;

import dev.anti.config.BuildingSpec;
import dev.anti.config.BuildingType;
import dev.anti.config.ComplexKind;
import dev.anti.config.SpecValidator;
import dev.anti.core.BlockOp;
import dev.anti.core.BuildingPlan;
import dev.anti.core.Pos;
import dev.anti.core.Role;
import dev.anti.core.Variant;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Оформление комплексов кодом: эскалаторы и лифт торгового центра, лавки торговых рядов, интерьер пожарной части. */
class ComplexInteriorsTest {
    private static BuildingSpec spec(ComplexKind kind, int w, int d, int floors) {
        return SpecValidator.validate(BuildingSpec.forComplex(BuildingSpec.defaultsFor(BuildingType.COMPLEX), kind).toBuilder()
                .width(w).depth(d).floors(floors).seed(5).build(), 1000).spec();
    }

    private static List<BlockOp> blackConcrete(BuildingPlan p) {
        return p.ops().stream().filter(o -> o.role() == Role.FURNITURE)
                .filter(o -> RoomTemplates.state(o.variantKey()).startsWith("minecraft:black_concrete")).toList();
    }

    private static long count(BuildingPlan p, Role role) {
        return p.ops().stream().filter(o -> o.role() == role).count();
    }

    @Test
    void marketRowsStallsFollowTheShopSample() {
        ComplexKind kind = ComplexKind.MARKET_ROWS;
        BuildingPlan p = new ComplexStrategy().plan(spec(kind, kind.width, kind.depth, kind.floors));
        assertTrue(blackConcrete(p).size() >= 4, "нет прилавков из чёрного бетона");
        assertTrue(count(p, Role.FRAME_SHELF) >= 8, "нет полок у стен лавок");
        assertTrue(p.entities().stream().anyMatch(e -> e.type().equals("cushion")), "нет продавца на подушке");
    }



    @Test
    void fireStationHasLockersBedsAndAPole() {
        ComplexKind kind = ComplexKind.FIRE_STATION;
        BuildingSpec s = spec(kind, 26, 18, 2); // участок меньше оболочек игрока — часть строится кодом
        BuildingPlan p = new ComplexStrategy().plan(s);
        assertTrue(count(p, Role.CABINET) >= 8, "нет шкафчиков");
        assertTrue(count(p, Role.BED) >= 4, "нет кроватей в спальне");
        assertTrue(count(p, Role.TABLE) >= 4, "нет стола в комнате отдыха");
        assertTrue(count(p, Role.LADDER) >= s.floorHeight(), "нет шеста между этажами");
    }

    @Test
    void mallEntranceIsAThreeByThreeOpeningWithoutADoor() {
        BuildingSpec s = spec(ComplexKind.MALL, 48, 34, 2);
        BuildingPlan p = new ComplexStrategy().plan(s);
        int f = s.foundationDepth(), mid = p.margin() + (s.width() - 1) / 2, z = p.margin() + s.depth() - 4;
        assertEquals(0, p.ops().stream().filter(o -> o.role() == Role.DOOR && o.pos().z() >= z).count(), "у входа торгового центра осталась дверь");
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = 1; dy <= 3; dy++) {
                int x = mid + dx, y = f + dy;
                assertTrue(p.ops().stream().noneMatch(o -> o.pos().x() == x && o.pos().y() == y && o.pos().z() == z
                        && o.role() != Role.AIR), "проём 3 на 3 закрыт: " + x + "," + y);
            }
        }
    }

    @Test
    void gatesAreMadeOfVerticalOpenTrapdoorsAndEachGateOfOneMaterial() {
        java.util.Set<Role> materials = new java.util.HashSet<>();
        for (int seed = 1; seed <= 12; seed++) {
            ComplexKind kind = ComplexKind.GARAGES;
            BuildingSpec s = SpecValidator.validate(BuildingSpec.forComplex(BuildingSpec.defaultsFor(BuildingType.COMPLEX), kind)
                    .toBuilder().seed(seed).build(), 1000).spec();
            BuildingPlan p = new ComplexStrategy().plan(s);
            for (BlockOp o : p.ops()) {
                if (o.role() == Role.GATE_PANEL || o.role() == Role.SHUTTER) {
                    assertEquals(Variant.TRAPDOOR_OPEN, o.variant(), "люк ворот лежит горизонтально: " + o.pos());
                    materials.add(o.role());
                    // соседние люки того же ряда ворот — из того же материала
                    for (int dx : new int[] {-1, 1}) {
                        int x = o.pos().x() + dx;
                        p.ops().stream().filter(n -> n.pos().x() == x && n.pos().y() == o.pos().y() && n.pos().z() == o.pos().z()
                                && (n.role() == Role.GATE_PANEL || n.role() == Role.SHUTTER)).forEach(n ->
                                assertEquals(o.role(), n.role(), "в одних воротах разные материалы: " + o.pos()));
                    }
                }
            }
        }
        assertTrue(materials.size() >= 2, "ворота всех гаражей из одного материала: " + materials);
    }

    @Test
    void marketStallsPutDifferentGoodsOnTheCounters() {
        java.util.Set<String> goods = new java.util.HashSet<>();
        for (int seed = 1; seed <= 6; seed++) {
            ComplexKind kind = ComplexKind.MARKET_ROWS;
            BuildingSpec s = SpecValidator.validate(BuildingSpec.forComplex(BuildingSpec.defaultsFor(BuildingType.COMPLEX), kind)
                    .toBuilder().seed(seed).build(), 1000).spec();
            new ComplexStrategy().plan(s).ops().stream().filter(o -> o.role() == Role.FURNITURE)
                    .map(o -> RoomTemplates.state(o.variantKey())).filter(st -> !st.contains("black_concrete")).forEach(goods::add);
        }
        assertTrue(goods.size() >= 4, "товар на прилавках однообразен: " + goods);
    }

    @Test
    void marketStallsAreTentsWithFenceCornersShelvesAndStripedAwnings() {
        java.util.Set<Role> awnings = new java.util.HashSet<>();
        long cushions = 0;
        for (int seed = 1; seed <= 8; seed++) {
            ComplexKind kind = ComplexKind.MARKET;
            BuildingSpec s = SpecValidator.validate(BuildingSpec.forComplex(BuildingSpec.defaultsFor(BuildingType.COMPLEX), kind)
                    .toBuilder().seed(seed).build(), 1000).spec();
            BuildingPlan p = new ComplexStrategy().plan(s);
            assertTrue(count(p, Role.YARD_FENCE) > 40 && count(p, Role.FRAME_SHELF) > 10, "в палатках нет стоек и полок");
            int roof = s.foundationDepth() + 3;
            p.ops().stream().filter(o -> o.pos().y() == roof && (o.role() == Role.AWNING || o.role().name().startsWith("MURAL_")))
                    .forEach(o -> awnings.add(o.role()));
            cushions += p.entities().size();
        }
        assertTrue(awnings.size() >= 5, "навесы одного цвета: " + awnings);
        assertTrue(cushions > 0, "ни одного продавца на подушке");
    }

}
