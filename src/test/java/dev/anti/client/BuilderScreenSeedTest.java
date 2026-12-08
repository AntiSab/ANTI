package dev.anti.client;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Фильтр поля seed после порта: в 1.21.1 его задавал `EditBox#setTextPredicate` с регуляркой
 * `[0-9a-fA-F]{0,6}`, в 26.3 этого метода нет и фильтр держит `SeedField#insertText`.
 */
class BuilderScreenSeedTest {
    @Test
    void onlyHexCharactersAreAccepted() {
        assertTrue(BuilderScreen.isHexSeed(""));
        assertTrue(BuilderScreen.isHexSeed("35AFCE"));
        assertTrue(BuilderScreen.isHexSeed("0"));
        assertTrue(BuilderScreen.isHexSeed("abcdef"));
        assertFalse(BuilderScreen.isHexSeed("12G"));
        assertFalse(BuilderScreen.isHexSeed("1 2"));
        assertFalse(BuilderScreen.isHexSeed("ff-ee"));
        assertFalse(BuilderScreen.isHexSeed("seed"));
    }
}
