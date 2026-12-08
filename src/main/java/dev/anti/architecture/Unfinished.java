package dev.anti.architecture;

import dev.anti.config.BuildingSpec;
import dev.anti.config.BuildingType;
import dev.anti.core.BlockOp;
import dev.anti.core.BuildingPlan;
import dev.anti.core.EntityOp;
import dev.anti.core.Facing;
import dev.anti.core.Pos;
import dev.anti.core.Role;
import dev.anti.core.Variant;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.SplittableRandom;

/**
 * Недостроенный дом: из готового плана остаются достроенные этажи (по {@link BuildingSpec#built()}), следующий этаж — каркас
 * (низкий цоколь стены и столбы через четыре блока, без окон, дверей и мебели), выше — ничего, крыши нет. С одной из сторон, кроме
 * фасада, стоят строительные леса до верха каркаса.
 *
 * <p>Столб каркаса — сплошная колонна из блока цоколя под ним, от цоколя до верха каркаса: куски стены над вырезанными окнами и
 * дверями не остаются висеть в воздухе.</p>
 *
 * <p>Перекрытия у домов лежат на высотах {@code foundationDepth + k · floorHeight}; по ним и режется план. Работает над планом,
 * а не над генератором дома: поэтому одинаково для частного дома, панельного и башни.</p>
 */
public final class Unfinished {
    /** Роли стен и несущих блоков: из них собирается каркас; всё остальное (окна, двери, мебель, балконы, крыша) на каркасе не нужно. */
    private static final Set<Role> STRUCTURE = EnumSet.of(Role.FOUNDATION, Role.STRUCTURE, Role.FACADE_PRIMARY, Role.FACADE_SECONDARY,
            Role.BRICK_WALL, Role.MURAL_SUN, Role.MURAL_RAY, Role.MURAL_DARK, Role.MURAL_CREEPER, Role.MURAL_ZOMBIE, Role.MURAL_BLUE,
            Role.MURAL_RED, Role.MURAL_PINK, Role.MURAL_PURPLE, Role.MURAL_BROWN, Role.MURAL_WHITE, Role.MURAL_CYAN, Role.MURAL_GRAY,
            Role.MURAL_LBLUE);

    /** Столбы каркаса стоят там, где младшие два бита x и z совпадают: вдоль любой стены — каждый четвёртый блок. */
    private static final int PILLAR_MASK = 3;

    private static final int SCAFFOLD_BOTTOM = RoomTemplates.intern("minecraft:scaffolding[bottom=true,distance=0,waterlogged=false]");
    private static final int SCAFFOLD = RoomTemplates.intern("minecraft:scaffolding[bottom=false,distance=0,waterlogged=false]");

    private Unfinished() {}

    /** Подходит ли здание: только жилые дома, и только если достроено меньше ста процентов. */
    public static boolean applies(BuildingSpec spec) {
        return spec.built() < 100 && (spec.type() == BuildingType.PRIVATE_HOUSE || spec.type() == BuildingType.PANEL_BLOCK
                || spec.type() == BuildingType.MODERN_TOWER);
    }

    /** Сколько этажей достроено полностью при заданной достроенности: хотя бы ноль, и всегда меньше всех этажей дома. */
    public static int finishedFloors(BuildingSpec spec) {
        int whole = spec.floors() * Math.max(0, Math.min(99, spec.built())) / 100;
        return Math.max(0, Math.min(spec.floors() - 1, whole));
    }

    public static BuildingPlan apply(BuildingPlan plan, BuildingSpec spec) {
        if (!applies(spec)) {
            return plan;
        }
        int deck = spec.foundationDepth() + finishedFloors(spec) * spec.floorHeight(); // перекрытие над последним готовым этажом
        int top = deck + spec.floorHeight() - 1; // верх каркаса
        List<BlockOp> ops = new ArrayList<>(plan.ops().size() / 2);
        java.util.Map<Long, BlockOp> plinth = new java.util.LinkedHashMap<>(); // цоколь каркаса: столбец (x, z) → его блок
        int x0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z0 = Integer.MAX_VALUE, z1 = Integer.MIN_VALUE;
        for (BlockOp op : plan.ops()) {
            int y = op.pos().y();
            if (y > deck && !frame(op, deck, top)) {
                continue;
            }
            if (y == deck + 1 && STRUCTURE.contains(op.role())) {
                plinth.put(column(op.pos().x(), op.pos().z()), op);
            }
            ops.add(op);
            if (STRUCTURE.contains(op.role())) {
                x0 = Math.min(x0, op.pos().x());
                x1 = Math.max(x1, op.pos().x());
                z0 = Math.min(z0, op.pos().z());
                z1 = Math.max(z1, op.pos().z());
            }
        }
        // столбы — после всего (сортировка устойчивая): на месте вырезанного окна колонну не перебьёт воздух проёма
        for (BlockOp base : plinth.values()) {
            if (((base.pos().x() ^ base.pos().z()) & PILLAR_MASK) != 0) {
                continue;
            }
            for (int y = deck + 2; y <= top; y++) {
                ops.add(new BlockOp(new Pos(base.pos().x(), y, base.pos().z()), base.role(), base.facing(), base.variant(), base.mask(),
                        base.variantKey(), base.section()));
            }
        }
        if (x0 <= x1) {
            scaffolding(ops, plan, spec, x0, x1, z0, z1, top);
        }
        ops.sort(Comparator.comparingInt((BlockOp o) -> o.pos().y()).thenComparingInt(o -> o.pos().x()).thenComparingInt(o -> o.pos().z()));
        List<EntityOp> entities = new ArrayList<>();
        for (EntityOp e : plan.entities()) {
            if (e.cell().y() <= deck) {
                entities.add(e);
            }
        }
        return new BuildingPlan(plan.sizeX(), top + 2, plan.sizeZ(), ops, plan.entranceOutside(), plan.front(), plan.margin(), entities,
                plan.steps());
    }

    /**
     * Остаётся ли операция выше перекрытия: воздух (он освобождает место) и цоколь — стена в один блок над перекрытием; столбы над
     * цоколем строятся отдельно, выше каркаса — ничего.
     */
    private static boolean frame(BlockOp op, int deck, int top) {
        int y = op.pos().y();
        if (y > top) {
            return false;
        }
        if (op.role() == Role.AIR) {
            return true;
        }
        return y == deck + 1 && STRUCTURE.contains(op.role());
    }

    private static long column(int x, int z) {
        return ((long) x << 32) | (z & 0xffffffffL);
    }

    /**
     * Леса вдоль одной стены (не фасада): одноблочная стенка из лесов от земли до верха каркаса. Сторона берётся по seed дома;
     * в границы плана (отступ {@code margin}) леса укладываются, а если места нет — пропускаются.
     */
    private static void scaffolding(List<BlockOp> ops, BuildingPlan plan, BuildingSpec spec, int x0, int x1, int z0, int z1, int top) {
        SplittableRandom rnd = new SplittableRandom(spec.seed() * 0x9E3779B97F4A7C15L + 0x51);
        Facing[] sides = new Facing[3];
        int n = 0;
        for (Facing f : Facing.values()) {
            if (f != plan.front()) {
                sides[n++] = f;
            }
        }
        Facing side = sides[rnd.nextInt(n)];
        boolean alongX = side == Facing.NORTH || side == Facing.SOUTH;
        int fixed = switch (side) {
            case NORTH -> z0 - 1;
            case SOUTH -> z1 + 1;
            case WEST -> x0 - 1;
            case EAST -> x1 + 1;
        };
        int from = (alongX ? x0 : z0) + 1, to = (alongX ? x1 : z1) - 1;
        int ground = spec.foundationDepth() + 1;
        for (int a = from; a <= to; a++) {
            int x = alongX ? a : fixed, z = alongX ? fixed : a;
            if (x < 0 || z < 0 || x >= plan.sizeX() || z >= plan.sizeZ()) {
                return; // за границей плана: леса не ставятся, чтобы не выйти за размеры
            }
            for (int y = ground; y <= top + 1; y++) {
                ops.add(new BlockOp(new Pos(x, y, z), Role.FURNITURE, Facing.NORTH, Variant.NONE, 0, y == ground ? SCAFFOLD_BOTTOM : SCAFFOLD));
            }
        }
    }
}
