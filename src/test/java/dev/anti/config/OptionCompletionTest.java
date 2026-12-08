package dev.anti.config;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class OptionCompletionTest {
    private static final List<String> PALETTES = List.of("default", "brick_classic", "modern_white");

    @Test
    void suggestsKeysForAnEmptyOrPartialToken() {
        OptionCompletion.Result all = OptionCompletion.suggest("", PALETTES);
        assertEquals(0, all.replaceFrom());
        assertTrue(all.items().contains("palette="));
        assertTrue(all.items().contains("seed="));
        OptionCompletion.Result bal = OptionCompletion.suggest("35AFCE bal", PALETTES);
        assertEquals(7, bal.replaceFrom());
        assertEquals(List.of("balconies=", "balconychance=", "balconydepth="), bal.items());
    }

    @Test
    void suggestsPaletteIdsAndEnumValuesAfterEquals() {
        OptionCompletion.Result p = OptionCompletion.suggest("palette=b", PALETTES);
        assertEquals(8, p.replaceFrom());
        assertEquals(List.of("brick_classic"), p.items());
        OptionCompletion.Result b = OptionCompletion.suggest("x=1 balconies=ch", PALETTES);
        assertEquals(List.of("checker"), b.items());
        assertEquals(List.of("default", "brick_classic", "modern_white"), OptionCompletion.suggest("palette=", PALETTES).items());
        assertTrue(OptionCompletion.suggest("balconychance=", PALETTES).items().isEmpty());
    }

    @Test
    void trailingSpaceStartsAFreshKey() {
        String text = "palette=brick_classic ";
        OptionCompletion.Result r = OptionCompletion.suggest(text, PALETTES);
        assertEquals(text.length(), r.replaceFrom());
        assertTrue(r.items().contains("ac="));
    }
}
