package dev.anti.materials;

import dev.anti.core.Pos;
import dev.anti.core.Role;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class GradientPaletteTest {
    private static Palette gradient() {
        return new Palette("g", "g", Map.of(), Map.of(Role.FACADE_PRIMARY, List.of(
                new Palette.WeightedBlock("minecraft:black_concrete", 2), new Palette.WeightedBlock("minecraft:gray_concrete", 3),
                new Palette.WeightedBlock("minecraft:white_concrete", 3))), java.util.Set.of(Role.FACADE_PRIMARY));
    }

    @Test
    void bandsGoFromBottomToTopAndMatchTheirWeights() {
        Palette p = gradient();
        assertEquals("minecraft:black_concrete", p.pickGradient(Role.FACADE_PRIMARY, 1, new Pos(0, 0, 0), 0));
        assertEquals("minecraft:white_concrete", p.pickGradient(Role.FACADE_PRIMARY, 1, new Pos(0, 9, 0), 1));
        int[] count = new int[3];
        for (int y = 0; y < 80; y++) {
            for (int x = 0; x < 40; x++) {
                String b = p.pickGradient(Role.FACADE_PRIMARY, 7, new Pos(x, y, 3), y / 79.0);
                count[b.contains("black") ? 0 : b.contains("gray") ? 1 : 2]++;
            }
        }
        assertTrue(Math.abs(count[0] / 3200.0 - 0.25) < 0.06, "чёрная полоса ~25% высоты: " + count[0]);
        assertTrue(Math.abs(count[1] / 3200.0 - 0.375) < 0.06, "серая ~37%: " + count[1]);
        assertTrue(Math.abs(count[2] / 3200.0 - 0.375) < 0.06, "белая ~37%: " + count[2]);
    }

    @Test
    void shipUnchangedWhenNoGradientAndSurvivesJsonRoundTrip() {
        Palette p = gradient();
        PaletteParser.Result r = PaletteParser.parse(PaletteJson.toJson(p), "t");
        assertTrue(r.messages().isEmpty(), r.messages().toString());
        assertEquals(p.gradient(), r.palettes().get(0).gradient());
        assertEquals(p.variants(), r.palettes().get(0).variants());
    }

    @Test
    void townhouseSectionsOfAGradientPaletteTakeNeighbouringHues() {
        List<String> all = List.of("default", "grad_a", "grad_b", "grad_c", "grad_d", "grad_e", "extra_1");
        List<String> picked = SectionPalettes.pick("grad_c", all, 4, 5);
        assertEquals("grad_c", picked.get(0));
        assertTrue(picked.stream().allMatch(id -> id.startsWith("grad_")), picked.toString());
        assertTrue(picked.subList(1, 3).containsAll(List.of("grad_b", "grad_d")), "первыми идут ближайшие оттенки: " + picked);
    }

    @Test
    void gradientNeedsVariants() {
        String json = "{\"palettes\":[{\"id\":\"x\",\"materials\":{},\"gradient\":[\"facade_primary\"]}]}";
        PaletteParser.Result r = PaletteParser.parse(json, "t");
        assertFalse(r.messages().isEmpty());
        assertTrue(r.palettes().get(0).gradient().isEmpty());
    }

    @Test
    void shippedGradientPalettesAreValid() throws IOException {
        String text;
        try (var in = GradientPaletteTest.class.getResourceAsStream("/anti_palettes_default.json")) {
            text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        PaletteParser.Result r = PaletteParser.parse(text, "default");
        assertTrue(r.messages().isEmpty(), r.messages().toString());
        long grads = r.palettes().stream().filter(p -> p.id().startsWith("grad_")).count();
        assertEquals(16, grads);
        for (Palette p : r.palettes()) {
            if (p.id().startsWith("grad_")) {
                assertTrue(p.gradient().contains(Role.FACADE_PRIMARY), p.id());
                assertTrue(p.variants().get(Role.FACADE_PRIMARY).size() >= 4, p.id());
            }
        }
    }
}
