package dev.anti.core;

import java.util.Optional;
import java.util.random.RandomGenerator;

/** Seed здания: 24 бита, отображается как 6 hex-цифр (например 35AFCE). */
public final class SeedCode {
    public static final int MASK = 0xFFFFFF;

    private SeedCode() {}

    public static String format(int seed) {
        return String.format("%06X", seed & MASK);
    }

    /** Принимает 1–6 hex-цифр, регистр не важен, допустим ведущий '#'. Иначе пусто. */
    public static Optional<Integer> parse(String text) {
        if (text == null) {
            return Optional.empty();
        }
        String s = text.trim();
        if (s.startsWith("#")) {
            s = s.substring(1);
        }
        if (s.isEmpty() || s.length() > 6) {
            return Optional.empty();
        }
        int value = 0;
        for (int i = 0; i < s.length(); i++) {
            int digit = Character.digit(s.charAt(i), 16);
            if (digit < 0) {
                return Optional.empty();
            }
            value = (value << 4) | digit;
        }
        return Optional.of(value);
    }

    public static int random(RandomGenerator rng) {
        return rng.nextInt() & MASK;
    }
}
