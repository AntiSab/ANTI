package dev.anti.core;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.*;

class SeedTest {
    @Test
    void codeRoundTrip() {
        assertEquals("35AFCE", SeedCode.format(0x35AFCE));
        assertEquals("000001", SeedCode.format(1));
        assertEquals(Optional.of(0x35AFCE), SeedCode.parse("35afce"));
        assertEquals(Optional.of(0x35AFCE), SeedCode.parse("#35AFCE"));
        assertEquals(Optional.of(0xAB), SeedCode.parse(" ab "));
    }

    @Test
    void invalidCodesAreRejected() {
        assertTrue(SeedCode.parse(null).isEmpty());
        assertTrue(SeedCode.parse("").isEmpty());
        assertTrue(SeedCode.parse("1234567").isEmpty());
        assertTrue(SeedCode.parse("XYZ").isEmpty());
        assertTrue(SeedCode.parse("-1").isEmpty());
    }

    private static long[] take(SplittableRandom r) {
        long[] a = new long[8];
        for (int i = 0; i < a.length; i++) {
            a[i] = r.nextLong();
        }
        return a;
    }

    @Test
    void sameSeedSameStreamIsReproducible() {
        long[] a = take(new SeedStreams(0x35AFCE).stream(StreamId.FACADE));
        long[] b = take(new SeedStreams(0x35AFCE).stream(StreamId.FACADE));
        assertArrayEquals(a, b);
    }

    @Test
    void streamsAreIndependentOfAccessOrder() {
        SeedStreams s = new SeedStreams(0x123456);
        long[] layoutFirst = take(s.stream(StreamId.LAYOUT));
        take(s.stream(StreamId.DECOR)); // обращение к другому потоку не должно ничего менять
        long[] layoutAgain = take(s.stream(StreamId.LAYOUT));
        assertArrayEquals(layoutFirst, layoutAgain);
    }

    @Test
    void differentStreamsAndSeedsDiffer() {
        SeedStreams s = new SeedStreams(0x123456);
        Set<Long> firsts = new HashSet<>();
        for (StreamId id : StreamId.values()) {
            firsts.add(s.stream(id).nextLong());
        }
        assertEquals(StreamId.values().length, firsts.size());
        assertNotEquals(s.stream(StreamId.LAYOUT).nextLong(),
                new SeedStreams(0x123457).stream(StreamId.LAYOUT).nextLong());
    }

    @Test
    void rowHousesGetDistinctSeedsAndHouseZeroKeepsOriginal() {
        SeedStreams s = new SeedStreams(0x35AFCE);
        assertEquals(0x35AFCE, s.forHouse(0).seed());
        Set<Integer> seeds = new HashSet<>();
        for (int i = 0; i < 5; i++) {
            int seed = s.forHouse(i).seed();
            assertTrue(seed >= 0 && seed <= SeedCode.MASK);
            seeds.add(seed);
        }
        assertEquals(5, seeds.size());
    }
}
