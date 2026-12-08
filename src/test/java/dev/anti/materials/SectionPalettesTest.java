package dev.anti.materials;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SectionPalettesTest {
    private static final List<String> ALL = List.of("default", "brick", "sand", "graphite", "white", "teal");

    @Test
    void parsesAndJoinsListsIgnoringBlanks() {
        assertEquals(List.of("a", "b", "c"), SectionPalettes.parse(" a, b ,,c "));
        assertEquals(List.of(), SectionPalettes.parse(null));
        assertEquals("a,b", SectionPalettes.join(List.of("a", "b")));
        assertEquals("b", SectionPalettes.idFor(List.of("a", "b"), 3));
        assertEquals("a", SectionPalettes.idFor(List.of("a", "b"), 0));
    }

    @Test
    void pickStartsWithMainAndGivesEverySectionADistinctPaletteWhenThereAreEnough() {
        for (int sections = 2; sections <= 6; sections++) {
            List<String> picked = SectionPalettes.pick("brick", ALL, sections, 77);
            assertEquals(sections, picked.size());
            assertEquals("brick", picked.get(0));
            assertEquals(sections, picked.stream().distinct().count(), "палитры секций должны различаться: " + picked);
        }
    }

    @Test
    void pickIsDeterministicAndDependsOnSeed() {
        assertEquals(SectionPalettes.pick("brick", ALL, 5, 12), SectionPalettes.pick("brick", ALL, 5, 12));
        boolean differs = false;
        for (int seed = 0; seed < 20 && !differs; seed++) {
            differs = !SectionPalettes.pick("brick", ALL, 5, seed).equals(SectionPalettes.pick("brick", ALL, 5, seed + 1));
        }
        assertTrue(differs, "другой seed должен давать другой порядок палитр");
    }

    @Test
    void pickCyclesWhenThereAreFewerPalettesThanSections() {
        List<String> two = SectionPalettes.pick("brick", List.of("brick", "sand"), 5, 3);
        assertEquals(5, two.size());
        assertEquals("brick", two.get(0));
        assertTrue(two.subList(1, 5).stream().allMatch("sand"::equals));
        assertEquals(List.of("only", "only", "only"), SectionPalettes.pick("only", List.of("only"), 3, 1));
        assertEquals(List.of("brick"), SectionPalettes.pick("brick", ALL, 1, 5));
    }
}
