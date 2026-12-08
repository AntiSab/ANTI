package dev.anti.architecture;

import dev.anti.architecture.StyleProfile.BalconyKind;
import dev.anti.architecture.StyleProfile.BayLayout;
import dev.anti.architecture.UrbanRoofs.Parapet;
import dev.anti.architecture.UrbanRoofs.Rect;
import dev.anti.config.BalconyPattern;
import dev.anti.config.BuildingSpec;
import dev.anti.config.BuildingStyle;
import dev.anti.config.CornerCut;
import dev.anti.config.BuildingType;
import dev.anti.config.CornerStyle;
import dev.anti.config.DecorStyle;
import dev.anti.config.EndWall;
import dev.anti.config.FacadeMode;
import dev.anti.config.FootprintShape;
import dev.anti.config.InteriorMode;
import dev.anti.config.Sculpt;
import dev.anti.config.RoofPitch;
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
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;

/**
 * Многоэтажные городские здания: панельный дом и современная башня. Не знает о Minecraft.
 *
 * Здание строится от плана, а не от материалов: стиль ({@link StyleProfile}) задаёт ритм и форму пролётов,
 * тип балконов, эркеры, ставни, цоколь, карниз, крыльцо, секции таунхаусов и открытый первый этаж,
 * а палитра потом только красит роли.
 *
 * Вертикальная схема (локальный y; f — глубина фундамента, base = f + raise — отметка пола первого этажа):
 *  y in [0,base)         фундамент и цоколь (кольцо под стенами)
 *  y = base + k*FH       перекрытие k (k = 0 — пол первого этажа, k = floors — потолок последнего)
 *  y in (s_k, s_k+FH)    стены этажа k
 * Фасад состоит из участков стен (Seg): прямые отрезки наружной стены одного направления на одном этаже.
 * Это позволяет единообразно обрабатывать Г-образные планы, подиум, две башни и секции таунхаусов.
 * Каждому пролёту (участок, этаж, номер) сопоставляется один элемент по приоритету:
 * балкон, эркер, кондиционер, подоконник. Случайность разделена по потокам: окна, балконы, декор, кровля.
 */
abstract class UrbanStrategy implements BuildingStrategy {
    private final BuildingType type;
    private final boolean tower;

    UrbanStrategy(BuildingType type, boolean tower) {
        this.type = type;
        this.tower = tower;
    }

    @Override
    public BuildingType type() {
        return type;
    }

    /**
     * Квартиры панельного дома: только здесь встречается санузел с двумя туалетами и двумя раковинами. В новостройках
     * (высотки, современный европейский стиль) и таунхаусах такого образца нет.
     */
    static boolean panelFlats(BuildingSpec s) {
        return s.type() == BuildingType.PANEL_BLOCK && s.buildingStyle() != BuildingStyle.TOWNHOUSES
                && s.buildingStyle() != BuildingStyle.EUROPEAN_MODERN;
    }

    /** Таунхаус: каждый вход — отдельный дом на все этажи, без квартир и подъездов. */
    static boolean townhouse(BuildingSpec s) {
        return s.type() == BuildingType.PANEL_BLOCK && s.buildingStyle() == BuildingStyle.TOWNHOUSES;
    }

    @Override
    public BuildingPlan plan(BuildingSpec spec) {
        if (spec.type() != type) {
            throw new IllegalArgumentException("Не тот тип здания: " + spec.type());
        }
        BuildingSpec checked = CheckedSpec.require(spec);
        BuildingPlan plan = new Builder(checked).build();
        return Glazing.apply(plan, checked);
    }

    /** Клетка рядом с дверью (обычной или балконной): перед ней ничего не ставим. */
    private static boolean nearDoor(PlanGrid g, int x, int y, int z) {
        for (Facing f : Facing.SIDES) {
            BlockOp n = g.get(x + f.dx, y, z + f.dz);
            if (n != null && n.role().kind() == dev.anti.core.BlockKind.DOOR) {
                return true;
            }
        }
        return false;
    }

    /** Участок наружной стены: направление наружу, линия (x или z наружного блока), диапазон вдоль стены, этаж. */
    private record Seg(Facing out, int line, int a0, int a1, int k) {
        boolean alongX() {
            return out == Facing.NORTH || out == Facing.SOUTH;
        }

        int len() {
            return a1 - a0 + 1;
        }

        /** Координата x клетки: a вдоль стены, q от наружной грани (q &gt; 0 наружу, q &lt; 0 вглубь стены). */
        int x(int a, int q) {
            return switch (out) {
                case NORTH, SOUTH -> a;
                case EAST -> line + q;
                case WEST -> line - q;
            };
        }

        int z(int a, int q) {
            return switch (out) {
                case SOUTH -> line + q;
                case NORTH -> line - q;
                case EAST, WEST -> a;
            };
        }
    }

    /** Пролёт: элемент фасада на одном участке стены и этаже. */
    private record Bay(Seg seg, int idx, int first, int last, List<Integer> windowCols, int doorCol,
                       boolean balcony, boolean oriel, boolean ac, boolean plain, boolean pole) {
        int key() {
            return 1 + seg.out().ordinal() * 100_000 + seg.k() * 1_000 + idx;
        }
    }

    /** Порядок обхода граней наружной стены: ближайшая грань задаёт и направление, и слой стены — менять порядок нельзя.
     *  Массив статический: faceDir/layerFromFace вызывают на каждую клетку стены каждого этажа. */
    private static final Facing[] FACE_ORDER = {Facing.SOUTH, Facing.NORTH, Facing.EAST, Facing.WEST};

    private final class Builder {
        final BuildingSpec s;
        final int w, d, f, fh, t, floors, raise, base, top, margin, bd;
        final StyleProfile prof;
        final PlanGrid g;
        final UrbanEntranceKit entranceKit;
        final UrbanCrowns crowns;
        final SeedStreams streams;
        final SplittableRandom layoutRnd;
        final int[] unitEdges;     // колонки общих стен секций (пусто, если здание не делится)
        final int[] setback;       // отступ фасада каждой секции таунхауса назад, блоков
        final Sculpt.Shape sh;     // вылепленный контур по этажам (null — обычная форма)
        final boolean modular;     // длинный дом делится на секции со ступенчатым фасадом и разной высотой кровли
        int dFront;                // линия z+1 фасада текущего входа (секции могут стоять с разным вылетом)
        final int rowLo, rowHi;    // ряды окна от перекрытия этажа: от rowLo до rowHi включительно
        final boolean compactWindows; // хрущёвка с окнами 2×2 или 2×3
        // углы плана: из меню; у османа при прямых углах в половине домов передние углы срезаны (по фото игрока)
        final CornerStyle cornerStyle;
        final int cornerRadius, cornerMask;
        final boolean hausChamfer;
        List<Integer> entrances;   // положения входов по x на главном фасаде
        List<Stairwell.Spot> stairSpots = List.of(); // лестницы подъездов: выбираются до фасада, балконы им уступают
        boolean canopy;
        /** Вид балконов по образцам игрока: один на здание (панельки — «алмазный» набор). */
        BalconyKit.Style balconyStyle = BalconyKit.Style.BARS;
        int variant;

        Builder(BuildingSpec spec) {
            s = spec;
            w = s.width();
            d = s.depth();
            f = s.foundationDepth();
            fh = s.floorHeight();
            t = s.wallThickness();
            floors = s.floors();
            bd = s.balconyDepth();
            boolean strict = s.variability() == Variability.STRICT;
            streams = new SeedStreams(strict ? 0 : s.seed());
            layoutRnd = new SeedStreams(strict ? 0 : s.seed()).stream(StreamId.LAYOUT);
            int count = StyleProfile.variantCount(s.buildingStyle());
            variant = count > 1 ? layoutRnd.nextInt(count) : 0;
            StyleProfile p = StyleProfile.of(s.buildingStyle(), variant);
            if (tower) {
                p = p.forTower();
            } else if (s.facadeMode() == FacadeMode.WINDOW_STRIPS) {
                p = p.asStrips();
            }
            prof = p;
            raise = prof.raise();
            base = f + raise;
            top = base + floors * fh;
            margin = Math.max(6, Math.max(bd + 2, raise + 4));
            g = new PlanGrid(w, d, margin);
            g.panel = panelFlats(s);
            entranceKit = new UrbanEntranceKit(g, base, w, t, fh);
            crowns = new UrbanCrowns(g, top, w, d, fh, tower);
            sh = s.sculpt() != null && !s.sculpt().isBlank() ? s.sculptOps().build(w, d, floors)
                    : tower && towerMass() ? TowerShapes.build(s.buildingStyle(), w, d, floors, s.floorHeight())
                    : s.shape().isLetter() && (s.shape() != FootprintShape.L_SHAPE || s.inset() > 0)
                    ? letterShape() : null;
            modular = type == BuildingType.PANEL_BLOCK && !tower && sh == null && s.shape() == FootprintShape.BOX
                    && s.buildingStyle() != BuildingStyle.TOWNHOUSES && w >= 60 && d >= 10;
            unitEdges = computeUnitEdges();
            setback = computeSetback();
            dFront = d;
            // доходный дом (по фото игрока): окно ниже этажа — над ним и под ним простенок для рамки с аркой и
            // подоконником; иначе боковины рамок соседних этажей сливаются в сплошные колонны
            boolean framed = s.buildingStyle() == BuildingStyle.TENEMENT && !tower && fh >= 5;
            // хрущёвка: в 70 % домов окна 2×2 или 2×3 (по пожеланию игрока) — не шире и не выше, даже у очень длинного дома
            long hs = (s.variability() == Variability.STRICT ? 0 : s.seed()) * 0x9E3779B97F4A7C15L + 0x4B4855L;
            hs ^= hs >>> 31;
            compactWindows = s.buildingStyle() == BuildingStyle.KHRUSHCHEV && !tower && fh >= 3
                    && s.facadeMode() != FacadeMode.WINDOW_STRIPS && Math.floorMod(hs, 10) < 7;
            int compactLo = fh >= 4 ? 2 : 1;
            int compactHi = Math.min(fh - 1, compactLo + 1 + (int) Math.floorMod(hs >>> 8, 2L));
            long hc = (s.variability() == Variability.STRICT ? 0 : s.seed()) * 0xBF58476D1CE4E5B9L + 0x4A55L;
            hc ^= hc >>> 29;
            hausChamfer = s.buildingStyle() == BuildingStyle.HAUSSMANN && !tower && s.cornerStyle() == CornerStyle.STRAIGHT
                    && s.shape() == FootprintShape.BOX && w >= 14 && d >= 10 && Math.floorMod(hc, 2L) == 0;
            cornerStyle = hausChamfer ? CornerStyle.CHAMFER : s.cornerStyle();
            cornerRadius = hausChamfer ? (Math.min(w, d) >= 16 ? 5 : 4) : s.cornerRadius();
            cornerMask = hausChamfer ? 12 : s.cornerMask(); // ЮВ и ЮЗ — углы на улицу
            rowHi = compactWindows ? compactHi : framed ? fh - 2 : fh - 1;
            rowLo = compactWindows ? compactLo : framed ? 2 : prof.tallWindows() || (Math.max(w, d) >= 60 && fh >= 3 && !tower) ? 1 : 2;
        }

        /** Буквенный контур; у кольца с двором на первом этаже пробит проезд-арка, выше этаж замкнут. */
        Sculpt.Shape letterShape() {
            int a = Footprints.armFor(w, d, t, s.inset());
            boolean[][] upper = Footprints.mask(s.shape(), w, d, a);
            boolean[][] arch = Footprints.archCells(s.shape(), w, d, a);
            if (arch == null || floors < 2) {
                return Sculpt.Shape.fromMask(upper, floors);
            }
            boolean[][] ground = new boolean[w][d];
            for (int x = 0; x < w; x++) {
                for (int z = 0; z < d; z++) {
                    ground[x][z] = upper[x][z] && !arch[x][z];
                }
            }
            return Sculpt.Shape.fromMasks(ground, upper, floors);
        }

        // ---------------------------------------------------------------- план этажа

        /** Принадлежит ли клетка плану этажа k (для крыши k = floors − 1). */
        boolean fp(int x, int z, int k) {
            return fpBase(x, z, k) && !CornerCut.removed(x, z, w, d, cornerStyle, cornerRadius, cornerMask);
        }

        boolean fpBase(int x, int z, int k) {
            if (x < 0 || z < 0 || x >= w || z >= d) {
                return false;
            }
            if (sh != null) {
                return sh.has(x, z, k);
            }
            if (z > d - 1 - setbackAt(x)) {
                return false;
            }
            FootprintShape shape = s.shape();
            switch (shape) {
                case L_SHAPE -> {
                    return x < Math.max(4, w * 2 / 3) || z < Math.max(4, d * 2 / 3);
                }
                case TWO_TOWERS -> {
                    int gap = Math.max(3, w / 6);
                    int half = (w - gap) / 2;
                    return x < half || x >= half + gap;
                }
                case PODIUM_TOWER -> {
                    if (k < Math.min(3, floors)) {
                        return true;
                    }
                    Rect r = towerRect();
                    return r.contains(x, z);
                }
                default -> {
                    return true;
                }
            }
        }

        Rect towerRect() {
            int tw = Math.max(10, w * 3 / 5);
            int td = Math.max(10, d * 3 / 5);
            int x0 = (w - tw) / 2, z0 = (d - td) / 2;
            return new Rect(x0, x0 + tw - 1, z0, z0 + td - 1);
        }

        /** Прямоугольники, из которых состоит верхний этаж (для скатных и ступенчатых крыш). */
        List<Rect> topRects() {
            return switch (s.shape()) {
                case PODIUM_TOWER -> List.of(towerRect());
                case TWO_TOWERS -> {
                    int gap = Math.max(3, w / 6);
                    int half = (w - gap) / 2;
                    yield List.of(new Rect(0, half - 1, 0, d - 1), new Rect(half + gap, w - 1, 0, d - 1));
                }
                default -> sh != null && towerMass() ? skyscraperTopRects() : List.of(new Rect(0, w - 1, 0, d - 1));
            };
        }

        /** Ограничивающие прямоугольники верхнего этажа небоскрёба: для башен-близнецов по одному на башню. */
        List<Rect> skyscraperTopRects() {
            int parts = s.buildingStyle() == BuildingStyle.TOWER_TWIN ? 2 : 1;
            List<Rect> out = new ArrayList<>();
            for (int part = 0; part < parts; part++) {
                int x0 = part * w / parts, x1 = (part + 1) * w / parts - 1;
                int minX = Integer.MAX_VALUE, maxX = -1, minZ = Integer.MAX_VALUE, maxZ = -1;
                for (int x = x0; x <= x1; x++) {
                    for (int z = 0; z < d; z++) {
                        if (fp(x, z, floors - 1)) {
                            minX = Math.min(minX, x);
                            maxX = Math.max(maxX, x);
                            minZ = Math.min(minZ, z);
                            maxZ = Math.max(maxZ, z);
                        }
                    }
                }
                if (maxX >= 0) {
                    out.add(new Rect(minX, maxX, minZ, maxZ));
                }
            }
            return out;
        }

        boolean exposed(int x, int z, int k, Facing dir) {
            return fp(x, z, k) && !fp(x + dir.dx, z + dir.dz, k);
        }

        /** Клетка в толще наружной стены (до t блоков от внешней грани) или общей стены секций. */
        boolean isWall(int x, int z, int k) {
            if (!fp(x, z, k)) {
                return false;
            }
            for (int n = 1; n <= t; n++) {
                if (!fp(x - n, z, k) || !fp(x + n, z, k) || !fp(x, z - n, k) || !fp(x, z + n, k)) {
                    return true;
                }
            }
            return isParty(x);
        }

        /** Колонки внутренних стен между подъездами панельного дома: на середине между соседними входами. */
        List<Integer> partitionXs() {
            List<Integer> out = new ArrayList<>();
            if (type != BuildingType.PANEL_BLOCK || tower || unitEdges.length >= 2 || entrances.size() < 2) {
                return out;
            }
            for (int i = 0; i + 1 < entrances.size(); i++) {
                int a = entrances.get(i), b = entrances.get(i + 1);
                if (b - a >= 10) { // ближе — лестничные клетки соседних подъездов не уместились бы по сторонам стены
                    out.add((a + b) / 2);
                }
            }
            return out;
        }

        /** Внутренняя стена между подъездами: на всех этажах от фасада до задней стены, без проёмов. */
        void partitions() {
            for (int x : partitionXs()) {
                for (int k = 0; k < floors; k++) {
                    int s0 = base + k * fh;
                    for (int z = 0; z < d; z++) {
                        if (!fp(x, z, k) || isWall(x, z, k)) {
                            continue;
                        }
                        if (nearDoor(g, x, s0 + 1, z)) {
                            // балконная дверь упёрлась в стену между подъездами: стена сплошная, дверь становится окном
                            for (Facing fc : Facing.values()) {
                                BlockOp n = g.get(x + fc.dx, s0 + 1, z + fc.dz);
                                if (n != null && n.role() == Role.BALCONY_DOOR) {
                                    g.put(x + fc.dx, s0 + 1, z + fc.dz, Role.WINDOW);
                                    g.put(x + fc.dx, s0 + 2, z + fc.dz, Role.WINDOW);
                                }
                            }
                        }
                        for (int y = s0 + 1; y < s0 + fh; y++) {
                            g.putIfFree(x, y, z, Role.FACADE_PRIMARY, Facing.NORTH, Variant.NONE, 0);
                        }
                    }
                }
            }
        }

        boolean isParty(int x) {
            for (int e : unitEdges) {
                if (e == x && e > 0 && e < w - 1) {
                    return true;
                }
            }
            return false;
        }

        /**
         * Отступы фасадов секций таунхауса: при толстых стенах (2–3) через секцию подъезд отступает назад на 1–2 блока,
         * чётность и величина выбираются из seed. Здание без секций стоит ровно.
         */
        int[] computeSetback() {
            int n = Math.max(1, unitEdges.length - 1);
            int[] sb = new int[n];
            if (type != BuildingType.PANEL_BLOCK || (s.buildingStyle() != BuildingStyle.TOWNHOUSES && !modular)
                    || unitEdges.length < 3) {
                return sb;
            }
            int maxBack = Math.min(2, d - 8);
            if (maxBack < 1) {
                return sb;
            }
            SplittableRandom rnd = new SplittableRandom(
                    (s.variability() == Variability.STRICT ? 0 : s.seed()) ^ 0x5DEECE66DL);
            int parity = rnd.nextInt(2);
            for (int i = 0; i < n; i++) {
                int amount = 1 + rnd.nextInt(maxBack);
                sb[i] = (i & 1) == parity ? amount : 0;
            }
            return sb;
        }

        /** Отступ фасада в колонке x; общая стена соседних секций берёт меньший отступ (выступающую секцию). */
        int setbackAt(int x) {
            if (unitEdges.length < 2) {
                return 0;
            }
            int best = Integer.MAX_VALUE;
            for (int i = 0; i + 1 < unitEdges.length; i++) {
                if (x >= unitEdges[i] && x <= unitEdges[i + 1]) {
                    best = Math.min(best, setback[i]);
                }
            }
            return best == Integer.MAX_VALUE ? 0 : best;
        }

        /** Линия z наружного блока главного фасада в колонке x. */
        int frontLine(int x) {
            if (sh != null) {
                for (int z = d - 1; z > 0; z--) {
                    if (fp(x, z, 0)) {
                        return z;
                    }
                }
                return 0;
            }
            return d - 1 - setbackAt(x);
        }

        int[] computeUnitEdges() {
            if ((prof.unitWidth() <= 0 && !modular) || sh != null) {
                return new int[0];
            }
            int minSpan = modular ? 27 : prof.unitWidth() - 1;
            int n = Math.max(1, (w - 1) / minSpan);
            int[] edges = new int[n + 1];
            for (int i = 0; i <= n; i++) {
                edges[i] = Math.round(i * (w - 1f) / n);
            }
            return edges;
        }

        // ---------------------------------------------------------------- построение

        BuildingPlan build() {
            entrances = computeEntrances();
            stairSpots = planStairs();
            balconyStyle = BalconyKit.Style.pick(s.variability() == Variability.STRICT ? 0 : s.seed(), false);
            // козырёк над подъездом — признак хрущёвок и сталинок; остальным стилям входная группа без козырька
            canopy = s.buildingStyle() == BuildingStyle.KHRUSHCHEV || s.buildingStyle() == BuildingStyle.STALINKA;
            foundation();
            slabsAndWalls();
            if (!tower && s.buildingStyle() == BuildingStyle.BRUTALIST) {
                brutalTowers();
            }
            if (!tower) {
                facade();
                if (hausChamfer) {
                    cornerBalconies();
                }
                if (!prof.endWindows()) {
                    endWallMurals();
                }
                styleExtras();
                reliefDetails();
                beltLedges();
            }
            entrances();
            WallDepth.carve(g, t, floors, k -> base + k * fh, this::fp, w, d);
            long decorSeed = s.variability() == Variability.STRICT ? 0 : s.seed();
            if (s.buildingStyle() == BuildingStyle.TENEMENT && !tower) {
                // доходный дом: деревянные рамки окон по образцам игрока (свой рисунок на каждом этаже)
                TenementFrames.apply(g, t, floors, k -> base + k * fh, this::fp, w, d, decorSeed);
            } else if (s.decor() == DecorStyle.TRIM && !tower) {
                WindowTrim.apply(g, t, floors, k -> base + k * fh, this::fp, w, d, decorSeed);
            }
            roof();
            if (s.buildingStyle() == BuildingStyle.TENEMENT && !tower && s.shape() == FootprintShape.BOX && sh == null) {
                crowns.cornerTurret(s.seed());
            }
            if (s.buildingStyle() == BuildingStyle.HAUSSMANN && !tower && s.roofShape() != RoofShape.FLAT) {
                dormers();
            }
            if (s.buildingStyle() == BuildingStyle.BRICK_FACTORY && !tower && sh == null) {
                roofTurrets();
            }
            if (s.buildingStyle() == BuildingStyle.KHRUSHCHEV && !tower) {
                downpipes();
            }
            partitions();
            clearInterior();
            stairwells();
            g.connectRailings();

            List<BlockOp> ops = withSections(g.sortedOps());
            int ex = entrances.get(0);
            int frontZ = frontLine(ex) + 1;
            int anchorZ = raise > 0 ? frontZ + raise + 2 : frontZ;
            Pos entrance = new Pos(margin + ex, f + 1, margin + anchorZ);
            return new BuildingPlan(g.sizeX, g.maxY() + 1, g.sizeZ, List.copyOf(ops), entrance, Facing.SOUTH, margin, g.entities);
        }

        /** Секция операции — по колонке x между общими стенами секций; здание без секций целиком в секции 0. */
        List<BlockOp> withSections(List<BlockOp> ops) {
            int n = unitEdges.length - 1;
            if (n < 2) {
                return ops;
            }
            List<BlockOp> out = new ArrayList<>(ops.size());
            for (BlockOp op : ops) {
                int x = op.pos().x() - margin;
                int section = 0;
                while (section + 1 < n && x >= unitEdges[section + 1]) {
                    section++;
                }
                out.add(op.withSection(section));
            }
            return out;
        }

        void foundation() {
            for (int y = 0; y < base; y++) {
                for (int x = 0; x < w; x++) {
                    for (int z = 0; z < d; z++) {
                        if (isWall(x, z, 0)) {
                            g.put(x, y, z, Role.FOUNDATION);
                        }
                    }
                }
            }
        }

        void slabsAndWalls() {
            for (int k = 0; k <= floors; k++) {
                int y = base + k * fh;
                int kf = Math.min(k, floors - 1);
                for (int x = 0; x < w; x++) {
                    for (int z = 0; z < d; z++) {
                        if (fp(x, z, kf)) {
                            Role r;
                            if (isWall(x, z, kf)) {
                                r = slabRingRole(k);
                            } else {
                                r = Role.FLOOR;
                            }
                            g.put(x, y, z, r);
                        } else if (k >= 1 && k < floors && fp(x, z, k - 1)) {
                            // терраса на крыше нижнего яруса (подиум): настил и парапет по внешнему краю
                            g.put(x, y, z, Role.ROOF_BLOCK);
                            if (!fp(x - 1, z, k - 1) || !fp(x + 1, z, k - 1) || !fp(x, z - 1, k - 1) || !fp(x, z + 1, k - 1)) {
                                g.put(x, y + 1, z, Role.ROOF_TRIM);
                            }
                        }
                    }
                }
                if (k == floors) {
                    continue;
                }
                for (int dy = 1; dy < fh; dy++) {
                    for (int x = 0; x < w; x++) {
                        for (int z = 0; z < d; z++) {
                            if (!isWall(x, z, k) || openGround(x, z, k)) {
                                continue;
                            }
                            Role wall = wallRole(x, z, k, dy);
                            if (tower && t >= 2 && wall == Role.WINDOW && layerFromFace(x, z, k) < t - 1) {
                                wall = Role.AIR; // глубокие стены башни: стекло у внутренней грани, снаружи ниша между стойками
                            }
                            g.put(x, y + dy, z, wall);
                        }
                    }
                }
            }
        }

        Role slabRingRole(int k) {
            if (k == 0) {
                return Role.FOUNDATION;
            }
            if (k == floors && prof.cornice()) {
                return Role.ROOF_TRIM;
            }
            if (prof.slabBelts() || s.facadeMode() == FacadeMode.BELTS) {
                return Role.FACADE_SECONDARY;
            }
            return Role.STRUCTURE;
        }

        /** Открытый первый этаж на колоннах: наружная стена убрана, остались колонны и стены вокруг входов. */
        boolean openGround(int x, int z, int k) {
            if (!prof.voidDeck() || k != 0 || !(exposed(x, z, k, Facing.SOUTH) || exposed(x, z, k, Facing.NORTH))) {
                return false;
            }
            if (x <= t - 1 || x >= w - t || x % 6 == 0) {
                return false; // торцы и колонны
            }
            for (int e : entrances) {
                if (Math.abs(x - e) <= 3) {
                    return false;
                }
            }
            return true;
        }

        /** Направление наружной грани клетки стены (ближайшей), null для общих стен секций. */
        Facing faceDir(int x, int z, int k) {
            for (int n = 1; n <= t; n++) {
                for (Facing dir : FACE_ORDER) {
                    if (!fp(x + dir.dx * n, z + dir.dz * n, k)) {
                        return dir;
                    }
                }
            }
            return null;
        }

        /** Номер слоя стены от наружной грани (0 — внешний блок); у общих стен секций — 0. */
        int layerFromFace(int x, int z, int k) {
            for (int n = 1; n <= t; n++) {
                for (Facing dir : FACE_ORDER) {
                    if (!fp(x + dir.dx * n, z + dir.dz * n, k)) {
                        return n - 1;
                    }
                }
            }
            return 0;
        }

        Role wallRole(int x, int z, int k, int dy) {
            Facing dir = faceDir(x, z, k);
            if (dir == null) {
                return Role.FACADE_PRIMARY; // общая стена секций
            }
            boolean corner = (exposed(x, z, k, Facing.EAST) || exposed(x, z, k, Facing.WEST))
                    && (exposed(x, z, k, Facing.NORTH) || exposed(x, z, k, Facing.SOUTH));
            int along = (dir == Facing.NORTH || dir == Facing.SOUTH) ? x : z;
            if (tower) {
                return towerRole(k, dy, along, corner);
            }
            if (corner || isParty(x)) {
                return Role.STRUCTURE;
            }
            if (k == 0 && dy == 1 && prof.plinth() && raise == 0 && f > 0) {
                return Role.FOUNDATION;
            }
            if (s.facadeMode() == FacadeMode.BELTS && dy == 1) {
                return Role.FACADE_SECONDARY;
            }
            if (s.facadeMode() == FacadeMode.PANELS && along % 6 == 0) {
                return Role.FACADE_SECONDARY;
            }
            int row = k * fh + dy;
            boolean accent = switch (s.facadeMode()) {
                case STAGGER -> ((along / 3) + k + (dy >= fh / 2 ? 1 : 0)) % 2 == 0;
                case STRIPES_V -> (along / 2) % 2 == 0;
                case STRIPES_H -> k % 2 == 0;
                case DIAMOND -> Math.abs(Math.floorMod(along, 6) - 3) + Math.abs(Math.floorMod(row, 6) - 3) == 3;
                case TILE -> along % 3 == 0 || row % 3 == 0;
                case STEPS -> Math.floorMod(along - row, 6) < 2;
                case ACCENT_COLUMNS -> along % 9 < 2;
                case BORDER -> along % 6 == 0 || along % 6 == 5 || dy == 1 || dy == fh - 1;
                default -> false;
            };
            if (accent) {
                return Role.FACADE_SECONDARY;
            }
            // таунхаусы: соседние секции облицованы разным материалом (кирпич и штукатурка)
            if (prof.unitWidth() > 0 && (dir == Facing.SOUTH || dir == Facing.NORTH) && (unitIndex(x) & 1) == 1) {
                return Role.FACADE_SECONDARY;
            }
            // доходный дом, Осман и соцклассицизм: рустованный первый этаж — полосы через ряд
            BuildingStyle style = s.buildingStyle();
            if ((style == BuildingStyle.TENEMENT || style == BuildingStyle.HAUSSMANN
                    || style == BuildingStyle.SOCIALIST_CLASSICISM) && k == 0 && dy % 2 == 0) {
                return Role.FACADE_SECONDARY;
            }
            boolean frontBack = dir == Facing.SOUTH || dir == Facing.NORTH;
            switch (style) {
                case BRUTALIST -> {
                    return dy == 1 || along % 4 == 0 ? Role.FACADE_SECONDARY : Role.STRUCTURE;
                }
                case FACHWERK -> {
                    // фахверк (по фото игрока): тёмные стойки через 4 блока, балка под перекрытием, в каждой панели 3×3
                    // между стойками — косой крест; окна потом прорезают панели, кресты остаются в глухих местах
                    int i = Math.floorMod(along, 4);
                    int r = Math.floorMod(dy - 1, 3);
                    boolean post = i == 0;
                    boolean cross = dy < fh - 1 && (i - 1 == r || 3 - i == r);
                    if (post || cross || dy == fh - 1) {
                        return Role.FACADE_SECONDARY;
                    }
                }
                case BRICK_FACTORY -> {
                    if (dy == fh - 1) {
                        return Role.FACADE_SECONDARY;
                    }
                    // вкрапления другого кирпича блоками 2×2, около 30 % стены — как у частного дома «кирпич»
                    if (Math.floorMod((x >> 1) * 31 + (z >> 1) * 17 + ((k * fh + dy) >> 1) * 13, 10) < 3) {
                        return Role.BRICK_WALL;
                    }
                }
                case SHOP_STREET -> {
                    if (k == 0 && frontBack) {
                        return along % 6 == 0 ? Role.STRUCTURE : (dy == 1 ? Role.FACADE_SECONDARY : Role.WINDOW);
                    }
                }
                default -> { }
            }
            return Role.FACADE_PRIMARY;
        }

        /** Номер секции таунхауса, в которой лежит колонка x. */
        int unitIndex(int x) {
            int n = Math.max(1, unitEdges.length - 1);
            int i = 0;
            while (i + 1 < n && x >= unitEdges[i + 1]) {
                i++;
            }
            return i;
        }

        /** Башня строится по маске небоскрёба: стиль-небоскрёб на прямоугольном плане (иной план выбран игроком — он главнее). */
        boolean towerMass() {
            return s.buildingStyle().isSkyscraper() && s.shape() == FootprintShape.BOX;
        }

        /** Облицовка башни: форма-небоскрёб задаёт свой рисунок, пока игрок не выбрал другой. */
        FacadeMode towerFacade() {
            return s.facadeMode() == FacadeMode.FRAMES && towerMass() ? TowerShapes.preferredFacade(s.buildingStyle()) : s.facadeMode();
        }

        /** Остеклённая стена башни: рисунок стоек, поясов и панелей задаёт режим облицовки. */
        Role towerRole(int k, int dy, int along, boolean corner) {
            Role mullion = s.buildingStyle() == BuildingStyle.ASIAN_HOUSES ? Role.FACADE_SECONDARY : Role.STRUCTURE;
            if (s.buildingStyle() == BuildingStyle.TOWER_CYLINDER || s.buildingStyle() == BuildingStyle.TOWER_WTC) {
                // цилиндр и квадрат в восьмигранник: стены целиком из стекла (у скошенных граней лесенкой каждый уступ — угол,
                // и стойки сплошь закрыли бы их бетоном)
                return Role.WINDOW;
            }
            if (corner) {
                return Role.STRUCTURE;
            }
            if (s.buildingStyle() == BuildingStyle.TOWER_TWOTONE) {
                // кирпичный низ и белый верх, окна проёмами в стене
                Role wall = k < floors * 2 / 5 ? Role.FACADE_SECONDARY : Role.FACADE_PRIMARY;
                return along % 3 != 0 && dy >= 2 ? Role.WINDOW : wall;
            }
            return switch (towerFacade()) {
                case PLAIN -> Role.WINDOW;
                case FRAMES -> along % Math.max(6, Math.min(9, w / 3)) == 0 ? mullion : Role.WINDOW;
                case VERTICALS -> along % 3 == 0 ? mullion : Role.WINDOW;
                case GRID -> along % 4 == 0 || (fh >= 4 && dy == 2) ? mullion : Role.WINDOW;
                case CHECKER -> (((along / 3) + k) & 1) == 0 ? Role.FACADE_PRIMARY : Role.WINDOW;
                case PANELS -> along % 6 == 0 ? Role.FACADE_PRIMARY : Role.WINDOW;
                case BELTS -> dy == 1 && (k & 1) == 0 ? Role.FACADE_SECONDARY : Role.WINDOW;
                case WINDOW_STRIPS -> dy == 1 ? Role.FACADE_PRIMARY : Role.WINDOW;
                case DIAGRID -> {
                    int row = k * fh + dy;
                    boolean diag = Math.floorMod(along + row, 8) == 0 || Math.floorMod(along - row, 8) == 0;
                    yield diag ? mullion : Role.WINDOW;
                }
                case PUNCHED -> (along % 4 == 1 || along % 4 == 2) && dy >= Math.max(1, fh - 2) && dy < fh
                        ? Role.WINDOW : (dy == 1 ? Role.FACADE_SECONDARY : Role.FACADE_PRIMARY);
                case MEGAFRAME -> {
                    int bay = Math.max(8, w / 3);
                    boolean column = along % bay == 0;
                    boolean beam = (k % 4 == 0) && dy == 1;
                    yield column || beam ? Role.STRUCTURE : (along % 3 == 0 ? mullion : Role.WINDOW);
                }
                case STAGGER, STRIPES_V, STRIPES_H, DIAMOND, TILE, STEPS, ACCENT_COLUMNS, BORDER -> Role.WINDOW;
                case SCREEN -> {
                    if (along % 2 == 0) {
                        yield Role.FACADE_PRIMARY;
                    }
                    int row = k * fh + dy;
                    int cut = (along * 7) % Math.max(2, floors * fh / 2);
                    yield row >= cut ? Role.WINDOW : Role.FACADE_PRIMARY;
                }
            };
        }

        // ---------------------------------------------------------------- участки стен

        /** Участки стен всех этажей; у подиума и башни план меняется, поэтому участки считаются по классам этажей. */
        List<Seg> segments() {
            List<Seg> all = new ArrayList<>();
            List<Seg> cache = null;
            int cachedClass = -1;
            for (int k = 0; k < floors; k++) {
                int cls = sh != null ? k : s.shape() == FootprintShape.PODIUM_TOWER && k >= Math.min(3, floors) ? 1 : 0;
                if (cls != cachedClass) {
                    cache = scanSegments(k);
                    cachedClass = cls;
                }
                for (Seg sg : cache) {
                    all.add(new Seg(sg.out(), sg.line(), sg.a0(), sg.a1(), k));
                }
            }
            all.sort(Comparator.comparingInt((Seg sg) -> sg.out().ordinal()).thenComparingInt(Seg::line)
                    .thenComparingInt(Seg::a0).thenComparingInt(Seg::k));
            return all;
        }

        List<Seg> scanSegments(int k) {
            List<Seg> list = new ArrayList<>();
            for (Facing out : Facing.values()) {
                boolean alongX = out == Facing.NORTH || out == Facing.SOUTH;
                int lines = alongX ? d : w;
                int len = alongX ? w : d;
                for (int line = 0; line < lines; line++) {
                    int start = -1;
                    for (int a = 0; a <= len; a++) {
                        boolean exp = a < len && (alongX ? exposed(a, line, k, out) : exposed(line, a, k, out));
                        if (exp && start < 0) {
                            start = a;
                        } else if (!exp && start >= 0) {
                            addSplit(list, out, line, start, a - 1, k, alongX);
                            start = -1;
                        }
                    }
                }
            }
            return list;
        }

        /** Участки вдоль x делятся по общим стенам секций. */
        void addSplit(List<Seg> list, Facing out, int line, int a0, int a1, int k, boolean alongX) {
            if (!alongX || unitEdges.length < 2) {
                list.add(new Seg(out, line, a0, a1, k));
                return;
            }
            for (int i = 0; i + 1 < unitEdges.length; i++) {
                int lo = Math.max(a0, unitEdges[i]);
                int hi = Math.min(a1, unitEdges[i + 1]);
                if (hi - lo >= 2) {
                    list.add(new Seg(out, line, lo, hi, k));
                }
            }
        }

        // ---------------------------------------------------------------- фасад

        boolean isMainFront(Seg sg) {
            return sg.out() == Facing.SOUTH && sg.line() == frontLine(sg.a0() + sg.len() / 2);
        }

        boolean nearEntrance(Seg sg, int a0, int a1, int reach) {
            if (!isMainFront(sg)) {
                return false;
            }
            for (int e : entrances) {
                if (a0 <= e + reach && a1 >= e - reach) {
                    return true;
                }
            }
            return false;
        }

        /** Во сколько раз окна шире обычных: на длинных стенах узкие «щели» читаются как мелкая россыпь. */
        int scaleOf(Seg sg) {
            if (prof.ribbon() || tower || compactWindows) {
                return 1;
            }
            int len = sg.len();
            return len >= 120 ? 3 : len >= 60 ? 2 : 1;
        }

        /** Рисунок пролёта с учётом масштаба: каждая колонка повторяется scaleOf раз. */
        String patternFor(Seg sg) {
            if (compactWindows) {
                return "ww"; // окно шириной 2
            }
            int f = scaleOf(sg);
            if (f == 1) {
                return prof.bay();
            }
            StringBuilder sb = new StringBuilder();
            for (char c : prof.bay().toCharArray()) {
                sb.append(String.valueOf(c).repeat(f));
            }
            return sb.toString();
        }

        int bayLen(Seg sg) {
            return patternFor(sg).length();
        }

        int pierFor(Seg sg) {
            return prof.pier() + scaleOf(sg) - 1;
        }

        StyleProfile.BayLayout layoutFor(Seg sg) {
            return BayLayout.pick(sg.len() - lead(sg) - trail(sg), bayLen(sg), pierFor(sg));
        }

        /**
         * Запас у начала участка: у наружного угла дома — толщина стены (вглубь идёт поперечная стена), у внутреннего угла
         * (за краем участка продолжается масса дома: общая стена секций, выступающая соседняя секция) — один столбец;
         * иначе при толстых стенах узкая секция таунхауса остаётся без окон.
         */
        int lead(Seg sg) {
            return reserve(sg, sg.a0(), -1);
        }

        int trail(Seg sg) {
            return reserve(sg, sg.a1(), 1);
        }

        int reserve(Seg sg, int a, int dir) {
            if (sg.alongX() && isParty(a)) {
                return 1; // сам общий столбец
            }
            int b = a + dir;
            // внутренний угол: столбец стены у края оставляет сама раскладка пролётов (BayLayout.pick)
            return fp(sg.x(b, 0), sg.z(b, 0), sg.k()) ? 0 : t;
        }

        boolean balconyEligible(BalconyPattern pattern, int storey, int index) {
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

        void facade() {
            SplittableRandom balconyRnd = streams.stream(StreamId.BALCONIES);
            SplittableRandom decorRnd = streams.stream(StreamId.DECOR);
            List<Bay> bays = new ArrayList<>();
            for (Seg sg : segments()) {
                // торцом считается только внешняя боковая стена; стены внутреннего двора получают окна
                int sx = sg.x(sg.a0() + 1, 0);
                boolean end = !sg.alongX() && (sx == 0 || sx == w - 1);
                if (end && !prof.endWindows()) {
                    continue;
                }
                BayLayout lay = layoutFor(sg);
                if (lay == null) {
                    continue;
                }
                for (int i = 0; i < lay.count(); i++) {
                    // все величины берутся всегда: настройки одной подсистемы не сдвигают случайность другой
                    double chance = balconyRnd.nextDouble();
                    double side = balconyRnd.nextDouble();
                    double rd = decorRnd.nextDouble();
                    double poleRoll = decorRnd.nextDouble();
                    int first = sg.a0() + lead(sg) + lay.start(i);
                    int last = first + bayLen(sg) - 1;
                    List<Integer> cols = new ArrayList<>();
                    String pat = patternFor(sg);
                    for (int c = 0; c < pat.length(); c++) {
                        if (pat.charAt(c) == 'w') {
                            cols.add(first + c);
                        }
                    }
                    if (sg.k() == 0 && prof.voidDeck() && sg.alongX()) {
                        continue;
                    }
                    if (nearEntrance(sg, first, last, 1) && sg.k() == 0) {
                        continue;
                    }
                    bays.add(chooseElement(sg, i, first, last, cols, chance, side, rd, poleRoll, lay.count()));
                }
            }
            for (Bay b : bays) {
                windowsOf(b);
            }
            for (Bay b : bays) {
                pierStrip(b);
            }
            for (Bay b : bays) {
                if (prof.shutters()) {
                    shuttersOf(b);
                }
            }
            for (Bay b : bays) {
                if (b.balcony()) {
                    emitBalcony(b);
                }
            }
            for (Bay b : bays) {
                if (b.oriel() && !b.balcony()) {
                    emitOriel(b);
                }
            }
            for (Bay b : bays) {
                if (b.ac()) {
                    emitAc(b);
                }
            }
            for (Bay b : bays) {
                if (b.plain() && s.decor() != DecorStyle.NONE) {
                    emitSill(b);
                }
                if (b.pole()) {
                    emitPole(b);
                }
            }
        }

        Bay chooseElement(Seg sg, int i, int first, int last, List<Integer> cols, double chance, double side,
                          double rd, double poleRoll, int count) {
            int k = sg.k();
            boolean fb = sg.alongX();
            int doorCol = cols.isEmpty() ? first : cols.get(side < 0.5 ? cols.size() - 1 : 0);
            // дверь не выходит на лестничный марш: если выбранная колонка у марша, берётся другая колонка окна
            if (stairBehind(sg, doorCol, doorCol)) {
                for (int c : cols) {
                    if (!stairBehind(sg, c, c)) {
                        doorCol = c;
                        break;
                    }
                }
            }
            boolean balcony = false;
            // доходный дом: эркеры колонной через все этажи на выбранных пролётах, балконы — на остальных
            boolean stack = prof.balcony() == BalconyKind.BALUSTRADE && fb && orielStack(i, count);
            // над подъездом балкона второго этажа нет, кроме бетонного козырька: он ниже плиты балкона и не мешает ей
            int entranceReach = k == 1 && !canopy ? 3 : -1;
            // балконы и на длинных фасадах, и на торцах (если у стиля на торцах есть окна — иначе торец сюда не попадает)
            if (prof.balcony() != BalconyKind.NONE && s.balconies() != BalconyPattern.NONE && k >= 1 && !stack
                    && !nearEntrance(sg, first, last, entranceReach) && !stairBehind(sg, doorCol, doorCol)) {
                if (prof.balcony() == BalconyKind.FIRE_ESCAPE) {
                    balcony = isEscapeBay(i, count);
                } else if (prof.balcony() == BalconyKind.RIBBON) {
                    balcony = (i % 3 == 1) && balconyEligible(s.balconies(), k, i / 3)
                            && chance < FacadeRates.balconyProbability(s.balconyChance()) * 2;
                } else {
                    balcony = balconyEligible(s.balconies(), k, i)
                            && chance < FacadeRates.balconyProbability(s.balconyChance());
                }
            }
            boolean pattern = prof.balcony() == BalconyKind.BALUSTRADE ? stack : ((i + k / 2) & 1) == 0;
            boolean oriel = !balcony && fb && prof.oriels() && k >= 1 && pattern
                    && !nearEntrance(sg, first, last, k == 1 ? 3 : -1);
            double acP = Math.min(0.6, FacadeRates.acProbability(s.acDensity()) * prof.acBias());
            boolean ac = !balcony && !oriel && rd < acP;
            boolean plain = !balcony && !oriel && !ac;
            boolean pole = prof.poles() && !balcony && !oriel && k >= 1 && poleRoll < 0.3;
            return new Bay(sg, i, first, last, cols, doorCol, balcony, oriel, ac, plain, pole);
        }

        /** Колонны эркеров доходного дома: вторые пролёты от краёв участка, у короткого участка — средний пролёт. */
        boolean orielStack(int i, int count) {
            if (count >= 5) {
                return i == 1 || i == count - 2;
            }
            return count >= 3 && i == count / 2;
        }

        /** Пожарные площадки: на каждом участке — у трети и у двух третей длины. */
        boolean isEscapeBay(int i, int count) {
            if (count <= 2) {
                return i == count / 2;
            }
            return i == count / 3 || i == (2 * count) / 3;
        }

        // ---------------------------------------------------------------- окна и простенки

        void windowsOf(Bay b) {
            Seg sg = b.seg();
            int sY = base + sg.k() * fh;
            for (int a : b.windowCols()) {
                for (int dy = rowLo; dy <= rowHi; dy++) {
                    for (int p = 0; p < t; p++) {
                        // глубокие стены: снаружи ниша, стекло у внутренней грани, в широких пролётах — импосты
                        Role layer = Role.WINDOW;
                        if (t >= 2) {
                            boolean mullion = b.windowCols().size() >= 4 && (a - b.first()) % 3 == 2;
                            layer = p < t - 1 ? Role.AIR : (mullion ? Role.STRUCTURE : Role.WINDOW);
                        }
                        g.put(sg.x(a, -p), sY + dy, sg.z(a, -p), layer, sg.out(), Variant.NONE);
                    }
                }
                revealDetails(sg, a, b.windowCols(), sY);
            }
            // кирпичная фабрика: арочный верх окна — в верхних углах проёма перевёрнутые ступени, полной стороной к стене
            List<Integer> cols = b.windowCols();
            if (s.buildingStyle() == BuildingStyle.BRICK_FACTORY && cols.size() >= 3 && rowHi - rowLo >= 2) {
                Facing plus = alongFacing(sg);
                int glassLayer = t >= 2 ? -(t - 1) : 0;
                int first = cols.get(0), last = cols.get(cols.size() - 1);
                g.put(sg.x(first, glassLayer), sY + rowHi, sg.z(first, glassLayer), Role.PORCH_STAIRS, plus.opposite(), Variant.STAIRS_TOP);
                g.put(sg.x(last, glassLayer), sY + rowHi, sg.z(last, glassLayer), Role.PORCH_STAIRS, plus, Variant.STAIRS_TOP);
            }
        }

        /** Направление роста a вдоль участка стены. */
        Facing alongFacing(Seg sg) {
            int dx = sg.x(1, 0) - sg.x(0, 0), dz = sg.z(1, 0) - sg.z(0, 0);
            if (dx != 0) {
                return dx > 0 ? Facing.EAST : Facing.WEST;
            }
            return dz > 0 ? Facing.SOUTH : Facing.NORTH;
        }

        /** Откосы ниши глубокого окна: акцент по бокам и сверху, внутренний подоконник из плиты. */
        void revealDetails(Seg sg, int a, List<Integer> cols, int sY) {
            if (t < 2) {
                return;
            }
            for (int p = 0; p < t - 1; p++) {
                for (int da = -1; da <= 1; da++) {
                    int col = a + da;
                    boolean side = da != 0;
                    if (side && cols.contains(col)) {
                        continue;
                    }
                    for (int dy = rowLo - 1; dy <= rowHi + 1; dy++) {
                        boolean inner = !side && dy >= rowLo && dy <= rowHi;
                        if (inner || dy < 1 || dy >= fh) {
                            continue;
                        }
                        BlockOp cur = g.get(sg.x(col, -p), sY + dy, sg.z(col, -p));
                        if (cur == null || cur.role() != Role.FACADE_PRIMARY && cur.role() != Role.FACADE_SECONDARY) {
                            continue;
                        }
                        if (!side && dy == rowLo - 1) {
                            g.put(sg.x(col, -p), sY + dy, sg.z(col, -p), Role.SILL, Facing.NORTH, Variant.SLAB_TOP);
                        } else {
                            g.put(sg.x(col, -p), sY + dy, sg.z(col, -p), Role.FACADE_SECONDARY);
                        }
                    }
                }
            }
        }

        /** Вертикальная полоса другим материалом по центру простенка справа от пролёта. */
        void pierStrip(Bay b) {
            if (!prof.pierStrips()) {
                return;
            }
            Seg sg = b.seg();
            int p = pierFor(sg);
            if (p < 2) {
                return;
            }
            int sY = base + sg.k() * fh;
            int col = b.last() + (p + 1) / 2;
            if (col > sg.a1() - t) {
                return;
            }
            for (int dy = 1; dy < fh; dy++) {
                if (g.get(sg.x(col, 0), sY + dy, sg.z(col, 0)) != null
                        && g.get(sg.x(col, 0), sY + dy, sg.z(col, 0)).role() == Role.FACADE_PRIMARY) {
                    g.put(sg.x(col, 0), sY + dy, sg.z(col, 0), Role.FACADE_SECONDARY);
                }
            }
        }

        /** Ставни: цветные полосы по бокам каждого окна на высоту окна. */
        void shuttersOf(Bay b) {
            Seg sg = b.seg();
            int sY = base + sg.k() * fh;
            for (int a : b.windowCols()) {
                for (int side : new int[] {a - 1, a + 1}) {
                    if (b.windowCols().contains(side)) {
                        continue;
                    }
                    for (int dy = rowLo; dy <= rowHi; dy++) {
                        BlockOp cur = g.get(sg.x(side, 0), sY + dy, sg.z(side, 0));
                        if (cur != null && cur.role() == Role.FACADE_PRIMARY) {
                            g.put(sg.x(side, 0), sY + dy, sg.z(side, 0), Role.FACADE_SECONDARY);
                        }
                    }
                }
            }
        }

        // ---------------------------------------------------------------- балконы и навесные элементы

        void door(Seg sg, int a, int sY, int key, Role role) {
            Facing inward = sg.out().opposite();
            // дверь стоит у внутренней грани стены, снаружи остаётся ниша
            int rec = t - 1;
            g.put(sg.x(a, -rec), sY + 1, sg.z(a, -rec), role, inward, Variant.DOOR_LOWER, key);
            g.put(sg.x(a, -rec), sY + 2, sg.z(a, -rec), role, inward, Variant.DOOR_UPPER, key);
            for (int p = 0; p < rec; p++) {
                g.put(sg.x(a, -p), sY + 1, sg.z(a, -p), Role.AIR);
                g.put(sg.x(a, -p), sY + 2, sg.z(a, -p), Role.AIR);
            }
        }

        boolean cellsFree(Seg sg, int a0, int a1, int qMax, int y0, int y1) {
            for (int a = a0; a <= a1; a++) {
                for (int q = 1; q <= qMax; q++) {
                    for (int y = y0; y <= y1; y++) {
                        if (!g.free(sg.x(a, q), y, sg.z(a, q))) {
                            return false;
                        }
                    }
                }
            }
            return true;
        }

        /** Лоджия (толщина стен 3): ниша в толще стены с ограждением из прутьев по наружной кромке; дверь у внутренней грани. */
        void loggia(Bay b) {
            Seg sg = b.seg();
            int sY = base + sg.k() * fh;
            int key = b.key();
            for (int a : b.windowCols()) {
                for (int p = 0; p < t - 1; p++) {
                    for (int dy = 1; dy <= rowHi; dy++) {
                        g.put(sg.x(a, -p), sY + dy, sg.z(a, -p), Role.AIR);
                    }
                }
            }
            door(sg, b.doorCol(), sY, key, Role.BALCONY_DOOR);
            // по наружной кромке ниши — ограждение из прутьев (остекление выше снимает рельеф толстой стены,
            // а без прутьев открытая лоджия выглядела как пустая дыра в стене)
            for (int a : b.windowCols()) {
                g.put(sg.x(a, 0), sY + 1, sg.z(a, 0), Role.BALCONY_RAILING, Facing.NORTH, Variant.NONE, key);
                for (int dy = 2; dy <= rowHi; dy++) {
                    g.put(sg.x(a, 0), sY + dy, sg.z(a, 0), Role.WINDOW, sg.out(), Variant.NONE);
                }
            }
        }

        void emitBalcony(Bay b) {
            if (t >= 3 && prof.balcony() != BalconyKind.NONE) {
                loggia(b);
                return;
            }
            switch (prof.balcony()) {
                case CANTILEVER -> cantilever(b);
                case JULIET -> juliet(b);
                case RIBBON -> ribbon(b);
                case FIRE_ESCAPE -> fireEscape(b);
                case BALUSTRADE -> balustrade(b);
                default -> { }
            }
        }

        /** Балкон-плита: пол из плит вровень с перекрытием, ограждение по внешнему краю и бокам, дверь вместо окна. */
        void cantilever(Bay b) {
            Seg sg = b.seg();
            int sY = base + sg.k() * fh;
            int pad = prof.pier() >= 2 ? 1 : 0;
            int doorCol = b.doorCol();
            if (pad == 0 && bd >= 2) {
                // площадка без запаса по бокам: дверь в крайней колонке упёрлась бы в боковое ограждение, ставим её к середине окна
                List<Integer> cols = b.windowCols();
                int mid = cols.get((cols.size() - (doorCol == cols.get(0) ? 1 : 0)) / 2);
                doorCol = stairBehind(sg, mid, mid) ? doorCol : mid;
                if (doorCol == b.first() || doorCol == b.last()) {
                    pad = 1;
                }
            }
            int aL = b.first() - pad, aR = b.last() + pad;
            if (!cellsFree(sg, aL, aR, bd, sY, sY + 1)) {
                return;
            }
            int key = b.key();
            BalconyKit.build(kitSink(), axes(sg), styleFor(key), aL, aR, bd, sY, fh, key);
            door(sg, doorCol, sY, key, Role.BALCONY_DOOR);
        }

        /**
         * Вид балкона: один на здание, но у хрущёвок, сталинок и брутализма каждый балкон с шансом 15 % другого вида
         * из того же набора (жильцы перестраивают балконы по-своему).
         */
        BalconyKit.Style styleFor(int key) {
            BuildingStyle st = s.buildingStyle();
            if (st != BuildingStyle.KHRUSHCHEV && st != BuildingStyle.STALINKA && st != BuildingStyle.BRUTALIST) {
                return balconyStyle;
            }
            long h = styleRoll(0xBA1C0L + key * 0x9E3779B1L);
            if (Math.floorMod(h, 100L) >= 15) {
                return balconyStyle;
            }
            BalconyKit.Style[] set = BalconyKit.Style.DIAMOND;
            BalconyKit.Style other = set[(int) Math.floorMod(h >>> 8, (long) set.length)];
            return other == balconyStyle ? set[(other.ordinal() + 1) % set.length] : other;
        }

        /** Сетка здания для конструктора балконов. */
        BalconyKit.Sink kitSink() {
            return new BalconyKit.Sink() {
                public BlockOp get(int x, int y, int z) {
                    return g.get(x, y, z);
                }

                public void put(int x, int y, int z, Role role, Facing facing, Variant variant, int key) {
                    g.put(x, y, z, role, facing, variant, key);
                }

                public void remove(int x, int y, int z) {
                    g.remove(x, y, z);
                }
            };
        }

        BalconyKit.Axes axes(Seg sg) {
            return new BalconyKit.Axes() {
                public int x(int a, int q) {
                    return sg.x(a, q);
                }

                public int z(int a, int q) {
                    return sg.z(a, q);
                }

                public Facing out() {
                    return sg.out();
                }
            };
        }

        /** Французский балкон: дверь и перед ней узкий карниз с прутьями; выйти нельзя, это ограждение проёма. */
        void juliet(Bay b) {
            Seg sg = b.seg();
            int sY = base + sg.k() * fh;
            int aL = b.first(), aR = b.last();
            if (!cellsFree(sg, aL, aR, 1, sY, sY + 1)) {
                return;
            }
            int key = b.key();
            BalconyKit.build(kitSink(), axes(sg), styleFor(key), aL, aR, 1, sY, fh, key);
            door(sg, b.doorCol(), sY, key, Role.BALCONY_DOOR);
        }

        /** Лента лоджий: сплошная полоса по трём пролётам подряд с ограждением и дверями с краёв. */
        void ribbon(Bay b) {
            Seg sg = b.seg();
            int sY = base + sg.k() * fh;
            BayLayout lay = layoutFor(sg);
            int run = b.idx() / 3 * 3;
            int endIdx = Math.min(lay.count() - 1, run + 2);
            int aL = sg.a0() + lead(sg) + lay.start(run) - 1;
            int aR = sg.a0() + lead(sg) + lay.start(endIdx) + bayLen(sg);
            int firstCol = sg.a0() + lead(sg) + lay.start(run);
            int lastCol = sg.a0() + lead(sg) + lay.start(endIdx) + bayLen(sg) - 1;
            if (!cellsFree(sg, aL, aR, bd, sY, sY + 1) || stairBehind(sg, firstCol, firstCol) || stairBehind(sg, lastCol, lastCol)) {
                return;
            }
            int key = b.key();
            BalconyKit.build(kitSink(), axes(sg), styleFor(key), aL, aR, bd, sY, fh, key);
            door(sg, firstCol, sY, key, Role.BALCONY_DOOR);
            door(sg, lastCol, sY, key, Role.BALCONY_DOOR);
        }

        /**
         * Пожарная площадка доходного дома: платформа 2 блока в глубину перед дверью, ограждение по краю.
         * Площадки одного пролёта стоят друг над другом на каждом этаже; вход на каждую — своя дверь.
         * Лестничных маршей между площадками нет.
         */
        void fireEscape(Bay b) {
            Seg sg = b.seg();
            int sY = base + sg.k() * fh;
            int aL = b.first() - 1, aR = b.last() + 1;
            int depth = Math.min(2, bd);
            if (!cellsFree(sg, aL, aR, depth, sY, sY + 1)) {
                return;
            }
            int key = b.key();
            for (int a = aL; a <= aR; a++) {
                for (int q = 1; q <= depth; q++) {
                    g.put(sg.x(a, q), sY, sg.z(a, q), Role.BALCONY_FLOOR, Facing.NORTH, Variant.SLAB_TOP, key);
                }
                g.put(sg.x(a, depth), sY + 1, sg.z(a, depth), Role.BALCONY_RAILING, Facing.NORTH, Variant.NONE, key);
            }
            for (int q = 1; q < depth; q++) {
                g.put(sg.x(aL, q), sY + 1, sg.z(aL, q), Role.BALCONY_RAILING, Facing.NORTH, Variant.NONE, key);
                g.put(sg.x(aR, q), sY + 1, sg.z(aR, q), Role.BALCONY_RAILING, Facing.NORTH, Variant.NONE, key);
            }
            door(sg, b.doorCol(), sY, key, Role.BALCONY_DOOR);
        }

        /**
         * Балкон доходного дома (по фото игрока): плита глубиной 2 на пролёт окна с запасом по блоку, по краю — каменные
         * балясины (стена) с поручнем из плит, под плитой у краёв консоли из перевёрнутых ступеней.
         */
        void balustrade(Bay b) {
            Seg sg = b.seg();
            int sY = base + sg.k() * fh;
            int dep = 2;
            int aL = b.first() - 1, aR = b.last() + 1;
            if (!cellsFree(sg, aL, aR, dep, sY - 1, sY + 2)) {
                return;
            }
            int key = b.key();
            for (int a = aL; a <= aR; a++) {
                for (int q = 1; q <= dep; q++) {
                    g.put(sg.x(a, q), sY, sg.z(a, q), Role.BALCONY_FLOOR, Facing.NORTH, Variant.SLAB_TOP, key);
                }
                baluster(sg, a, dep, sY);
            }
            for (int q = 1; q < dep; q++) {
                baluster(sg, aL, q, sY);
                baluster(sg, aR, q, sY);
            }
            // консоли под плитой у боковых краёв: скос смотрит наружу, полная грань — к стене
            for (int a : new int[] {aL, aR}) {
                g.put(sg.x(a, 1), sY - 1, sg.z(a, 1), Role.PORCH_STAIRS, sg.out().opposite(), Variant.STAIRS_TOP);
            }
            door(sg, b.doorCol(), sY, key, Role.BALCONY_DOOR);
        }

        /** Балясина: каменный столбик-стена и поручень из плиты над ним. */
        void baluster(Seg sg, int a, int q, int sY) {
            g.put(sg.x(a, q), sY + 1, sg.z(a, q), Role.WALL_POST);
            g.put(sg.x(a, q), sY + 2, sg.z(a, q), Role.SILL, Facing.NORTH, Variant.SLAB_BOTTOM);
        }

        /** Эркер: остеклённый выступ на блок вперёд; стенки-щёки и перекрытие над ним. */
        void emitOriel(Bay b) {
            Seg sg = b.seg();
            int sY = base + sg.k() * fh;
            int aL = b.first() - 1, aR = b.last() + 1;
            if (!cellsFree(sg, aL, aR, 1, sY + 1, sY + fh)) {
                return;
            }
            for (int a = aL; a <= aR; a++) {
                boolean cheek = a == aL || a == aR;
                for (int dy = 1; dy < fh; dy++) {
                    Role role;
                    if (cheek) {
                        role = Role.FACADE_PRIMARY;
                    } else if (dy >= rowLo && dy <= rowHi) {
                        role = Role.WINDOW;
                    } else {
                        role = Role.FACADE_SECONDARY;
                    }
                    g.put(sg.x(a, 1), sY + dy, sg.z(a, 1), role, sg.out(), Variant.NONE);
                }
                g.put(sg.x(a, 1), sY + fh, sg.z(a, 1), Role.ROOF_TRIM);
                // нижний эркер колонны стоит на консоли: перевёрнутые ступени под ним, полной гранью к стене
                if (g.free(sg.x(a, 1), sY, sg.z(a, 1))) {
                    g.put(sg.x(a, 1), sY, sg.z(a, 1), Role.PORCH_STAIRS, sg.out().opposite(), Variant.STAIRS_TOP);
                }
            }
        }

        /** Внешний блок кондиционера: железный блок и железный люк на нём; у панельного дома ещё решётка спереди. */
        void emitAc(Bay b) {
            Seg sg = b.seg();
            int sY = base + sg.k() * fh;
            int col;
            if (rowLo >= 2 && !b.windowCols().isEmpty()) {
                col = b.windowCols().get(0);
            } else if (b.last() + 1 <= sg.a1() - t) {
                col = b.last() + 1;
            } else {
                col = b.first() - 1;
            }
            if (g.free(sg.x(col, 1), sY + 1, sg.z(col, 1)) && g.free(sg.x(col, 1), sY + 2, sg.z(col, 1))) {
                g.put(sg.x(col, 1), sY + 1, sg.z(col, 1), Role.AC_UNIT);
                g.put(sg.x(col, 1), sY + 2, sg.z(col, 1), Role.AC_VENT, sg.out(), Variant.TRAPDOOR_BOTTOM);
                // у панельного дома — решётка вентилятора спереди (кнопка, как у кондиционеров на фасадах игрока)
                if (type == BuildingType.PANEL_BLOCK) {
                    // сторона уже в состоянии блока: направление клетки — север, иначе точный блок повернётся ещё раз
                    g.putIfFree(sg.x(col, 2), sY + 1, sg.z(col, 2), Role.FURNITURE, Facing.NORTH, Variant.NONE,
                            RoomTemplates.intern("minecraft:polished_blackstone_button[face=wall,facing="
                                    + sg.out().name().toLowerCase(java.util.Locale.ROOT) + ",powered=false]"));
                }
            }
        }

        void emitSill(Bay b) {
            if (s.buildingStyle() == BuildingStyle.TENEMENT && !tower) {
                return; // у доходного дома подоконники и перемычки — часть деревянных рамок (TenementFrames)
            }
            Seg sg = b.seg();
            int sY = base + sg.k() * fh;
            // окно от самого пола (ленты окон, длинные дома): подоконник — верхняя плита на уровне перекрытия под окном,
            // перемычка есть только у верхнего этажа — нижняя плита на уровне крыши; между этажами её роль играет подоконник выше
            boolean low = rowLo < 2;
            boolean frames = s.decor() == DecorStyle.FRAMES || s.buildingStyle() == BuildingStyle.TENEMENT;
            for (int a : b.windowCols()) {
                // окно выходит на площадку соседнего балкона: подоконник лёг бы на пол балкона
                BlockOp under = g.get(sg.x(a, 1), sY, sg.z(a, 1));
                if (under != null && under.role() == Role.BALCONY_FLOOR) {
                    continue;
                }
                g.putIfFree(sg.x(a, 1), low ? sY : sY + 1, sg.z(a, 1), Role.SILL, Facing.NORTH, Variant.SLAB_TOP, 0);
                if (frames && (!low || sg.k() == floors - 1)) {
                    g.putIfFree(sg.x(a, 1), sY + rowHi + 1, sg.z(a, 1), Role.SILL, Facing.NORTH, Variant.SLAB_BOTTOM, 0);
                }
            }
        }

        /** Шест для белья: две секции ограждения, выступающие над окном. */
        void emitPole(Bay b) {
            if (b.windowCols().isEmpty()) {
                return;
            }
            Seg sg = b.seg();
            int sY = base + sg.k() * fh;
            int a = b.windowCols().get(0);
            int y = sY + rowHi + 1;
            if (y >= sY + fh) {
                return; // над окном нет свободного ряда: шест не помещается
            }
            for (int q = 1; q <= 2; q++) {
                g.putIfFree(sg.x(a, q), y, sg.z(a, q), Role.INTERIOR_RAILING, Facing.NORTH, Variant.NONE, 0);
            }
        }

        // ---------------------------------------------------------------- рельеф глубоких стен

        /**
         * Рельеф глубоких стен (толщина 2–3): между окнами стоят выступающие пилястры, на уровне перекрытий идёт
         * выступающий пояс, у окон — подоконная плита и перемычка. При толщине 3 пилястры выступают на два блока.
         * Занятые клетки (балконы, двери, навесы) не заменяются.
         */
        void reliefDetails() {
            if (tower || t >= 2 || Math.max(w, d) < 40 || s.buildingStyle() == BuildingStyle.KHRUSHCHEV) { // хрущёвки без пилястр; у глубоких стен рельеф даёт WallDepth: пилястры за наружную плоскость не выходят
                return;
            }
            int proud = t >= 3 ? 2 : 1;
            int inner = -(t - 1);
            for (Seg sg : segments()) {
                if (!sg.alongX() && !prof.endWindows()) {
                    continue;
                }
                int sY = base + sg.k() * fh;
                int from = sg.a0() + t, to = sg.a1() - t;
                boolean[] win = new boolean[Math.max(0, to - from + 1)];
                for (int a = from; a <= to; a++) {
                    BlockOp cur = g.get(sg.x(a, inner), sY + rowLo, sg.z(a, inner));
                    win[a - from] = cur != null && (cur.role() == Role.WINDOW || cur.role() == Role.STRUCTURE
                            && g.get(sg.x(a, inner), sY + rowLo, sg.z(a, inner)) != null
                            && g.get(sg.x(a - 1, inner), sY + rowLo, sg.z(a - 1, inner)) != null
                            && g.get(sg.x(a - 1, inner), sY + rowLo, sg.z(a - 1, inner)).role() == Role.WINDOW);
                }
                int runNo = 0;
                int i = 0;
                while (i < win.length) {
                    if (win[i]) {
                        i++;
                        continue;
                    }
                    int run0 = i;
                    while (i < win.length && !win[i]) {
                        i++;
                    }
                    int post = from + (run0 + i - 1) / 2;
                    boolean door = sg.k() == 0 && nearEntrance(sg, post, post, 1);
                    runNo++;
                    boolean occupied = false;
                    for (int a = from + run0; a < from + i && !occupied; a++) {
                        occupied = g.get(sg.x(a, 1), sY + rowLo, sg.z(a, 1)) != null;
                    }
                    if (!door && !occupied && s.buildingStyle() != BuildingStyle.TOWNHOUSES
                            && (t >= 2 || (runNo & 1) == 0)) {
                        for (int q = 1; q <= proud; q++) {
                            for (int dy = 1; dy < fh; dy++) {
                                g.putIfFree(sg.x(post, q), sY + dy, sg.z(post, q), Role.FACADE_SECONDARY,
                                        Facing.NORTH, Variant.NONE, 0);
                            }
                        }
                    }
                }
                for (int a = from; a <= to; a++) {
                    if (sg.k() >= 1) {
                        g.putIfFree(sg.x(a, 1), sY, sg.z(a, 1), Role.SILL, Facing.NORTH, Variant.SLAB_TOP, 0);
                    }
                    if (win[a - from]) {
                        BlockOp floorOp = g.get(sg.x(a, 1), sY, sg.z(a, 1));
                        if (floorOp != null && floorOp.role() == Role.BALCONY_FLOOR) {
                            continue;
                        }
                        g.putIfFree(sg.x(a, 1), sY + rowLo - 1, sg.z(a, 1), Role.SILL, Facing.NORTH, Variant.SLAB_TOP, 0);
                        g.putIfFree(sg.x(a, 1), sY + rowHi + 1, sg.z(a, 1), Role.SILL, Facing.NORTH, Variant.SLAB_BOTTOM, 0);
                    }
                }
            }
        }

        // ---------------------------------------------------------------- навесные элементы стилей

        /** Объёмные элементы фасада по стилю: портик, выступающие плиты, навесы витрин. Занятые клетки не трогаем. */
        /**
         * Водосточные трубы хрущёвки: редкие столбы из каменной ограды по длинным фасадам от земли до крыши — у углов
         * и примерно через 24 блока между ними. Труба идёт только по глухому простенку: на всю высоту ни окна в стене,
         * ни балкона, подоконника или кондиционера в её клетке, и не у подъезда.
         */
        void downpipes() {
            // поставленные трубы по сторонам дома: у стыка секций соседние участки не ставят две трубы рядом
            Map<Facing, List<Integer>> placed = new EnumMap<>(Facing.class);
            for (Seg sg : scanSegments(0)) {
                if (!sg.alongX() || sg.len() < 12) {
                    continue;
                }
                List<Integer> ok = new ArrayList<>();
                for (int a = sg.a0() + t; a <= sg.a1() - t; a++) {
                    if (pipeFits(sg, a)) {
                        ok.add(a);
                    }
                }
                if (ok.isEmpty()) {
                    continue;
                }
                int lo = ok.get(0), hi = ok.get(ok.size() - 1);
                int n = Math.max(1, (hi - lo + 12) / 24);
                List<Integer> side = placed.computeIfAbsent(sg.out(), o -> new ArrayList<>());
                for (int i = 0; i <= n; i++) {
                    int target = lo + (hi - lo) * i / n;
                    int best = ok.get(0);
                    for (int a : ok) {
                        if (Math.abs(a - target) < Math.abs(best - target)) {
                            best = a;
                        }
                    }
                    int at = best;
                    if (side.stream().anyMatch(p -> Math.abs(p - at) < 6)) {
                        continue;
                    }
                    side.add(best);
                    for (int y = base; y <= top; y++) { // от уровня площадок входа, без зазора над землёй
                        g.putIfFree(sg.x(best, 1), y, sg.z(best, 1), Role.WALL_POST, Facing.NORTH, Variant.NONE, 0);
                    }
                }
            }
        }

        boolean pipeFits(Seg sg, int a) {
            if (nearEntrance(sg, a, a, 3)) {
                return false;
            }
            for (int y = base + 1; y < top; y++) {
                if (!g.free(sg.x(a, 1), y, sg.z(a, 1))) {
                    return false;
                }
                BlockOp wall = g.get(sg.x(a, 0), y, sg.z(a, 0));
                if (wall == null || wall.role() == Role.WINDOW || wall.role() == Role.AIR || wall.role() == Role.DOOR
                        || wall.role() == Role.BALCONY_DOOR) {
                    return false;
                }
            }
            return true;
        }

        /** Хеш seed здания для решений стиля (в строгом режиме — от нуля). */
        long styleRoll(long salt) {
            long h = (s.variability() == Variability.STRICT ? 0 : s.seed()) * 0x9E3779B97F4A7C15L + salt;
            h ^= h >>> 31;
            h *= 0xBF58476D1CE4E5B9L;
            return h ^ (h >>> 29);
        }

        /**
         * Брутализм (по фото игрока): в 35 % домов по фасаду встают массивные круглые башни-колонны, выступающие на три
         * блока и поднимающиеся над кровлей; в них редкие узкие ниши-щели без стекла. У подъездов башен нет.
         */
        void brutalTowers() {
            if (w < 20 || Math.floorMod(styleRoll(0xB2A7L), 100L) >= 35) {
                return;
            }
            // места башен — посередине между подъездами (как на фото: башни разделяют секции), у одного подъезда — по четвертям
            List<Integer> spots = new ArrayList<>();
            List<Integer> doors = new ArrayList<>(entrances);
            Collections.sort(doors);
            for (int i = 0; i + 1 < doors.size(); i++) {
                spots.add((doors.get(i) + doors.get(i + 1)) / 2);
            }
            if (spots.size() < 2) {
                spots.add(w / 4);
                spots.add(w - 1 - w / 4);
            }
            for (int xc : spots) {
                boolean nearDoor = false;
                for (int e : entrances) {
                    nearDoor |= Math.abs(e - xc) <= 5;
                }
                if (nearDoor || xc < 3 || xc > w - 4) {
                    continue;
                }
                int z0 = frontLine(xc);
                for (int dx = -2; dx <= 2; dx++) {
                    for (int dz = 1; dz <= 3; dz++) {
                        if (dx * dx + (dz - 0.5) * (dz - 0.5) > 8) {
                            continue;
                        }
                        int x = xc + dx, z = z0 + dz;
                        boolean rim = dz == 3 || Math.abs(dx) == 2 || dz == 2 && Math.abs(dx) == 1;
                        for (int y = 0; y <= top + 3; y++) {
                            boolean slit = rim && y > base && y < top && Math.floorMod(y - base, 3) == 1
                                    && Math.floorMod(dx + dz, 2) == 0;
                            g.put(x, y, z, y == top + 3 ? Role.ROOF_TRIM : slit ? Role.AIR : Role.STRUCTURE);
                        }
                    }
                }
            }
        }

        /**
         * Осман со срезанными углами: на срезе каждого верхнего этажа (с вероятностью 85 %) — балкон, заполняющий
         * срезанный треугольник до прежнего угла дома, с прутьями по двум прямым краям; на срезе — дверь и окна.
         */
        void cornerBalconies() {
            int r = cornerRadius;
            int[][] corners = {{w - 1, d - 1, 1}, {0, d - 1, -1}}; // ЮВ, ЮЗ; знак — куда растёт x от угла внутрь
            for (int ci = 0; ci < corners.length; ci++) {
                int cx = corners[ci][0], cz = corners[ci][1], sx = corners[ci][2];
                for (int k = 1; k < floors; k++) {
                    if (Math.floorMod(styleRoll(0xC0B4L + ci * 31L + k), 100L) >= 85) {
                        continue;
                    }
                    int sY = base + k * fh;
                    int key = 900_000 + ci * 1_000 + k;
                    for (int u = 0; u < r; u++) {
                        for (int v = 0; v < r; v++) {
                            int x = cx - sx * u, z = cz - v;
                            if (fp(x, z, k) || u + v >= r - 1) {
                                continue;
                            }
                            g.put(x, sY, z, Role.BALCONY_FLOOR, Facing.NORTH, Variant.SLAB_TOP, key);
                            if (u == 0 || v == 0) {
                                g.put(x, sY + 1, z, Role.BALCONY_RAILING, Facing.NORTH, Variant.NONE, key);
                            }
                        }
                    }
                    // на срезе: дверь посередине (выход на юг), по бокам окна
                    for (int u = 0; u < r; u++) {
                        int v = r - 1 - u;
                        int x = cx - sx * u, z = cz - v;
                        if (!fp(x, z, k)) {
                            continue;
                        }
                        if (u == (r - 1) / 2 && fp(x, z - 1, k) && !fp(x, z + 1, k)) {
                            g.put(x, sY + 1, z, Role.BALCONY_DOOR, Facing.NORTH, Variant.DOOR_LOWER, key);
                            g.put(x, sY + 2, z, Role.BALCONY_DOOR, Facing.NORTH, Variant.DOOR_UPPER, key);
                        } else if (u > 0 && v > 0) {
                            for (int dy = rowLo; dy <= rowHi; dy++) {
                                g.put(x, sY + dy, z, Role.WINDOW, Facing.SOUTH, Variant.NONE);
                            }
                        }
                    }
                }
            }
        }

        /**
         * Мансардные окна османа (по фото игрока): над окнами верхнего этажа на переднем и заднем скатах — слуховые
         * окна: стекло в две клетки, щёки, кровля-козырёк и полукруглая плита сверху.
         */
        void dormers() {
            if (d > w) {
                return; // скаты на передней и задней стороне — только при коньке вдоль длинной стороны x
            }
            int yWin = base + (floors - 1) * fh + rowLo;
            for (int side = 0; side < 2; side++) {
                int zf = side == 0 ? d - 1 : 0, dir = side == 0 ? -1 : 1;
                List<Integer> centers = new ArrayList<>();
                int run0 = -1;
                for (int x = 0; x <= w; x++) {
                    boolean glass = false;
                    for (int p = 0; p < t && x < w; p++) {
                        BlockOp o = g.get(x, yWin, zf + dir * p);
                        glass |= o != null && o.role() == Role.WINDOW;
                    }
                    if (glass && run0 < 0) {
                        run0 = x;
                    } else if (!glass && run0 >= 0) {
                        centers.add((run0 + x - 1) / 2);
                        run0 = -1;
                    }
                }
                int last = -10;
                for (int xc : centers) {
                    if (xc - last < 4 || xc < 2 || xc > w - 3) {
                        continue;
                    }
                    last = xc;
                    Facing outF = side == 0 ? Facing.SOUTH : Facing.NORTH;
                    for (int q = 0; q <= 2; q++) {
                        int z = zf + dir * q;
                        for (int x = xc - 1; x <= xc + 1; x++) {
                            for (int y = top + 1; y <= top + 2; y++) {
                                boolean glass = q == 0 && x == xc;
                                g.put(x, y, z, glass ? Role.WINDOW : Role.FACADE_PRIMARY, outF, Variant.NONE);
                            }
                            g.put(x, top + 3, z, Role.ROOF_TRIM);
                        }
                    }
                    g.put(xc, top + 4, zf, Role.SILL, Facing.NORTH, Variant.SLAB_BOTTOM);
                }
            }
        }

        /**
         * Кирпичная фабрика (по фото игрока): по углам плоской кровли мини-башенки 3×3 с карнизом и шпилем-столбиком, у
         * длинного дома — ещё одна, повыше, над серединой фасада, с окошком.
         */
        void roofTurrets() {
            if (s.roofShape() != RoofShape.FLAT || w < 10 || d < 8) {
                return;
            }
            List<int[]> spots = new ArrayList<>();
            spots.add(new int[] {0, 0, 3});
            spots.add(new int[] {w - 3, 0, 3});
            spots.add(new int[] {0, d - 3, 3});
            spots.add(new int[] {w - 3, d - 3, 3});
            if (w >= 30) {
                spots.add(new int[] {(w - 3) / 2, d - 3, 4});
            }
            for (int[] sp : spots) {
                int x0 = sp[0], z0 = sp[1], h = sp[2];
                boolean inside = true;
                for (int x = x0; x <= x0 + 2; x++) {
                    for (int z = z0; z <= z0 + 2; z++) {
                        inside &= fp(x, z, floors - 1);
                    }
                }
                if (!inside) {
                    continue;
                }
                for (int x = x0; x <= x0 + 2; x++) {
                    for (int z = z0; z <= z0 + 2; z++) {
                        for (int y = top + 1; y <= top + h; y++) {
                            boolean window = h == 4 && x == x0 + 1 && z == z0 + 2 && (y == top + 2 || y == top + 3);
                            g.put(x, y, z, window ? Role.WINDOW : Role.FACADE_SECONDARY);
                        }
                        g.put(x, top + h + 1, z, Role.ROOF_TRIM);
                    }
                }
                g.put(x0 + 1, top + h + 2, z0 + 1, Role.WALL_POST);
            }
        }

        void styleExtras() {
            BuildingStyle style = s.buildingStyle();
            if (style != BuildingStyle.SOCIALIST_CLASSICISM && style != BuildingStyle.BRUTALIST
                    && style != BuildingStyle.SHOP_STREET) {
                return;
            }
            for (Seg sg : segments()) {
                if (!sg.alongX() || !isMainFront(sg) && sg.out() != Facing.NORTH) {
                    continue;
                }
                int sY = base + sg.k() * fh;
                switch (style) {
                    case BRUTALIST -> {
                        if (sg.k() >= 1) {
                            for (int a = sg.a0() + t; a <= sg.a1() - t; a++) {
                                g.putIfFree(sg.x(a, 1), sY, sg.z(a, 1), Role.STRUCTURE, Facing.NORTH, Variant.NONE, 0);
                            }
                        }
                    }
                    case SHOP_STREET -> {
                        if (sg.k() == 1) {
                            for (int a = sg.a0() + t; a <= sg.a1() - t; a++) {
                                boolean stripe = (a / 3) % 2 == 0;
                                for (int q = 1; q <= 2; q++) {
                                    g.putIfFree(sg.x(a, q), sY, sg.z(a, q), stripe ? Role.ROOF_TRIM : Role.FACADE_SECONDARY,
                                            Facing.NORTH, Variant.NONE, 0);
                                }
                            }
                        }
                    }
                    default -> { // SOCIALIST_CLASSICISM: четырёхколонный портик по центру фасада
                        if (sg.k() >= 1) {
                            int mid = (sg.a0() + sg.a1()) / 2;
                            for (int c = -6; c <= 6; c += 4) {
                                // колонна не встаёт перед дверью лоджии или балкона
                                BlockOp behind = g.get(sg.x(mid + c, -(t - 1)), sY + 1, sg.z(mid + c, -(t - 1)));
                                if (behind != null && behind.role() == Role.BALCONY_DOOR) {
                                    continue;
                                }
                                for (int dy = 0; dy < fh; dy++) {
                                    g.putIfFree(sg.x(mid + c, 1), sY + dy, sg.z(mid + c, 1), Role.STRUCTURE,
                                            Facing.NORTH, Variant.NONE, 0);
                                }
                            }
                            if (sg.k() == 1) {
                                for (int a = mid - 7; a <= mid + 7; a++) {
                                    g.putIfFree(sg.x(a, 1), sY, sg.z(a, 1), Role.ROOF_TRIM, Facing.NORTH, Variant.NONE, 0);
                                }
                            }
                        }
                    }
                }
            }
            if (style == BuildingStyle.SOCIALIST_CLASSICISM && w >= 16 && s.shape() == FootprintShape.BOX && sh == null) {
                int mid = (w - 1) / 2;
                for (int a = mid - 7; a <= mid + 7; a++) {
                    g.putIfFree(a, top, d, Role.ROOF_TRIM, Facing.NORTH, Variant.NONE, 0);
                }
            }
        }

        // ---------------------------------------------------------------- торцы панельного дома

        /** Торцевые стены без окон получают одну из росписей (у хрущёвки по умолчанию — цифра 1–9); она покрывает все этажи как единое полотно. */
        void endWallMurals() {
            if (type != BuildingType.PANEL_BLOCK || s.endWall() == EndWall.PLAIN) {
                return;
            }
            if (s.endWall() == EndWall.UTILITIES) {
                endWallRisers();
                return;
            }
            int mix = s.seed() * 31 + w * 17 + d * 13 + s.buildingStyle().ordinal() * 19;
            int template = switch (s.endWall()) {
                case MURAL -> MuralArt.muralTemplate(mix);
                case DIGIT -> MuralArt.TEMPLATES + Math.floorMod(mix, MuralArt.DIGIT_TEMPLATES);
                default -> s.buildingStyle() == BuildingStyle.KHRUSHCHEV
                        ? MuralArt.TEMPLATES + Math.floorMod(mix, MuralArt.DIGIT_TEMPLATES)
                        : MuralArt.muralTemplate(mix);
            };
            int wallH = Math.max(1, top - base - 1);
            boolean digit = MuralArt.isDigit(template);
            for (Seg sg : segments()) {
                if (sg.alongX()) {
                    continue;
                }
                // рисунок только на внешнем торце здания; стены внутреннего двора остаются окнами
                int wallX = sg.x(sg.a0() + 1, 0);
                if (wallX != 0 && wallX != w - 1) {
                    continue;
                }
                int sY = base + sg.k() * fh;
                for (int dy = sg.k() == 0 ? 1 : 0; dy < fh; dy++) {
                    int y = sY + dy;
                    // строка 0 полотна — верх стены, поэтому мировую высоту переворачиваем
                    int rowFromTop = wallH - 1 - Math.min(wallH - 1, y - (base + 1));
                    // цифра не доходит до контура: по краям стены отступ в два блока, полотно вписано в оставшийся прямоугольник
                    int inset = digit ? 2 : 0;
                    if (rowFromTop < inset || rowFromTop > wallH - 1 - inset) {
                        continue;
                    }
                    int innerH = Math.max(1, wallH - 2 * inset);
                    int py = ((rowFromTop - inset) * (MuralArt.HEIGHT - 1) + (innerH - 1) / 2) / Math.max(1, innerH - 1);
                    int first = sg.a0() + 1 + inset, last = sg.a1() - 1 - inset;
                    for (int a = first; a <= last; a++) {
                        int px = Math.min(MuralArt.WIDTH - 1, (a - first) * MuralArt.WIDTH / Math.max(1, last - first + 1));
                        // с восточного торца смотрят на запад: ось z идёт справа налево, поэтому рисунок зеркалим
                        if (sg.out() == Facing.EAST) {
                            px = MuralArt.WIDTH - 1 - px;
                        }
                        Role pixel = MuralArt.pixel(template, px, py, s.buildingStyle());
                        BlockOp cur = g.get(sg.x(a, 0), y, sg.z(a, 0));
                        if (cur != null && (cur.role() == Role.FACADE_PRIMARY || cur.role() == Role.FACADE_SECONDARY
                                || cur.role() == Role.STRUCTURE)) {
                            g.put(sg.x(a, 0), y, sg.z(a, 0), pixel, sg.out(), Variant.NONE);
                        }
                    }
                }
            }
        }

        /**
         * Двойной пояс панельного дома с поясами (по фасадам игрока): над и под полосой перекрытия — тонкие плиты, выступающие
         * на блок, во всю длину фасада, кроме проёмов. Только у стены в один блок: при глубокой стене наружная плоскость иная.
         */
        void beltLedges() {
            if (type != BuildingType.PANEL_BLOCK || s.facadeMode() != FacadeMode.BELTS || t != 1) {
                return;
            }
            for (Seg sg : segments()) {
                if (sg.k() == 0) {
                    continue;
                }
                int sY = base + sg.k() * fh;
                for (int a = sg.a0(); a <= sg.a1(); a++) {
                    for (int y : new int[] {sY - 1, sY + 1}) {
                        BlockOp wall = g.get(sg.x(a, 0), y, sg.z(a, 0));
                        boolean solid = wall != null && (wall.role() == Role.FACADE_PRIMARY || wall.role() == Role.FACADE_SECONDARY
                                || wall.role() == Role.STRUCTURE);
                        if (solid) {
                            g.putIfFree(sg.x(a, 1), y, sg.z(a, 1), Role.SILL, Facing.NORTH, Variant.SLAB_TOP, 0);
                        }
                    }
                }
            }
        }

        /**
         * Инженерный торец (по фасадам игрока): три стояка труб у середины глухого торца — от земли на разную высоту (около
         * двух третей стены), с перемычками между ними на высоте первого этажа, — и ряд вентиляционных решёток под крышей.
         */
        void endWallRisers() {
            int wallH = Math.max(1, top - base - 1);
            for (Seg sg : segments()) {
                if (sg.alongX() || sg.k() != 0) {
                    continue;
                }
                int wallX = sg.x(sg.a0() + 1, 0);
                if ((wallX != 0 && wallX != w - 1) || sg.len() < 7) {
                    continue;
                }
                int mid = (sg.a0() + sg.a1()) / 2;
                int[] cols = {mid - 2, mid, mid + 2};
                int[] heights = {wallH * 2 / 3, wallH * 2 / 3 - 3, wallH / 2};
                for (int i = 0; i < cols.length; i++) {
                    for (int y = base; y <= base + Math.max(3, heights[i]); y++) {
                        g.putIfFree(sg.x(cols[i], 1), y, sg.z(cols[i], 1), Role.WALL_POST, Facing.NORTH, Variant.NONE, 0);
                    }
                }
                for (int a = mid - 1; a <= mid + 1; a += 2) { // перемычки между стояками
                    g.putIfFree(sg.x(a, 1), base + 3, sg.z(a, 1), Role.WALL_POST, Facing.NORTH, Variant.NONE, 0);
                }
                for (int a = mid - 1; a <= mid + 1; a++) { // вентрешётки под крышей
                    int y = top - 2;
                    BlockOp cur = g.get(sg.x(a, 0), y, sg.z(a, 0));
                    if (cur != null && (cur.role() == Role.FACADE_PRIMARY || cur.role() == Role.FACADE_SECONDARY)) {
                        g.putIfFree(sg.x(a, 1), y, sg.z(a, 1), Role.AC_VENT, sg.out(), Variant.TRAPDOOR_OPEN, 0);
                    }
                }
            }
        }

        // ---------------------------------------------------------------- входы

        /** Положения входов по x на главном фасаде. */
        List<Integer> computeEntrances() {
            List<Integer> xs = new ArrayList<>();
            if (unitEdges.length >= 2) {
                for (int i = 0; i + 1 < unitEdges.length; i++) {
                    xs.add((unitEdges[i] + unitEdges[i + 1]) / 2);
                }
                return xs;
            }
            List<Rect> runs = frontRanges();
            if (sh != null) {
                // у вылепленного здания короткие куски фасада у выступов без входов; главный вход — на самом длинном
                runs.sort((a, b) -> (b.x1() - b.x0()) - (a.x1() - a.x0()));
                int longest = runs.isEmpty() ? 0 : runs.get(0).x1() - runs.get(0).x0() + 1;
                runs.removeIf(r -> r.x1() - r.x0() + 1 < Math.min(longest, 9));
            }
            // современный дом нестандартной формы — один подъезд на весь дом: вход на самом длинном куске фасада
            if (type == BuildingType.MODERN_TOWER && runs.size() > 1) {
                runs.sort((a, b) -> (b.x1() - b.x0()) - (a.x1() - a.x0()));
                runs.subList(1, runs.size()).clear();
            }
            for (Rect r : runs) {
                int len = r.x1() - r.x0() + 1;
                if (type == BuildingType.PANEL_BLOCK) {
                    // подъезды с шагом 15 блоков, группа по центру фасада
                    int n = Math.max(1, (len - 8) / 15 + 1);
                    int start = r.x0() + (len - 1 - (n - 1) * 15) / 2;
                    for (int i = 0; i < n; i++) {
                        xs.add(start + i * 15);
                    }
                } else {
                    xs.add(chooseDoor(r.x0(), r.x1()));
                }
            }
            return xs;
        }

        /** Диапазоны x, где на отметке главного фасада (z = d-1) есть наружная стена первого этажа. */
        List<Rect> frontRanges() {
            List<Rect> out = new ArrayList<>();
            int start = -1;
            for (int x = 0; x <= w; x++) {
                boolean has = x < w && exposed(x, frontLine(x), 0, Facing.SOUTH);
                if (start >= 0 && (!has || frontLine(x) != frontLine(start))) {
                    out.add(new Rect(start, x - 1, frontLine(start), frontLine(start)));
                    start = -1;
                }
                if (has && start < 0) {
                    start = x;
                }
            }
            return out;
        }

        int chooseDoor(int x0, int x1) {
            int center = (x0 + x1) / 2;
            if (s.variability() == Variability.STRICT) {
                return center;
            }
            int len = x1 - x0 + 1;
            int lo = Math.max(x0 + t + 1, center - Math.max(2, len / 8));
            int hi = Math.min(x1 - t - 1, center + Math.max(2, len / 8));
            if (hi < lo) {
                return center;
            }
            return lo + layoutRnd.nextInt(hi - lo + 1);
        }

        void entrances() {
            for (int x : entrances) {
                int doorY = base + 1;
                int fl = frontLine(x);
                dFront = fl + 1;
                // при глубоких стенах дверь уходит в нишу на t-1 блоков, снаружи остаются откосы
                int rec = t - 1;
                if (tower) {
                    entranceKit.openPortal(x, fl, doorY);
                } else {
                    g.put(x, doorY, fl - rec, Role.DOOR, Facing.NORTH, Variant.DOOR_LOWER);
                    g.put(x, doorY + 1, fl - rec, Role.DOOR, Facing.NORTH, Variant.DOOR_UPPER);
                }
                for (int p = 0; p < rec; p++) {
                    g.put(x, doorY, fl - p, Role.AIR);
                    g.put(x, doorY + 1, fl - p, Role.AIR);
                    for (int side : new int[] {x - 1, x + 1}) {
                        for (int y = doorY; y <= doorY + 2; y++) {
                            BlockOp cur = g.get(side, y, fl - p);
                            if (cur != null && (cur.role() == Role.FACADE_PRIMARY || cur.role() == Role.FACADE_SECONDARY
                                    || cur.role() == Role.STRUCTURE)) {
                                g.put(side, y, fl - p, Role.FACADE_SECONDARY);
                            }
                        }
                    }
                }
                // проход перед дверью свободен: подоконник витрины или декор фасада не перекрывают её
                if (!tower) {
                    for (int dy = 0; dy <= 1; dy++) {
                        g.remove(x, doorY + dy, fl + 1);
                    }
                }
                // над дверью окно не оставляем: стена целая, чтобы дверь не терялась в остеклении
                entranceGroup(x);
            }
        }

        /**
         * Входная группа: площадка из плит, при raise > 0 — крыльцо из raise ступеней. Облик зависит от стиля:
         * козырёк с пилястрами и ограждением (хрущёвки, сталинки), остеклённый тамбур, стеклянный навес на стойках
         * или витрина с козырьком (современные дома и башни), небольшой навес над дверью (таунхаусы),
         * портал с карнизом (доходные дома).
         */
        void entranceGroup(int cx) {
            BuildingStyle style = s.buildingStyle();
            // стеклянные входные группы только у современной высотки; у панельных домов — каменные
            boolean modern = tower;
            int kind = Math.floorMod(new SplittableRandom(s.seed() ^ 0x3C6EF372FE94F82BL).nextInt(), modern ? 5 : 4);
            // образцы игрока: каменные для обычных домов, из белого бетона и стекла для современных; хрущёвки и сталинки
            // в трети случаев сохраняют бетонный козырёк, таунхаусы и доходные дома — свои порталы
            boolean legacyCanopy = canopy && kind == 0;
            if (raise == 0 && !legacyCanopy
                    && EntrancePorches.place(g, modern, s.seed(), 0, cx, frontLine(cx), Facing.SOUTH, base + 1, margin - 1)) {
                return;
            }
            int half = canopy ? 2 : modern ? 3 : 1;
            int depthZ = modern && kind != 2 ? 3 : 2;
            int width = 2 * half + 1;
            int left = Math.max(1, Math.min(w - 1 - width, cx - half));
            int right = left + width - 1;
            for (int x = left; x <= right; x++) {
                for (int z = dFront; z < dFront + depthZ; z++) {
                    g.put(x, base, z, tower ? Role.FLOOR : Role.BALCONY_FLOOR, Facing.NORTH,
                            tower ? Variant.NONE : Variant.SLAB_TOP);
                    for (int fy = 0; fy < base; fy++) {
                        g.put(x, fy, z, Role.FOUNDATION);
                    }
                }
            }
            // ступени: i-я ступень на высоте f+1+i, последняя вровень с площадкой; под ними сплошная кладка
            for (int i = 0; i < raise; i++) {
                int z = dFront + 2 + (raise - 1 - i);
                int y = f + 1 + i;
                for (int x = left; x <= right; x++) {
                    g.put(x, y, z, Role.STAIRS, Facing.NORTH, Variant.NONE);
                    for (int fy = 0; fy < y; fy++) {
                        g.put(x, fy, z, Role.FOUNDATION);
                    }
                }
                for (int fy = 0; fy <= y; fy++) {
                    g.put(left - 1, fy, z, Role.FOUNDATION);
                    g.put(right + 1, fy, z, Role.FOUNDATION);
                }
            }
            if (canopy) {
                entranceKit.canopyEntrance(cx, left, right, dFront, s.seed());
            } else if (modern) {
                entranceKit.modernEntrance(cx, kind, dFront);
            } else if (style == BuildingStyle.TOWNHOUSES) {
                entranceKit.surround(cx, Role.FACADE_SECONDARY, dFront);
                for (int x = cx - 1; x <= cx + 1; x++) {
                    for (int z = dFront; z <= dFront + 1; z++) {
                        g.put(x, base + 3, z, Role.ROOF_TRIM);
                    }
                }
            } else if (style == BuildingStyle.TENEMENT && raise == 0) {
                entranceKit.surround(cx, Role.STRUCTURE, dFront);
                for (int x = cx - 1; x <= cx + 1; x++) {
                    g.put(x, base + 3, dFront, Role.ROOF_TRIM);
                    g.put(x, base + 3, dFront + 1, Role.SILL, Facing.NORTH, Variant.SLAB_BOTTOM);
                }
            }
        }

        // ---------------------------------------------------------------- кровля

        void roof() {
            RoofShape shape = s.roofShape();
            int run = s.roofPitch() == RoofPitch.GENTLE ? 2 : 1;
            Rect all = new Rect(0, w - 1, 0, d - 1);
            if (unitEdges.length >= 2) {
                unitRoofs(shape, run);
                return;
            }
            int limit = 40;
            switch (shape) {
                case FLAT -> {
                    UrbanRoofs.flat(g, all, top, (x, z) -> fp(x, z, floors - 1), parapet());
                    if (prof.roofTower() && !tower && sh == null) {
                        crowns.crownTower();
                    }
                    if (s.buildingStyle() == BuildingStyle.TENEMENT && !tower && s.shape() == FootprintShape.BOX && sh == null) {
                        crowns.tenementCrown();
                    }
                    if (s.buildingStyle() == BuildingStyle.BRICK_FACTORY && !tower && w >= 10 && d >= 8 && sh == null) {
                        for (int y = top + 1; y <= top + 9; y++) {
                            for (int x = w - 5; x <= w - 4; x++) {
                                for (int z = 2; z <= 3; z++) {
                                    g.put(x, y, z, y >= top + 9 ? Role.ROOF_TRIM : Role.FACADE_SECONDARY);
                                }
                            }
                        }
                    }
                }
                case LANTERN, SPIRE, FRAME, HAT, PETALS, TECH_FLOOR -> {
                    if (shape != RoofShape.SPIRE) {
                        UrbanRoofs.flat(g, all, top, (x, z) -> fp(x, z, floors - 1), parapet());
                    }
                    crowns.towerCrown(shape, topRects());
                    limit = 3 * fh + 14;
                }
                case STEPPED -> {
                    for (Rect r : topRects()) {
                        int tiers = Math.max(1, Math.min(3, (Math.min(r.width(), r.depth()) - 6) / 4));
                        UrbanRoofs.stepped(g, r, top, fh, tiers, tower);
                    }
                    limit = 3 * fh + 4;
                }
                default -> {
                    for (Rect r : topRects()) {
                        // доходный дом: кровля далеко выходит за стены (по фото игрока) — блок сверх настройки
                        int eaves = s.roofOverhang() + (!tower && s.buildingStyle() == BuildingStyle.TENEMENT ? 1 : 0);
                        UrbanRoofs.pitched(g, shape, r, top, run, eaves);
                    }
                }
            }
            boolean trim = prof.cornice() || s.facadeMode() == FacadeMode.BELTS || (!tower && t >= 2);
            // плоские и ступенчатые кровли, венцы башен: свес настройки — плита за парапетом, сверх карниза стиля
            boolean flatLike = switch (shape) {
                case FLAT, STEPPED, LANTERN, SPIRE, FRAME, HAT, PETALS, TECH_FLOOR -> true;
                default -> false;
            };
            if (s.roofOverhang() > 0 && flatLike) {
                UrbanRoofs.eaves(g, all, top, (x, z) -> fp(x, z, floors - 1), s.roofOverhang() + (trim ? 1 : 0));
            }
            if (trim) {
                corniceRing();
            }
            // иглы над стилями башен убраны: на кровле современных домов торчащих труб быть не должно
            SplittableRandom rnd = streams.stream(StreamId.ROOF);
            // у современных зданий (башни и европейский модерн) вентиляции и баков на кровле нет
            if (!tower && sh == null && s.buildingStyle() != BuildingStyle.EUROPEAN_MODERN) {
                for (Rect r : topRects()) {
                    UrbanRoofs.roofTech(g, r, top, limit, prof.cornice() && !prof.roofTower(), rnd, type == BuildingType.PANEL_BLOCK);
                }
            }
        }

        /** Шпиль над верхним этажом: широкое основание, тонкий ствол и игла; высота растёт с числом этажей. */
        void spires() {
            int height = Math.max(8, floors * fh / 5);
            for (int[] c : TowerShapes.spireCenters(s.buildingStyle(), sh)) {
                for (int y = 1; y <= height; y++) {
                    int half = y <= 2 ? 1 : 0;
                    for (int x = c[0] - half; x <= c[0] + half; x++) {
                        for (int z = c[1] - half; z <= c[1] + half; z++) {
                            g.put(x, top + y, z, y > height - 2 ? Role.INTERIOR_RAILING : Role.STRUCTURE);
                        }
                    }
                }
            }
        }

        Parapet parapet() {
            return switch (s.buildingStyle()) {
                case EUROPEAN_MODERN -> Parapet.THIN;
                case ASIAN_HOUSES -> Parapet.RAILING;
                case STALINKA -> Parapet.BALUSTRADE;
                default -> Parapet.SOLID;
            };
        }

        /** Выступающий карниз: кольцо наружу от верхней стены на отметке перекрытия. */
        void corniceRing() {
            int k = floors - 1;
            for (int x = 0; x < w; x++) {
                for (int z = 0; z < d; z++) {
                    for (Facing dir : Facing.values()) {
                        if (exposed(x, z, k, dir)) {
                            g.putIfFree(x + dir.dx, top, z + dir.dz, Role.ROOF_TRIM, Facing.NORTH, Variant.NONE, 0);
                        }
                    }
                }
            }
        }

        /** Секции таунхаусов: каждая получает свою кровлю; высоты соседних секций различаются. */
        void unitRoofs(RoofShape shape, int run) {
            UrbanRoofs.townhouseRoofs(g, shape, run, unitEdges, setback, top, d, s.roofOverhang(), streams.stream(StreamId.ROOF));
        }

        // -------------------------------------------------------------- лестницы

        /**
         * Места лестниц подъездов. Выбираются до фасада по одной геометрии плана и входным дверям: так марш всегда встаёт
         * к дальней стене, а балконы, чья дверь оказалась бы за лестницей, не строятся (см. stairBehind).
         */
        List<Stairwell.Spot> planStairs() {
            if (floors < 2) {
                return List.of();
            }
            List<int[]> doors = new ArrayList<>();
            if (!tower) {
                for (int ex : entrances) {
                    doors.add(new int[] {ex, frontLine(ex) - (t - 1)});
                }
            }
            List<Stairwell.Spot> out = new ArrayList<>();
            // колонки стен между подъездами собираются в маску один раз на прогон: предикат ниже вызывают на каждую
            // клетку каждого кандидата марша, и partitionXs().contains(x) рождала список с боксингом на каждый вопрос
            boolean[] partyWall = new boolean[w];
            for (int px : partitionXs()) {
                partyWall[px] = true;
            }
            for (int ex : entrances) {
                int doorZ = frontLine(ex) - t;
                int left = Math.max(0, ex - 9), right = Math.min(w - 1, ex + 9);
                // секция со своим входом: марш не уходит за общую стену в соседнюю секцию (иначе у соседа две лестницы,
                // а здесь ни одной)
                for (int i = 0; i + 1 < unitEdges.length; i++) {
                    if (ex > unitEdges[i] && ex < unitEdges[i + 1]) {
                        left = Math.max(left, unitEdges[i] + 1);
                        right = Math.min(right, unitEdges[i + 1] - 1);
                    }
                }
                int lo = left, hi = right;
                byte[][] memo = new byte[hi - lo + 1][d];
                Stairwell.Spot spot = Stairwell.find(Stairwell.awayFromDoors((x, z) -> {
                    if (x < lo || x > hi || z < 0 || z >= d) {
                        return false;
                    }
                    if (partyWall[x]) { // то же множество клеток, что у partitionXs().contains(x): x в границах плана
                        return false;
                    }
                    byte m = memo[x - lo][z];
                    if (m == 0) {
                        m = 1;
                        for (int k = 0; k < floors; k++) {
                            if (!fp(x, z, k) || isWall(x, z, k)) {
                                m = 2;
                                break;
                            }
                        }
                        memo[x - lo][z] = m;
                    }
                    return m == 1;
                }, doors), w, d, fh, ex, doorZ, true, townhouse(s), Stairwell.seedOf(s));
                if (spot != null) {
                    out.add(spot);
                }
            }
            return out;
        }

        /** Дверь в колонках a0..a1 участка стены выходила бы прямо на лестницу (марш вплотную к двери или к клетке за ней). */
        boolean stairBehind(Seg sg, int a0, int a1) {
            for (int a = a0; a <= a1; a++) {
                int x = sg.x(a, -(t - 1)), z = sg.z(a, -(t - 1));
                for (Stairwell.Spot spot : stairSpots) {
                    for (Stairwell.Cell c : spot.cells()) {
                        if (Math.abs(c.x() - x) <= 1 && Math.abs(c.z() - z) <= 2) {
                            return true;
                        }
                    }
                }
            }
            return false;
        }

        /** Лестничный марш за дверью каждого подъезда: ступени по этажам, перекрытие вскрыто над последними ступенями. */
        void stairwells() {
            Stairwell.Sink sink = new Stairwell.Sink() {
                public void put(int x, int y, int z, Role role, Facing facing, Variant variant) {
                    g.put(x, y, z, role, facing, variant);
                }

                public void remove(int x, int y, int z) {
                    g.remove(x, y, z);
                }
            };
            for (Stairwell.Spot spot : stairSpots) {
                Stairwell.build(sink, spot, k -> base + k * fh, fh, floors);
            }
        }

        // ---------------------------------------------------------------- очистка

        /** Очистка внутреннего объёма всех этажей: от рельефа и растительности у земли, а выше — чтобы освещение видело помещения. */
        void clearInterior() {
            int levels = floors; // все этажи: по AIR-клеткам освещение находит помещения на любой высоте
            for (int k = 0; k < levels; k++) {
                int s0 = base + k * fh;
                for (int y = s0 + 1; y < s0 + fh; y++) {
                    for (int x = 0; x < w; x++) {
                        for (int z = 0; z < d; z++) {
                            if (fp(x, z, k) && !isWall(x, z, k) && g.free(x, y, z)) {
                                g.put(x, y, z, Role.AIR);
                            }
                        }
                    }
                }
            }
        }
    }
}
