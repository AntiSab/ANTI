package dev.anti.architecture;

import dev.anti.config.BuildingSpec;
import dev.anti.config.BuildingType;
import dev.anti.config.ComplexKind;
import dev.anti.config.FootprintShape;
import dev.anti.config.RoofShape;
import dev.anti.config.SpecValidator;
import dev.anti.core.BlockOp;
import dev.anti.core.BuildingPlan;
import dev.anti.core.EntityOp;
import dev.anti.core.Pos;
import dev.anti.core.Role;
import dev.anti.core.Rotation;
import dev.anti.core.Variant;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Здания комплексов по образцам игрока: магазин, кафе, склад, рынок (ресурс anti_complex.txt). */
class ComplexSamplesTest {
    private static BuildingSpec spec(ComplexKind kind, int w, int d, int floors, RoofShape roof) {
        return SpecValidator.validate(BuildingSpec.forComplex(BuildingSpec.defaultsFor(BuildingType.COMPLEX), kind).toBuilder()
                .width(w).depth(d).floors(floors).roofShape(roof).seed(3).build(), 1000).spec();
    }

    private static BuildingPlan plan(ComplexKind kind) {
        return new ComplexStrategy().plan(spec(kind, kind.width, kind.depth, kind.floors, kind.roof));
    }

    private static long cushions(BuildingPlan p) {
        return p.entities().stream().filter(e -> e.type().equals("cushion")).count();
    }

    @Test
    void samplesAreLoadedForShopCafeAndWarehouse() {
        assertTrue(ComplexSamples.of(ComplexKind.SHOP).size() >= 2);
        assertTrue(ComplexSamples.of(ComplexKind.CAFE).size() >= 3);
        assertTrue(ComplexSamples.of(ComplexKind.WAREHOUSE).size() >= 1);
    }

    @Test
    void everyBuildingSampleHasAFrontDoorOnItsSouthWallAndFitsItsLot() {
        for (ComplexSamples.Sample s : ComplexSamples.all()) {
            boolean door = s.cells().stream().anyMatch(c -> c.role() == Role.DOOR && c.variant() == Variant.DOOR_LOWER
                    && c.x() == s.doorX() && c.z() == s.body().z1());
            assertTrue(door, s.name() + ": нет входной двери на южной стене в колонке " + s.doorX());
            assertTrue(s.lot().x0() <= s.body().x0() && s.lot().x1() >= s.body().x1() && s.lot().z1() >= s.body().z1(),
                    s.name() + ": здание выходит за участок образца");
            assertTrue(s.floors() >= 1 && s.storeyHeight() >= 3, s.name() + ": этажи или высота этажа не определены");
        }
    }

    @Test
    void defaultShopCafeAndWarehouseAreBuiltFromSamplesWithTheirCushions() {
        assertTrue(cushions(plan(ComplexKind.SHOP)) >= 1, "в магазине нет подушек кассира из образца");
        assertTrue(cushions(plan(ComplexKind.CAFE)) >= 4, "в кафе нет подушек-сидений из образца");
        BuildingPlan warehouse = plan(ComplexKind.WAREHOUSE);
        assertTrue(warehouse.ops().stream().anyMatch(o -> o.role() == Role.GATE_PANEL), "у склада нет ворот из образца");
        assertTrue(warehouse.ops().stream().anyMatch(o -> o.role() == Role.ROOF_STAIRS), "у склада нет скатной крыши образца");
    }

    @Test
    void blackConcreteStaysExactAndEverythingElseIsPaletteRoles() {
        for (ComplexKind kind : new ComplexKind[] {ComplexKind.SHOP, ComplexKind.WAREHOUSE}) {
            BuildingPlan p = plan(kind);
            long black = p.ops().stream().filter(o -> o.role() == Role.FURNITURE)
                    .filter(o -> RoomTemplates.state(o.variantKey()).contains("black_concrete")).count();
            assertTrue(black > 0, kind + ": чёрного бетона образца нет");
            // стены, окна, крыша и двери — роли палитры, а не точные блоки
            for (Role r : new Role[] {Role.FACADE_PRIMARY, Role.WINDOW, Role.ROOF_BLOCK, Role.DOOR, Role.FLOOR}) {
                assertTrue(p.ops().stream().anyMatch(o -> o.role() == r), kind + ": нет роли " + r);
            }
            // из точных блоков не должно быть ничего «палитрового»
            for (BlockOp o : p.ops()) {
                if (o.role() == Role.FURNITURE) {
                    String st = RoomTemplates.state(o.variantKey());
                    assertTrue(!st.contains("terracotta") && !st.contains("glass") && !st.contains("sandstone"),
                            kind + ": стеновой блок остался точным: " + st);
                }
            }
        }
    }

    @Test
    void entranceDoorOfEverySampleBuiltComplexIsReachableFromOutside() {
        // размеры по умолчанию и увеличенный участок: растянутое здание тоже связывает улицу и зал
        Object[][] cases = {{ComplexKind.SHOP, 0}, {ComplexKind.CAFE, 0}, {ComplexKind.WAREHOUSE, 0}, {ComplexKind.SHOP, 1}, {ComplexKind.CAFE, 1}};
        for (Object[] cs : cases) {
            ComplexKind kind = (ComplexKind) cs[0];
            boolean grown = (int) cs[1] == 1;
            BuildingSpec s = grown ? spec(kind, 26, 24, kind.floors, kind.roof) : spec(kind, kind.width, kind.depth, kind.floors, kind.roof);
            BuildingPlan p = new ComplexStrategy().plan(s);
            Pos origin = new Pos(0, 64, 0);
            PlanWalker walker = new PlanWalker(p.placed(origin, Rotation.R0), origin.y() + s.foundationDepth());
            Set<Pos> reach = walker.explore(p.entranceWorld(origin, Rotation.R0), -3, p.sizeX() + 3, origin.y(),
                    origin.y() + p.sizeY() + 2, -3, p.sizeZ() + 3);
            BlockOp door = p.ops().stream().filter(o -> o.role() == Role.DOOR && o.variant() == Variant.DOOR_LOWER).findFirst().orElseThrow();
            Pos inside = new Pos(door.pos().x() - door.facing().dx, 64 + door.pos().y(), door.pos().z() - door.facing().dz);
            Pos behind = new Pos(door.pos().x() + door.facing().dx, 64 + door.pos().y(), door.pos().z() + door.facing().dz);
            assertTrue(reach.contains(inside) || reach.contains(behind), kind + ": за входной дверью не пройти");
            assertTrue(reach.contains(inside) && reach.contains(behind), kind + ": дверь не связывает улицу и зал: " + door.pos());
        }
    }

    private static long beehives(BuildingPlan p) {
        return p.ops().stream().filter(o -> o.role() == Role.FURNITURE
                && RoomTemplates.state(o.variantKey()).contains("beehive")).count();
    }

    @Test
    void otherShapesAndSizesFallBackToTheOldGenerator() {
        // участок меньше любого образца: здание строится кодом
        ComplexKind kind = ComplexKind.SHOP;
        BuildingPlan small = new ComplexStrategy().plan(spec(kind, kind.minWidth, kind.minDepth, 1, kind.roof));
        assertTrue(small.solidCount() > 30);
        // скатная крыша магазина — образца нет
        BuildingPlan gable = new ComplexStrategy().plan(spec(kind, kind.width, kind.depth, 1, RoofShape.GABLE));
        // у кода теперь тоже есть продавец на подушке, поэтому образец узнаём по ульям на его фасаде
        assertEquals(0, beehives(gable), "по образцу построился магазин со скатной крышей");
        // форма плана, отличная от прямоугольника
        BuildingSpec lShape = SpecValidator.validate(BuildingSpec.forComplex(BuildingSpec.defaultsFor(BuildingType.COMPLEX), kind)
                .toBuilder().shape(FootprintShape.L_SHAPE).width(30).depth(24).seed(3).build(), 1000).spec();
        assertEquals(0, beehives(new ComplexStrategy().plan(lShape)), "по образцу построился магазин буквой Г");
    }

    @Test
    void samplesGrowWithTheLotNotJustTheirFoundation() {
        for (ComplexKind kind : new ComplexKind[] {ComplexKind.SHOP, ComplexKind.CAFE}) {
            BuildingSpec s = spec(kind, 24, 22, kind.floors, kind.roof);
            BuildingPlan p = new ComplexStrategy().plan(s);
            int minX = Integer.MAX_VALUE, maxX = -1, minZ = Integer.MAX_VALUE, maxZ = -1;
            for (BlockOp o : p.ops()) {
                if (o.role() == Role.FACADE_PRIMARY) {
                    minX = Math.min(minX, o.pos().x());
                    maxX = Math.max(maxX, o.pos().x());
                    minZ = Math.min(minZ, o.pos().z());
                    maxZ = Math.max(maxZ, o.pos().z());
                }
            }
            assertTrue(maxX - minX + 1 >= 22 && maxZ - minZ + 1 >= 16,
                    kind + ": здание не выросло вместе с участком: " + (maxX - minX + 1) + "x" + (maxZ - minZ + 1));
        }
    }

}
