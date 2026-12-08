package dev.anti.architecture;

import dev.anti.config.*;
import dev.anti.core.*;
import dev.anti.materials.Palette;
import dev.anti.materials.WoodenPalette;
import org.junit.jupiter.api.Test;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class IzbaTest {
    private static BuildingSpec izba(FootprintShape shape, int w, int d, RoofShape roof, int floors, int seed) {
        return SpecValidator.validate(BuildingSpec.defaultsFor(BuildingType.PRIVATE_HOUSE).toBuilder().houseStyle(HouseStyle.IZBA)
                .shape(shape).width(w).depth(d).roofShape(roof).floors(floors).seed(seed).build(), 1000).spec();
    }

    private static long chimneyColumns(BuildingPlan p, BuildingSpec s) {
        int top = s.foundationDepth() + s.floors() * s.floorHeight();
        Set<Long> cols = new HashSet<>();
        for (BlockOp o : p.ops()) {
            if (o.role() == Role.FOUNDATION && o.pos().y() > top) {
                cols.add((long) o.pos().x() * 10000 + o.pos().z());
            }
        }
        return cols.size();
    }

    @Test
    void izbaIsAtMostTwoStoreysAndAlwaysHasExactlyOneChimney() {
        assertEquals(2, izba(FootprintShape.BOX, 14, 11, RoofShape.GABLE, 3, 1).floors());
        for (RoofShape roof : new RoofShape[] {RoofShape.GABLE, RoofShape.HIP, RoofShape.FLAT, RoofShape.TENT}) {
            for (int[] size : new int[][] {{12, 10}, {18, 12}, {11, 16}}) {
                BuildingSpec s = izba(FootprintShape.BOX, size[0], size[1], roof, 2, 4);
                assertEquals(1, chimneyColumns(new PrivateHouseStrategy().plan(s), s), roof + " " + size[0] + "x" + size[1]);
            }
        }
        BuildingSpec s = izba(FootprintShape.U_SHAPE, 28, 24, RoofShape.GABLE, 2, 2);
        assertEquals(FootprintShape.U_SHAPE, s.shape());
        assertEquals(1, chimneyColumns(new PrivateHouseStrategy().plan(s), s));
    }

    @Test
    void otherHouseStylesHaveNoChimneyColumn() {
        BuildingSpec s = SpecValidator.validate(BuildingSpec.defaultsFor(BuildingType.PRIVATE_HOUSE).toBuilder()
                .houseStyle(HouseStyle.BRICK).floors(2).build(), 1000).spec();
        assertEquals(0, chimneyColumns(new PrivateHouseStrategy().plan(s), s));
    }

    @Test
    void anyPaletteBecomesWoodWithTheShadeOfTheOriginal() {
        Palette dark = new Palette("d", "d", Map.of(Role.FACADE_PRIMARY, "minecraft:black_concrete"), Map.of());
        Palette light = new Palette("l", "l", Map.of(Role.FACADE_PRIMARY, "minecraft:white_concrete"), Map.of());
        assertEquals("minecraft:dark_oak_planks", WoodenPalette.of(dark).blockFor(Role.FACADE_PRIMARY));
        assertEquals("minecraft:birch_planks", WoodenPalette.of(light).blockFor(Role.FACADE_PRIMARY));
        assertEquals("minecraft:birch_door", WoodenPalette.of(light).blockFor(Role.DOOR));
        assertEquals("minecraft:birch_stairs", WoodenPalette.of(light).blockFor(Role.ROOF_STAIRS));
        Palette grad = new Palette("g", "g", Map.of(), Map.of(Role.FACADE_PRIMARY, List.of(
                new Palette.WeightedBlock("minecraft:red_terracotta", 1), new Palette.WeightedBlock("minecraft:bricks", 1))),
                Set.of(Role.FACADE_PRIMARY));
        Palette wood = WoodenPalette.of(grad);
        assertTrue(wood.gradient().isEmpty());
        assertEquals("minecraft:mangrove_planks", wood.pick(Role.FACADE_PRIMARY, 1, new Pos(0, 0, 0)));
    }
}
