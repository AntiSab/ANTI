package dev.anti.architecture;

import dev.anti.config.BalconyPattern;
import dev.anti.config.BuildingSpec;
import dev.anti.config.BuildingType;
import dev.anti.config.DecorStyle;
import dev.anti.config.ElementDensity;
import dev.anti.config.FacadeMode;
import dev.anti.config.HouseStyle;
import dev.anti.config.InteriorMode;
import dev.anti.config.RoofShape;
import dev.anti.config.Variability;
import dev.anti.core.BlockOp;
import dev.anti.core.BuildingPlan;
import dev.anti.core.Facing;
import dev.anti.core.Pos;
import dev.anti.core.Role;
import dev.anti.core.SeedStreams;
import dev.anti.core.StreamId;
import dev.anti.core.Variant;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.function.IntBinaryOperator;

/**
 * Частный дом: прямоугольный план, 1–3 этажа, двускатная или плоская крыша.
 *
 * Вертикальная схема (локальный y, f = глубина фундамента, FH = высота этажа):
 *  y in [0,f)            заглублённый фундамент (кольцо под стенами)
 *  y = f + k*FH          перекрытие k (k=0 — пол первого этажа, на уровне земли; k=F — потолок/кровля)
 *  y in (s_k, s_k+FH)    стены этажа k, внутри FH-1 блоков свободной высоты
 * Окна: на уровне s+2..s+min(3,FH-1), подоконник s+1.
 * Фасад состоит из пролётов (сторона, этаж, номер окна). Каждому пролёту сопоставляется ровно один
 * элемент по приоритету: балкон, затем кондиционер, затем подоконник/перемычка. Случайность
 * разделена: окна — WINDOWS, балконы — BALCONIES, кондиционеры — DECOR, положение двери — LAYOUT.
 * Вход: одна дверь на фасаде FRONT. Внутренних лестниц нет: строится оболочка с перекрытиями.
 * Крыша: двускатная 45° из ступенчатых блоков, коньком вдоль большей стороны.
 */
public final class PrivateHouseStrategy implements BuildingStrategy {

    @Override
    public BuildingType type() {
        return BuildingType.PRIVATE_HOUSE;
    }

    @Override
    public BuildingPlan plan(BuildingSpec spec) {
        if (spec.type() != BuildingType.PRIVATE_HOUSE) {
            throw new IllegalArgumentException("Не тот тип здания: " + spec.type());
        }
        BuildingSpec checked = CheckedSpec.require(spec);
        BuildingPlan plan = planChecked(checked);
        return Glazing.apply(plan, checked);
    }

    private BuildingPlan planChecked(BuildingSpec checked) {
        if (checked.houseStyle() == dev.anti.config.HouseStyle.MODERN_CUBE) {
            return ModernHouse.plan(checked);
        }
        if (checked.shape().isLetter() && checked.houseStyle() != dev.anti.config.HouseStyle.MODERN_CUBE) {
            return ShapedHouse.plan(checked);
        }
        if (checked.houseStyle() == dev.anti.config.HouseStyle.MEDITERRANEAN && MediterraneanVilla.suits(checked)) {
            return MediterraneanVilla.plan(checked);
        }
        return new Builder(checked).build();
    }

    /**
     * Свес скатной кровли: настройка игрока плюс черта стиля сверх неё — у японского дома лишний блок, у части
     * сайдинговых домов кровля далеко выходит за стены и даёт козырьки. Каждое значение настройки меняет кровлю.
     */
    static int eaves(BuildingSpec spec) {
        int eaves = spec.roofOverhang();
        if (spec.houseStyle() == HouseStyle.JAPANESE) {
            eaves += 1;
        } else if (spec.houseStyle() == HouseStyle.SIDING
                && Math.floorMod((spec.width() * 31 + spec.depth() * 17 + spec.floors() * 7) * 0x9E3779B1 >>> 5, 5) < 2) {
            eaves += 2;
        }
        return eaves;
    }

    /** Сколько блоков вокруг корпуса занимают крыльцо, веранда или помост (отступ плана). */
    private static int porchReach(HouseStyle hs) {
        return switch (hs) {
            case RANCH, IZBA -> 3;
            case JAPANESE -> 5;
            case MODERN_CUBE, MEDITERRANEAN -> 2;
            case SIDING, SCANDINAVIAN, BRICK -> 4;
            default -> 0;
        };
    }

    /** Пролёт фасада: одно окно (или место окна, закрытое дверью) на одной стороне и этаже. */
    private record Bay(Face face, int storey, int index, WindowLayout layout, boolean balcony,
                       boolean ac, boolean sill, boolean lintel, int doorOffset) {
        int start(int t) {
            return layout.start(index, t);
        }

        /** Ключ материала: у блоков одного балкона он общий и не равен нулю. */
        int key() {
            return 1 + face.ordinal() * 10_000 + storey * 100 + index;
        }
    }

    /** Состояние одной генерации. Координаты тела здания; put() принимает координаты плана. */
    private static final class Builder {
        final BuildingSpec spec;
        final int w, d, floors, fh, t, f, top;
        final boolean gable;   // скатная кровля любой формы (не плоская)
        final HouseStyle hs;
        final int o;   // свес крыши
        final int m;   // отступ корпуса от границы плана (свес, балконы, навесные элементы)
        final int ro;  // сдвиг крыши внутри плана: m - o
        final int doorX;
        final int lgA, lgB;   // диапазон x глубокой лоджии виллы (-1, если лоджии нет)
        final int rowTop;
        final PlanGrid grid;
        final Map<Pos, BlockOp> cells;
        final WindowLayout[] layouts = new WindowLayout[Face.values().length];

        Builder(BuildingSpec spec) {
            this.spec = spec;
            w = spec.width();
            d = spec.depth();
            floors = spec.floors();
            fh = spec.floorHeight();
            t = spec.wallThickness();
            f = spec.foundationDepth();
            top = f + floors * fh;
            gable = spec.roofShape() != RoofShape.FLAT;
            hs = spec.houseStyle();
            o = gable ? eaves(spec) : spec.roofOverhang();
            boolean hanging = spec.acDensity() != ElementDensity.NONE || spec.decor() != DecorStyle.NONE;
            int need = spec.balconies() != BalconyPattern.NONE ? spec.balconyDepth() : (hanging ? 1 : 0);
            int reach = !gable && o > 0 && t >= 2 ? o + 1 : o; // у плоской кровли свес лежит за карнизом глубоких стен
            m = Math.max(Math.max(Math.max(reach, need), porchReach(hs)), t >= 2 ? 2 : 0);
            ro = m - o;
            rowTop = Math.min(3, fh - 1);
            doorX = pickDoorX();
            boolean loggia = hs == HouseStyle.MEDITERRANEAN && t >= 2 && w >= 2 * t + 9;
            int la = loggia ? Math.max(t + 1, Math.min(doorX - 3, w - t - 8)) : 0;
            int lb = la + 6;
            lgA = loggia ? la : -1;
            lgB = loggia ? lb : -1;
            grid = new PlanGrid(w, d, m);
            cells = grid.cells;
        }

        /**
         * Позиция двери вдоль фасада. Дверь не касается угловых столбов и оставляет простенок.
         * STRICT — строго по центру; MINIMAL — вблизи центра; MEDIUM/HIGH — в любом допустимом месте.
         * Берётся из потока LAYOUT, поэтому смена ритма окон дверь не двигает.
         */
        private int pickDoorX() {
            int center = (w - 1) / 2;
            int lo = t + 1;
            int hi = w - t - 2;
            switch (spec.variability()) {
                case STRICT:
                    return center;
                case MINIMAL:
                    lo = Math.max(lo, center - Math.max(1, w / 6));
                    hi = Math.min(hi, center + Math.max(1, w / 6));
                    break;
                default:
                    break;
            }
            SplittableRandom rnd = new SeedStreams(spec.seed()).stream(StreamId.LAYOUT);
            return lo + rnd.nextInt(hi - lo + 1);
        }

        // --- вспомогательные
        void put(int px, int py, int pz, Role role, Facing facing, Variant variant) {
            Pos p = new Pos(px, py, pz);
            cells.put(p, new BlockOp(p, role, facing, variant));
        }

        void putKeyed(int px, int py, int pz, Role role, Facing facing, Variant variant, int key) {
            Pos p = new Pos(px, py, pz);
            cells.put(p, new BlockOp(p, role, facing, variant, 0, key));
        }

        void onFaceKeyed(Face face, int a, int q, int y, Role role, Facing facing, Variant variant, int key) {
            putKeyed(m + face.x(a, q, w, d), y, m + face.z(a, q, w, d), role, facing, variant, key);
        }

        void body(int x, int y, int z, Role role) {
            put(m + x, y, m + z, role, Facing.NORTH, Variant.NONE);
        }

        /** Блок на фасаде: a вдоль стены, q от наружной грани (см. Face). */
        void onFace(Face face, int a, int q, int y, Role role, Facing facing, Variant variant) {
            put(m + face.x(a, q, w, d), y, m + face.z(a, q, w, d), role, facing, variant);
        }

        void onFace(Face face, int a, int q, int y, Role role) {
            onFace(face, a, q, y, role, Facing.NORTH, Variant.NONE);
        }

        boolean inRing(int x, int z) {
            return x < t || x >= w - t || z < t || z >= d - t;
        }

        boolean corner(int x, int z) {
            return (x < t || x >= w - t) && (z < t || z >= d - t);
        }

        // --- построение
        BuildingPlan build() {
            foundation();
            slabsAndWalls();
            loggia();
            windows();
            mainDoor();
            facadeElements();
            porch();
            WallDepth.carve(grid, t, floors, k -> f + k * fh, (x, z, k) -> x >= 0 && z >= 0 && x < w && z < d, w, d);
            if (spec.decor() == DecorStyle.TRIM) {
                WindowTrim.apply(grid, t, floors, k -> f + k * fh, (x, z, k) -> x >= 0 && z >= 0 && x < w && z < d, w, d,
                        spec.variability() == Variability.STRICT ? 0 : spec.seed());
            }
            if (hs == HouseStyle.SCANDINAVIAN) {
                jetty();
            }
            relief();
            roof();
            eaveTips();
            chimney();
            clearInterior();
            stairs();
            grid.connectRailings();

            List<BlockOp> ops = new ArrayList<>(cells.values());
            ops.sort(Comparator.comparingInt((BlockOp op) -> op.pos().y())
                    .thenComparingInt(op -> op.pos().x())
                    .thenComparingInt(op -> op.pos().z()));
            int maxY = 0;
            for (BlockOp op : ops) {
                maxY = Math.max(maxY, op.pos().y());
            }
            Pos entrance = new Pos(m + doorX, f + 1, m + d);
            return new BuildingPlan(w + 2 * m, maxY + 1, d + 2 * m, List.copyOf(ops), entrance, Facing.SOUTH, m);
        }

        void foundation() {
            for (int y = 0; y < f; y++) {
                for (int x = 0; x < w; x++) {
                    for (int z = 0; z < d; z++) {
                        if (inRing(x, z)) {
                            body(x, y, z, Role.FOUNDATION);
                        }
                    }
                }
            }
        }

        void slabsAndWalls() {
            boolean belts = spec.facadeMode() == FacadeMode.BELTS;
            for (int k = 0; k <= floors; k++) {
                int s = f + k * fh;
                for (int x = 0; x < w; x++) {
                    for (int z = 0; z < d; z++) {
                        Role r;
                        if (inRing(x, z)) {
                            r = k == 0 ? Role.FOUNDATION : (belts ? Role.FACADE_SECONDARY : Role.FACADE_PRIMARY);
                        } else {
                            r = (k == floors && !gable) ? Role.ROOF_BLOCK : Role.FLOOR;
                        }
                        body(x, s, z, r);
                    }
                }
                if (k == floors) {
                    continue;
                }
                for (int dy = 1; dy < fh; dy++) {
                    for (int x = 0; x < w; x++) {
                        for (int z = 0; z < d; z++) {
                            if (!inRing(x, z)) {
                                continue;
                            }
                            if (k == 0 && lgA >= 0 && x >= lgA && x <= lgB && z >= d - t) {
                                continue; // глубокая лоджия: наружная стена снята, фасад уходит назад
                            }
                            Role r = wallRole(x, z, k, dy);
                            body(x, s + dy, z, r);
                        }
                    }
                }
            }
        }

        /**
         * Материал блока стены по языку дома: акцентные полосы, угловые камни, брёвна и рейки.
         * PRIMARY — основной материал, SECONDARY — акцент (дерево, белая отделка), STRUCTURE — углы и стойки.
         */
        Role wallRole(int x, int z, int k, int dy) {
            boolean frontBack = z == 0 || z == d - 1;
            int along = frontBack ? x : z;
            boolean isCorner = corner(x, z);
            Role r = switch (hs) {
                case SIDING -> isCorner ? Role.STRUCTURE : Role.FACADE_PRIMARY;
                case SCANDINAVIAN -> k == 0 ? Role.FOUNDATION
                        // каменный первый этаж; выше — фахверк: тёмные стойки через 4 блока, пояса по перекрытиям, штукатурка между
                        : isCorner || along % 4 == 0 ? Role.STRUCTURE
                        : dy == 1 || dy == fh - 1 ? Role.FACADE_SECONDARY : Role.FACADE_PRIMARY;
                // кирпичный дом: углы с перевязкой, на стенах — пятна другого кирпича (вид зависит от палитры) блоками 2×2
                case BRICK -> isCorner ? (((dy + k) & 1) == 0 ? Role.STRUCTURE : Role.FACADE_PRIMARY)
                        : Math.floorMod((x >> 1) * 31 + (z >> 1) * 17 + ((dy + k * fh) >> 1) * 13, 10) < 3 ? Role.BRICK_WALL : Role.FACADE_PRIMARY; // около 30% стены
                case IZBA -> isCorner ? (((dy + k) & 1) == 0 ? Role.STRUCTURE : Role.FACADE_SECONDARY)
                        : (dy % 2 == 0 ? Role.FACADE_SECONDARY : Role.FACADE_PRIMARY);
                case MODERN_CUBE -> {
                    boolean wood = z == d - 1 && Math.abs(x - doorX) <= 2;
                    yield isCorner ? Role.STRUCTURE : (wood ? Role.FACADE_SECONDARY : Role.FACADE_PRIMARY);
                }
                case RANCH -> isCorner ? Role.STRUCTURE : Role.FACADE_PRIMARY;
                // тёмный деревянный каркас: столбы через 4 блока и балка под перекрытием, между ними белая штукатурка (по образцам игрока)
                case JAPANESE -> isCorner || along % 4 == 0 ? Role.STRUCTURE
                        : dy == fh - 1 ? Role.FACADE_SECONDARY : Role.FACADE_PRIMARY;
                case MEDITERRANEAN -> isCorner ? Role.STRUCTURE : Role.FACADE_PRIMARY;
            };
            if (spec.facadeMode() == FacadeMode.BELTS && dy == 1 && !isCorner) {
                r = Role.FACADE_SECONDARY;
            }
            int plinth = hs == HouseStyle.MEDITERRANEAN || hs == HouseStyle.RANCH ? 2 : 1;
            if (k == 0 && dy <= plinth && f > 0 && hs != HouseStyle.JAPANESE) {
                r = Role.FOUNDATION; // цоколь (у средиземноморской виллы и ранчо — каменный, в два ряда)
            }
            return r;
        }

        /** Пролёт первого этажа попадает в глубокую лоджию. */
        boolean loggiaBay(Face face, int storey, WindowLayout lay, int index) {
            int a = lay.start(index, t);
            return lgA >= 0 && face == Face.FRONT && storey == 0 && a <= lgB && a + lay.width() - 1 >= lgA;
        }

        /** Окна на отодвинутой стене лоджии (кроме мест рядом с дверью). */
        void recessedWindows(WindowLayout lay, int index) {
            int a0 = lay.start(index, t);
            if (a0 <= doorX + 1 && a0 + lay.width() - 1 >= doorX - 1) {
                return;
            }
            for (int a = a0; a < a0 + lay.width(); a++) {
                if (a < lgA || a > lgB) {
                    continue;
                }
                for (int dy = 2; dy <= rowTop; dy++) {
                    body(a, f + dy, d - 1 - t, Role.WINDOW);
                }
            }
        }

        /** Глубокая лоджия виллы: стена первого этажа отодвинута на толщину стены, у края стоят опоры, сверху нависает этаж. */
        void loggia() {
            if (lgA < 0) {
                return;
            }
            int zr = d - 1 - t;
            for (int x = lgA; x <= lgB; x++) {
                for (int dy = 1; dy < fh; dy++) {
                    body(x, f + dy, zr, Role.FACADE_PRIMARY);
                    boolean post = x == lgA || x == lgB || ((x - lgA) % 3 == 0 && Math.abs(x - doorX) > 1);
                    if (post) {
                        body(x, f + dy, d - 1, Role.STRUCTURE);
                    }
                }
            }
        }

        /** На первом этаже фасада окна рядом с дверью не ставятся. */
        boolean doorBlocksBay(Face face, int storey, WindowLayout lay, int index) {
            int a = lay.start(index, t);
            if (loggiaBay(face, storey, lay, index)) {
                return true;
            }
            return face == Face.FRONT && storey == 0 && a <= doorX + 1 && a + lay.width() - 1 >= doorX - 1;
        }

        void windows() {
            SplittableRandom rnd = new SeedStreams(spec.seed()).stream(StreamId.WINDOWS);
            for (Face face : Face.values()) {
                layouts[face.ordinal()] = layoutFor(face.length(w, d), rnd);
            }
            for (Face face : Face.values()) {
                WindowLayout lay = layouts[face.ordinal()];
                if (lay == null) {
                    continue;
                }
                for (int k = 0; k < floors; k++) {
                    for (int i = 0; i < lay.count(); i++) {
                        if (loggiaBay(face, k, lay, i)) {
                            recessedWindows(lay, i);
                            continue;
                        }
                        if (doorBlocksBay(face, k, lay, i)) {
                            continue;
                        }
                        int a0 = lay.start(i, t);
                        for (int dy = k == 0 ? 2 : lowRow(); dy <= hiRow(); dy++) {
                            for (int a = a0; a < a0 + lay.width(); a++) {
                                for (int p = 0; p < t; p++) {
                                    onFace(face, a, -p, f + k * fh + dy, windowLayer(p, a - a0, lay.width()));
                                }
                            }
                        }
                        revealDetails(face, a0, lay.width(), k == 0 ? 2 : lowRow(), hiRow(), f + k * fh);
                    }
                }
            }
            trimWindows();
        }

        /**
         * Слой оконного проёма: при глубоких стенах (2–3) стекло стоит у внутренней грани, а снаружи остаётся ниша;
         * в широких окнах в слое стекла ставится импост.
         */
        Role windowLayer(int p, int col, int width) {
            if (t < 2) {
                // сайдинг (по образцу игрока): широкое окно делит средник из забора
                return hs == HouseStyle.SIDING && width >= 3 && col == width / 2 ? Role.INTERIOR_RAILING : Role.WINDOW;
            }
            if (p < t - 1) {
                return Role.AIR;
            }
            return width >= 3 && col == width / 2 ? Role.STRUCTURE : Role.WINDOW;
        }

        /** Откосы ниши: акцентный материал по бокам и сверху проёма, внутренний подоконник из плиты. */
        void revealDetails(Face face, int a0, int width, int lo, int hi, int s) {
            if (t < 2) {
                return;
            }
            for (int p = 0; p < t - 1; p++) {
                for (int a = a0 - 1; a <= a0 + width; a++) {
                    boolean side = a < a0 || a >= a0 + width;
                    for (int dy = lo - 1; dy <= hi + 1; dy++) {
                        boolean inner = !side && dy >= lo && dy <= hi;
                        if (inner || dy < 1 || dy >= fh) {
                            continue;
                        }
                        if (!side && dy == lo - 1) {
                            reveal(face, a, p, s + dy, Role.SILL, Variant.SLAB_TOP);
                        } else {
                            reveal(face, a, p, s + dy, Role.FACADE_SECONDARY, Variant.NONE);
                        }
                    }
                }
            }
        }

        /** Заменяет простой стеновой блок на слое p от наружной грани; окна, двери и цоколь не трогает. */
        void reveal(Face face, int a, int p, int y, Role role, Variant variant) {
            if (a < t || a >= face.length(w, d) - t) {
                return;
            }
            Pos pos = new Pos(m + face.x(a, -p, w, d), y, m + face.z(a, -p, w, d));
            BlockOp cur = cells.get(pos);
            if (cur != null && (cur.role() == Role.FACADE_PRIMARY || cur.role() == Role.FACADE_SECONDARY)) {
                cells.put(pos, new BlockOp(pos, role, Facing.NORTH, variant));
            }
        }

        boolean tallWindows() {
            return hs == HouseStyle.SCANDINAVIAN || hs == HouseStyle.MODERN_CUBE || hs == HouseStyle.JAPANESE;
        }

        int lowRow() {
            return tallWindows() ? 1 : 2;
        }

        int hiRow() {
            return tallWindows() ? fh - 1 : rowTop;
        }

        /** Ритм окон: у модерн-куба и японского дома — широкие ленты остекления, у остальных — обычная раскладка. */
        WindowLayout layoutFor(int length, SplittableRandom rnd) {
            if (hs == HouseStyle.MODERN_CUBE || hs == HouseStyle.JAPANESE) {
                int usable = length - 2 * t;
                for (int ww = 7; ww >= 3; ww--) {
                    for (int n = 3; n >= 1; n--) {
                        int span = n * ww + (n - 1) * 2;
                        if (span <= usable - 2 && ((usable - span) & 1) == 0) {
                            return new WindowLayout(ww, 2, n, (usable - span) / 2);
                        }
                    }
                }
            }
            return WindowLayout.pick(length, t, spec.variability(), rnd);
        }

        /** Обрамление окон по языку дома: наличники, белые откосы или ставни из акцентного материала. */
        void trimWindows() {
            // сайдинг и скандинавский дом (по образцам игрока): по бокам окна открытые люки-ставни вплотную к стене
            boolean shutters = t == 1 && (hs == HouseStyle.SIDING || hs == HouseStyle.SCANDINAVIAN);
            boolean sides = hs == HouseStyle.SIDING || hs == HouseStyle.BRICK || hs == HouseStyle.IZBA
                    || hs == HouseStyle.MEDITERRANEAN;
            if (!sides && !shutters) {
                return;
            }
            boolean top = hs == HouseStyle.SIDING || hs == HouseStyle.BRICK;
            boolean sill = hs != HouseStyle.MEDITERRANEAN;
            for (Face face : Face.values()) {
                WindowLayout lay = layouts[face.ordinal()];
                if (lay == null) {
                    continue;
                }
                for (int k = 0; k < floors; k++) {
                    for (int i = 0; i < lay.count(); i++) {
                        if (doorBlocksBay(face, k, lay, i)) {
                            continue;
                        }
                        int a0 = lay.start(i, t);
                        int s = f + k * fh;
                        int lo = k == 0 ? 2 : lowRow(), hi = hiRow();
                        for (int dy = lo; dy <= hi; dy++) {
                            if (shutters) {
                                shutter(face, a0 - 1, s + dy);
                                shutter(face, a0 + lay.width(), s + dy);
                            } else {
                                trimCell(face, a0 - 1, s + dy);
                                trimCell(face, a0 + lay.width(), s + dy);
                            }
                        }
                        if (!sides) {
                            continue;
                        }
                        for (int a = a0 - 1; a <= a0 + lay.width(); a++) {
                            if (sill && s + 1 > f + 1) {
                                trimCell(face, a, s + 1);
                            }
                            if (top && hi + 1 < fh) {
                                trimCell(face, a, s + hi + 1);
                            }
                        }
                    }
                }
            }
        }

        /** Ставень: открытый люк снаружи у стены рядом с окном, полотно прижато к стене. Только на простой стене. */
        void shutter(Face face, int a, int y) {
            if (a < t || a >= face.length(w, d) - t) {
                return;
            }
            BlockOp wall = cells.get(new Pos(m + face.x(a, 0, w, d), y, m + face.z(a, 0, w, d)));
            if (wall == null || wall.role() == Role.WINDOW || wall.role() == Role.DOOR || wall.role() == Role.AIR) {
                return;
            }
            putIfFree(m + face.x(a, 1, w, d), y, m + face.z(a, 1, w, d), Role.SHUTTER, face.outward, Variant.TRAPDOOR_OPEN);
        }

        /** Заменяет простую стену акцентом; окна, двери и углы не трогает. */
        void trimCell(Face face, int a, int y) {
            if (a < t || a >= face.length(w, d) - t) {
                return;
            }
            Pos p = new Pos(m + face.x(a, 0, w, d), y, m + face.z(a, 0, w, d));
            BlockOp cur = cells.get(p);
            if (cur != null && cur.role() == Role.FACADE_PRIMARY) {
                cells.put(p, new BlockOp(p, Role.FACADE_SECONDARY, Facing.NORTH, Variant.NONE));
            }
        }

        /** Крыльцо и навесные элементы входной группы; центральная колонка двери остаётся свободной. */
        void porch() {
            switch (hs) {
                case RANCH -> veranda();
                case JAPANESE -> deck();
                case SIDING, SCANDINAVIAN, BRICK -> EntrancePorches.place(grid, false,
                        spec.variability() == Variability.STRICT ? 0 : spec.seed(), 0, doorX, d - 1,
                        Facing.SOUTH, f + 1, m);
                case MODERN_CUBE -> {
                    stoop(doorX - 1, doorX + 1, 2);
                    for (int x = doorX - 2; x <= doorX + 2; x++) {
                        for (int z = d; z <= d + 1; z++) {
                            body(x, f + 3, z, Role.ROOF_TRIM);
                        }
                    }
                }
                case IZBA -> {
                    stoop(doorX - 1, doorX + 1, 3);
                    for (int x : new int[] {doorX - 1, doorX + 1}) {
                        for (int y = f + 1; y <= f + 3; y++) {
                            body(x, y, d + 2, Role.INTERIOR_RAILING);
                        }
                    }
                    for (int x = doorX - 1; x <= doorX + 1; x++) {
                        for (int z = d; z <= d + 2; z++) {
                            body(x, f + 4, z, Role.ROOF_TRIM);
                        }
                    }
                }
                case MEDITERRANEAN -> {
                    stoop(doorX - 1, doorX + 1, 2);
                    for (int x : new int[] {doorX - 1, doorX + 1}) {
                        for (int y = f + 1; y <= f + 3; y++) {
                            body(x, y, d + 1, Role.STRUCTURE);
                        }
                    }
                    for (int x = doorX - 1; x <= doorX + 1; x++) {
                        body(x, f + 4, d, Role.ROOF_TRIM); // козырёк доходит до стены
                        body(x, f + 4, d + 1, Role.ROOF_TRIM);
                    }
                }
            }
        }

        /** Площадка из плит перед дверью на глубину depthZ блоков. */
        void stoop(int x0, int x1, int depthZ) {
            for (int x = Math.max(0, x0); x <= Math.min(w - 1, x1); x++) {
                for (int z = d; z < d + depthZ; z++) {
                    put(m + x, f, m + z, Role.SILL, Facing.NORTH, Variant.SLAB_TOP);
                }
            }
        }

        /**
         * Японский дом по образцам игрока: энгава — помост вокруг дома на уровне пола с перилами и столбами под навесом,
         * ступени по центру фасада, кадки с зеленью у лестницы, а у многоэтажных домов — козырьки между ярусами (мокоси).
         */
        void deck() {
            int reach = 3;
            // спереди помост доходит до линии перил (d + 2): за ней сразу ступени, без пустого блока между ними и помостом
            for (int x = -reach + 1; x < w + reach - 1; x++) {
                for (int z = -reach + 1; z < d + reach; z++) {
                    boolean inside = x >= 0 && x < w && z >= 0 && z < d;
                    boolean front = z >= d;
                    boolean ring = x < 0 || x >= w || z < 0 || z >= d;
                    if (inside || !ring) {
                        continue;
                    }
                    // с боков и сзади помост уже: 2 блока, спереди — на всю глубину
                    boolean narrow = !front && (x < -1 || x > w || z < -1);
                    if (narrow) {
                        continue;
                    }
                    put(m + x, f, m + z, Role.SILL, Facing.NORTH, Variant.SLAB_TOP);
                }
            }
            int x0 = -1, x1 = w, zFront = d + 2, zBack = -1;
            // перила по внешнему краю помоста, кроме проёма у лестницы
            for (int x = x0; x <= x1; x++) {
                boolean gap = Math.abs(x - doorX) <= 1;
                if (!gap) {
                    body(x, f + 1, zFront, Role.INTERIOR_RAILING);
                }
                body(x, f + 1, zBack, Role.INTERIOR_RAILING);
            }
            for (int z = zBack; z <= zFront; z++) {
                body(x0, f + 1, z, Role.INTERIOR_RAILING);
                body(x1, f + 1, z, Role.INTERIOR_RAILING);
            }
            // столбы под навесом: по углам помоста и через каждые ~7 блоков по фасаду
            List<int[]> posts = new ArrayList<>();
            posts.add(new int[] {x0, zFront});
            posts.add(new int[] {x1, zFront});
            posts.add(new int[] {x0, zBack});
            posts.add(new int[] {x1, zBack});
            for (int x = x0 + 7; x < x1 - 2; x += 7) {
                if (Math.abs(x - doorX) > 1) {
                    posts.add(new int[] {x, zFront});
                }
            }
            int postTop = f + Math.max(3, fh - 1);
            for (int[] p : posts) {
                for (int y = f + 1; y <= postTop; y++) {
                    body(p[0], y, p[1], Role.STRUCTURE);
                }
            }
            // ступени по центру фасада и кадки с зеленью по сторонам
            for (int x = doorX - 1; x <= doorX + 1; x++) {
                put(m + x, f, m + zFront + 1, Role.PORCH_STAIRS, Facing.NORTH, Variant.NONE);
            }
            for (int x : new int[] {doorX - 2, doorX + 2}) {
                body(x, f + 1, d, Role.YARD_LEAVES);
            }
            // мокоси: у верхних этажей козырёк по периметру — ступени, опускающиеся наружу
            for (int k = 1; k < floors; k++) {
                int y = f + k * fh;
                for (int x = -2; x <= w + 1; x++) {
                    for (int z = -2; z <= d + 1; z++) {
                        boolean inside = x >= 0 && x < w && z >= 0 && z < d;
                        int dist = Math.max(Math.max(-x, x - (w - 1)), Math.max(-z, z - (d - 1)));
                        if (inside || dist < 1 || dist > 2) {
                            continue;
                        }
                        Facing toward = x < 0 && Math.abs(x) >= Math.abs(z - (d - 1) / 2.0) ? Facing.EAST
                                : x > w - 1 && x - (w - 1) >= Math.abs(z - (d - 1) / 2.0) ? Facing.WEST
                                : z < 0 ? Facing.SOUTH : Facing.NORTH;
                        putIfFree(m + x, y - (dist - 1), m + z, Role.ROOF_STAIRS, toward, Variant.NONE);
                    }
                }
            }
        }

        /** Веранда ранчо: помост по фасаду, стойки через четыре блока и односкатный навес. */
        void veranda() {
            for (int x = t; x < w - t; x++) {
                for (int z = d; z < d + 3; z++) {
                    put(m + x, f, m + z, Role.SILL, Facing.NORTH, Variant.SLAB_TOP);
                }
                if (x == t || x == w - t - 1 || ((x - t) % 4 == 0 && Math.abs(x - doorX) > 1)) {
                    for (int y = f + 1; y < f + fh; y++) {
                        putIfFree(m + x, y, m + d + 2, Role.STRUCTURE);
                    }
                }
                int eave = f + fh;
                putIfFree(m + x, eave, m + d + 2, Role.ROOF_STAIRS, Facing.NORTH, Variant.NONE);
                putIfFree(m + x, eave, m + d + 1, Role.ROOF_TRIM);
                putIfFree(m + x, eave + 1, m + d + 1, Role.ROOF_STAIRS, Facing.NORTH, Variant.NONE);
                putIfFree(m + x, eave, m + d, Role.ROOF_TRIM);
                putIfFree(m + x, eave + 1, m + d, Role.ROOF_BLOCK);
            }
        }

        void putIfFree(int px, int py, int pz, Role role) {
            putIfFree(px, py, pz, role, Facing.NORTH, Variant.NONE);
        }

        void putIfFree(int px, int py, int pz, Role role, Facing facing, Variant variant) {
            Pos p = new Pos(px, py, pz);
            cells.putIfAbsent(p, new BlockOp(p, role, facing, variant));
        }

        /** Входная дверь: внешний блок стены — дверь, при толстых стенах дальше внутрь — проход. */
        void mainDoor() {
            int y1 = f + 1;
            Facing inward = Face.FRONT.outward.opposite();
            boolean inLoggia = lgA >= 0 && doorX >= lgA && doorX <= lgB;
            // в лоджии дверь стоит в глубине; при толстых стенах дверь уходит в нишу с откосами
            int q = inLoggia ? -t : -(t - 1);
            onFace(Face.FRONT, doorX, q, y1, Role.DOOR, inward, Variant.DOOR_LOWER);
            onFace(Face.FRONT, doorX, q, y1 + 1, Role.DOOR, inward, Variant.DOOR_UPPER);
            if (!inLoggia) {
                for (int p = 0; p < t - 1; p++) {
                    onFace(Face.FRONT, doorX, -p, y1, Role.AIR);
                    onFace(Face.FRONT, doorX, -p, y1 + 1, Role.AIR);
                    for (int side : new int[] {doorX - 1, doorX + 1}) {
                        for (int y = y1; y <= y1 + 2; y++) {
                            reveal(Face.FRONT, side, p, y, Role.FACADE_SECONDARY, Variant.NONE);
                        }
                    }
                    reveal(Face.FRONT, doorX, p, y1 + 2, Role.FACADE_SECONDARY, Variant.NONE);
                }
            }
        }

        // --- фасадные элементы: балконы, кондиционеры, декор
        /** Какие пролёты вообще могут получить балкон; шанс (balconyChance) прореживает этот набор. */
        private boolean balconyEligible(BalconyPattern pattern, int storey, int index) {
            if (storey < 1) {
                return false;
            }
            return switch (pattern) {
                case NONE -> false;
                case ALL, RANDOM -> true;
                case CHECKER -> ((storey + index) & 1) == 0;
                case COLUMNS -> (index & 1) == 0;
                case ROWS -> (storey & 1) == 1;
            };
        }

        void facadeElements() {
            // строгий типовой режим: элементы фасада одинаковы при любом seed
            SeedStreams streams = new SeedStreams(spec.variability() == Variability.STRICT ? 0 : spec.seed());
            SplittableRandom balconyRnd = streams.stream(StreamId.BALCONIES);
            SplittableRandom decorRnd = streams.stream(StreamId.DECOR);
            List<Bay> bays = new ArrayList<>();
            for (Face face : Face.values()) {
                WindowLayout lay = layouts[face.ordinal()];
                if (lay == null) {
                    continue;
                }
                for (int k = 0; k < floors; k++) {
                    for (int i = 0; i < lay.count(); i++) {
                        // обе величины берутся всегда, чтобы настройки одной подсистемы не сдвигали другую
                        double chance = balconyRnd.nextDouble();
                        double side = balconyRnd.nextDouble();
                        double rd = decorRnd.nextDouble();
                        if (doorBlocksBay(face, k, lay, i)) {
                            continue;
                        }
                        boolean balcony = (face == Face.FRONT || face == Face.BACK)
                                && balconyEligible(spec.balconies(), k, i)
                                && chance < FacadeRates.balconyProbability(spec.balconyChance());
                        boolean ac = !balcony && rd < FacadeRates.acProbability(spec.acDensity());
                        boolean plain = !balcony && !ac;
                        int doorOffset = (lay.width() >= 2 && side < 0.5) ? 1 : 0;
                        bays.add(new Bay(face, k, i, lay, balcony, ac,
                                plain && spec.decor() != DecorStyle.NONE,
                                plain && spec.decor() == DecorStyle.FRAMES, doorOffset));
                    }
                }
            }
            // порядок записи: декор, кондиционеры, балконы (поздние перекрывают ранние)
            for (Bay b : bays) {
                if (b.sill()) {
                    emitSill(b);
                }
            }
            for (Bay b : bays) {
                if (b.ac()) {
                    // внешний блок: железный блок под окном и железный люк на нём
                    int s = f + b.storey() * fh;
                    onFace(b.face(), b.start(t), 2 - t, s + 1, Role.AC_UNIT);
                    onFace(b.face(), b.start(t), 2 - t, s + 2, Role.AC_VENT, b.face().outward, Variant.TRAPDOOR_BOTTOM);
                }
            }
            for (Bay b : bays) {
                if (b.balcony()) {
                    emitBalcony(b);
                }
            }
        }

        void emitSill(Bay b) {
            int s = f + b.storey() * fh;
            int a0 = b.start(t);
            for (int a = a0; a < a0 + b.layout().width(); a++) {
                onFace(b.face(), a, 2 - t, s + 1, Role.SILL, Facing.NORTH, Variant.SLAB_TOP);
                if (b.lintel()) {
                    onFace(b.face(), a, 2 - t, s + hiRow() + 1, Role.SILL, Facing.NORTH, Variant.SLAB_BOTTOM);
                }
            }
        }

        /**
         * Балкон: дверь вместо окна (в пролёте шириной 2 — окно и дверь, сторона двери случайная),
         * пол из плит вровень с перекрытием (верхняя половина блока) на глубину balconyDepth,
         * ограждение высотой 1 по внешнему краю и бокам. Ограждение никогда не стоит перед дверью
         * (глубина балкона >= 2). Все блоки балкона имеют общий ключ, поэтому решётка (железная или медная),
         * плиты и дверь выбираются из вариантов палитры один раз на весь балкон.
         */
        void emitBalcony(Bay b) {
            if (t >= 3) {
                emitLoggia(b);
                return;
            }
            int bd = spec.balconyDepth();
            int s = f + b.storey() * fh;
            int key = b.key();
            int a0 = b.start(t) - 1;
            int a1 = b.start(t) + b.layout().width();
            // пол в нише толстой стены (q ≤ 0), площадка и ограждение — по образцам игрока, один вид на дом
            for (int a = a0; a <= a1; a++) {
                for (int q = 2 - t; q <= 0; q++) {
                    onFaceKeyed(b.face(), a, q, s, Role.BALCONY_FLOOR, Facing.NORTH, Variant.SLAB_TOP, key);
                }
            }
            Face face = b.face();
            BalconyKit.build(new BalconyKit.Sink() {
                public BlockOp get(int x, int y, int z) {
                    return cells.get(new Pos(x, y, z));
                }

                public void put(int x, int y, int z, Role role, Facing facing, Variant variant, int k) {
                    putKeyed(x, y, z, role, facing, variant, k);
                }

                public void remove(int x, int y, int z) {
                    cells.remove(new Pos(x, y, z));
                }
            }, new BalconyKit.Axes() {
                public int x(int a, int q) {
                    return m + face.x(a, q, w, d);
                }

                public int z(int a, int q) {
                    return m + face.z(a, q, w, d);
                }

                public Facing out() {
                    return face.outward;
                }
            }, BalconyKit.Style.pick(spec.variability() == Variability.STRICT ? 0 : spec.seed(), false),
                    a0, a1, bd, s, fh, key);
            Facing inward = b.face().outward.opposite();
            int door = b.start(t) + b.doorOffset();
            // дверь стоит у внутренней грани стены, снаружи остаётся ниша
            onFaceKeyed(b.face(), door, -(t - 1), s + 1, Role.BALCONY_DOOR, inward, Variant.DOOR_LOWER, key);
            onFaceKeyed(b.face(), door, -(t - 1), s + 2, Role.BALCONY_DOOR, inward, Variant.DOOR_UPPER, key);
            for (int p = 0; p < t - 1; p++) {
                onFace(b.face(), door, -p, s + 1, Role.AIR);
                onFace(b.face(), door, -p, s + 2, Role.AIR);
            }
        }

        /**
         * Закрытая лоджия (толщина стен 3): вместо выносного балкона — ниша в толще стены, закрытая снаружи остеклением,
         * дверь стоит у внутренней грани.
         */
        void emitLoggia(Bay b) {
            int s = f + b.storey() * fh;
            int key = b.key();
            int a0 = b.start(t);
            Facing inward = b.face().outward.opposite();
            int door = a0 + b.doorOffset();
            for (int a = a0; a < a0 + b.layout().width(); a++) {
                for (int p = 0; p < t - 1; p++) {
                    for (int dy = 1; dy <= hiRow(); dy++) {
                        onFace(b.face(), a, -p, s + dy, Role.AIR);
                    }
                }
            }
            onFaceKeyed(b.face(), door, -(t - 1), s + 1, Role.BALCONY_DOOR, inward, Variant.DOOR_LOWER, key);
            onFaceKeyed(b.face(), door, -(t - 1), s + 2, Role.BALCONY_DOOR, inward, Variant.DOOR_UPPER, key);
            for (int a = a0; a < a0 + b.layout().width(); a++) {
                for (int dy = 1; dy <= hiRow(); dy++) {
                    onFace(b.face(), a, 0, s + dy, Role.WINDOW);
                }
            }
        }

        /**
         * Рельеф глубоких стен (толщина 2–3): сама стена вынесена в глубину алгоритмом WallDepth, здесь остаётся ступенчатый карниз под кровлей.
         */
        void relief() {
            if (t < 2) {
                return;
            }
            // ступенчатый карниз под кровлей
            for (int x = -1; x <= w; x++) {
                for (int z = -1; z <= d; z++) {
                    boolean outside = x < 0 || x >= w || z < 0 || z >= d;
                    boolean ring = outside && x >= -1 && x <= w && z >= -1 && z <= d;
                    if (ring) {
                        putIfFree(m + x, top, m + z, Role.ROOF_TRIM);
                    }
                }
            }
        }

        /** Выступающий элемент рельефа: не заменяет балконы, двери и прочее уже поставленное. */
        void reliefPut(Face face, int a, int q, int y, Role role, Variant variant) {
            putIfFree(m + face.x(a, q, w, d), y, m + face.z(a, q, w, d), role, Facing.NORTH, variant);
        }

        /** Скатные крыши, кроме классической двускатной: односкатная, вальмовая, мансардная и составные. */
        void otherRoof() {
            RoofShape shape = spec.roofShape();
            UrbanRoofs.Rect r = new UrbanRoofs.Rect(0, w - 1, 0, d - 1);
            if (shape == RoofShape.SHED || shape == RoofShape.HIP || shape == RoofShape.MANSARD || RoofLevels.handles(shape)) {
                UrbanRoofs.pitched(grid, shape, r, top, 1, o);
                return;
            }
            boolean ridgeX = w >= d;
            int ax0 = -o, ax1 = w - 1 + o, az0 = -o, az1 = d - 1 + o;
            int cross = (ridgeX ? d : w) + 2 * o;
            int len = (ridgeX ? w : d) + 2 * o;
            int low = Math.max(1, ((cross - 1) / 2) / 2);
            int cw = Math.max(5, cross * 2 / 3);
            IntBinaryOperator level = (x, z) -> {
                int cr = ridgeX ? Math.min(z - az0, az1 - z) : Math.min(x - ax0, ax1 - x);
                int aStart = ridgeX ? x - ax0 : z - az0;
                int aEnd = ridgeX ? ax1 - x : az1 - z;
                return switch (shape) {
                    case HALF_HIP_GABLE -> Math.min(cr, Math.min(aStart, aEnd) + low);
                    case HALF_HIP_FOUR -> Math.min(cr, Math.min(aStart, aEnd + low));
                    default -> {
                        int a = aStart - (len - cw) / 2;
                        int wing = a >= 0 && a < cw ? Math.min(a, cw - 1 - a) : -1;
                        yield Math.max(cr, wing);
                    }
                };
            };
            UrbanRoofs.leveled(grid, r, top, o, level, this::inRing);
        }

        /** Загнутые углы японского карниза: на каждом углу свеса крыши плита вылетает наружу и приподнята (по образцам игрока). */
        void eaveTips() {
            if (hs != HouseStyle.JAPANESE || !gable || o < 2) {
                return;
            }
            int y0 = top + 1;
            for (int sx = -1; sx <= 1; sx += 2) {
                for (int sz = -1; sz <= 1; sz += 2) {
                    int cx = sx < 0 ? -o : w - 1 + o, cz = sz < 0 ? -o : d - 1 + o;
                    // свес не выходит за план: m >= o + 1 у японского дома
                    putIfFree(m + cx + sx, y0, m + cz, Role.ROOF_BLOCK, Facing.NORTH, Variant.SLAB_BOTTOM);
                    putIfFree(m + cx, y0, m + cz + sz, Role.ROOF_BLOCK, Facing.NORTH, Variant.SLAB_BOTTOM);
                    putIfFree(m + cx + sx, y0 + 1, m + cz + sz, Role.ROOF_BLOCK, Facing.NORTH, Variant.SLAB_BOTTOM);
                }
            }
        }

        void roof() {
            // Силуэт крыши остаётся управляемым настройкой «Форма крыши», а стиль
            // задаёт характер карниза и архитектурных акцентов.
            int y0 = top + 1;
            if (!gable) {
                if (hs == HouseStyle.MODERN_CUBE) {
                    // козырёк плоской кровли: плита выступает за стены на блок
                    for (int x = -1; x <= w; x++) {
                        for (int z = -1; z <= d; z++) {
                            body(x, top, z, Role.ROOF_TRIM);
                        }
                    }
                    return;
                }
                for (int x = 0; x < w; x++) {
                    for (int z = 0; z < d; z++) {
                        if (inRing(x, z)) {
                            body(x, y0, z, Role.ROOF_TRIM); // парапет
                        }
                    }
                }
                // свес плоской кровли: плита за парапетом; у глубоких стен первый блок уже занят карнизом рельефа
                if (o > 0) {
                    UrbanRoofs.eaves(grid, new UrbanRoofs.Rect(0, w - 1, 0, d - 1), top,
                            (x, z) -> x >= 0 && x < w && z >= 0 && z < d, o + (t >= 2 ? 1 : 0));
                }
                return;
            }
            if (spec.roofShape() != RoofShape.GABLE) {
                otherRoof();
                return;
            }
            boolean ridgeX = w >= d;
            int len = (ridgeX ? w : d) + 2 * o;
            int span = (ridgeX ? d : w) + 2 * o;
            for (int a = 0; a < len; a++) {
                for (int c = 0; c < span; c++) {
                    int h = Math.min(c, span - 1 - c);
                    int px = ro + (ridgeX ? a : c);
                    int pz = ro + (ridgeX ? c : a);
                    if (2 * c == span - 1) {
                        put(px, y0 + h - 1, pz, Role.ROOF_BLOCK, Facing.NORTH, Variant.NONE); // конёк
                    } else {
                        boolean low = c < span - 1 - c;
                        Facing up = ridgeX ? (low ? Facing.SOUTH : Facing.NORTH)
                                           : (low ? Facing.EAST : Facing.WEST);
                        put(px, y0 + h, pz, Role.ROOF_STAIRS, up, Variant.NONE);
                    }
                }
            }
            // стены под скатами и фронтоны: кольцо стен поднимается до нижней грани ступеней
            for (int x = 0; x < w; x++) {
                for (int z = 0; z < d; z++) {
                    if (!inRing(x, z)) {
                        continue;
                    }
                    int c = ridgeX ? o + z : o + x;
                    int h = Math.min(c, span - 1 - c);
                    int roofLayer = (2 * c == span - 1) ? h - 1 : h; // конёк лежит на слой ниже ступеней
                    for (int y = y0; y < y0 + roofLayer; y++) {
                        body(x, y, z, Role.FACADE_PRIMARY);
                    }
                }
            }
            if (hs == HouseStyle.SIDING) {
                atticWindows(ridgeX, span);
            }
            if (hs == HouseStyle.SCANDINAVIAN) {
                glazedGables(ridgeX, span);
            }
        }

        /**
         * Скандинавский фронтон (по образцам игрока): треугольник под скатами целиком остеклён, через каждые два стекла —
         * вертикальный импост. Глухими остаются крайние столбцы и верхний ряд под ступенями кровли.
         */
        void glazedGables(boolean ridgeX, int span) {
            int y0 = top + 1;
            int along = ridgeX ? d : w;
            for (int end = 0; end < 2; end++) {
                for (int p = 1; p < along - 1; p++) {
                    int c = o + p;
                    int h = Math.min(c, span - 1 - c);
                    int roofLayer = (2 * c == span - 1) ? h - 1 : h;
                    for (int y = y0; y < y0 + roofLayer - 1; y++) {
                        for (int q = 0; q < t; q++) {
                            int x = ridgeX ? (end == 0 ? q : w - 1 - q) : p;
                            int z = ridgeX ? p : (end == 0 ? q : d - 1 - q);
                            // при толстой стене стекло у внутренней грани, снаружи ниша; импост — на всю толщину
                            body(x, y, z, p % 3 == 0 ? Role.STRUCTURE : q == t - 1 ? Role.WINDOW : Role.AIR);
                        }
                    }
                }
            }
        }

        /** Чердак сайдингового дома: окно в рамке по центру каждого фронтона, где под скатом хватает высоты. */
        void atticWindows(boolean ridgeX, int span) {
            int c0 = (span - 1) / 2;
            int p = c0 - o;
            int y0 = top + 1;
            int roofLayer = Math.min(c0, span - 1 - c0) - ((span & 1) == 1 ? 1 : 0);
            if (roofLayer < 3 || p < 1 || p >= (ridgeX ? d : w) - 1) {
                return;
            }
            int rows = roofLayer >= 5 ? 2 : 1;
            for (int end = 0; end < 2; end++) {
                for (int q = 0; q < t; q++) {
                    int x = ridgeX ? (end == 0 ? q : w - 1 - q) : p;
                    int z = ridgeX ? p : (end == 0 ? q : d - 1 - q);
                    for (int r = 0; r < rows; r++) {
                        body(x, y0 + 1 + r, z, Role.WINDOW);
                    }
                    for (int s = -1; s <= 1; s += 2) {
                        for (int r = 0; r < rows; r++) {
                            body(x + (ridgeX ? 0 : s), y0 + 1 + r, z + (ridgeX ? s : 0), Role.FACADE_SECONDARY);
                        }
                    }
                }
            }
        }

        /** У избы всегда один кирпичный дымоход: столб над коньком, ближе к торцу кровли. */
        /**
         * Свес верхних этажей (как у северных и средневековых домов): по периметру на уровне перекрытия идёт балка,
         * выступающая на блок, под ней через каждые четыре блока стоят ступени-кронштейны вверх ногами.
         */
        void jetty() {
            for (int k = 1; k < floors; k++) {
                int y = f + k * fh;
                for (int x = -1; x <= w; x++) {
                    for (int z = -1; z <= d; z++) {
                        if (x >= 0 && x < w && z >= 0 && z < d) {
                            continue;
                        }
                        boolean sideX = x < 0 || x >= w, sideZ = z < 0 || z >= d;
                        putIfFree(m + x, y, m + z, Role.FACADE_SECONDARY, Facing.NORTH, Variant.NONE);
                        boolean along = (sideX ? z : x) % 4 == 0;
                        if (along && !(sideX && sideZ)) {
                            Facing out = x < 0 ? Facing.WEST : x >= w ? Facing.EAST : z < 0 ? Facing.NORTH : Facing.SOUTH;
                            putIfFree(m + x, y - 1, m + z, Role.ROOF_STAIRS, out.opposite(), Variant.STAIRS_TOP);
                        }
                    }
                }
            }
        }

        void chimney() {
            if (hs != HouseStyle.IZBA && hs != HouseStyle.SCANDINAVIAN) {
                return;
            }
            boolean ridgeX = w >= d;
            int cx = ridgeX ? Math.max(t + 1, Math.min(w - t - 2, w * 3 / 10)) : (w - 1) / 2;
            int cz = ridgeX ? (d - 1) / 2 : Math.max(t + 1, Math.min(d - t - 2, d * 3 / 10));
            int px = m + cx, pz = m + cz;
            int highest = top + 1;
            for (BlockOp op : cells.values()) {
                if (op.pos().x() == px && op.pos().z() == pz && op.role() != Role.AIR) {
                    highest = Math.max(highest, op.pos().y());
                }
            }
            for (int y = top + 1; y <= highest + 2; y++) {
                put(px, y, pz, y == highest + 2 && hs == HouseStyle.SCANDINAVIAN ? Role.FACADE_SECONDARY : Role.FOUNDATION, Facing.NORTH, Variant.NONE);
            }
        }

        /** Прямой лестничный марш из ступеней у стены за входом; перекрытие вскрыто над последними ступенями. */
        void stairs() {
            if (floors < 2) {
                return;
            }
            Stairwell.Spot spot = Stairwell.find(Stairwell.awayFromDoors((x, z) -> x >= t && x < w - t && z >= t && z < d - t,
                    Stairwell.doorColumns(cells.values(), m)), w, d, fh, doorX, d - 1 - t, Stairwell.seedOf(spec));
            Stairwell.Sink sink = new Stairwell.Sink() {
                public void put(int x, int y, int z, Role role, Facing facing, Variant variant) {
                    Builder.this.put(m + x, y, m + z, role, facing, variant);
                }

                public void remove(int x, int y, int z) {
                    cells.remove(new Pos(m + x, y, m + z));
                }
            };
            if (spot == null) {
                // очень маленький дом: марш негде поставить — вертикальная лестница у стены без окон
                Stairwell.ladderInstead(sink, (x, y, z) -> {
                    BlockOp o = cells.get(new Pos(m + x, y, m + z));
                    return o == null ? null : o.role();
                }, (x, z) -> x >= t && x < w - t && z >= t && z < d - t, Stairwell.doorColumns(cells.values(), m),
                        k -> f + k * fh, floors, w, d);
                return;
            }
            Stairwell.build(sink, spot, k -> f + k * fh, fh, floors);
        }

        /** Очистка внутреннего объёма этажей (рельеф, трава) там, где нет блоков плана. */
        void clearInterior() {
            for (int y = f + 1; y < top; y++) {
                for (int x = t; x < w - t; x++) {
                    for (int z = t; z < d - t; z++) {
                        Pos p = new Pos(m + x, y, m + z);
                        if (!cells.containsKey(p)) {
                            cells.put(p, new BlockOp(p, Role.AIR, Facing.NORTH, Variant.NONE));
                        }
                    }
                }
            }
        }
    }
}
