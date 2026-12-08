package dev.anti.config;

import org.junit.jupiter.api.Test;


import static org.junit.jupiter.api.Assertions.*;

class BuildArgsTest {
    @Test
    void emptyMeansRandomSeedAndNoOptions() {
        BuildArgs a = BuildArgs.parse(null);
        assertTrue(a.randomSeed());
        assertEquals("", a.options());
        assertTrue(a.errors().isEmpty());
        assertTrue(BuildArgs.parse("   ").randomSeed());
    }

    @Test
    void optionsMayFollowTheFloorsDirectlyWithoutASeed() {
        BuildArgs a = BuildArgs.parse("palette=brick_classic balconies=checker");
        assertTrue(a.errors().isEmpty());
        assertTrue(a.randomSeed());
        assertEquals("palette=brick_classic balconies=checker", a.options());
    }

    @Test
    void oldStyleSeedFirstStillWorks() {
        BuildArgs a = BuildArgs.parse("35AFCE palette=brick_classic");
        assertEquals("35AFCE", a.seedText());
        assertFalse(a.randomSeed());
        assertEquals("palette=brick_classic", a.options());
        assertTrue(BuildArgs.parse("- palette=x").randomSeed());
        assertTrue(BuildArgs.parse("random ac=high").randomSeed());
    }

    @Test
    void seedMayBeAnOptionAnywhere() {
        BuildArgs a = BuildArgs.parse("palette=brick_classic SEED=35afce ac=low");
        assertEquals("35afce", a.seedText());
        assertEquals("palette=brick_classic ac=low", a.options());
        assertTrue(a.errors().isEmpty());
    }

    @Test
    void reportsDuplicateSeedsAndStrayWords() {
        assertEquals(1, BuildArgs.parse("35AFCE seed=1").errors().size());
        assertEquals(1, BuildArgs.parse("palette=x stray").errors().size());
        assertEquals(1, BuildArgs.parse("seed=").errors().size());
        assertTrue(BuildArgs.parse("palette=x stray").errors().get(0).contains("ключ=значение"));
    }

    @Test
    void placementIsTakenOutOfTheOptions() {
        BuildArgs a = BuildArgs.parse("35AFCE palette=brick_classic at=10,64,-5,n balconies=checker");
        assertTrue(a.errors().isEmpty());
        assertEquals("10,64,-5,n", a.at());
        assertEquals("palette=brick_classic balconies=checker", a.options());
        assertNull(BuildArgs.parse("palette=brick_classic").at());
    }

    @Test
    void quarterGroupIsTakenOutOfTheOptions() {
        BuildArgs a = BuildArgs.parse("palette=brick GROUP=7/12 at=10,64,-5,n");
        assertTrue(a.errors().isEmpty());
        assertEquals("7/12", a.group());
        assertEquals("palette=brick", a.options(), "group= — служебная опция, в параметры здания она не идёт");
        assertNull(BuildArgs.parse("palette=brick_classic").group());
    }
}
