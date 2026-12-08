package dev.anti.architecture;

import dev.anti.config.BuildingStyle;
import dev.anti.core.Role;

/**
 * Росписи торцевых стен панельных домов: 125 детерминированных шаблонов на портретном полотне WIDTH x HEIGHT
 * (5 мотивов по 25 вариаций: крипер, зомби, скелет, солнце, горы с лесом). Строка 0 — верх стены.
 * Рисунок задаётся ролями, поэтому цвета берутся из палитры.
 */
final class MuralArt {
    private MuralArt() {}

    static final int WIDTH = 16;
    static final int HEIGHT = 24;
    static final int TEMPLATES = 125;
    /** Шаблоны-цифры 1–9 (по 4 расцветки) для торцов хрущёвок: цифра на всю стену. */
    static final int DIGIT_TEMPLATES = 36;
    static final int WITH_DIGITS = TEMPLATES + DIGIT_TEMPLATES;
    /** Сюжеты MuralScenes (животные, города, фэнтези, история, абстракции, космос, портреты, обманки) идут после цифр. */
    static final int SCENE_BASE = WITH_DIGITS;
    static final int SCENES = MuralScenes.COUNT;
    /** Сколько шаблонов выбирается в режиме «роспись»: 125 прежних и 100 сюжетов. */
    static final int MURALS = TEMPLATES + SCENES;

    /** Номер шаблона для k-й росписи из MURALS: сначала прежние, затем сюжеты. */
    static int muralTemplate(int k) {
        int i = Math.floorMod(k, MURALS);
        return i < TEMPLATES ? i : SCENE_BASE + (i - TEMPLATES);
    }

    /** Шаблон — цифра (не картина). */
    static boolean isDigit(int template) {
        return template >= TEMPLATES && template < WITH_DIGITS;
    }
    private static final int PER_FAMILY = 25;

    private static final String[][] DIGITS = {
            {"00100", "01100", "00100", "00100", "00100", "00100", "01110"},
            {"01110", "10001", "00001", "00010", "00100", "01000", "11111"},
            {"11110", "00001", "00001", "01110", "00001", "00001", "11110"},
            {"00010", "00110", "01010", "10010", "11111", "00010", "00010"},
            {"11111", "10000", "11110", "00001", "00001", "10001", "01110"},
            {"00110", "01000", "10000", "11110", "10001", "10001", "01110"},
            {"11111", "00001", "00010", "00100", "01000", "01000", "01000"},
            {"01110", "10001", "10001", "01110", "10001", "10001", "01110"},
            {"01110", "10001", "10001", "01111", "00001", "00010", "01100"}};
    private static final Role[] DIGIT_COLORS = {Role.MURAL_DARK, Role.MURAL_SUN, Role.MURAL_RAY, Role.MURAL_BLUE};

    /** Цифра 1–9 крупным шрифтом 5x7, растянутым на всё полотно; цвет — по варианту. */
    private static Role digit(int index, int x, int y, Role background) {
        String[] glyph = DIGITS[(index / 4) % 9];
        Role color = DIGIT_COLORS[index % 4];
        int gx = x - 1, gy = y - 2;
        if (gx < 0 || gx >= 14 || gy < 0 || gy >= 19) return background;
        int col = gx * 5 / 14, row = gy * 7 / 19;
        return glyph[row].charAt(col) == '1' ? color : background;
    }

    static Role pixel(int template, int x, int y, BuildingStyle style) {
        if (template >= SCENE_BASE) {
            return MuralScenes.pixel(template - SCENE_BASE, x, y);
        }
        if (template >= TEMPLATES) {
            if (y >= HEIGHT - 3) return Role.FACADE_SECONDARY;
            return digit(template - TEMPLATES, x, y, background(style, x, y, 0));
        }
        int family = Math.floorMod(template, TEMPLATES) / PER_FAMILY;
        int variant = template % PER_FAMILY;
        Role sky = background(style, x, y, variant);
        if (y >= HEIGHT - 3) return Role.FACADE_SECONDARY; // цоколь под росписью
        return switch (family) {
            case 0 -> creeper(x, y, variant, sky);
            case 1 -> zombie(x, y, variant, sky);
            case 2 -> sun(x, y, variant, sky);
            case 3 -> mountains(x, y, variant, sky);
            default -> skeleton(x, y, variant, sky);
        };
    }

    private static Role background(BuildingStyle style, int x, int y, int variant) {
        return switch (style) {
            case EUROPEAN_MODERN -> Role.FACADE_SECONDARY;
            case ASIAN_HOUSES -> (x + y + variant) % 7 == 0 ? Role.ROOF_TRIM : Role.FACADE_PRIMARY;
            case STALINKA, TENEMENT, HAUSSMANN, SOCIALIST_CLASSICISM -> y == 1 || y == HEIGHT - 2 ? Role.FACADE_SECONDARY : Role.FACADE_PRIMARY;
            case AMERICAN, TOWNHOUSES, EUROPEAN_PANEL, KHRUSHCHEV, BRUTALIST, FACHWERK,
                    BRICK_FACTORY, SHOP_STREET -> Role.FACADE_PRIMARY;
            default -> Role.FACADE_PRIMARY;
        };
    }

    /** Земля внизу полотна: тёмная полоса с травой, высота зависит от вариации. */
    private static Role ground(int x, int y, int variant, Role sky) {
        int top = HEIGHT - 2 - variant % 2;
        if (y >= top + 1) return Role.MURAL_DARK;
        if (y == top) return (x + variant) % 3 == 0 ? Role.MURAL_DARK : Role.MURAL_ZOMBIE;
        return sky;
    }

    /** Мелкая «пиксельная» текстура кожи: детерминированный шум без случайности. */
    private static boolean speckle(int x, int y, int variant) {
        int h = (x * 73 + y * 151 + variant * 31) & 15;
        return h < 4;
    }

    private static Role creeper(int x, int y, int variant, Role sky) {
        int size = 10 + (variant % 5 == 4 ? 2 : 0);
        int left = (WIDTH - size) / 2 + (variant % 5 == 1 ? -1 : variant % 5 == 2 ? 1 : 0);
        int top = 2 + (variant % 5 == 3 ? 1 : 0);
        int scene = variant / 5;

        Role base = scene == 0 || scene == 4 ? sky : ground(x, y, variant, sky);
        if (scene == 2 && isSunCorner(x, y)) base = Role.MURAL_SUN;

        int u = (x - left) * 8 / size, v = (y - top) * 8 / size;
        boolean inHead = x >= left && x < left + size && y >= top && y < top + size;
        if (inHead) {
            boolean eyes = v >= 2 && v <= 3 && ((u >= 1 && u <= 2) || (u >= 5 && u <= 6));
            boolean mouth = (v == 4 && u >= 3 && u <= 4) || (v == 5 && u >= 2 && u <= 5)
                    || (v >= 6 && (u == 2 || u == 5));
            if (eyes || mouth) return Role.MURAL_DARK;
            return speckle(x, y, variant) ? Role.MURAL_ZOMBIE : Role.MURAL_CREEPER;
        }

        // Тело и ноги крипера.
        int bodyTop = top + size, bodyLeft = left + size / 2 - 3;
        boolean body = y >= bodyTop && y < bodyTop + 6 && x >= bodyLeft && x < bodyLeft + 6;
        boolean legs = y >= bodyTop + 6 && y < bodyTop + 9 && ((x >= bodyLeft - 1 && x <= bodyLeft + 1)
                || (x >= bodyLeft + 4 && x <= bodyLeft + 6));
        if (body || legs) return speckle(x, y, variant + 3) ? Role.MURAL_ZOMBIE : Role.MURAL_CREEPER;

        // Контур вокруг головы.
        if (scene == 4 && x >= left - 1 && x <= left + size && y >= top - 1 && y <= top + size) return Role.MURAL_DARK;
        return base;
    }

    private static boolean isSunCorner(int x, int y) {
        int dx = x - 13, dy = y - 2;
        return dx * dx + dy * dy <= 5;
    }

    private static Role zombie(int x, int y, int variant, Role sky) {
        int size = 10;
        int left = (WIDTH - size) / 2 + (variant % 5 - 2) / 2;
        int top = 2 + (variant % 5 == 3 ? 1 : 0);
        int scene = variant / 5;

        Role base = scene == 0 || scene == 4 ? sky : ground(x, y, variant, sky);
        if (scene == 2 && isSunCorner(x, y)) base = Role.MURAL_SUN;

        int u = (x - left) * 8 / size, v = (y - top) * 8 / size;
        boolean inHead = x >= left && x < left + size && y >= top && y < top + size;
        if (inHead) {
            boolean brow = v == 2 && ((u >= 1 && u <= 2) || (u >= 5 && u <= 6));
            boolean eyes = v == 3 && ((u >= 1 && u <= 2) || (u >= 5 && u <= 6));
            boolean nose = v >= 4 && v <= 5 && u >= 3 && u <= 4 && (v == 4 || speckle(x, y, variant));
            boolean mouth = v == 6 && u >= 2 && u <= 5;
            if (brow || eyes || mouth) return Role.MURAL_DARK;
            if (nose) return Role.MURAL_ZOMBIE;
            boolean hair = v == 0;
            if (hair) return Role.MURAL_DARK;
            return speckle(x, y, variant) ? Role.MURAL_CREEPER : Role.MURAL_ZOMBIE;
        }

        int chest = top + size;
        // Руки вытянуты вперёд, как у зомби.
        boolean armL = y >= chest && y < chest + 2 && x >= 0 && x < left + 2;
        boolean armR = y >= chest && y < chest + 2 && x > left + size - 3 && x < WIDTH;
        if (armL || armR) return Role.MURAL_ZOMBIE;
        // Рубашка и воротник.
        boolean shirt = y >= chest + 2 && x >= left + 1 && x < left + size - 1;
        if (shirt) return y == chest + 2 || x == left + size / 2 ? Role.MURAL_DARK : Role.FACADE_SECONDARY;
        if (y >= chest && y < chest + 2 && x >= left + 2 && x <= left + size - 3) return Role.MURAL_DARK;

        if (scene == 4 && x >= left - 1 && x <= left + size && y >= top - 1 && y <= top + size) return Role.MURAL_DARK;
        return base;
    }

    /** Голова скелета: светлый череп, глазницы, нос и ряд зубов; сцены те же, что у зомби. */
    private static Role skeleton(int x, int y, int variant, Role sky) {
        int size = 10;
        int left = (WIDTH - size) / 2 + (variant % 5 - 2) / 2;
        int top = 2 + (variant % 5 == 3 ? 1 : 0);
        int scene = variant / 5;

        Role base = scene == 0 || scene == 4 ? sky : ground(x, y, variant, sky);
        if (scene == 2 && isSunCorner(x, y)) base = Role.MURAL_SUN;

        int u = (x - left) * 8 / size, v = (y - top) * 8 / size;
        boolean inHead = x >= left && x < left + size && y >= top && y < top + size;
        if (inHead) {
            boolean eyes = v >= 2 && v <= 3 && ((u >= 1 && u <= 2) || (u >= 5 && u <= 6));
            boolean nose = v == 4 && u >= 3 && u <= 4;
            boolean mouth = v == 6 && u >= 1 && u <= 6 || v == 7 && u >= 1 && u <= 6 && u % 2 == 1;
            if (eyes || nose || mouth) return Role.MURAL_DARK;
            return speckle(x, y, variant) ? Role.STRUCTURE : Role.FACADE_SECONDARY;
        }

        // Шея, рёбра и плечи.
        int chest = top + size;
        boolean neck = y == chest && x >= left + 3 && x <= left + size - 4;
        boolean ribs = y > chest && y < chest + 7 && x >= left + 2 && x <= left + size - 3 && (y - chest) % 2 == 0;
        boolean spine = y > chest && y < chest + 7 && x == left + size / 2;
        if (neck || ribs || spine) return speckle(x, y, variant + 5) ? Role.STRUCTURE : Role.FACADE_SECONDARY;

        if (scene == 4 && x >= left - 1 && x <= left + size && y >= top - 1 && y <= top + size) return Role.MURAL_DARK;
        return base;
    }

    private static Role sun(int x, int y, int variant, Role sky) {
        int radius = 3 + variant % 3;
        int cx = 8 + (variant % 3 - 1);
        int cy = 9 + (variant % 4 - 1);
        int scene = variant / 5;
        int rays = scene % 2 == 0 ? 8 : 12;

        // Холмы на горизонте.
        int horizon = HEIGHT - 3 - scene % 3;
        int hill = horizon + (int) Math.round(1.5 * Math.sin((x + variant) * 0.9));
        if (y >= hill) return y == hill ? Role.MURAL_ZOMBIE : Role.MURAL_DARK;

        double dx = x - cx, dy = y - cy;
        double dist = Math.sqrt(dx * dx + dy * dy);
        if (dist <= radius) return dist > radius - 1 && scene >= 3 ? Role.MURAL_RAY : Role.MURAL_SUN;
        if (dist <= radius + 5) {
            double angle = Math.atan2(dy, dx) + Math.PI;
            int sector = (int) Math.floor(angle / (2 * Math.PI) * rays * 2);
            if (sector % 2 == 0 && dist >= radius + 2) return Role.MURAL_RAY;
        }
        return sky;
    }

    private static Role mountains(int x, int y, int variant, Role sky) {
        int scene = variant / 5;
        int shift = variant % 5;

        // Землю и озеро рисуем первыми: они перекрывают подножия гор.
        int groundTop = HEIGHT - 3 - (scene >= 3 ? 1 : 0);
        if (y >= groundTop) {
            if (scene >= 3) return (x + y + variant) % 4 == 0 ? Role.MURAL_SUN : Role.MURAL_DARK;
            return y == groundTop && (x + variant) % 2 == 0 ? Role.MURAL_ZOMBIE : Role.MURAL_DARK;
        }

        // Ближний лес.
        int treeBase = groundTop - 1;
        int local = Math.floorMod(x + variant, 4);
        int treeTop = treeBase - 4 - (x + variant) % 2;
        boolean tree = local != 3 && y >= treeTop && Math.abs(local - 1) <= (y - treeTop) / 2;
        if (tree) return Role.MURAL_ZOMBIE;

        // Ближняя гряда: тёмная, крупные пики со светлой гранью.
        int nearTop = ridge(x, 12, 5, 16, shift + scene);
        if (y >= nearTop) return y <= nearTop + 1 ? Role.STRUCTURE : Role.MURAL_DARK;

        // Дальняя гряда: серая со снежными шапками.
        int farTop = ridge(x, 14, 8, 14, shift * 2 + 1);
        if (y >= farTop) return y <= farTop + 2 && farTop < 9 ? Role.STRUCTURE : Role.FACADE_SECONDARY;

        // Солнце или луна в небе.
        if (scene % 2 == 0) {
            int sx = 3 + shift * 2, sy = 3 + scene / 2;
            int dx = x - sx, dy = y - sy;
            if (dx * dx + dy * dy <= 5) return Role.MURAL_SUN;
            if (dx * dx + dy * dy <= 9) return Role.MURAL_RAY;
        }
        return sky;
    }

    /** Верхняя граница гряды: пилообразный профиль с пиками; чем ниже значение, тем выше вершина. */
    private static int ridge(int x, int period, int amplitude, int baseline, int phase) {
        int t = Math.floorMod(x * 2 + phase * 3, period) ;
        int tri = Math.abs(t - period / 2);
        return baseline - amplitude + tri * amplitude / Math.max(1, period / 2) - 0;
    }
}
