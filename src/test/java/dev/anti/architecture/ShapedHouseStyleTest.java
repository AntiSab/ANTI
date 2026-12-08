package dev.anti.architecture;

import dev.anti.config.*;
import dev.anti.core.BlockOp;
import dev.anti.core.BuildingPlan;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Дом в форме буквы сохраняет черты выбранного стиля: разные стили дают разные постройки. */
class ShapedHouseStyleTest {
    private static List<BlockOp> plan(FootprintShape shape, HouseStyle style) {
        BuildingSpec raw = BuildingSpec.defaultsFor(BuildingType.PRIVATE_HOUSE).toBuilder().shape(shape).width(28).depth(22)
                .floors(2).floorHeight(5).houseStyle(style).roofShape(RoofShape.HIP).seed(0x2D2BFD).build();
        BuildingPlan p = new PrivateHouseStrategy().plan(SpecValidator.validate(raw, 1000).spec());
        return p.ops();
    }

    @Test
    void roofOverhangWorksOnLetterPlans() {
        for (FootprintShape shape : new FootprintShape[] {FootprintShape.U_SHAPE, FootprintShape.L_SHAPE}) {
            int prev = -1;
            for (int o = 0; o <= 2; o++) {
                BuildingSpec raw = BuildingSpec.defaultsFor(BuildingType.PRIVATE_HOUSE).toBuilder().shape(shape).width(28).depth(22)
                        .floors(2).floorHeight(5).houseStyle(HouseStyle.BRICK).roofShape(RoofShape.HIP).roofOverhang(o)
                        .seed(0x2D2BFD).build();
                BuildingPlan p = new PrivateHouseStrategy().plan(SpecValidator.validate(raw, 1000).spec());
                int m = p.margin();
                int reach = p.ops().stream().filter(b -> b.role() == dev.anti.core.Role.ROOF_STAIRS || b.role() == dev.anti.core.Role.ROOF_BLOCK)
                        .mapToInt(b -> -(b.pos().x() - m)).max().orElse(0);
                assertEquals(o, reach, shape + ": свес " + o + " — кровля выходит за стену на " + reach);
                prev = reach;
            }
        }
        // японский: широкий свес — лишний блок сверх настройки, поэтому по умолчанию (2) он равен трём
        for (int o = 0; o <= 2; o++) {
            BuildingSpec raw = BuildingSpec.defaultsFor(BuildingType.PRIVATE_HOUSE).toBuilder().shape(FootprintShape.L_SHAPE).width(28)
                    .depth(22).floors(2).floorHeight(5).houseStyle(HouseStyle.JAPANESE).roofShape(RoofShape.HIP).roofOverhang(o)
                    .seed(0x2D2BFD).build();
            BuildingPlan p = new PrivateHouseStrategy().plan(SpecValidator.validate(raw, 1000).spec());
            int m = p.margin();
            int reach = p.ops().stream().filter(b -> b.role() == dev.anti.core.Role.ROOF_STAIRS || b.role() == dev.anti.core.Role.ROOF_BLOCK)
                    .filter(b -> b.pos().y() > 8).mapToInt(b -> -(b.pos().x() - m)).max().orElse(0);
            assertEquals(o + 1, reach, "японский дом-буква: свес " + o + " + блок стиля");
        }
    }

    @Test
    void stylesDifferOnLetterPlans() {
        HouseStyle[] styles = {HouseStyle.SIDING, HouseStyle.SCANDINAVIAN, HouseStyle.BRICK, HouseStyle.IZBA,
                HouseStyle.RANCH, HouseStyle.JAPANESE, HouseStyle.MEDITERRANEAN};
        for (FootprintShape shape : new FootprintShape[] {FootprintShape.U_SHAPE, FootprintShape.H_SHAPE, FootprintShape.L_SHAPE}) {
            Set<List<BlockOp>> seen = new HashSet<>();
            for (HouseStyle hs : styles) {
                seen.add(plan(shape, hs));
            }
            assertEquals(styles.length, seen.size(), "у каждого стиля свой дом: " + shape);
        }
    }
}
