package dev.anti.architecture;

import dev.anti.architecture.ComplexSite.Box;
import dev.anti.architecture.ComplexSite.Wall;
import dev.anti.core.EntityOp;
import dev.anti.core.Facing;
import dev.anti.core.Role;
import dev.anti.core.Variant;

/**
 * Обстановка комплексов, придуманная кодом по духу образцов игрока: прилавки торговых рядов (как в образце магазина: полки у
 * стены, прилавок из чёрного бетона, продавец на подушке), баня, электростанция. Торговый центр — в {@link ComplexMall}.
 * Чёрный бетон, как и в образцах, остаётся точным блоком; компьютеры — люк из бледного дуба и железная плита; остальное —
 * роли палитры.
 */
final class ComplexInteriors {
    private ComplexInteriors() {}

    private static final int BLACK = RoomTemplates.intern("minecraft:black_concrete");
    private static final int BLACK_SLAB_BOTTOM = RoomTemplates.intern("minecraft:black_concrete_slab[type=bottom,waterlogged=false]");
    static final int BLACK_SLAB_TOP = RoomTemplates.intern("minecraft:black_concrete_slab[type=top,waterlogged=false]");

    /** Товар и станки рынка (набор из образца рынка игрока): блоки без направления. */
    static final int[] STATIONS = {RoomTemplates.intern("minecraft:crafting_table"), RoomTemplates.intern("minecraft:cartography_table"),
            RoomTemplates.intern("minecraft:fletching_table"), RoomTemplates.intern("minecraft:smithing_table"),
            RoomTemplates.intern("minecraft:stonecutter[facing=south]"), RoomTemplates.intern("minecraft:cauldron"),
            RoomTemplates.intern("minecraft:brewing_stand[has_bottle_0=false,has_bottle_1=false,has_bottle_2=false]"),
            RoomTemplates.intern("minecraft:potted_pink_tulip"), RoomTemplates.intern("minecraft:barrel[facing=up,open=false]"),
            RoomTemplates.intern("minecraft:loom[facing=south]"), RoomTemplates.intern("minecraft:beehive[facing=south,honey_level=0]"),
            RoomTemplates.intern("minecraft:chest[facing=south,type=single,waterlogged=false]")};


    static void black(ComplexSite c, int x, int y, int z, int state) {
        c.g.put(x, y, z, Role.FURNITURE, Facing.NORTH, Variant.NONE, state);
    }

    // ---------------------------------------------------------------- торговые ряды

    /**
     * Лавка торговых рядов по образцу магазина: полки у задней стены, прилавок из чёрных плит под окнами у входа и продавец на
     * подушке; проход к двери свободен. Первый этаж: пролёт a..a+4, дверь в колонке a+2, задняя стена — z0, лицевая — inner.
     */
    static void stall(ComplexSite c, Box b, int a, int inner) {
        int stairsEdge = c.floors > 1 ? b.x0() + c.fh + 4 : b.x0();
        for (int x = a + 1; x <= a + 3; x++) {
            if (x <= stairsEdge) {
                continue;
            }
            for (int y = c.f + 1; y <= c.f + 2; y++) {
                c.g.put(x, y, b.z0() + 1, Role.FRAME_SHELF, Facing.SOUTH, Variant.NONE);
            }
        }
        if (a + 1 <= stairsEdge || inner - 3 <= b.z0() + 2) {
            return;
        }
        black(c, a + 1, c.f + 1, inner - 1, BLACK_SLAB_TOP);
        black(c, a + 3, c.f + 1, inner - 1, BLACK_SLAB_TOP);
        c.g.put(a + 1, c.f + 1, inner - 2, Role.STAIRS, Facing.SOUTH, Variant.NONE);
        c.g.entities.add(new EntityOp(c.g.at(a + 1, c.f + 1, inner - 2), 0.5, 0.375, 0.5, "cushion", Facing.SOUTH, "white", 0));
        // товар на прилавке: станки и бочки, как на рынке игрока
        for (int x : new int[] {a + 1, a + 3}) {
            c.g.put(x, c.f + 2, inner - 1, Role.FURNITURE, Facing.SOUTH, Variant.NONE, STATIONS[c.rnd.nextInt(STATIONS.length)]);
        }
    }

}
