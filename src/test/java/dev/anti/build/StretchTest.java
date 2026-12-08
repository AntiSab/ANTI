package dev.anti.build;

import dev.anti.core.Pos;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Вытягивание и сжатие дома на вымышленном мире: буквы — блоки постройки, «.» — воздух, «g» — земля. */
class StretchTest {
    private static final class Fake implements Stretch.World<Character> {
        final Map<Pos, Character> cells = new HashMap<>();

        Fake row(int x0, int y, String s) {
            for (int i = 0; i < s.length(); i++) {
                cells.put(new Pos(x0 + i, y, 0), s.charAt(i));
            }
            return this;
        }

        @Override
        public Character get(int x, int y, int z) {
            return cells.getOrDefault(new Pos(x, y, z), '.');
        }

        @Override
        public boolean building(Character c) {
            return c != '.' && c != 'g';
        }

        @Override
        public boolean free(Character c) {
            return !building(c);
        }

        @Override
        public Character air() {
            return '.';
        }

        String row(int x0, int x1, int y, Map<Pos, Character> changes) {
            StringBuilder sb = new StringBuilder();
            for (int x = x0; x <= x1; x++) {
                Pos p = new Pos(x, y, 0);
                sb.append(changes.getOrDefault(p, get(x, y, 0)));
            }
            return sb.toString();
        }
    }

    @Test
    void growRepeatsThePartAndPushesTheTail() {
        Fake w = new Fake().row(0, 0, "ABCDEF");
        var r = Stretch.apply(w, new Pos(2, 0, 0), new Pos(3, 0, 0), Stretch.Dir.EAST, true, null);
        assertTrue(r.ok(), r.error());
        assertEquals("ABCDCDEF..", w.row(0, 9, 0, r.changes()));
        assertEquals(2, r.shift());
    }

    @Test
    void shrinkCutsThePartAndPullsTheTail() {
        Fake w = new Fake().row(0, 0, "ABCDEF");
        var r = Stretch.apply(w, new Pos(2, 0, 0), new Pos(3, 0, 0), Stretch.Dir.EAST, false, null);
        assertTrue(r.ok(), r.error());
        assertEquals("ABEF....", w.row(0, 7, 0, r.changes()));
        assertEquals(-2, r.shift());
        assertEquals(2, r.cutFrom());
        assertEquals(3, r.cutTo());
    }

    @Test
    void westwardGrowthMovesTheWestTail() {
        Fake w = new Fake().row(0, 0, "ABCDEF");
        var r = Stretch.apply(w, new Pos(2, 0, 0), new Pos(3, 0, 0), Stretch.Dir.WEST, true, null);
        assertTrue(r.ok(), r.error());
        assertEquals("ABCDCDEF", w.row(-2, 5, 0, r.changes()));
    }

    @Test
    void wholeCrossSectionMovesTogether() {
        // двухэтажный «дом» с крышей: сечение — три ряда по высоте
        Fake w = new Fake().row(0, 0, "abcdef").row(0, 1, "ABCDEF").row(0, 2, "rrrrrr");
        var r = Stretch.apply(w, new Pos(1, 0, 0), new Pos(1, 2, 0), Stretch.Dir.EAST, true, null);
        assertTrue(r.ok(), r.error());
        assertEquals("abbcdef", w.row(0, 6, 0, r.changes()));
        assertEquals("ABBCDEF", w.row(0, 6, 1, r.changes()));
        assertEquals("rrrrrrr", w.row(0, 6, 2, r.changes()));
    }

    @Test
    void groundUnderTheTailIsMovableButBuildingsAreNot() {
        Fake w = new Fake().row(0, 0, "ABCDgg");
        assertTrue(Stretch.apply(w, new Pos(1, 0, 0), new Pos(1, 0, 0), Stretch.Dir.EAST, true, null).ok());
        Fake blocked = new Fake().row(0, 0, "ABCD.X");
        var r = Stretch.apply(blocked, new Pos(1, 0, 0), new Pos(2, 0, 0), Stretch.Dir.EAST, true, null);
        assertFalse(r.ok());
        assertTrue(r.error().contains("занято"));
    }

    @Test
    void givenEndStopsAtTheHouseAndShrinkDoesNotPullTheNeighbour() {
        // соседний дом XY стоит вплотную: конец нашего дома задан выделением
        Fake w = new Fake().row(0, 0, "ABCDEFXY");
        var r = Stretch.apply(w, new Pos(2, 0, 0), new Pos(3, 0, 0), Stretch.Dir.EAST, false, 5);
        assertTrue(r.ok(), r.error());
        assertEquals("ABEF..XY", w.row(0, 7, 0, r.changes()));
    }

    @Test
    void directionLettersParse() {
        assertEquals(Stretch.Dir.UP, Stretch.Dir.parse("u").orElseThrow());
        assertEquals(Stretch.Dir.NORTH, Stretch.Dir.parse("north").orElseThrow());
        assertTrue(Stretch.Dir.parse("x").isEmpty());
    }
}
