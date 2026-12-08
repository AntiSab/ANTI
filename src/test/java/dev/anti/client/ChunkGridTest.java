package dev.anti.client;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Сетка чанков под схемой при привязке: границы чанков участка и ещё по чанку вокруг. */
class ChunkGridTest {
    @Test
    void coversTheLotAndOneChunkAround() {
        // участок 20×10 от угла (-16, 32): чанки по x −1…0, по z 2; с запасом — x −2…1, z 1…3
        Holograms.ChunkGrid g = Holograms.ChunkGrid.of(-16, 32, 20, 10, 64);
        assertEquals(-32, g.x0());
        assertEquals(16, g.z0());
        assertEquals(64, g.y());
        // 5 линий поперёк x (границы четырёх чанков) и 4 поперёк z (трёх чанков), по 6 чисел на линию
        assertEquals((5 + 4) * 6, g.lines().length);
        for (int i = 0; i < g.lines().length; i += 3) {
            assertEquals(0, g.lines()[i] % 16, "x на границе чанка");
            assertEquals(0, g.lines()[i + 2] % 16, "z на границе чанка");
        }
    }

    @Test
    void lotInsideOneChunkGetsAThreeByThreeGrid() {
        Holograms.ChunkGrid g = Holograms.ChunkGrid.of(160, -48, 16, 16, 70);
        assertEquals(144, g.x0());
        assertEquals(-64, g.z0());
        assertEquals((4 + 4) * 6, g.lines().length);
    }
}
