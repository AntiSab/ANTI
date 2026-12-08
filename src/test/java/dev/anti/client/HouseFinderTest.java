package dev.anti.client;

import dev.anti.core.Pos;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Поиск дома для редактора: связанные блоки постройки, без земли и отдельно стоящих построек. */
class HouseFinderTest {
    @Test
    void findsTheConnectedBuildingOnly() {
        Set<Pos> blocks = new HashSet<>();
        for (int x = 0; x < 6; x++) {
            for (int y = 0; y < 4; y++) {
                blocks.add(new Pos(x, y, 0));
                blocks.add(new Pos(x, y, 4));
            }
            for (int z = 0; z <= 4; z++) {
                blocks.add(new Pos(x, 4, z)); // крыша связывает две стены
            }
        }
        blocks.add(new Pos(10, 0, 0)); // соседний столб через воздух
        HouseFinder.Bounds b = HouseFinder.find(new Pos(2, 1, 0), blocks::contains);
        assertNotNull(b);
        assertEquals(new Pos(0, 0, 0), b.min());
        assertEquals(new Pos(5, 4, 4), b.max());
        assertEquals(blocks.size() - 1, b.blocks());
        assertFalse(b.truncated());
    }

    @Test
    void groundUnderTheCrosshairIsNotAHouse() {
        assertNull(HouseFinder.find(new Pos(0, 0, 0), p -> false));
    }

    @Test
    void endlessStructureStopsAtTheRadius() {
        HouseFinder.Bounds b = HouseFinder.find(new Pos(0, 0, 0), p -> p.y() == 0 && p.z() == 0);
        assertTrue(b.truncated());
        assertEquals(-HouseFinder.RADIUS, b.min().x());
        assertEquals(HouseFinder.RADIUS, b.max().x());
    }
}
