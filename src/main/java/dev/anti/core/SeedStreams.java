package dev.anti.core;

import java.nio.charset.StandardCharsets;
import java.util.SplittableRandom;

/**
 * Независимые потоки случайных чисел, выведенные из одного seed.
 * Каждый вызов stream() возвращает НОВЫЙ генератор с детерминированным началом,
 * поэтому порядок обращения к подсистемам не влияет на результат.
 */
public final class SeedStreams {
    private final int seed;

    public SeedStreams(int seed) {
        this.seed = seed & SeedCode.MASK;
    }

    public int seed() {
        return seed;
    }

    public SplittableRandom stream(StreamId id) {
        return new SplittableRandom(mix(seed, id.name()));
    }

    /** Дом №index в ряду. Нулевой дом использует исходный seed без изменений. */
    public SeedStreams forHouse(int index) {
        if (index == 0) {
            return this;
        }
        return new SeedStreams((int) (mix(seed, "ROW#" + index) & SeedCode.MASK));
    }

    private static long mix(long base, String name) {
        long h = 0xcbf29ce484222325L; // FNV-1a 64
        for (byte b : name.getBytes(StandardCharsets.UTF_8)) {
            h ^= (b & 0xffL);
            h *= 0x100000001b3L;
        }
        h ^= base * 0x9E3779B97F4A7C15L;
        long z = h + 0x9E3779B97F4A7C15L; // финализатор splitmix64
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }
}
