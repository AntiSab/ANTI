package dev.anti.architecture;

import dev.anti.config.*;
import dev.anti.core.BlockOp;
import dev.anti.core.BuildingPlan;
import dev.anti.core.Facing;
import dev.anti.core.Pos;
import dev.anti.core.Role;
import dev.anti.core.Rotation;
import dev.anti.core.Variant;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertEquals;

/** Интерьеры комплексов: классы с доской и партами, палаты с кроватями, столики в кафе; до мебели можно дойти от входа. */
class ComplexInteriorTest {
    private static BuildingSpec spec(ComplexKind kind, int floors, int seed) {
        return SpecValidator.validate(BuildingSpec.forComplex(BuildingSpec.defaultsFor(BuildingType.COMPLEX), kind).toBuilder()
                .floors(floors).seed(seed).build(), 1000).spec();
    }

    private static Set<Pos> reach(BuildingPlan p, BuildingSpec s) {
        Pos origin = new Pos(0, 64, 0);
        PlanWalker walker = new PlanWalker(p.placed(origin, Rotation.R0), origin.y() + s.foundationDepth());
        return walker.explore(p.entranceWorld(origin, Rotation.R0), -3, p.sizeX() + 3, origin.y(), origin.y() + p.sizeY() + 2,
                -3, p.sizeZ() + 3);
    }



    /** Кафе по образцу игрока (участок и крыша по умолчанию): сидений-подушек из образца в зале достаточно. */
    @Test
    void cafeFromSampleHasNoCushionEntities() {
        BuildingPlan p = new ComplexStrategy().plan(spec(ComplexKind.CAFE, 1, 1));
        long seats = p.entities().stream().filter(e -> e.type().equals("cushion")).count();
        assertEquals(0, seats);
    }

    /** Кафе, которое строится кодом (скатная крыша — образца с ней нет): столики в зале. */
    @Test
    void cafeHallHasTables() {
        BuildingSpec s = SpecValidator.validate(BuildingSpec.forComplex(BuildingSpec.defaultsFor(BuildingType.COMPLEX), ComplexKind.CAFE)
                .toBuilder().floors(1).seed(1).roofShape(RoofShape.GABLE).build(), 1000).spec();
        BuildingPlan p = new ComplexStrategy().plan(s);
        int y = s.foundationDepth() + 1;
        // столик образца игрока: столбик забора под белым ковром
        long tables = p.ops().stream().filter(o -> o.role() == Role.FURNITURE && o.pos().y() == y + 1
                && RoomTemplates.state(o.variantKey()).contains("white_carpet")).count();
        assertTrue(tables >= 2, "столиков в зале мало: " + tables);
    }
}
