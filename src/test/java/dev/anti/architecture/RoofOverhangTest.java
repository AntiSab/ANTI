package dev.anti.architecture;

import dev.anti.config.*;
import dev.anti.core.BlockOp;
import dev.anti.core.BuildingPlan;
import dev.anti.core.Role;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Свес крыши 0…2 работает у всех домов: у любой формы крыши (в том числе плоской), у всех стилей, форм плана и типов зданий.
 * Мера — число блоков кровли: с каждым шагом настройки их строго больше.
 */
class RoofOverhangTest {
    private static final Set<Role> ROOF = Set.of(Role.ROOF_BLOCK, Role.ROOF_STAIRS, Role.ROOF_TRIM);

    private static BuildingPlan plan(BuildingSpec raw) {
        BuildingSpec spec = SpecValidator.validate(raw, 1000).spec();
        return Strategies.forType(spec.type()).orElseThrow().plan(spec);
    }

    /** Блоков кровли в плане: свес больше — кровли больше (под свесом могут быть помост, брус и прочее, колонки не считаем). */
    private static int roofBlocks(BuildingPlan p) {
        int n = 0;
        for (BlockOp o : p.ops()) {
            n += ROOF.contains(o.role()) ? 1 : 0;
        }
        return n;
    }

    private static void check(List<String> bad, String what, BuildingSpec base) {
        int prev = -1;
        for (int o = 0; o <= 2; o++) {
            BuildingSpec spec = base.toBuilder().roofOverhang(o).build();
            int now = roofBlocks(plan(spec));
            if (o > 0 && now <= prev) {
                bad.add(what + ": свес " + o + " не отличается от свеса " + (o - 1) + " (" + prev + " → " + now + ")");
            }
            prev = now;
        }
    }

    @Test
    void privateHousesOfEveryStyleShapeAndRoof() {
        List<String> bad = new ArrayList<>();
        RoofShape[] roofs = {RoofShape.FLAT, RoofShape.GABLE, RoofShape.HIP, RoofShape.SHED, RoofShape.MANSARD, RoofShape.TENT};
        FootprintShape[] shapes = {FootprintShape.BOX, FootprintShape.L_SHAPE, FootprintShape.U_SHAPE};
        for (HouseStyle hs : HouseStyle.values()) {
            for (FootprintShape shape : shapes) {
                for (RoofShape roof : roofs) {
                    for (int[] size : new int[][] {{14, 11}, {26, 20}}) {
                        BuildingSpec base = BuildingSpec.defaultsFor(BuildingType.PRIVATE_HOUSE).toBuilder().houseStyle(hs).shape(shape)
                                .roofShape(roof).width(size[0]).depth(size[1]).floors(2).floorHeight(5).seed(0x2D2BFD).build();
                        check(bad, hs + " " + shape + " " + roof + " " + size[0] + "x" + size[1], base);
                    }
                }
            }
        }
        assertTrue(bad.isEmpty(), bad.size() + " сочетаний без свеса:\n" + String.join("\n", bad));
    }

    @Test
    void flatRoofSlabReachesExactlyTheOverhang() {
        for (HouseStyle hs : new HouseStyle[] {HouseStyle.SIDING, HouseStyle.BRICK, HouseStyle.RANCH}) {
            for (FootprintShape shape : new FootprintShape[] {FootprintShape.BOX, FootprintShape.L_SHAPE}) {
                for (int o = 0; o <= 2; o++) {
                    BuildingSpec raw = BuildingSpec.defaultsFor(BuildingType.PRIVATE_HOUSE).toBuilder().houseStyle(hs).shape(shape)
                            .roofShape(RoofShape.FLAT).roofOverhang(o).width(20).depth(16).floors(2).floorHeight(5).seed(7).build();
                    BuildingSpec spec = SpecValidator.validate(raw, 1000).spec();
                    BuildingPlan p = plan(raw);
                    int deck = spec.foundationDepth() + spec.floors() * spec.floorHeight();
                    int wallMin = Integer.MAX_VALUE, wallMax = Integer.MIN_VALUE, slabMin = Integer.MAX_VALUE, slabMax = Integer.MIN_VALUE;
                    for (BlockOp b : p.ops()) {
                        boolean wall = (b.role() == Role.FACADE_PRIMARY || b.role() == Role.STRUCTURE) && b.pos().y() > spec.foundationDepth()
                                && b.pos().y() < deck;
                        if (wall) {
                            wallMin = Math.min(wallMin, b.pos().x());
                            wallMax = Math.max(wallMax, b.pos().x());
                        }
                        if (b.pos().y() == deck && b.role() == Role.ROOF_TRIM) {
                            slabMin = Math.min(slabMin, b.pos().x());
                            slabMax = Math.max(slabMax, b.pos().x());
                        }
                    }
                    String what = hs + " " + shape + " свес " + o;
                    if (o == 0) {
                        assertTrue(slabMin >= wallMin && slabMax <= wallMax, what + ": без свеса плиты за стенами нет");
                        continue;
                    }
                    assertTrue(wallMin - slabMin >= o && wallMax - slabMax <= -o, what + ": плита выходит за стены меньше свеса");
                    assertTrue(wallMin - slabMin <= o + 1 && slabMax - wallMax <= o + 1, what + ": плита выходит за стены больше свеса");
                }
            }
        }
    }

    @Test
    void panelBlocksAndTowers() {
        List<String> bad = new ArrayList<>();
        for (BuildingStyle style : new BuildingStyle[] {BuildingStyle.KHRUSHCHEV, BuildingStyle.EUROPEAN_PANEL, BuildingStyle.STALINKA,
                BuildingStyle.TENEMENT, BuildingStyle.TOWNHOUSES, BuildingStyle.HAUSSMANN, BuildingStyle.BRUTALIST}) {
            for (RoofShape roof : new RoofShape[] {RoofShape.FLAT, RoofShape.GABLE, RoofShape.HIP, RoofShape.STEPPED}) {
                for (FootprintShape shape : new FootprintShape[] {FootprintShape.BOX, FootprintShape.U_SHAPE}) {
                    BuildingSpec base = BuildingSpec.defaultsFor(BuildingType.PANEL_BLOCK).toBuilder().buildingStyle(style).shape(shape)
                            .roofShape(roof).width(style == BuildingStyle.TOWNHOUSES ? 32 : 40).depth(shape == FootprintShape.U_SHAPE ? 36 : 13)
                            .floors(3).seed(5).build();
                    check(bad, "панель " + style + " " + shape + " " + roof, base);
                }
            }
        }
        for (BuildingStyle style : new BuildingStyle[] {BuildingStyle.TOWER_PRISM, BuildingStyle.TOWER_SETBACKS, BuildingStyle.TOWER_TWIN,
                BuildingStyle.TOWER_SECTIONS}) {
            for (RoofShape roof : new RoofShape[] {RoofShape.FLAT, RoofShape.HIP, RoofShape.STEPPED, RoofShape.LANTERN}) {
                BuildingSpec base = BuildingSpec.defaultsFor(BuildingType.MODERN_TOWER).toBuilder().buildingStyle(style).roofShape(roof)
                        .width(28).depth(28).floors(8).seed(6).build();
                check(bad, "высотка " + style + " " + roof, base);
            }
        }
        assertTrue(bad.isEmpty(), bad.size() + " сочетаний без свеса:\n" + String.join("\n", bad));
    }

    @Test
    void complexes() {
        List<String> bad = new ArrayList<>();
        for (ComplexKind kind : new ComplexKind[] {ComplexKind.BATHHOUSE, ComplexKind.WAREHOUSE, ComplexKind.SHOP, ComplexKind.SCHOOL,
                ComplexKind.CAFE, ComplexKind.FIRE_STATION}) {
            for (RoofShape roof : new RoofShape[] {RoofShape.FLAT, RoofShape.GABLE}) {
                BuildingSpec base = BuildingSpec.defaultsFor(BuildingType.COMPLEX).toBuilder().complexKind(kind).roofShape(roof).seed(3).build();
                BuildingSpec sized = SpecValidator.validate(base, 1000).spec();
                check(bad, "комплекс " + kind + " " + roof, sized);
            }
        }
        assertTrue(bad.isEmpty(), bad.size() + " сочетаний без свеса:\n" + String.join("\n", bad));
    }
}
