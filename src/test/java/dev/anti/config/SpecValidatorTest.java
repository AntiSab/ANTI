package dev.anti.config;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SpecValidatorTest {
    private static final int TALL_WORLD = 512;

    @Test
    void defaultsAreValidAndUnchangedForEveryType() {
        for (BuildingType t : BuildingType.values()) {
            BuildingSpec d = BuildingSpec.defaultsFor(t);
            ValidationResult r = SpecValidator.validate(d, TALL_WORLD);
            assertTrue(r.issues().isEmpty(), t + ": " + r.issues());
            assertEquals(d, r.spec(), t.name());
        }
    }

    @Test
    void sizesAreClampedWithExplanation() {
        BuildingSpec s = BuildingSpec.defaultsFor(BuildingType.PRIVATE_HOUSE).toBuilder()
                .width(2).depth(500).floors(9).build();
        ValidationResult r = SpecValidator.validate(s, TALL_WORLD);
        assertEquals(7, r.spec().width());
        assertEquals(100, r.spec().depth());
        assertEquals(3, r.spec().floors());
        assertEquals(3, r.issues().size());
        assertFalse(r.hasErrors());
    }

    @Test
    void incompatibleShapeRoofAndFacadeAreReplacedByDefaults() {
        BuildingSpec s = BuildingSpec.defaultsFor(BuildingType.PRIVATE_HOUSE).toBuilder()
                .shape(FootprintShape.TWO_TOWERS).roofShape(RoofShape.FLAT)
                .facadeMode(FacadeMode.CHECKER).build();
        ValidationResult r = SpecValidator.validate(s, TALL_WORLD);
        assertEquals(FootprintShape.BOX, r.spec().shape());
        assertEquals(RoofShape.FLAT, r.spec().roofShape()); // плоская крыша разрешена для дома
        assertEquals(FacadeMode.PLAIN, r.spec().facadeMode());

        BuildingSpec tower = BuildingSpec.defaultsFor(BuildingType.MODERN_TOWER).toBuilder()
                .roofShape(RoofShape.GABLE).build();
        ValidationResult rt = SpecValidator.validate(tower, TALL_WORLD);
        assertEquals(RoofShape.FLAT, rt.spec().roofShape());
        assertEquals(1, rt.issues().size());
    }

    @Test
    void wallThicknessMustLeaveInteriorSpace() {
        BuildingSpec s = BuildingSpec.defaultsFor(BuildingType.PRIVATE_HOUSE).toBuilder()
                .width(7).depth(7).floors(1).wallThickness(3).build();
        assertEquals(2, SpecValidator.validate(s, TALL_WORLD).spec().wallThickness());
    }

    @Test
    void roundedCornersRadiusIsLimitedAndStraightHasNoRadius() {
        BuildingSpec rounded = BuildingSpec.defaultsFor(BuildingType.MODERN_TOWER).toBuilder()
                .cornerStyle(CornerStyle.ROUNDED).cornerRadius(50).build();
        ValidationResult r = SpecValidator.validate(rounded, TALL_WORLD);
        assertEquals(CornerStyle.ROUNDED, r.spec().cornerStyle());
        assertEquals(8, r.spec().cornerRadius());

        BuildingSpec straight = BuildingSpec.defaultsFor(BuildingType.MODERN_TOWER).toBuilder()
                .cornerStyle(CornerStyle.STRAIGHT).cornerRadius(5).build();
        assertEquals(0, SpecValidator.validate(straight, TALL_WORLD).spec().cornerRadius());
    }

    @Test
    void overhangIsKeptOnEveryRoofAndEveryBuildingType() {
        for (BuildingType type : BuildingType.values()) {
            for (RoofShape roof : new RoofShape[] {RoofShape.FLAT, RoofShape.GABLE}) {
                for (int o = 0; o <= 2; o++) {
                    BuildingSpec s = BuildingSpec.defaultsFor(type).toBuilder().roofShape(roof).roofOverhang(o).build();
                    ValidationResult r = SpecValidator.validate(s, TALL_WORLD);
                    if (r.spec().roofShape() == roof) {
                        assertEquals(o, r.spec().roofOverhang(), type + " " + roof + ": свес " + o + " не должен меняться");
                    }
                }
            }
            assertEquals(2, SpecValidator.rangesFor(type).maxOverhang(), type + ": ползунок свеса 0…2");
        }
        BuildingSpec tooWide = BuildingSpec.defaultsFor(BuildingType.PRIVATE_HOUSE).toBuilder()
                .roofShape(RoofShape.FLAT).roofOverhang(9).build();
        assertEquals(2, SpecValidator.validate(tooWide, TALL_WORLD).spec().roofOverhang());
    }

    @Test
    void floorsAreReducedWhenWorldHeightIsInsufficient() {
        BuildingSpec s = BuildingSpec.defaultsFor(BuildingType.MODERN_TOWER).toBuilder()
                .floors(30).floorHeight(4).foundationDepth(2).build(); // нужно 92
        ValidationResult r = SpecValidator.validate(s, 50);
        assertEquals(12, r.spec().floors()); // (50-2)/4
        assertTrue(r.spec().bodyHeight() <= 50);
        assertFalse(r.hasErrors());
    }

    @Test
    void impossibleHeightIsAnError() {
        BuildingSpec s = BuildingSpec.defaultsFor(BuildingType.MODERN_TOWER);
        ValidationResult r = SpecValidator.validate(s, 10);
        assertTrue(r.hasErrors());
    }

    @Test
    void seedIsMaskedAndPaletteDefaulted() {
        BuildingSpec s = BuildingSpec.defaultsFor(BuildingType.PANEL_BLOCK).toBuilder()
                .seed(0x7FFFFFFF).paletteId("  ").build();
        BuildingSpec v = SpecValidator.validate(s, TALL_WORLD).spec();
        assertEquals(0xFFFFFF, v.seed());
        assertEquals("default", v.paletteId());
        assertEquals("FFFFFF", v.seedCode());
    }

    @Test
    void rowCountIsLimitedToFive() {
        BuildingSpec s = BuildingSpec.defaultsFor(BuildingType.MODERN_TOWER).toBuilder().rowCount(9).build();
        assertEquals(5, SpecValidator.validate(s, TALL_WORLD).spec().rowCount());
    }

    @Test
    void validationIsIdempotentAndDeterministic() {
        BuildingSpec s = BuildingSpec.defaultsFor(BuildingType.PANEL_BLOCK).toBuilder()
                .width(500).depth(1).floors(99).cornerStyle(CornerStyle.CHAMFER).cornerRadius(99).build();
        ValidationResult first = SpecValidator.validate(s, TALL_WORLD);
        ValidationResult second = SpecValidator.validate(s, TALL_WORLD);
        assertEquals(first, second);
        ValidationResult again = SpecValidator.validate(first.spec(), TALL_WORLD);
        assertEquals(first.spec(), again.spec());
        assertTrue(again.issues().stream().noneMatch(i -> i.severity() == Issue.Severity.ADJUSTED));
    }

    @Test
    void bigBuildingGetsAWarning() {
        BuildingSpec s = BuildingSpec.defaultsFor(BuildingType.MODERN_TOWER).toBuilder()
                .width(100).depth(100).floors(40).floorHeight(4).build();
        ValidationResult r = SpecValidator.validate(s, TALL_WORLD);
        assertTrue(r.issues().stream().anyMatch(i -> i.severity() == Issue.Severity.WARNING));
    }

    @Test
    void modernTowerAllowsUpToOneHundredFloors() {
        BuildingSpec s = BuildingSpec.defaultsFor(BuildingType.MODERN_TOWER).toBuilder()
                .floors(100).floorHeight(4).build();
        ValidationResult r = SpecValidator.validate(s, TALL_WORLD);
        assertEquals(100, r.spec().floors());
        assertEquals(100, SpecValidator.rangesFor(BuildingType.MODERN_TOWER).maxFloors());
    }

    @Test
    void houseRestrictionsMatchWhatTheGeneratorCanBuild() {
        BuildingSpec s = BuildingSpec.defaultsFor(BuildingType.PRIVATE_HOUSE).toBuilder()
                .cornerStyle(CornerStyle.ROUNDED).cornerRadius(3).interiorMode(InteriorMode.FULL)
                .cornice(Cornice.FLARED).roofPitch(RoofPitch.STEEP).build();
        ValidationResult r = SpecValidator.validate(s, TALL_WORLD);
        assertEquals(CornerStyle.STRAIGHT, r.spec().cornerStyle());
        assertEquals(0, r.spec().cornerRadius());
        assertEquals(InteriorMode.SHELL, r.spec().interiorMode());
        assertEquals(Cornice.STRAIGHT, r.spec().cornice());
        assertEquals(RoofPitch.STANDARD, r.spec().roofPitch());
        assertEquals(3, r.issues().size());
    }

    @Test
    void thereAreNoInteriorStairsSoNothingIsAdjustedForThem() {
        // раньше узкий дом терял толщину стен и высоту этажа ради лестницы; теперь параметры остаются как заданы
        BuildingSpec narrow = BuildingSpec.defaultsFor(BuildingType.PRIVATE_HOUSE).toBuilder()
                .width(7).depth(10).floors(3).wallThickness(2).build();
        ValidationResult r = SpecValidator.validate(narrow, TALL_WORLD);
        assertEquals(2, r.spec().wallThickness());
        assertEquals(10, r.spec().depth());
        assertTrue(r.issues().stream().noneMatch(i -> i.message().contains("лестниц")));

        BuildingSpec panel = BuildingSpec.defaultsFor(BuildingType.PANEL_BLOCK).toBuilder()
                .buildingStyle(dev.anti.config.BuildingStyle.TOWNHOUSES).wallThickness(3).build();
        assertTrue(SpecValidator.validate(panel, TALL_WORLD).issues().stream()
                .noneMatch(i -> i.message().contains("лестнич")));
    }

    @Test
    void balconyRulesAreEnforced() {
        BuildingSpec one = BuildingSpec.defaultsFor(BuildingType.PRIVATE_HOUSE).toBuilder()
                .floors(1).balconies(BalconyPattern.CHECKER).build();
        assertEquals(BalconyPattern.NONE, SpecValidator.validate(one, TALL_WORLD).spec().balconies());

        BuildingSpec two = BuildingSpec.defaultsFor(BuildingType.PRIVATE_HOUSE).toBuilder()
                .balconies(BalconyPattern.CHECKER).balconyDepth(1).build();
        ValidationResult r = SpecValidator.validate(two, TALL_WORLD);
        assertEquals(BalconyPattern.CHECKER, r.spec().balconies());
        assertEquals(2, r.spec().balconyDepth());
        assertEquals(1, r.issues().size());

        BuildingSpec chance = BuildingSpec.defaultsFor(BuildingType.PRIVATE_HOUSE).toBuilder().balconyChance(400).build();
        assertEquals(100, SpecValidator.validate(chance, TALL_WORLD).spec().balconyChance());
        assertEquals(10, BuildingSpec.defaultsFor(BuildingType.PRIVATE_HOUSE).balconyChance());
    }
}
