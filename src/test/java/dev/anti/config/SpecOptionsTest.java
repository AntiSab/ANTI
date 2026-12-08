package dev.anti.config;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SpecOptionsTest {
    private static BuildingSpec house() {
        return BuildingSpec.defaultsFor(BuildingType.PRIVATE_HOUSE);
    }

    @Test
    void emptyOptionsKeepTheSpec() {
        assertEquals(house(), SpecOptions.apply(house(), (String) null).spec());
        assertEquals(house(), SpecOptions.apply(house(), "   ").spec());
    }

    @Test
    void parsesEnumsAndNumbersCaseInsensitively() {
        SpecOptions.Result r = SpecOptions.apply(house(), "balconies=CHECKER ac=high decor=frames balconydepth=3 roof=flat");
        assertTrue(r.ok(), r.errors().toString());
        assertEquals(BalconyPattern.CHECKER, r.spec().balconies());
        assertEquals(ElementDensity.HIGH, r.spec().acDensity());
        assertEquals(DecorStyle.FRAMES, r.spec().decor());
        assertEquals(3, r.spec().balconyDepth());
        assertEquals(25, SpecOptions.apply(house(), "balconychance=25").spec().balconyChance());
        assertEquals(RoofShape.FLAT, r.spec().roofShape());
        SpecOptions.Result mural = SpecOptions.apply(house(), "buildingstyle=asian_houses");
        assertTrue(mural.ok(), mural.errors().toString());
        assertEquals(BuildingStyle.ASIAN_HOUSES, mural.spec().buildingStyle());
    }

    @Test
    void reportsUnknownKeysBadValuesAndBadFormat() {
        SpecOptions.Result r = SpecOptions.apply(house(), "color=red balconies=zigzag overhang=abc broken");
        assertFalse(r.ok());
        assertEquals(4, r.errors().size());
        assertTrue(r.errors().get(0).contains("Неизвестная опция"));
        assertTrue(r.errors().get(1).contains("checker"), "должны перечисляться допустимые значения");
        assertTrue(r.errors().get(2).contains("целое число"));
        assertEquals(house(), r.spec(), "ошибочные опции не должны менять параметры");
    }

    @Test
    void optionsFeedTheValidatorWhichStillCorrectsThem() {
        BuildingSpec s = SpecOptions.apply(house().toBuilder().floors(1).build(), "balconies=all balconydepth=9").spec();
        BuildingSpec v = SpecValidator.validate(s, 1000).spec();
        assertEquals(BalconyPattern.NONE, v.balconies()); // на одном этаже балконов нет
        assertEquals(3, v.balconyDepth());
    }

    @Test
    void keysAreListed() {
        assertTrue(SpecOptions.keys().containsAll(java.util.List.of("balconies", "ac", "decor", "variability", "buildingstyle")));
    }

    @Test
    void paletteOptionSetsTheIdAndRejectsBadIds() {
        assertEquals("brick_classic", SpecOptions.apply(house(), "palette=brick_classic").spec().paletteId());
        SpecOptions.Result bad = SpecOptions.apply(house(), "palette=Мой дом");
        assertFalse(bad.ok());
        assertFalse(SpecOptions.apply(house(), "palette=UPPER").ok());
    }
}
