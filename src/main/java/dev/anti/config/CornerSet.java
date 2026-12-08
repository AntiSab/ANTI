package dev.anti.config;

/**
 * Какие углы здания скругляются или срезаются: один конкретный, два, три или все четыре. Углы названы по сторонам плана:
 * вход на юге, задняя сторона на севере (СЗ — северо-западный и т. д.).
 */
public enum CornerSet {
    ALL(15),
    NW(1), NE(2), SE(4), SW(8),
    NW_NE(3), SE_SW(12), NW_SW(9), NE_SE(6), NW_SE(5), NE_SW(10),
    NO_NW(14), NO_NE(13), NO_SE(11), NO_SW(7);

    private final int mask;

    CornerSet(int mask) {
        this.mask = mask;
    }

    /** Маска углов: 1 — СЗ, 2 — СВ, 4 — ЮВ, 8 — ЮЗ. */
    public int mask() {
        return mask;
    }

    public static CornerSet of(int mask) {
        for (CornerSet c : values()) {
            if (c.mask == (mask & 15)) {
                return c;
            }
        }
        return ALL;
    }
}
