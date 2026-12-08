package dev.anti.materials;

import dev.anti.core.Role;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class PaletteJsonTest {
    private static Palette roundTrip(Palette p) {
        PaletteParser.Result r = PaletteParser.parse(PaletteJson.toJson(p), "test.json");
        assertTrue(r.messages().isEmpty(), r.messages().toString());
        assertEquals(1, r.palettes().size());
        return r.palettes().get(0);
    }

    @Test
    void defaultPaletteSurvivesAWriteAndReadRoundTrip() {
        Palette p = Palette.defaults();
        Palette back = roundTrip(p);
        assertEquals(p.id(), back.id());
        assertEquals(p.blocks(), back.blocks());
        assertTrue(back.variants().isEmpty());
    }

    @Test
    void namesWithQuotesBackslashesAndCyrillicSurvive() {
        Map<Role, String> blocks = new EnumMap<>(Role.class);
        blocks.put(Role.FACADE_PRIMARY, "minecraft:bricks");
        Palette p = new Palette("my_pal-1", "Мой \"дом\" \\ №1\nстрока", blocks, Map.of());
        Palette back = roundTrip(p);
        assertEquals("Мой \"дом\" \\ №1\nстрока", back.name());
        assertEquals("minecraft:bricks", back.blockFor(Role.FACADE_PRIMARY));
    }

    @Test
    void variantsAreWrittenWithWeights() {
        Palette p = new Palette("v", "v", Map.of(Role.FLOOR, "minecraft:stone"),
                Map.of(Role.FACADE_PRIMARY, List.of(new Palette.WeightedBlock("minecraft:white_concrete", 12),
                        new Palette.WeightedBlock("minecraft:quartz_block", 1))));
        Palette back = roundTrip(p);
        assertEquals(p.variants(), back.variants());
        assertEquals(p.blocks(), back.blocks());
    }

    @Test
    void emptyPaletteIsStillValidJson() {
        Palette p = new Palette("empty", "Пустая", Map.of(), Map.of());
        Palette back = roundTrip(p);
        assertEquals(p.blocks(), back.blocks()); // только выведенные роли (панели, столбы, ступени крыльца)
        assertEquals("Пустая", back.name());
    }

    @Test
    void shippedPalettesRoundTripExactly() throws IOException {
        String text = Files.readString(Path.of("src/main/resources/anti_palettes_default.json"));
        for (Palette p : PaletteParser.parse(text, "d").palettes()) {
            Palette back = roundTrip(p);
            assertEquals(p.blocks(), back.blocks(), p.id());
            assertEquals(p.variants(), back.variants(), p.id());
            assertEquals(p.name(), back.name());
        }
    }

    @Test
    void quoteEscapesControlCharacters() {
        assertEquals("\"a\\\"b\\\\c\\n\\t\"", Json.quote("a\"b\\c\n\t"));
        assertEquals("\"\\u0001\"", Json.quote("\u0001"));
    }
}
