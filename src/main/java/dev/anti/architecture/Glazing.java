package dev.anti.architecture;

import dev.anti.config.BuildingSpec;
import dev.anti.core.BlockKind;
import dev.anti.core.BlockOp;
import dev.anti.core.BuildingPlan;
import dev.anti.core.Facing;
import dev.anti.core.Pos;
import dev.anti.core.Role;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Остекление панелями: окна-блоки заменяются стеклянными панелями того же цвета, соединёнными с соседями.
 * Стекло, у которого соседние стёкла есть по обеим осям (стеклянная кровля, пол эркера, угол толстого стекла),
 * остаётся блоком: панель лежать не умеет.
 */
final class Glazing {
    private Glazing() {}

    static BuildingPlan apply(BuildingPlan plan, BuildingSpec spec) {
        if (!spec.glassPanes()) {
            return plan;
        }
        List<BlockOp> all = plan.ops();
        // Ёмкость задаётся сразу: без неё отображение клеток перестраивается несколько раз — и когда
        // заполняется операциями, и когда в него добавляются панели.
        Map<Pos, BlockOp> at = new HashMap<>(all.size() * 4 / 3 + 4);
        for (BlockOp o : all) {
            at.put(o.pos(), o);
        }
        // Панель i-й операции вместо второго отображения проёмов, которое потом переливалось в at целиком:
        // операции уникальны по клетке (план собран из сетки), поэтому панель достаточно держать рядом.
        BlockOp[] paneOf = new BlockOp[all.size()];
        for (int i = 0; i < all.size(); i++) {
            BlockOp o = all.get(i);
            if (o.role() == Role.WINDOW && !(glass(at, o.pos(), Facing.EAST) && glass(at, o.pos(), Facing.NORTH))) {
                paneOf[i] = new BlockOp(o.pos(), Role.WINDOW_PANE, o.facing(), o.variant(), 0, o.variantKey(), o.section());
            }
        }
        for (BlockOp pane : paneOf) {
            if (pane != null) {
                at.put(pane.pos(), pane);
            }
        }
        List<BlockOp> ops = new ArrayList<>(all.size());
        for (int i = 0; i < all.size(); i++) {
            BlockOp o = all.get(i);
            BlockOp pane = paneOf[i];
            if (pane == null) {
                ops.add(o);
                continue;
            }
            int mask = 0;
            for (Facing side : Facing.SIDES) {
                BlockOp n = at.get(o.pos().add(side.dx, 0, side.dz));
                // ступени тоже: у арочного окна фабрики верхняя панель стоит между ступенями скругления
                if (n != null && (n.role().kind() == BlockKind.CONNECTING || n.role().kind() == BlockKind.FULL_BLOCK
                        || n.role().kind() == BlockKind.STAIRS || PlanGrid.gateAlong(n, side))) {
                    mask |= 1 << side.ordinal();
                }
            }
            ops.add(pane.withMask(mask));
        }
        return new BuildingPlan(plan.sizeX(), plan.sizeY(), plan.sizeZ(), List.copyOf(ops), plan.entranceOutside(),
                plan.front(), plan.margin(), plan.entities(), plan.steps());
    }

    /** Стекло хотя бы с одной стороны по оси направления side. */
    private static boolean glass(Map<Pos, BlockOp> at, Pos p, Facing side) {
        return isGlass(at.get(p.add(side.dx, 0, side.dz))) || isGlass(at.get(p.add(-side.dx, 0, -side.dz)));
    }

    private static boolean isGlass(BlockOp o) {
        return o != null && (o.role() == Role.WINDOW || o.role() == Role.WINDOW_PANE);
    }
}
