package dev.anti.config;

/**
 * Настройки дороги (тип INFRASTRUCTURE): полосы, разделитель, тротуары, забор и фонари. Полоса — 3 блока в ширину, длина
 * дороги растёт шагом по 3. Ширина дороги не задаётся: она складывается из полос, разметки между ними, разделителя и тротуаров.
 *
 * @param lanes     полос в каждую сторону (1…4); у односторонней дороги — всего полос
 * @param walkLeft  ширина левого тротуара, блоков (0 — без тротуара)
 * @param walkRight ширина правого тротуара
 * @param paving    покрытие тротуара: 0 — по seed, 1…18 — образцы игрока
 * @param center    разделитель встречных потоков: разметка, газон, ограда или аллея (у односторонней дороги не строится)
 * @param fence     ограда у проезжей части (по краю тротуара, обращённому к дороге)
 * @param lamps     ставить ли фонари вдоль тротуаров
 * @param lamp      вид фонаря: 0 — по seed (высокая мачта выпадает редко), 1…7 — образцы игрока
 * @param end       что на дальнем конце дороги: ничего, перекрёсток, поворот или кольцо
 * @param lights    светофоры на перекрёстке (на кольце их нет)
 * @param light     вид светофора: 0 — по seed, 1…3 — образцы игрока
 * @param signs     дорожные знаки на перекрёстке
 * @param sign      вид знака: 0 — по seed, 1…2 — образцы игрока
 * @param oneWay    односторонняя дорога: все полосы в одну сторону, без разделителя (бывает и в одну полосу)
 * @param arrows    стрелки направления движения на полосах
 * @param bus       автобусная полоса справа с буквами «А», остановки у неё раз в {@link #STOP_GAP} блоков и знаки у остановок
 * @param drains    ливнёвки (котлы с водой под ступенями и плитой) в бордюре тротуара
 * @param standalone отдельный перекрёсток: вместо длинной дороги короткие въезды по {@link #ARM} блоков со всех сторон;
 *                   без конца дороги строится крестовой
 * @param lampGap   расстояние между фонарями одной стороны: 0 — по виду фонаря (15 или 31), иначе от {@link #MIN_LAMP_GAP} до {@link #MAX_LAMP_GAP}
 * @param laneLine   белая линия между полосами одного направления: пунктир или сплошная
 * @param stop      вид остановки: 0 — по seed, 1…6 — образцы игрока (1–3) и свои (4–6)
 * @param stopMaterial материал остановки: 0 — как в образце, 1…6 — готовые наборы (светлое дерево, тёмное, синее, красное, кирпичное, зелёное)
 * @param busBoth   остановки и автобусная полоса с обеих сторон (у двусторонней дороги), иначе только справа
 * @param traffic   машины на полосах: случайные колёсные образцы, подходящие по габаритам (без автобусной полосы)
 * @param crosswalks пешеходные переходы через дорогу каждые {@link #CROSSWALK_GAP} блоков (с пешеходным светофором, если включены светофоры)
 */
public record InfraOptions(int lanes, int walkLeft, int walkRight, int paving, Center center, Fence fence, boolean lamps, int lamp,
                           End end, boolean lights, int light, boolean signs, int sign, boolean oneWay, boolean arrows,
                           boolean bus, boolean drains, boolean crosswalks, boolean standalone, int lampGap, LaneLine laneLine, int stop, int stopMaterial, boolean busBoth, boolean traffic) {
    public static final int LANE = 3;
    public static final int MAX_LANES = 4;
    public static final int MAX_WALK = 20;
    public static final int PAVINGS = 18;
    public static final int LAMPS = 7;
    public static final int LIGHTS = 3;
    public static final int SIGNS = 2;
    /** Длина каждого рукава поперечной дороги за пределами основной, блоков (пять шагов без одного). */
    public static final int ARM = 16;
    /** Круговой перекрёсток шире: на столько блоков площадка кольца выходит за проезжую часть поперечной дороги с каждой стороны. */
    public static final int ROUND_EXTRA = 4;
    /** Ширина кольца кругового перекрёстка: две полосы. */
    public static final int RING = 2 * LANE;
    /** Стоянка в тупике шире дороги: на столько блоков с каждой стороны. */
    public static final int PARKING_EXTRA = 6;
    /** Глубина стоянки в тупике: тротуар, ряд мест, проезд, ряд мест, тротуар. */
    public static final int PARKING_DEPTH = 18;
    /** Шаг между фонарями одной стороны: обычные светят на 15 блоков, высокая мачта — на 31. */
    public static final int LOW_LAMP_GAP = 15;
    public static final int TALL_LAMP_GAP = 31;
    public static final int MIN_LAMP_GAP = 6;
    /** Расстояние между остановками одной дороги, блоков. */
    public static final int STOP_GAP = 70;
    public static final int STOPS = 6;
    public static final int STOP_MATERIALS = 6;
    public static final int MAX_LAMP_GAP = 64;
    /** Шаг между пешеходными переходами посреди дороги, блоков. */
    public static final int CROSSWALK_GAP = 30;
    /** Номер высокого фонаря-мачты со стрелой над дорогой. */
    public static final int TALL_LAMP = 7;
    /** Шанс высокой мачты, когда вид фонаря выбирается по seed, процентов: большие фонари редкие. */
    public static final int TALL_LAMP_CHANCE = 12;

    /** Разделитель встречных потоков; width — его ширина в блоках. */
    public enum Center {
        SOLID_YELLOW(1), DASHED_YELLOW(1), SOLID_WHITE(1), DASHED_WHITE(1), DOUBLE_YELLOW(3),
        GRASS(1), GRASS_BARS(1), HEDGE(1), STONE(1), STONE_BARS(1), PATH(1), SAND(1), TREES(3),
        /** Сплошная линия с одной стороны и пунктир с другой, между ними асфальт: обгон разрешён с пунктирной стороны. */
        SOLID_DASHED_YELLOW(3), SOLID_DASHED_WHITE(3);

        public final int width;

        Center(int width) {
            this.width = width;
        }
    }

    /** Линия между полосами одного направления. */
    public enum LaneLine { DASHED, SOLID }

    /**
     * Конец дороги: NONE — просто обрыв, CROSS — крестовой перекрёсток (основная дорога продолжается за ним), T — Т-образный,
     * TURN_LEFT и TURN_RIGHT — поворот, ROUNDABOUT — круговой перекрёсток с островком посередине, DEAD_END — тупик с
     * круглой площадкой для разворота, DEAD_END_PARKING — тупик со стоянкой.
     */
    public enum End {
        NONE, CROSS, T, TURN_LEFT, TURN_RIGHT, ROUNDABOUT, DEAD_END, DEAD_END_PARKING;

        /** Дорога кончается тупиком: поперечной дороги нет. */
        public boolean deadEnd() {
            return this == DEAD_END || this == DEAD_END_PARKING;
        }

        /** Рукав поперечной дороги слева (запад) и справа (восток) от основной. */
        public boolean armLeft() {
            return this == CROSS || this == T || this == TURN_LEFT || this == ROUNDABOUT;
        }

        public boolean armRight() {
            return this == CROSS || this == T || this == TURN_RIGHT || this == ROUNDABOUT;
        }
    }

    /** Ограда у проезжей части. */
    public enum Fence { NONE, BARS, WALL, MUD_WALL, PRISMARINE_WALL, BLACKSTONE_WALL, OAK_FENCE, ACACIA_FENCE, WARPED_FENCE, HEDGE, HEDGE_TALL }

    public static final InfraOptions DEFAULT = new InfraOptions(1, 3, 3, 0, Center.DASHED_YELLOW, Fence.NONE, true, 0,
            End.NONE, true, 0, true, 0, false, false, false, false, false, false, 0, LaneLine.DASHED, 0, 0, false, false);

    /** Расстояние между фонарями одной стороны: своё, если задано, иначе по виду фонаря (низкие 15, мачта 31). */
    public int lampSpacing(int lampNumber) {
        return lampGap > 0 ? lampGap : lampNumber == TALL_LAMP ? TALL_LAMP_GAP : LOW_LAMP_GAP;
    }

    /** Конец дороги с учётом режима «отдельный перекрёсток»: без выбранного конца это крестовой. */
    public End effectiveEnd() {
        return standalone && end == End.NONE ? End.CROSS : end;
    }

    /** Длина основной дороги: у отдельного перекрёстка — короткий въезд в один рукав. */
    public int roadLength(int requested) {
        return standalone ? ARM : snapLength(requested);
    }

    /** Ширина разделителя встречных потоков: у односторонней дороги его нет. */
    public int centerWidth() {
        return oneWay ? 0 : center.width;
    }

    /** Сколько блоков занимают полосы одного направления вместе с белой разметкой между ними. */
    public int laneGroupWidth() {
        return lanes * LANE + (lanes - 1);
    }

    /** Ширина проезжей части: полосы, белая разметка между полосами одного направления и разделитель. */
    public int roadWidth() {
        return (oneWay ? 1 : 2) * laneGroupWidth() + centerWidth();
    }

    /** Полная ширина дороги вместе с тротуарами. */
    public int totalWidth() {
        return walkLeft + roadWidth() + walkRight;
    }

    /** Столбец (от левого края проезжей части), с которого идут полосы к перекрёстку: правая половина дороги, у односторонней — все. */
    public int incomingFrom() {
        return oneWay ? 0 : laneGroupWidth() + centerWidth();
    }

    /** Сторона площадки кругового перекрёстка, блоков: проезжая часть и запас с двух сторон. */
    public int roundSquare() {
        return roadWidth() + 2 * ROUND_EXTRA;
    }

    /** Автобусные остановки слева тоже: нужна двусторонняя дорога (у односторонней автобусная полоса одна, справа). */
    public boolean busLeft() {
        return bus && busBoth && !oneWay;
    }

    /**
     * Длина северного въезда отдельного перекрёстка, блоков: дорога идёт за ним дальше (крестовой, круговой), и с этой стороны
     * тоже зебра, стоп-линия и светофор; у остальных перекрёстков 0.
     */
    public int northStub() {
        End e = effectiveEnd();
        return standalone && (e == End.CROSS || e == End.ROUNDABOUT) ? ARM : 0;
    }

    /** Глубина перекрёстка вдоль основной дороги: ширина поперечной дороги (той же раскладки), 0 — без перекрёстка. */
    public int junctionDepth() {
        End e = effectiveEnd();
        if (e == End.NONE) {
            return 0;
        }
        return switch (e) {
            case DEAD_END -> totalWidth() + 2 * ROUND_EXTRA;
            case DEAD_END_PARKING -> PARKING_DEPTH;
            default -> northStub() + (e == End.ROUNDABOUT ? walkLeft + roundSquare() + walkRight : totalWidth());
        };
    }

    /** Сколько план выходит за дорогу слева (на запад): рукав перекрёстка или уширение тупика. */
    public int armLeftLength() {
        End e = effectiveEnd();
        return e.armLeft() ? ARM : sideExtra(e);
    }

    /** То же справа (на восток). */
    public int armRightLength() {
        End e = effectiveEnd();
        return e.armRight() ? ARM : sideExtra(e);
    }

    /** Площадка разворота и стоянка в тупике шире дороги на столько блоков с каждой стороны. */
    private static int sideExtra(End e) {
        return e == End.DEAD_END ? ROUND_EXTRA : e == End.DEAD_END_PARKING ? PARKING_EXTRA : 0;
    }

    /** Параметры в допустимых пределах (тихая нормализация). */
    public InfraOptions clamped() {
        return new InfraOptions(Math.max(1, Math.min(MAX_LANES, lanes)), Math.max(0, Math.min(MAX_WALK, walkLeft)),
                Math.max(0, Math.min(MAX_WALK, walkRight)), Math.max(0, Math.min(PAVINGS, paving)),
                center == null ? Center.DASHED_YELLOW : center, fence == null ? Fence.NONE : fence, lamps,
                Math.max(0, Math.min(LAMPS, lamp)), end == null ? End.NONE : end, lights, Math.max(0, Math.min(LIGHTS, light)), signs,
                Math.max(0, Math.min(SIGNS, sign)), oneWay, arrows, bus, drains, crosswalks, standalone,
                lampGap == 0 ? 0 : Math.max(MIN_LAMP_GAP, Math.min(MAX_LAMP_GAP, lampGap)), laneLine == null ? LaneLine.DASHED : laneLine,
                Math.max(0, Math.min(STOPS, stop)), Math.max(0, Math.min(STOP_MATERIALS, stopMaterial)), busBoth, traffic);
    }

    /** Длина дороги кратна шагу в 3 блока, не короче одного шага. */
    public static int snapLength(int length) {
        return Math.max(LANE, Math.round(length / (float) LANE) * LANE);
    }

    public InfraOptions withLanes(int v) { return new InfraOptions(v, walkLeft, walkRight, paving, center, fence, lamps, lamp, end, lights, light, signs, sign, oneWay, arrows, bus, drains, crosswalks, standalone, lampGap, laneLine, stop, stopMaterial, busBoth, traffic); }
    public InfraOptions withWalkLeft(int v) { return new InfraOptions(lanes, v, walkRight, paving, center, fence, lamps, lamp, end, lights, light, signs, sign, oneWay, arrows, bus, drains, crosswalks, standalone, lampGap, laneLine, stop, stopMaterial, busBoth, traffic); }
    public InfraOptions withWalkRight(int v) { return new InfraOptions(lanes, walkLeft, v, paving, center, fence, lamps, lamp, end, lights, light, signs, sign, oneWay, arrows, bus, drains, crosswalks, standalone, lampGap, laneLine, stop, stopMaterial, busBoth, traffic); }
    public InfraOptions withPaving(int v) { return new InfraOptions(lanes, walkLeft, walkRight, v, center, fence, lamps, lamp, end, lights, light, signs, sign, oneWay, arrows, bus, drains, crosswalks, standalone, lampGap, laneLine, stop, stopMaterial, busBoth, traffic); }
    public InfraOptions withCenter(Center v) { return new InfraOptions(lanes, walkLeft, walkRight, paving, v, fence, lamps, lamp, end, lights, light, signs, sign, oneWay, arrows, bus, drains, crosswalks, standalone, lampGap, laneLine, stop, stopMaterial, busBoth, traffic); }
    public InfraOptions withFence(Fence v) { return new InfraOptions(lanes, walkLeft, walkRight, paving, center, v, lamps, lamp, end, lights, light, signs, sign, oneWay, arrows, bus, drains, crosswalks, standalone, lampGap, laneLine, stop, stopMaterial, busBoth, traffic); }
    public InfraOptions withLamps(boolean v) { return new InfraOptions(lanes, walkLeft, walkRight, paving, center, fence, v, lamp, end, lights, light, signs, sign, oneWay, arrows, bus, drains, crosswalks, standalone, lampGap, laneLine, stop, stopMaterial, busBoth, traffic); }
    public InfraOptions withLamp(int v) { return new InfraOptions(lanes, walkLeft, walkRight, paving, center, fence, lamps, v, end, lights, light, signs, sign, oneWay, arrows, bus, drains, crosswalks, standalone, lampGap, laneLine, stop, stopMaterial, busBoth, traffic); }
    public InfraOptions withEnd(End v) { return new InfraOptions(lanes, walkLeft, walkRight, paving, center, fence, lamps, lamp, v, lights, light, signs, sign, oneWay, arrows, bus, drains, crosswalks, standalone, lampGap, laneLine, stop, stopMaterial, busBoth, traffic); }
    public InfraOptions withLights(boolean v) { return new InfraOptions(lanes, walkLeft, walkRight, paving, center, fence, lamps, lamp, end, v, light, signs, sign, oneWay, arrows, bus, drains, crosswalks, standalone, lampGap, laneLine, stop, stopMaterial, busBoth, traffic); }
    public InfraOptions withLight(int v) { return new InfraOptions(lanes, walkLeft, walkRight, paving, center, fence, lamps, lamp, end, lights, v, signs, sign, oneWay, arrows, bus, drains, crosswalks, standalone, lampGap, laneLine, stop, stopMaterial, busBoth, traffic); }
    public InfraOptions withSigns(boolean v) { return new InfraOptions(lanes, walkLeft, walkRight, paving, center, fence, lamps, lamp, end, lights, light, v, sign, oneWay, arrows, bus, drains, crosswalks, standalone, lampGap, laneLine, stop, stopMaterial, busBoth, traffic); }
    public InfraOptions withSign(int v) { return new InfraOptions(lanes, walkLeft, walkRight, paving, center, fence, lamps, lamp, end, lights, light, signs, v, oneWay, arrows, bus, drains, crosswalks, standalone, lampGap, laneLine, stop, stopMaterial, busBoth, traffic); }
    public InfraOptions withOneWay(boolean v) { return new InfraOptions(lanes, walkLeft, walkRight, paving, center, fence, lamps, lamp, end, lights, light, signs, sign, v, arrows, bus, drains, crosswalks, standalone, lampGap, laneLine, stop, stopMaterial, busBoth, traffic); }
    public InfraOptions withArrows(boolean v) { return new InfraOptions(lanes, walkLeft, walkRight, paving, center, fence, lamps, lamp, end, lights, light, signs, sign, oneWay, v, bus, drains, crosswalks, standalone, lampGap, laneLine, stop, stopMaterial, busBoth, traffic); }
    public InfraOptions withBus(boolean v) { return new InfraOptions(lanes, walkLeft, walkRight, paving, center, fence, lamps, lamp, end, lights, light, signs, sign, oneWay, arrows, v, drains, crosswalks, standalone, lampGap, laneLine, stop, stopMaterial, busBoth, traffic); }
    public InfraOptions withDrains(boolean v) { return new InfraOptions(lanes, walkLeft, walkRight, paving, center, fence, lamps, lamp, end, lights, light, signs, sign, oneWay, arrows, bus, v, crosswalks, standalone, lampGap, laneLine, stop, stopMaterial, busBoth, traffic); }
    public InfraOptions withCrosswalks(boolean v) { return new InfraOptions(lanes, walkLeft, walkRight, paving, center, fence, lamps, lamp, end, lights, light, signs, sign, oneWay, arrows, bus, drains, v, standalone, lampGap, laneLine, stop, stopMaterial, busBoth, traffic); }
    public InfraOptions withStandalone(boolean v) { return new InfraOptions(lanes, walkLeft, walkRight, paving, center, fence, lamps, lamp, end, lights, light, signs, sign, oneWay, arrows, bus, drains, crosswalks, v, lampGap, laneLine, stop, stopMaterial, busBoth, traffic); }
    public InfraOptions withLampGap(int v) { return new InfraOptions(lanes, walkLeft, walkRight, paving, center, fence, lamps, lamp, end, lights, light, signs, sign, oneWay, arrows, bus, drains, crosswalks, standalone, v, laneLine, stop, stopMaterial, busBoth, traffic); }
    public InfraOptions withLaneLine(LaneLine v) { return new InfraOptions(lanes, walkLeft, walkRight, paving, center, fence, lamps, lamp, end, lights, light, signs, sign, oneWay, arrows, bus, drains, crosswalks, standalone, lampGap, v, stop, stopMaterial, busBoth, traffic); }
    public InfraOptions withStop(int v) { return new InfraOptions(lanes, walkLeft, walkRight, paving, center, fence, lamps, lamp, end, lights, light, signs, sign, oneWay, arrows, bus, drains, crosswalks, standalone, lampGap, laneLine, v, stopMaterial, busBoth, traffic); }
    public InfraOptions withStopMaterial(int v) { return new InfraOptions(lanes, walkLeft, walkRight, paving, center, fence, lamps, lamp, end, lights, light, signs, sign, oneWay, arrows, bus, drains, crosswalks, standalone, lampGap, laneLine, stop, v, busBoth, traffic); }
    public InfraOptions withTraffic(boolean v) { return new InfraOptions(lanes, walkLeft, walkRight, paving, center, fence, lamps, lamp, end, lights, light, signs, sign, oneWay, arrows, bus, drains, crosswalks, standalone, lampGap, laneLine, stop, stopMaterial, busBoth, v); }
    public InfraOptions withBusBoth(boolean v) { return new InfraOptions(lanes, walkLeft, walkRight, paving, center, fence, lamps, lamp, end, lights, light, signs, sign, oneWay, arrows, bus, drains, crosswalks, standalone, lampGap, laneLine, stop, stopMaterial, v, traffic); }
}
