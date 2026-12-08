package dev.anti.architecture;

import dev.anti.config.BuildingStyle;
import dev.anti.core.Role;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class MuralScenesTest {
    @Test
    void hundredScenesEachWithItsOwnPicture() {
        assertEquals(100, MuralScenes.COUNT);
        Set<String> pictures = new HashSet<>();
        for (int i = 0; i < MuralScenes.COUNT; i++) {
            StringBuilder sb = new StringBuilder();
            Set<Role> colors = new HashSet<>();
            for (int y = 0; y < MuralArt.HEIGHT; y++) {
                for (int x = 0; x < MuralArt.WIDTH; x++) {
                    Role r = MuralScenes.pixel(i, x, y);
                    assertNotNull(r, "сюжет " + i);
                    colors.add(r);
                    sb.append(r.ordinal()).append(',');
                }
            }
            assertTrue(colors.size() >= 2, "сюжет " + i + " однотонный");
            pictures.add(sb.toString());
        }
        assertEquals(100, pictures.size(), "картины не должны повторяться");
    }

    @Test
    void muralModeCoversOldTemplatesAndScenes() {
        Set<Boolean> kinds = new HashSet<>();
        for (int k = 0; k < MuralArt.MURALS; k++) {
            int t = MuralArt.muralTemplate(k);
            kinds.add(t >= MuralArt.SCENE_BASE);
            assertNotNull(MuralArt.pixel(t, 3, 5, BuildingStyle.EUROPEAN_PANEL));
        }
        assertEquals(Set.of(true, false), kinds);
    }
}
