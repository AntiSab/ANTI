package dev.anti.architecture;

import dev.anti.materials.PaletteParser;
import dev.anti.materials.PaletteClimate;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Деревья привязаны к палитре: тёплая — тропики, холодная — ели, нейтральная — дубы и берёзы; 10% — другая порода. */
class TreeClimateTest {
    @Test
    void shippedPalettesGetTheExpectedClimate() throws IOException {
        PaletteParser.Result r = PaletteParser.parse(Files.readString(Path.of("src/main/resources/anti_palettes_default.json")), "p.json");
        Map<String, PaletteClimate> by = new HashMap<>();
        r.palettes().forEach(p -> by.put(p.id(), PaletteClimate.of(p)));
        assertEquals(PaletteClimate.WARM, by.get("jungle_tropical"));
        assertEquals(PaletteClimate.WARM, by.get("grad_desert"));
        assertEquals(PaletteClimate.WARM, by.get("grad_brick"));
        assertEquals(PaletteClimate.COLD, by.get("spruce_farmhouse"));
        assertEquals(PaletteClimate.COLD, by.get("grad_ocean"));
        assertEquals(PaletteClimate.NEUTRAL, by.get("modern_white"));
        long warm = by.values().stream().filter(c -> c == PaletteClimate.WARM).count();
        long cold = by.values().stream().filter(c -> c == PaletteClimate.COLD).count();
        assertTrue(warm >= 10 && cold >= 10, "тёплых " + warm + ", холодных " + cold + " из " + by.size());
    }

    @Test
    void treesFollowTheClimateWithTenPercentOfOthers() {
        for (PaletteClimate c : PaletteClimate.values()) {
            SplittableRandom rnd = new SplittableRandom(7);
            int own = 0, n = 4000;
            for (int i = 0; i < n; i++) {
                TreeLibrary.Tree t = TreeLibrary.pick(rnd, 6, 18, c);
                own += TreeLibrary.speciesFor(c).contains(t.species()) ? 1 : 0;
                assertTrue(!t.species().equals("dead"));
            }
            double share = own / (double) n;
            assertTrue(share > 0.84 && share < 0.96, c + ": порода палитры в " + Math.round(share * 100) + "% деревьев");
        }
    }
}
