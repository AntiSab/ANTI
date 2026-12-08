package dev.anti.transport;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Башенный кран разной высоты и вылета, собранный так же, как целый кран игрока c00 («Строительные краны»): секции
 * («Составные части крана», k00–k03) нарисованы из его же блоков — k00 его основание, k02 ярус мачты, k01 оголовок, k03 звено
 * стрелы. Поэтому кран собирается в системе c00 (ось мачты x = 22, z = 4; секции сдвигаются на {@link #DX} по x):
 * <ul>
 * <li>основание k00 и ярусы мачты k02 — «уровень» крана: чем он выше, тем больше ярусов;</li>
 * <li>на мачте — верх c00 целиком: поворотная платформа, кабина, контрконсоль с противовесом и её растяжки, оголовок k01 сквозь
 * стрелу и его вершина;</li>
 * <li>стрела — первые {@link #segments(int)} звеньев c00 (это звенья k03 через {@value #SEGMENT} блоков со стыками и канатом
 * тележки) и его же наконечник;</li>
 * <li>растяжки стрелы от вершины оголовка и крюк на тележке перерисовываются под длину стрелы и высоту мачты.</li>
 * </ul>
 * Свою стрелу, противовес и кабину кран из секций раньше достраивал сам, и выходило криво (противовес на мачте, оголовок висел
 * над стрелой, стрела — повтор куска одного звена); теперь всё, чего нет в секциях, берётся с крана игрока.
 *
 * <p>Собранные краны лежат в библиотеке под номерами g1…g{@link #MAX_LEVEL}. Стрела смотрит на +x, контрконсоль — на −x.</p>
 */
public final class CraneAssembly {
    /** Ярусов у самого высокого крана: основание — первый, каждый следующий добавляет секцию мачты. */
    public static final int MAX_LEVEL = 7;

    private static final String BASE = "k00";
    private static final String MAST = "k02";
    private static final String JIB = "k03";
    private static final String WHOLE = "c00";

    /** Сдвиг секций по x в систему крана c00: ось мачты секций x = 4, у c00 — 22. */
    public static final int DX = 18;
    /** Сторона основания на земле: квадрат 9×9 от x = {@link #DX}, z = 0. */
    public static final int BASE_SIZE = 9;
    /** Ось мачты по x в системе c00. */
    private static final int AXIS = 22;
    /** Слой c00, с которого начинается верх (ниже — мачта, она у крана из секций своя). */
    private static final int HEAD_FROM = 70;
    /** Низ и верх стрелы c00. */
    private static final int JIB_LOW = 76, JIB_TOP = 79;
    /** Первая колонна стрелы и шаг её звеньев. */
    private static final int JIB_FROM = 23, SEGMENT = 18;
    /** Звеньев у стрелы c00 и её последняя колонна. */
    private static final int WHOLE_SEGMENTS = 4, WHOLE_END = JIB_FROM + SEGMENT * WHOLE_SEGMENTS;
    /** Хвост стрелы — последние колонны с наконечником: он переезжает на конец более короткой стрелы. */
    private static final int TAIL = 8;
    /** Тележка крюка c00: середина по x, ряд тележки и ряд блока крюка, низ крюка. */
    private static final int TROLLEY = 73, TROLLEY_Y = 75, HOOK_BLOCK_Y = 59, HOOK_HOPPER_Y = 58, HOOK_BOTTOM_Y = 37;
    /** Цепи крюка c00: две подвески от тележки до блока и одна от блока до нижней обоймы. */
    private static final int UPPER_CHAIN = 15, LOWER_CHAIN = 18;
    /** Вершина оголовка, откуда идут растяжки стрелы. */
    private static final int TIE_FROM_X = 23, TIE_FROM_Y = 93;
    /** Ближняя растяжка c00 приходит к стреле на 32 блока от начала из 72 (если звеньев хотя бы три), там пара блоков-точил. */
    private static final double NEAR_TIE = 32.0 / 72;
    private static final int NEAR_ANCHOR = JIB_FROM + 32;
    /** Тележка c00 стоит на 50 блоках из 72 длины стрелы. */
    private static final double TROLLEY_AT = 50.0 / 72;

    private static final String TIE = "minecraft:gray_stained_glass_pane";

    private CraneAssembly() {}

    /** Номер собранного крана уровня level (1…{@link #MAX_LEVEL}). */
    public static String id(int level) {
        return "g" + level;
    }

    /** Звеньев стрелы у крана уровня level: от одного у самого низкого до четырёх, как у c00. */
    public static int segments(int level) {
        return Math.min(WHOLE_SEGMENTS, 1 + level / 2);
    }

    /** Все собранные краны для меню, если в библиотеке есть основание, ярус мачты, звено стрелы и целый кран c00; иначе пусто. */
    static Map<String, VehicleModel> build(Map<String, VehicleModel> library) {
        Map<String, VehicleModel> out = new LinkedHashMap<>();
        VehicleModel base = library.get(BASE), mast = library.get(MAST), jib = library.get(JIB), whole = library.get(WHOLE);
        if (base == null || mast == null || jib == null || whole == null) {
            return out;
        }
        for (int level = 1; level <= MAX_LEVEL; level++) {
            out.put(id(level), assemble(level, segments(level), base, mast, jib, whole));
        }
        return out;
    }

    /** Самый высокий кран, какой собирается для стройки: мачта в 18 + 7·{@value} блоков. */
    public static final int TALLEST_LEVEL = 18;

    private static final Map<Long, VehicleModel> CACHE = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * Кран уровня level (1…{@link #TALLEST_LEVEL}) со стрелой из segments звеньев (1…4): высота и вылет порознь — стройке нужен
     * кран выше домов, но со стрелой по участку. Пусто, если секций в библиотеке нет.
     */
    public static java.util.Optional<VehicleModel> model(int level, int segments) {
        int l = Math.max(1, Math.min(TALLEST_LEVEL, level));
        int s = Math.max(1, Math.min(WHOLE_SEGMENTS, segments));
        VehicleModel cached = CACHE.get((long) l * 16 + s);
        if (cached != null) {
            return java.util.Optional.of(cached);
        }
        var base = VehicleLibrary.get(BASE);
        var mast = VehicleLibrary.get(MAST);
        var jib = VehicleLibrary.get(JIB);
        var whole = VehicleLibrary.get(WHOLE);
        if (base.isEmpty() || mast.isEmpty() || jib.isEmpty() || whole.isEmpty()) {
            return java.util.Optional.empty();
        }
        VehicleModel m = assemble(l, s, base.get(), mast.get(), jib.get(), whole.get());
        CACHE.put((long) l * 16 + s, m);
        return java.util.Optional.of(m);
    }

    /** Высота низа стрелы над землёй у крана уровня level: всё, что ниже, стрела проходит поверху. */
    public static int jibHeight(int level) {
        return mastHeight(level) + JIB_LOW - HEAD_FROM;
    }

    /** Наименьший уровень, у которого низ стрелы не ниже height блоков над землёй (но не выше {@link #TALLEST_LEVEL}). */
    public static int levelAbove(int height) {
        for (int level = 1; level <= TALLEST_LEVEL; level++) {
            if (jibHeight(level) >= height) {
                return level;
            }
        }
        return TALLEST_LEVEL;
    }

    /** Звеньев стрелы у самого длинного крана (как у c00). */
    public static int maxSegments() {
        return WHOLE_SEGMENTS;
    }

    /** Высота мачты уровня level: от земли до первого слоя верха. */
    public static int mastHeight(int level) {
        VehicleModel base = VehicleLibrary.get(BASE).orElseThrow(), mast = VehicleLibrary.get(MAST).orElseThrow();
        return base.height() + (level - 1) * mast.height();
    }

    private static VehicleModel assemble(int level, int segmentCount, VehicleModel base, VehicleModel mast, VehicleModel jib, VehicleModel whole) {
        Map<Long, VehicleCell> cells = new LinkedHashMap<>();
        put(cells, base, 0);
        int top = base.height();
        posts(cells, top - 1);
        for (int k = 1; k < level; k++) {
            put(cells, mast, top);
            top += mast.height();
            posts(cells, top - 1);
        }
        rails(cells, top);
        int lift = top - HEAD_FROM; // слой c00 → слой крана
        int end = JIB_FROM + SEGMENT * segmentCount;
        Map<Long, VehicleCell> chain = jibChain(jib);
        Map<Long, VehicleCell> at = new LinkedHashMap<>();
        for (VehicleCell c : whole.cells()) {
            at.put(key(c.x(), c.y(), c.z()), c);
        }
        VehicleCell rope = at.get(key(TROLLEY, JIB_LOW + 1, 4));
        for (VehicleCell c : whole.cells()) {
            if (c.y() < HEAD_FROM || c.x() > AXIS + 1 && c.y() > JIB_TOP) {
                continue; // мачта c00 своя; правые растяжки и мелочь на них рисуются заново
            }
            int x = c.x();
            boolean onJib = x >= JIB_FROM && c.y() >= JIB_LOW && c.y() <= JIB_TOP;
            if (x >= JIB_FROM && c.y() < JIB_LOW && x > AXIS + 6) {
                continue; // тележка с крюком — ниже, на своём месте
            }
            if (onJib) {
                if (x > WHOLE_END - TAIL) {
                    x += end - WHOLE_END; // наконечник едет к концу короткой стрелы
                } else if (x > end - TAIL) {
                    continue; // звенья за концом стрелы
                }
            }
            String state = c.state();
            VehiclePart part = c.part();
            if (onJib && (state.startsWith(TIE) || trolleyPart(c) || nearAnchor(c))) {
                // растяжки и тележка c00 на стреле — на её месте обычное звено (а на канате — канат)
                VehicleCell plain = chain.get(key(c.x(), c.y() - JIB_LOW, c.z()));
                if (c.y() == JIB_LOW + 1 && c.z() == 4 && rope != null) {
                    plain = new VehicleCell(c.x(), c.y(), c.z(), rope.state(), rope.part());
                }
                if (plain == null) {
                    continue;
                }
                state = plain.state();
                part = plain.part();
            }
            cell(cells, x, c.y() + lift, c.z(), state, part);
        }
        hook(cells, at, lift, end);
        int tieY = TIE_FROM_Y + lift;
        tie(cells, TIE_FROM_X, tieY, end - 2, JIB_TOP - 1 + lift);
        if (segmentCount >= 3) {
            int near = JIB_FROM + (int) Math.round(NEAR_TIE * (end - JIB_FROM));
            tie(cells, TIE_FROM_X + 2, tieY - 1, near + 1, JIB_TOP + lift);
            for (VehicleCell c : at.values()) {
                if (nearAnchor(c)) {
                    cell(cells, near, c.y() + lift, c.z(), c.state(), c.part());
                }
            }
        }
        int height = 0;
        for (VehicleCell c : cells.values()) {
            height = Math.max(height, c.y() + 1);
        }
        return new VehicleModel(id(level), TransportKind.SPECIAL, VehicleClass.CRANE, end + 1, whole.width(), height,
                "Башенный кран из секций, " + level + " яр.", new ArrayList<>(cells.values()));
    }

    /** Звенья k03 подряд, как на стреле c00: обычные клетки стрелы по месту (x — в системе c00, y — от низа стрелы). */
    private static Map<Long, VehicleCell> jibChain(VehicleModel jib) {
        Map<Long, VehicleCell> out = new LinkedHashMap<>();
        for (int i = 0; i < WHOLE_SEGMENTS; i++) {
            for (VehicleCell c : jib.cells()) {
                out.put(key(c.x() + JIB_FROM + SEGMENT * i, c.y(), c.z()), c);
            }
        }
        return out;
    }

    /** Точила, на которые у c00 приходит ближняя растяжка. */
    private static boolean nearAnchor(VehicleCell c) {
        return c.x() == NEAR_ANCHOR && c.z() == 4 && (c.y() == JIB_LOW + 1 || c.y() == JIB_LOW + 2)
                && c.state().startsWith("minecraft:grindstone");
    }

    /** Части тележки на самой стреле c00: воронки по бокам, подвески и блоки над тележкой. */
    private static boolean trolleyPart(VehicleCell c) {
        int dx = c.x() - TROLLEY;
        return Math.abs(dx) <= 3 && (c.y() == JIB_LOW || c.y() == JIB_LOW + 1)
                && (c.state().startsWith("minecraft:hopper") || c.state().startsWith("minecraft:grindstone")
                || c.state().startsWith("minecraft:iron_chain") && c.y() == JIB_LOW);
    }

    /**
     * Тележка с крюком c00 на 50/72 длины стрелы; крюк опущен примерно до половины высоты тележки над землёй, цепи — в той же
     * пропорции, что у c00 (15 слоёв подвесок и 18 нижней цепи).
     */
    private static void hook(Map<Long, VehicleCell> cells, Map<Long, VehicleCell> at, int lift, int end) {
        int tx = JIB_FROM + (int) Math.round(TROLLEY_AT * (end - JIB_FROM));
        int shift = tx - TROLLEY;
        // тележка и её части на стреле
        for (VehicleCell c : at.values()) {
            boolean trolleyRow = c.y() == TROLLEY_Y && Math.abs(c.x() - TROLLEY) <= 3;
            if (trolleyRow || trolleyPart(c)) {
                cell(cells, c.x() + shift, c.y() + lift, c.z(), c.state(), c.part());
            }
        }
        int y = TROLLEY_Y + lift;
        int depth = Math.max(7, (y + 1) / 2); // от тележки до низа крюка
        int chains = depth - 5;
        int upper = Math.max(1, (int) Math.round(chains * UPPER_CHAIN / (double) (UPPER_CHAIN + LOWER_CHAIN)));
        int lower = Math.max(1, chains - upper);
        VehicleCell sideChain = at.get(key(TROLLEY - 1, TROLLEY_Y - 1, 4));
        VehicleCell midChain = at.get(key(TROLLEY, HOOK_HOPPER_Y - 1, 4));
        for (int i = 1; i <= upper; i++) {
            for (int dx : new int[] {-1, 1}) {
                cell(cells, tx + dx, y - i, 4, sideChain.state(), sideChain.part());
            }
        }
        int block = y - upper - 1;
        copyRow(cells, at, HOOK_BLOCK_Y, block, shift);
        copyRow(cells, at, HOOK_HOPPER_Y, block - 1, shift);
        for (int i = 1; i <= lower; i++) {
            cell(cells, tx, block - 1 - i, 4, midChain.state(), midChain.part());
        }
        int bottom = block - 2 - lower; // верх нижней обоймы (точило) на месте c00 HOOK_BOTTOM_Y + 2
        for (int k = 0; k < 3; k++) {
            copyRow(cells, at, HOOK_BOTTOM_Y + 2 - k, bottom - k, shift);
        }
    }

    /** Ряд крюка c00 (колонны тележки) на высоте y со сдвигом по x. */
    private static void copyRow(Map<Long, VehicleCell> cells, Map<Long, VehicleCell> at, int fromY, int y, int shift) {
        for (VehicleCell c : at.values()) {
            if (c.y() == fromY && Math.abs(c.x() - TROLLEY) <= 3) {
                cell(cells, c.x() + shift, y, c.z(), c.state(), c.part());
            }
        }
    }

    /**
     * Растяжка из серых стеклянных панелей по середине стрелы (z = 4), как у c00: по слою вниз, в каждом слое отрезок вдоль x,
     * соседние отрезки сходятся в одной колонне, поэтому линия сплошная. Панели соединены вдоль отрезка.
     */
    private static void tie(Map<Long, VehicleCell> cells, int x0, int y0, int x1, int y1) {
        int rows = y0 - y1 + 1;
        for (int r = 0; r < rows; r++) {
            int a = x0 + (int) Math.round((x1 - x0) * r / (double) rows);
            int b = Math.max(a, x0 + (int) Math.round((x1 - x0) * (r + 1) / (double) rows));
            for (int x = a; x <= b; x++) {
                String state = TIE + "[east=" + (x < b) + ",north=false,south=false,waterlogged=false,west=" + (x > a) + "]";
                cell(cells, x, y0 - r, 4, state, VehiclePart.GLASS);
            }
        }
    }

    /** Ярус решётки мачты: стойки — квадрат 5×5 вокруг оси. */
    private static final int MAST_FROM = DX + 2, MAST_TO = DX + 6;
    /** Первый слой решётки у основания: ниже — плита и ступени цоколя. */
    private static final int LATTICE_FROM = 5;
    private static final String RAIL = "minecraft:bamboo_fence";

    /**
     * Перекладины мачты: в каждом слое решётки от {@link #LATTICE_FROM} до верха периметр квадрата стоек замыкается оградой там, где
     * секция оставила пустоту (в «прозрачных» слоях — угловые стойки и пара ступеней). Ограда смотрит вдоль периметра.
     */
    private static void rails(Map<Long, VehicleCell> cells, int top) {
        for (int y = LATTICE_FROM; y < top; y++) {
            for (int x = MAST_FROM; x <= MAST_TO; x++) {
                for (int z = 2; z <= 6; z++) {
                    if (!onRing(x, z) || cells.containsKey(key(x, y, z))) {
                        continue;
                    }
                    String state = RAIL + "[east=" + onRing(x + 1, z) + ",north=" + onRing(x, z - 1) + ",south=" + onRing(x, z + 1)
                            + ",waterlogged=false,west=" + onRing(x - 1, z) + "]";
                    cell(cells, x, y, z, state, VehiclePart.MECHANISM);
                }
            }
        }
    }

    /** Заборчик вместо углового люка: угловая стойка мачты не рвётся на стыке секций. */
    private static final String POST = RAIL + "[east=false,north=false,south=false,waterlogged=false,west=false]";

    /**
     * Верхний слой секции мачты (k00, k02) — кольцо люков; по углам оно перебивает угловые стойки, и секции стыкуются с
     * просветом. В углах этого слоя люки меняются на заборчики (просьба игрока, 2026-11-14).
     */
    private static void posts(Map<Long, VehicleCell> cells, int y) {
        for (int x : new int[] {MAST_FROM, MAST_TO}) {
            for (int z : new int[] {2, 6}) {
                VehicleCell c = cells.get(key(x, y, z));
                if (c != null && c.state().contains("trapdoor")) {
                    cell(cells, x, y, z, POST, VehiclePart.MECHANISM);
                }
            }
        }
    }

    private static boolean onRing(int x, int z) {
        boolean inside = x >= MAST_FROM && x <= MAST_TO && z >= 2 && z <= 6;
        return inside && (x == MAST_FROM || x == MAST_TO || z == 2 || z == 6);
    }

    /** Секция целиком в системе c00: сдвиг на {@link #DX} по x и на y0 вверх. */
    private static void put(Map<Long, VehicleCell> cells, VehicleModel part, int y0) {
        for (VehicleCell c : part.cells()) {
            cell(cells, c.x() + DX, c.y() + y0, c.z(), c.state(), c.part());
        }
    }

    /** На месте уже занятой клетки остаётся блок, положенный позже. */
    private static void cell(Map<Long, VehicleCell> cells, int x, int y, int z, String state, VehiclePart part) {
        cells.put(key(x, y, z), new VehicleCell(x, y, z, state, part));
    }

    private static long key(int x, int y, int z) {
        return ((long) x << 40) ^ ((long) y << 20) ^ z;
    }
}
