package dev.anti.core;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class RotationTest {
    private static final int W = 5;
    private static final int D = 3;
    private static final Pos ORIGIN = new Pos(100, 64, -40);

    @Test
    void dimensionsSwapOnQuarterTurns() {
        assertEquals(5, Rotation.R0.rotatedWidth(W, D));
        assertEquals(3, Rotation.R90.rotatedWidth(W, D));
        assertEquals(5, Rotation.R180.rotatedWidth(W, D));
        assertEquals(3, Rotation.R270.rotatedWidth(W, D));
        assertEquals(5, Rotation.R90.rotatedDepth(W, D));
        assertEquals(3, Rotation.R180.rotatedDepth(W, D));
    }

    @Test
    void everyRotationIsABijectionInsideRotatedBounds() {
        for (Rotation r : Rotation.values()) {
            Set<Pos> seen = new HashSet<>();
            int rw = r.rotatedWidth(W, D);
            int rd = r.rotatedDepth(W, D);
            for (int x = 0; x < W; x++) {
                for (int z = 0; z < D; z++) {
                    Pos p = r.toWorld(ORIGIN, new Pos(x, 7, z), W, D);
                    assertTrue(p.x() >= ORIGIN.x() && p.x() < ORIGIN.x() + rw, r + " x вне границ: " + p);
                    assertTrue(p.z() >= ORIGIN.z() && p.z() < ORIGIN.z() + rd, r + " z вне границ: " + p);
                    assertEquals(ORIGIN.y() + 7, p.y());
                    assertTrue(seen.add(p), r + " дубликат: " + p);
                }
            }
            assertEquals(W * D, seen.size());
        }
    }

    @Test
    void knownCornerMappings() {
        // локальный (0,0) при ширине 5, глубине 3
        assertEquals(new Pos(100, 64, -40), Rotation.R0.toWorld(ORIGIN, new Pos(0, 0, 0), W, D));
        assertEquals(new Pos(102, 64, -40), Rotation.R90.toWorld(ORIGIN, new Pos(0, 0, 0), W, D));
        assertEquals(new Pos(104, 64, -38), Rotation.R180.toWorld(ORIGIN, new Pos(0, 0, 0), W, D));
        assertEquals(new Pos(100, 64, -36), Rotation.R270.toWorld(ORIGIN, new Pos(0, 0, 0), W, D));
    }

    @Test
    void fourQuarterTurnsOfAVectorIsIdentity() {
        int[] v = {3, -2};
        for (int i = 0; i < 4; i++) {
            v = Rotation.R90.rotateVector(v[0], v[1]);
        }
        assertEquals(3, v[0]);
        assertEquals(-2, v[1]);
    }

    @Test
    void facingRotationMatchesVectorRotation() {
        for (Rotation r : Rotation.values()) {
            for (Facing f : Facing.values()) {
                int[] v = r.rotateVector(f.dx, f.dz);
                Facing rotated = f.rotate(r);
                assertEquals(v[0], rotated.dx, f + " " + r);
                assertEquals(v[1], rotated.dz, f + " " + r);
            }
        }
        assertEquals(Facing.EAST, Facing.NORTH.rotate(Rotation.R90));
        assertEquals(Facing.SOUTH, Facing.NORTH.opposite());
    }

    @Test
    void fromDegreesNormalizes() {
        assertEquals(Rotation.R0, Rotation.fromDegrees(0));
        assertEquals(Rotation.R90, Rotation.fromDegrees(450));
        assertEquals(Rotation.R270, Rotation.fromDegrees(-90));
        assertEquals(180, Rotation.R180.degrees());
    }
}
