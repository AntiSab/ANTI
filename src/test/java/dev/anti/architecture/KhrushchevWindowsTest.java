package dev.anti.architecture;

import dev.anti.config.*;
import dev.anti.core.BlockOp;
import dev.anti.core.BuildingPlan;
import dev.anti.core.Pos;
import dev.anti.core.Role;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** Хрущёвка: примерно в 70 % домов окна 2×2 или 2×3, даже у очень длинного дома. */
class KhrushchevWindowsTest {
    @Test
    void mostKhrushchevsHaveSmallWindows() {
        int small = 0, total = 40;
        for (int seed = 1; seed <= total; seed++) {
            BuildingSpec spec = SpecValidator.validate(BuildingSpec.defaultsFor(BuildingType.PANEL_BLOCK).toBuilder()
                    .buildingStyle(BuildingStyle.KHRUSHCHEV).width(85).depth(12).floors(5).floorHeight(5).seed(seed).build(), 1000).spec();
            BuildingPlan p = new PanelBlockStrategy().plan(spec);
            int m = p.margin();
            Set<Pos> glass = new HashSet<>();
            for (BlockOp o : p.ops()) {
                // стекло фасада (z = d − 1) выше первого этажа
                if (o.role() == Role.WINDOW && o.pos().z() - m == spec.depth() - 1 && o.pos().y() > spec.foundationDepth() + 5) {
                    glass.add(o.pos());
                }
            }
            boolean ok = !glass.isEmpty();
            for (Pos q : glass) {
                // ширина ряда стекла и высота столбца стекла
                int wl = 1;
                while (glass.contains(new Pos(q.x() + wl, q.y(), q.z()))) wl++;
                int hl = 1;
                while (glass.contains(new Pos(q.x(), q.y() + hl, q.z()))) hl++;
                ok &= wl <= 2 && hl <= 3;
            }
            if (ok) {
                small++;
            }
        }
        assertTrue(small >= total / 2 && small <= total * 9 / 10, "домов с окнами 2×2/2×3: " + small + " из " + total);
    }
}
