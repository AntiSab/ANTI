package dev.anti.architecture;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class StairwellFarWallTest {
    @Test
    void stairsTouchWallOppositeDoorWhicheverSideTheDoorIsOn() {
        int w = 16, d = 12;
        for (int doorZ : new int[] {0, d - 1}) {
            Stairwell.Spot s = Stairwell.find((x, z) -> x >= 0 && x < w && z >= 0 && z < d, w, d, 4, 8, doorZ, true);
            assertNotNull(s);
            int far = s.cells().stream().mapToInt(c -> doorZ == 0 ? c.z() : d - 1 - c.z()).max().orElse(-1);
            int nearest = s.cells().stream().mapToInt(c -> doorZ == 0 ? d - 1 - c.z() : c.z()).min().orElse(99);
            assertTrue(nearest <= 1, "лестница вплотную к стене напротив двери, дверь z=" + doorZ + " far=" + far);
        }
    }
}
