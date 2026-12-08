package dev.anti.architecture;

import dev.anti.config.*;
import dev.anti.core.BuildingPlan;
import dev.anti.core.Role;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** Черты стилей по фото игрока: башни брутализма, срезанные углы с балконами и мансардные окна османа, фабрика. */
class StyleFeaturesTest {
    private static BuildingPlan plan(BuildingStyle style, RoofShape roof, int seed) {
        return new PanelBlockStrategy().plan(SpecValidator.validate(BuildingSpec.defaultsFor(BuildingType.PANEL_BLOCK).toBuilder()
                .buildingStyle(style).roofShape(roof).width(36).depth(14).floors(4).floorHeight(5).seed(seed).build(), 1000).spec());
    }

    @Test
    void brutalistTowersInAboutAThird() {
        int with = 0;
        for (int seed = 1; seed <= 60; seed++) {
            BuildingPlan p = plan(BuildingStyle.BRUTALIST, RoofShape.FLAT, seed);
            int m = p.margin();
            if (p.ops().stream().anyMatch(o -> o.role() == Role.STRUCTURE && o.pos().z() - m >= 14 + 2)) {
                with++;
            }
            // башни без стекла
            assertTrue(p.ops().stream().noneMatch(o -> o.role() == Role.WINDOW && o.pos().z() - m >= 14 + 1), "стекло в башне, seed " + seed);
        }
        assertTrue(with >= 10 && with <= 35, "домов с башнями: " + with + " из 60");
    }

    @Test
    void haussmannChamfersHalfWithCornerBalconiesAndDormers() {
        int chamfered = 0, dormers = 0;
        for (int seed = 1; seed <= 40; seed++) {
            BuildingPlan p = plan(BuildingStyle.HAUSSMANN, RoofShape.MANSARD, seed);
            if (p.ops().stream().anyMatch(o -> o.role() == Role.BALCONY_DOOR && o.variantKey() >= 900_000)) {
                chamfered++;
            }
            int top = p.ops().stream().filter(o -> o.role() == Role.FLOOR).mapToInt(o -> o.pos().y()).max().orElse(0);
            if (p.ops().stream().anyMatch(o -> o.role() == Role.WINDOW && o.pos().y() > top)) {
                dormers++;
            }
        }
        assertTrue(chamfered >= 12 && chamfered <= 30, "срезанных углов с балконами: " + chamfered + " из 40");
        assertTrue(dormers >= 35, "мансардные окна: " + dormers + " из 40");
    }

    @Test
    void brickFactoryHasPatchesArchesAndRoofTurrets() {
        BuildingPlan p = plan(BuildingStyle.BRICK_FACTORY, RoofShape.FLAT, 1);
        long patches = p.ops().stream().filter(o -> o.role() == Role.BRICK_WALL).count();
        long arches = p.ops().stream().filter(o -> o.role() == Role.PORCH_STAIRS && o.variant() == dev.anti.core.Variant.STAIRS_TOP).count();
        int roofY = p.ops().stream().filter(o -> o.role() == Role.ROOF_BLOCK).mapToInt(o -> o.pos().y()).max().orElse(0);
        long turrets = p.ops().stream().filter(o -> o.role() == Role.FACADE_SECONDARY && o.pos().y() > roofY + 1).count();
        assertTrue(patches > 50, "кирпичных вкраплений: " + patches);
        assertTrue(arches > 10, "арок окон: " + arches);
        assertTrue(turrets >= 4 * 9, "мини-башен на кровле: " + turrets);
    }
}
