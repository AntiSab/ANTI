package dev.anti.transport;

import dev.anti.architecture.RoomTemplates;
import dev.anti.core.BlockOp;
import dev.anti.core.BuildingPlan;
import dev.anti.core.Facing;
import dev.anti.core.Pos;
import dev.anti.core.Role;
import dev.anti.core.Variant;

import java.util.ArrayList;
import java.util.List;

/**
 * План машины для обычного размещения: каждый блок — точное состояние образца (роль FURNITURE с ключом состояния), поэтому
 * шины из табличек, люки и ступени не красятся палитрой дома. Нос плана смотрит на восток (+x); поворот на дорогу делает
 * размещение. Перекраска — {@link VehicleScheme}. Таблички и кнопки нижнего слоя в план не попадают (см. {@link #omitted}).
 */
public final class VehiclePlans {
    private VehiclePlans() {}

    /**
     * Что не ставится: таблички и кнопки на нижнем слое. У образцов там шины из настенных табличек и ступицы-кнопки колёс; на
     * дороге они торчат досками и кнопками по бокам колёс, поэтому снимаются (игрок, 2026-11-09). Выше нижнего слоя таблички
     * (номера, детали) и кнопки (фары) остаются.
     */
    public static boolean omitted(VehicleCell c) {
        if (c.y() != 0) {
            return false;
        }
        String name = VehicleScheme.baseName(c.state());
        return name.endsWith("sign") || name.endsWith("_button");
    }

    /** Сколько блоков ставит план машины. */
    public static int blockCount(VehicleModel model) {
        int n = 0;
        for (VehicleCell c : model.cells()) {
            n += omitted(c) ? 0 : 1;
        }
        return n;
    }

    public static BuildingPlan plan(VehicleModel model, VehicleScheme scheme) {
        java.util.Set<String> accents = model.accentDyes();
        List<BlockOp> ops = new ArrayList<>(model.cells().size());
        for (VehicleCell c : model.cells()) {
            if (omitted(c)) {
                continue;
            }
            int key = RoomTemplates.intern(scheme.applyAll(c.state(), accents));
            ops.add(new BlockOp(new Pos(c.x(), c.y(), c.z()), Role.FURNITURE, Facing.NORTH, Variant.NONE, 0, key));
        }
        // привязка — клетка перед носом посередине ширины; margin 0: у машины нет свесов за габаритом
        return new BuildingPlan(model.length(), model.height(), model.width(), ops,
                new Pos(model.length(), 0, model.width() / 2), Facing.EAST, 0, List.of(), false);
    }

    public static BuildingPlan plan(VehicleModel model) {
        return plan(model, VehicleScheme.ORIGINAL);
    }
}
