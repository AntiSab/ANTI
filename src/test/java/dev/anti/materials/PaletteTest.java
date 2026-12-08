package dev.anti.materials;

import dev.anti.core.Role;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class PaletteTest {
    @Test
    void defaultPaletteCoversEveryRoleWithValidIds() {
        Palette p = Palette.defaults();
        for (Role r : Role.values()) {
            assertTrue(Palette.isValidId(p.blockFor(r)), r + " -> " + p.blockFor(r));
        }
    }

    @Test
    void missingRoleFallsBackToDefaultBlock() {
        Palette p = new Palette("custom", Map.of(Role.FACADE_PRIMARY, "minecraft:bricks"));
        assertEquals("minecraft:bricks", p.blockFor(Role.FACADE_PRIMARY));
        assertEquals(Role.ROOF_BLOCK.defaultBlockId(), p.blockFor(Role.ROOF_BLOCK));
    }

    @Test
    void idFormatValidation() {
        assertTrue(Palette.isValidId("minecraft:stone"));
        assertTrue(Palette.isValidId("create:andesite_casing"));
        assertFalse(Palette.isValidId("stone"));
        assertFalse(Palette.isValidId("Minecraft:Stone"));
        assertFalse(Palette.isValidId(""));
        assertFalse(Palette.isValidId(null));
    }
}
