package dev.anti.build;

import dev.anti.core.BlockOp;
import dev.anti.core.EntityOp;
import dev.anti.core.Facing;
import dev.anti.core.Pos;
import dev.anti.core.Role;
import dev.anti.core.Variant;
import dev.anti.architecture.RoomTemplates;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Посадка постройки на рельеф. Уровень земли постройки — блок под ногами игрока (groundY): там лежат пол первого
 * этажа и покрытие участка. Для каждого столбца, где у плана есть блок на уровне земли:
 * <ul>
 *   <li>низина под ним подсыпается до твёрдой земли (под домом — фундамент, под газоном и дорожками — земля), не глубже FILL_DEPTH;</li>
 *   <li>холм и деревья над участком срезаются (только природные блоки), не выше CUT_HEIGHT;</li>
 * </ul>
 * Если перепад высот участка не больше {@link TerrainGrade#STEEP} блоков, посадка мягкая ({@link TerrainGrade}): корпус
 * остаётся на уровне земли, а газон, дорожки и вся дорога идут за рельефом, вокруг участка ложится откос. При большем
 * перепаде корпус и покрытие стоят на уровне земли, а всё, что выше, срезается отвесно.
 * Перед входом, если земля ниже, — лестница вниз шириной 3, если выше — проход в склоне (у дорог подхода нет).
 */
public final class TerrainFit {
    static final int FILL_DEPTH = 32;
    static final int CUT_HEIGHT = 40;
    private static final int APPROACH = 10;
    /** Самая высокая подсыпка под нижним краем дома при выборе уровня: выше — дом врезается в склон, а не растёт на столбах. */
    static final int MAX_PLINTH = 4;
    /** Шаг, с которым берётся высота земли под домом: точности хватает, а на большом участке это сотни столбцов, а не тысячи. */
    private static final int LEVEL_SAMPLE = 2;

    /** Покрытие участка: под ним подсыпается земля, а не фундамент. */
    private static final Set<Role> SOIL = EnumSet.of(Role.YARD_GRASS, Role.YARD_MOSS, Role.PATH, Role.WATER, Role.PLANT,
            Role.YARD_LEAVES, Role.TERRAIN_FILL);

    private TerrainFit() {}

    /**
     * Постройка после посадки: блоки снизу вверх и сущности (подушки, картины), сдвинутые вместе со своими столбцами; works —
     * клетки земляных работ (подсыпка, срезка, откос, подход к двери, кроны над постройкой), а не самой постройки.
     */
    public record Fitted(List<BlockOp> ops, List<EntityOp> entities, Set<Pos> works) {
        public Fitted(List<BlockOp> ops, List<EntityOp> entities) {
            this(ops, entities, Set.of());
        }
    }

    /**
     * @param ops      операции в мировых координатах
     * @param groundY  уровень земли постройки (блок под ногами игрока)
     * @param entrance клетка снаружи перед входом на уровне ног; null — без подхода (дорога идёт за рельефом без ступеней)
     * @param out      направление от входа наружу
     * @return операции постройки вместе с подсыпкой, срезкой и подходом к входу, снизу вверх
     */
    public static List<BlockOp> apply(Probe world, List<BlockOp> ops, int groundY, Pos entrance, Facing out) {
        return apply(world, ops, List.of(), groundY, entrance, out, false).ops();
    }

    /**
     * То же вместе с сущностями в мировых координатах: подушка остановки или лавочки поднимается и опускается вместе с
     * сиденьем, иначе она остаётся в блоках или в воздухе и ломается.
     *
     * @param joined ближний конец дороги — на уровне groundY, а не на земле: стык с уже построенной дорогой ({@link dev.anti.config.Terrain#JOIN})
     */
    public static Fitted apply(Probe world, List<BlockOp> ops, List<EntityOp> entities, int groundY, Pos entrance, Facing out,
                               boolean joined) {
        return apply(world, ops, entities, groundY, entrance, out, joined, null);
    }

    /**
     * @param ramp дорога квартала с уровнем, заданным снаружи ({@link dev.anti.config.Terrain#LEVEL}): подъём от низкой координаты
     *             к высокой в полублоках, 0 — ровная плита перекрёстка; null — по земле
     */
    public static Fitted apply(Probe world, List<BlockOp> ops, List<EntityOp> entities, int groundY, Pos entrance, Facing out,
                               boolean joined, Integer ramp) {
        Map<Long, int[]> columns = new HashMap<>(); // нижний y и роль блока на уровне земли (ordinal, -1 — нет)
        Set<Pos> taken = new HashSet<>();
        for (BlockOp op : ops) {
            taken.add(op.pos());
            long key = key(op.pos().x(), op.pos().z());
            int[] c = columns.computeIfAbsent(key, k -> new int[] {Integer.MAX_VALUE, -1});
            c[0] = Math.min(c[0], op.pos().y());
            if (op.pos().y() == groundY && op.role() != Role.AIR) {
                c[1] = op.role().ordinal();
            }
        }
        List<BlockOp> extra = new ArrayList<>();
        if (entrance != null) {
            approach(world, entrance, out, groundY, taken, extra);
        }
        // небольшой перепад: покрытие идёт за рельефом, вокруг откос; крутой — всё, что выше уровня земли, срезается
        // у дороги (без входа) out — направление вдоль неё: по нему строится продольный профиль
        TerrainGrade grade = TerrainGrade.of(world, columns, groundY, corridor(extra, groundY), entrance == null, SOIL,
                entrance == null ? out : null, joined, entrance == null ? ramp : null);
        List<BlockOp> placed = ops;
        if (grade != null) {
            placed = new ArrayList<>(ops.size());
            taken = new HashSet<>();
            for (BlockOp op : ops) {
                int dy = grade.dy(op.pos().x(), op.pos().z(), op.role());
                BlockOp moved = dy == 0 ? op : new BlockOp(op.pos().add(0, dy, 0), op.role(), op.facing(), op.variant(), op.mask(),
                        op.variantKey(), op.section());
                placed.add(moved);
                taken.add(moved.pos());
            }
            for (BlockOp op : extra) {
                taken.add(op.pos());
            }
            if (entrance == null) {
                halfSteps(world, ops, groundY, grade, taken, placed);
            }
        }
        for (Map.Entry<Long, int[]> e : columns.entrySet()) {
            int[] c = e.getValue();
            if (c[1] < 0) {
                continue; // навесные элементы (свесы, балконы): под ними земля не нужна
            }
            int x = (int) (e.getKey() >> 32), z = e.getKey().intValue();
            int dy = grade == null ? 0 : grade.dy(x, z, Role.values()[c[1]]);
            Role fill = SOIL.contains(Role.values()[c[1]]) ? Role.TERRAIN_FILL : Role.FOUNDATION;
            for (int y = c[0] + dy - 1; y >= c[0] + dy - FILL_DEPTH && !world.isOutsideBuildHeight(y); y--) {
                if (!world.hollow(x, y, z)) {
                    break;
                }
                extra.add(new BlockOp(new Pos(x, y, z), fill, Facing.NORTH, Variant.NONE));
            }
            for (int y = groundY + dy + 1; y <= groundY + dy + CUT_HEIGHT && !world.isOutsideBuildHeight(y); y++) {
                Pos p = new Pos(x, y, z);
                if (!taken.contains(p) && world.natural(x, y, z)) {
                    extra.add(new BlockOp(p, Role.AIR, Facing.NORTH, Variant.NONE));
                }
            }
        }
        if (grade != null) {
            slope(world, grade, taken, extra);
        }
        // кроны деревьев, нависающие над постройкой с соседних клеток (в двух блоках от неё), срезаются: листва не лежит на кровле
        Map<Long, Integer> ring = new HashMap<>(); // клетка вокруг постройки и уровень земли рядом
        for (long k : columns.keySet()) {
            int cx = (int) (k >> 32), cz = (int) k;
            int base = grade == null ? groundY : grade.levelAt(cx, cz);
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    long n = key(cx + dx, cz + dz);
                    if (!columns.containsKey(n)) {
                        ring.merge(n, base, Math::max);
                    }
                }
            }
        }
        for (Map.Entry<Long, Integer> e : ring.entrySet()) {
            int x = (int) (e.getKey() >> 32), z = e.getKey().intValue();
            for (int y = e.getValue() + 1; y <= e.getValue() + CUT_HEIGHT && !world.isOutsideBuildHeight(y); y++) {
                Pos p = new Pos(x, y, z);
                if (!taken.contains(p) && world.foliage(x, y, z)) {
                    extra.add(new BlockOp(p, Role.AIR, Facing.NORTH, Variant.NONE));
                }
            }
        }
        List<BlockOp> all = new ArrayList<>(placed.size() + extra.size());
        all.addAll(placed);
        all.addAll(extra);
        all.sort(Comparator.comparingInt(o -> o.pos().y()));
        List<EntityOp> moved = entities;
        if (grade != null && !entities.isEmpty()) {
            // сдвиг столбца для любой роли, кроме деревьев, одинаков: сущность едет так же, как блок под ней
            moved = new ArrayList<>(entities.size());
            for (EntityOp e : entities) {
                int dy = grade.dy(e.cell().x(), e.cell().z(), Role.CUSHION);
                moved.add(dy == 0 ? e : new EntityOp(e.cell().add(0, dy, 0), e.fx(), e.fy(), e.fz(), e.type(), e.facing(),
                        e.data(), e.key()));
            }
        }
        Set<Pos> works = new HashSet<>(extra.size() * 2);
        for (BlockOp op : extra) {
            works.add(op.pos());
        }
        return new Fitted(all, moved, works);
    }

    /**
     * Полублочные ступени дороги, как в мире «Город»: в столбцах на нечётной высоте профиля поверх покрытия (проезжая часть,
     * тротуар) ложится плита из того же материала; где над покрытием уже что-то стоит (фонарь, ограда, машина, прутья
     * разделителя), плиты нет.
     */
    private static void halfSteps(Probe world, List<BlockOp> ops, int groundY, TerrainGrade grade, Set<Pos> taken, List<BlockOp> placed) {
        Map<Long, BlockOp> surface = new HashMap<>();
        Set<Pos> occupied = new HashSet<>();
        for (BlockOp op : ops) {
            if (op.role() == Role.AIR) {
                continue;
            }
            occupied.add(op.pos());
            if (op.pos().y() <= groundY + 1) {
                surface.merge(key(op.pos().x(), op.pos().z()), op, (a, b) -> b.pos().y() > a.pos().y() ? b : a);
            }
        }
        for (BlockOp top : surface.values()) {
            int x = top.pos().x(), z = top.pos().z();
            if (top.role() != Role.FURNITURE || !grade.halfStep(x, z) || occupied.contains(top.pos().add(0, 1, 0))) {
                continue;
            }
            String slab = world.slabOf(RoomTemplates.state(top.variantKey()));
            if (slab == null) {
                continue;
            }
            Pos p = top.pos().add(0, 1 + grade.dy(x, z, top.role()), 0);
            placed.add(new BlockOp(p, Role.FURNITURE, Facing.NORTH, Variant.NONE, 0, RoomTemplates.intern(slab), top.section()));
            taken.add(p);
        }
    }

    /** Откос вокруг участка: земля срезается или подсыпается до высоты планировки, сверху трава. */
    private static void slope(Probe world, TerrainGrade grade, Set<Pos> taken, List<BlockOp> extra) {
        for (int[] r : grade.ring()) {
            int x = r[0], z = r[1], s = r[2], h = r[3];
            Pos top = new Pos(x, h, z);
            if (taken.contains(top)) {
                continue;
            }
            if (s > h) {
                for (int y = h + 1; y <= h + CUT_HEIGHT && !world.isOutsideBuildHeight(y); y++) {
                    Pos p = new Pos(x, y, z);
                    if (!taken.contains(p) && world.natural(x, y, z)) {
                        extra.add(new BlockOp(p, Role.AIR, Facing.NORTH, Variant.NONE));
                        taken.add(p);
                    }
                }
            } else {
                for (int y = s + 1; y < h && !world.isOutsideBuildHeight(y); y++) {
                    Pos p = new Pos(x, y, z);
                    if (!taken.contains(p) && world.hollow(x, y, z)) {
                        extra.add(new BlockOp(p, Role.TERRAIN_FILL, Facing.NORTH, Variant.NONE));
                        taken.add(p);
                    }
                }
                if (!world.hollow(x, h, z)) {
                    continue;
                }
            }
            extra.add(new BlockOp(top, Role.YARD_GRASS, Facing.NORTH, Variant.NONE));
            taken.add(top);
        }
    }

    /** Столбцы подхода к входу и высота, которую в них менять нельзя: верх ступеней, а в проходе в склоне — уровень земли. */
    private static Map<Long, Integer> corridor(List<BlockOp> approach, int groundY) {
        Map<Long, Integer> fixed = new HashMap<>();
        for (BlockOp op : approach) {
            fixed.merge(key(op.pos().x(), op.pos().z()), op.role() == Role.AIR ? groundY : op.pos().y(), Math::max);
        }
        return fixed;
    }

    /**
     * Подход к входу: от клетки перед дверью наружу. Ниже земли постройки — площадка и ступени вниз по одной до земли
     * (под ними фундамент); выше — проход шириной 3 и высотой 3 до места, где склон опускается до уровня входа.
     */
    private static void approach(Probe world, Pos entrance, Facing out, int groundY, Set<Pos> taken, List<BlockOp> extra) {
        Facing side = Facing.values()[(out.ordinal() + 1) & 3];
        // первая клетка за пределами плана (крыльцо и площадка у входа — часть постройки)
        int k0 = 0;
        while (k0 < APPROACH && taken.contains(new Pos(entrance.x() + out.dx * k0, groundY, entrance.z() + out.dz * k0))) {
            k0++;
        }
        boolean descending = true;
        for (int k = k0; k < k0 + APPROACH; k++) {
            int cx = entrance.x() + out.dx * k, cz = entrance.z() + out.dz * k;
            int top = surface(world, cx, groundY + CUT_HEIGHT, cz);
            if (k == k0) {
                descending = top < groundY;
            }
            if (descending) {
                int stepY = groundY - (k - k0);
                if (top >= stepY) {
                    return; // дошли до земли
                }
                for (int s = -1; s <= 1; s++) {
                    int x = cx + side.dx * s, z = cz + side.dz * s;
                    Pos p = new Pos(x, stepY, z);
                    if (taken.contains(p)) {
                        continue;
                    }
                    extra.add(k == k0 ? new BlockOp(p, Role.FOUNDATION, Facing.NORTH, Variant.NONE)
                            : new BlockOp(p, Role.PORCH_STAIRS, out.opposite(), Variant.NONE));
                    taken.add(p);
                    for (int y = stepY - 1; y > stepY - FILL_DEPTH; y--) {
                        if (!world.hollow(x, y, z)) {
                            break;
                        }
                        Pos q = new Pos(x, y, z);
                        extra.add(new BlockOp(q, Role.FOUNDATION, Facing.NORTH, Variant.NONE));
                        taken.add(q);
                    }
                }
            } else {
                if (top <= groundY) {
                    return; // склон опустился до уровня входа
                }
                for (int s = -1; s <= 1; s++) {
                    int x = cx + side.dx * s, z = cz + side.dz * s;
                    for (int y = groundY + 1; y <= groundY + 3; y++) {
                        Pos p = new Pos(x, y, z);
                        if (!taken.contains(p) && world.natural(x, y, z)) {
                            extra.add(new BlockOp(p, Role.AIR, Facing.NORTH, Variant.NONE));
                            taken.add(p);
                        }
                    }
                }
            }
        }
    }

    /**
     * Уровень земли дома по рельефу под ним («магнит»): дом не висит на фундаменте до самой низины, а садится в склон.
     * Подсыпка дороже срезки (лишние слои фундамента видно со стороны), поэтому берётся нижняя треть высот земли под
     * основанием, но не выше нижнего края плюс {@link #MAX_PLINTH}. Результат не зависит от hint, пока земля в пределах окна
     * поиска вокруг него, — повторный расчёт даёт тот же уровень.
     *
     * @param cells клетки основания дома (x, z) на уровне земли
     * @param hint  уровень, от которого ищется земля (блок под ногами игрока)
     * @return уровень земли дома; hint, если земли под основанием нет
     */
    public static int settleLevel(Probe world, Collection<Pos> cells, int hint) {
        List<Integer> heights = new ArrayList<>();
        for (Pos c : cells) {
            if (Math.floorMod(c.x(), LEVEL_SAMPLE) != 0 || Math.floorMod(c.z(), LEVEL_SAMPLE) != 0) {
                continue;
            }
            int s = surface(world, c.x(), hint + CUT_HEIGHT, c.z());
            if (s != Integer.MIN_VALUE) {
                heights.add(s);
            }
        }
        if (heights.isEmpty()) {
            return hint;
        }
        heights.sort(null);
        int level = heights.get((heights.size() - 1) / 3);
        return Math.min(level, heights.get(0) + MAX_PLINTH);
    }

    /** Верхний блок земли столбца не выше from: пустоту, листву и стволы деревьев пропускаем. */
    static int surface(Probe world, int x, int from, int z) {
        for (int y = from; y > from - CUT_HEIGHT - FILL_DEPTH && !world.isOutsideBuildHeight(y); y--) {
            if (world.ground(x, y, z)) {
                return y;
            }
        }
        return Integer.MIN_VALUE;
    }

    /** Что посадке нужно знать о мире; в игре — уровень, в тестах — вымышленный рельеф. */
    public interface Probe {
        /** Пустота: воздух, трава и цветы, снежный покров, вода и лава — сюда подсыпаем. */
        boolean hollow(int x, int y, int z);

        /** Природный блок (не воздух), который можно срезать: земля, камень, песок, деревья. */
        boolean natural(int x, int y, int z);

        /** Земля: не пустота и не дерево. */
        boolean ground(int x, int y, int z);

        /** Листва и ветви дерева: кроны соседних деревьев над постройкой срезаются. */
        default boolean foliage(int x, int y, int z) {
            return false;
        }

        boolean isOutsideBuildHeight(int y);

        /**
         * Плита для полублочной ступени дороги поверх блока state (точное состояние, «minecraft:black_concrete»): та же
         * порода, а у блоков без своей плиты — тёмная или светлая каменная по цвету; null — плиты не ставить.
         */
        default String slabOf(String state) {
            return null;
        }
    }

    /** Зонд по уровню: серверному при постройке, клиентскому для голограммы. */
    public static Probe of(Level level) {
        return new Probe() {
            private BlockState at(int x, int y, int z) {
                return level.getBlockState(new BlockPos(x, y, z));
            }

            @Override
            public boolean hollow(int x, int y, int z) {
                BlockState s = at(x, y, z);
                return s.isAir() || s.canBeReplaced() || !s.getFluidState().isEmpty() && !s.isSolid();
            }

            @Override
            public boolean natural(int x, int y, int z) {
                BlockState s = at(x, y, z);
                return !s.isAir() && PlacementCheck.overwritable(s);
            }

            @Override
            public boolean ground(int x, int y, int z) {
                BlockState s = at(x, y, z);
                return !hollow(x, y, z) && !s.is(BlockTags.LEAVES) && !s.is(BlockTags.LOGS);
            }

            @Override
            public boolean foliage(int x, int y, int z) {
                BlockState s = at(x, y, z);
                return s.is(BlockTags.LEAVES);
            }

            @Override
            public boolean isOutsideBuildHeight(int y) {
                return level.isOutsideBuildHeight(y);
            }

            @Override
            public String slabOf(String state) {
                if (state == null) {
                    return null;
                }
                int cut = state.indexOf('[');
                Identifier id = Identifier.tryParse(cut < 0 ? state : state.substring(0, cut));
                Block block = id == null ? null : BuiltInRegistries.BLOCK.getOptional(id).orElse(null);
                return block == null ? null : BuiltInRegistries.BLOCK.getKey(HalfSlabs.of(block)).toString();
            }
        };
    }

    private static long key(int x, int z) {
        return ((long) x << 32) | (z & 0xffffffffL);
    }
}
