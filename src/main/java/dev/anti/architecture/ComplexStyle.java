package dev.anti.architecture;

import dev.anti.architecture.ComplexSite.Box;
import dev.anti.core.BlockOp;
import dev.anti.core.EntityOp;
import dev.anti.core.Facing;
import dev.anti.core.Role;
import dev.anti.core.Variant;

/**
 * Приёмы интерьера из образцов игрока (магазин, кафе, склад, отделы) для зданий, которые строятся кодом, — чтобы они
 * выглядели как его постройки. Столик — столбик забора под белым ковром со стульями-ступенями на подушках по торцам; стойка
 * бара — полки под белым ковром; касса — плиты чёрного бетона с забором и калиткой на конце и продавцом на подушке за ней;
 * товар — полки в два яруса блоками спина к спине и стеллажи из строительных лесов; кухня — коптильня, плавильня и печь
 * столбиком, сундуки, резные книжные полки под потолком; складской стеллаж — столбы забора через три клетки с полками-плитами
 * и грузом (тюки сушёной ламинарии, бочки, сундуки, улья, ящики). Всё ставится только в пустые клетки.
 */
final class ComplexStyle {
    private ComplexStyle() {}

    static final int CARPET = RoomTemplates.intern("minecraft:white_carpet");
    static final int SCAFFOLD = RoomTemplates.intern("minecraft:scaffolding[bottom=false,distance=0,waterlogged=false]");
    static final int KELP = RoomTemplates.intern("minecraft:dried_kelp_block");
    static final int BARREL = RoomTemplates.intern("minecraft:barrel[facing=up,open=false]");
    static final int BEEHIVE = RoomTemplates.intern("minecraft:beehive[facing=north,honey_level=0]");
    static final int CHEST = RoomTemplates.intern("minecraft:chest[facing=north,type=single,waterlogged=false]");
    static final int CHISELED = RoomTemplates.intern("minecraft:chiseled_bookshelf[facing=north,slot_0_occupied=false,"
            + "slot_1_occupied=false,slot_2_occupied=false,slot_3_occupied=false,slot_4_occupied=false,slot_5_occupied=false]");
    static final int PLATE = RoomTemplates.intern("minecraft:heavy_weighted_pressure_plate[power=0]");
    static final int SMOKER = RoomTemplates.intern("minecraft:smoker[facing=north,lit=false]");
    static final int BLAST = RoomTemplates.intern("minecraft:blast_furnace[facing=north,lit=false]");
    static final int FURNACE = RoomTemplates.intern("minecraft:furnace[facing=north,lit=false]");
    static final int BLACK = RoomTemplates.intern("minecraft:black_concrete");
    static final int IRON = RoomTemplates.intern("minecraft:iron_block");
    static final int BREWING = RoomTemplates.intern("minecraft:brewing_stand[has_bottle_0=false,has_bottle_1=false,has_bottle_2=false]");
    static final int CAULDRON = RoomTemplates.intern("minecraft:cauldron");
    static final int HANGING_LANTERN = RoomTemplates.intern("minecraft:lantern[hanging=true,waterlogged=false]");

    /** Монитор: открытый люк из бледного дуба — стоит вертикально у грани клетки, обращённой к пользователю. */
    static final int SCREEN = RoomTemplates.intern("minecraft:pale_oak_trapdoor[facing=north,half=bottom,open=true,powered=false,waterlogged=false]");

    // ---------------------------------------------------------------- кирпичики

    static boolean free(ComplexSite c, int x, int y, int z) {
        BlockOp cur = c.g.get(x, y, z);
        return cur != null && cur.role() == Role.AIR;
    }

    static boolean put(ComplexSite c, int x, int y, int z, Role role, Facing facing, Variant variant, int key) {
        if (!free(c, x, y, z)) {
            return false;
        }
        c.g.put(x, y, z, role, facing, variant, key);
        return true;
    }

    /** Точный блок; facing поворачивает состояние, записанное лицом на север. */
    static boolean lit(ComplexSite c, int x, int y, int z, int key, Facing facing) {
        return put(c, x, y, z, Role.FURNITURE, facing, Variant.NONE, key);
    }

    static boolean lit(ComplexSite c, int x, int y, int z, int key) {
        return lit(c, x, y, z, key, Facing.NORTH);
    }

    /** Монитор в клетке (x, y, z); пользователь — со стороны toUser (панель люка стоит у этой грани клетки, facing люка — от пользователя). */
    static boolean screen(ComplexSite c, int x, int y, int z, Facing toUser) {
        return put(c, x, y, z, Role.FURNITURE, toUser.opposite(), Variant.NONE, SCREEN);
    }

    /** Под клавиатурой нужна твёрдая столешница: стол, стойка, плита чёрного бетона (верхняя или двойная). */
    private static boolean deskTop(BlockOp o) {
        if (o == null) {
            return false;
        }
        return switch (o.role()) {
            case TABLE, COUNTER, FRAME_SLAB, SILL -> o.variant() == Variant.SLAB_TOP || o.role() == Role.COUNTER;
            case FURNITURE -> {
                String st = RoomTemplates.state(o.variantKey());
                yield st.contains("slab[type=top") || st.contains("slab[type=double");
            }
            default -> false;
        };
    }

    /**
     * Компьютер: монитор (открытый люк из бледного дуба) в клетке (x, y, z) и перед ним, на соседней клетке стола со стороны
     * пользователя, клавиатура — железная нажимная плита. Клавиатуры нет, если там нет столешницы.
     */
    static boolean computer(ComplexSite c, int x, int y, int z, Facing toUser) {
        if (!screen(c, x, y, z, toUser)) {
            return false;
        }
        int kx = x + toUser.dx, kz = z + toUser.dz;
        if (deskTop(c.g.get(kx, y - 1, kz))) {
            lit(c, kx, y, kz, PLATE);
        }
        return true;
    }

    /**
     * Рабочее место: стол из двух клеток (монитор у дальнего края, клавиатура перед ним) и стул-ступень с подушкой за ними,
     * спинкой от стола. (x, y, z) — клетка монитора на уровне пола, toUser — куда от монитора сидит человек. Если места на
     * третью клетку нет, стул ставится на вторую, если и на неё — остаётся стол с монитором.
     */
    static boolean workplace(ComplexSite c, int x, int y, int z, Facing toUser, Role desk, Variant deskVariant, int deskKey) {
        if (!free(c, x, y, z) || !free(c, x, y + 1, z)) {
            return false;
        }
        int kx = x + toUser.dx, kz = z + toUser.dz, sx = kx + toUser.dx, sz = kz + toUser.dz;
        boolean keys = free(c, kx, y, kz) && free(c, kx, y + 1, kz);
        boolean chair = keys && free(c, sx, y, sz);
        put(c, x, y, z, desk, Facing.NORTH, deskVariant, deskKey);
        if (keys && chair) {
            put(c, kx, y, kz, desk, Facing.NORTH, deskVariant, deskKey);
        } else if (keys) {
            seat(c, kx, y, kz, toUser);
            keys = false;
        }
        computer(c, x, y + 1, z, toUser);
        if (keys && chair) {
            seat(c, sx, y, sz, toUser);
        }
        return true;
    }

    /** Рабочее место со столом-плитой. */
    static boolean workplace(ComplexSite c, int x, int y, int z, Facing toUser) {
        return workplace(c, x, y, z, toUser, Role.TABLE, Variant.SLAB_TOP, 0);
    }

    /** Стул-ступень с белой подушкой, спинкой в сторону back. */
    static boolean seat(ComplexSite c, int x, int y, int z, Facing back) {
        if (!put(c, x, y, z, Role.STAIRS, back, Variant.NONE, 0)) {
            return false;
        }
        c.g.entities.add(new EntityOp(c.g.at(x, y, z), 0.5, 0.375, 0.5, "cushion", back, "white", 0));
        return true;
    }

    /** Полка товара высотой h, лицом в сторону face. */
    static void shelf(ComplexSite c, int x, int y, int z, Facing face, int h) {
        for (int dy = 0; dy < h; dy++) {
            if (!put(c, x, y + dy, z, Role.FRAME_SHELF, face, Variant.NONE, 0)) {
                return;
            }
        }
    }

    /** Стеллаж из строительных лесов высотой h. */
    static void scaffold(ComplexSite c, int x, int y, int z, int h) {
        for (int dy = 0; dy < h; dy++) {
            if (!lit(c, x, y + dy, z, SCAFFOLD)) {
                return;
            }
        }
    }

    /**
     * Столик образца: len столбиков под белым ковром от (x, z) в сторону dir, стулья по торцам спинками наружу. Ставится
     * только целиком — если свободны все клетки.
     */
    static boolean table(ComplexSite c, int x, int y, int z, Facing dir, int len) {
        for (int i = -1; i <= len; i++) {
            if (!free(c, x + dir.dx * i, y, z + dir.dz * i)) {
                return false;
            }
        }
        for (int i = 0; i < len; i++) {
            int tx = x + dir.dx * i, tz = z + dir.dz * i;
            c.g.put(tx, y, tz, Role.INTERIOR_RAILING);
            lit(c, tx, y + 1, tz, CARPET);
        }
        seat(c, x - dir.dx, y, z - dir.dz, dir.opposite());
        seat(c, x + dir.dx * len, y, z + dir.dz * len, dir);
        return true;
    }

    /** Кабинка: стол из двух столбиков вдоль x и по два стула с обеих длинных сторон (как на втором этаже кафе игрока). */
    static boolean booth(ComplexSite c, int x, int y, int z) {
        for (int dx = 0; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (!free(c, x + dx, y, z + dz)) {
                    return false;
                }
            }
        }
        for (int dx = 0; dx <= 1; dx++) {
            c.g.put(x + dx, y, z, Role.INTERIOR_RAILING);
            lit(c, x + dx, y + 1, z, CARPET);
            seat(c, x + dx, y, z - 1, Facing.NORTH);
            seat(c, x + dx, y, z + 1, Facing.SOUTH);
        }
        return true;
    }

    /** Груз склада: чаще тюки и бочки, реже сундуки и улья. */
    static int cargo(ComplexSite c) {
        return switch (c.rnd.nextInt(8)) {
            case 0, 1, 2 -> KELP;
            case 3, 4, 5 -> BARREL;
            case 6 -> CHEST;
            default -> BEEHIVE;
        };
    }

    /**
     * Складской стеллаж образца вдоль x: столбы забора через три клетки на всю высоту, между ними ярусы «груз, над ним
     * полка-плита»; часть ячеек пустует.
     */
    static void rack(ComplexSite c, int x0, int x1, int z, int y, int levels) {
        for (int x = x0; x <= x1; x++) {
            boolean post = (x - x0) % 3 == 0 || x == x1;
            for (int l = 0; l < levels; l++) {
                int cy = y + 2 * l;
                if (post) {
                    put(c, x, cy, z, Role.INTERIOR_RAILING, Facing.NORTH, Variant.NONE, 0);
                    put(c, x, cy + 1, z, Role.INTERIOR_RAILING, Facing.NORTH, Variant.NONE, 0);
                    continue;
                }
                int pick = c.rnd.nextInt(10);
                if (pick < 4) {
                    put(c, x, cy, z, Role.MURAL_BROWN, Facing.NORTH, Variant.NONE, 0); // ящик
                } else if (pick < 8) {
                    lit(c, x, cy, z, cargo(c));
                }
                put(c, x, cy + 1, z, Role.TABLE, Facing.NORTH, Variant.SLAB_TOP, 0);
            }
        }
    }

    /** Штабель груза одного вида на полу: пятно до 3×3 высотой один-два блока, плотнее к середине. */
    static void pile(ComplexSite c, int cx, int cz, int y) {
        int key = cargo(c);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                int far = Math.abs(dx) + Math.abs(dz);
                if (far == 2 && c.rnd.nextInt(3) != 0 || far == 1 && c.rnd.nextInt(4) == 0) {
                    continue;
                }
                if (lit(c, cx + dx, y, cz + dz, key) && (far == 0 || far == 1 && c.rnd.nextInt(3) == 0)) {
                    lit(c, cx + dx, y + 1, cz + dz, key);
                }
            }
        }
    }

    // ---------------------------------------------------------------- магазин

    /**
     * Торговый зал по образцу магазина игрока на этаже k: вдоль правой и левой стен полки в два яруса, у задней стены —
     * стеллажи из лесов и бочки, в зале блоки полок 4×2 спина к спине; на первом этаже слева от двери — касса из плит чёрного
     * бетона с забором и калиткой на конце и продавцом на подушке за ней. Угол с маршами наверх не занимается.
     */
    static void shopFloor(ComplexSite c, Box b, int k, int doorX) {
        int y = c.f + k * c.fh + 1;
        int xa = b.x0() + 1, xb = b.x1() - 1, za = b.z0() + 1, zb = b.z1() - 1;
        int stairX = c.floors > 1 ? b.x0() + c.fh + 5 : xa - 1, stairZ = b.z0() + 5;
        for (int z = za; z < zb; z++) {
            shelf(c, xb, y, z, Facing.WEST, 2);
        }
        for (int x = Math.max(xa + 1, stairX + 1); x <= xb - 2; x++) {
            int m = Math.floorMod(x - xa, 4);
            if (m < 2) {
                scaffold(c, x, y, za, 2);
            } else if (m == 2) {
                lit(c, x, y, za, BARREL);
            }
        }
        int islandZ1 = zb - 1;
        int counterZ = zb - 2;
        if (k == 0) {
            // касса: прилавок из чёрных плит, за ним стол с компьютером и кассир на подушке, торец прилавка закрыт забором
            int cx1 = Math.min(doorX - 3, xa + 3);
            if (cx1 >= xa + 1) {
                for (int x = xa; x <= cx1; x++) {
                    lit(c, x, y, counterZ, ComplexInteriors.BLACK_SLAB_TOP);
                }
                put(c, cx1 + 1, y, counterZ, Role.INTERIOR_RAILING, Facing.NORTH, Variant.NONE, 0);
                int rx = (xa + cx1) / 2;
                c.g.put(rx, y, counterZ, Role.AIR);
                workplace(c, rx, y, counterZ, Facing.SOUTH, Role.FURNITURE, Variant.NONE, ComplexInteriors.BLACK_SLAB_TOP);
                for (int x = xa; x <= cx1; x++) {
                    if (x != rx && x != rx + 1) {
                        lit(c, x, y + 1, counterZ, ComplexInteriors.STATIONS[c.rnd.nextInt(ComplexInteriors.STATIONS.length)]);
                    }
                }
            }
            islandZ1 = zb - 4;
        }
        for (int z = Math.max(za + 2, k == 0 || c.floors == 1 ? za + 2 : stairZ + 2); z <= (k == 0 ? zb - 3 : zb - 1); z++) {
            if (z > stairZ || xa > stairX) {
                shelf(c, xa, y, z, Facing.EAST, 2);
            }
        }
        for (int z = c.floors > 1 ? stairZ + 1 : za + 2; z + 1 <= islandZ1; z += 4) {
            for (int x = xa + 2; x + 3 <= xb - 2; x += 6) {
                for (int i = 0; i < 4; i++) {
                    shelf(c, x + i, y, z, Facing.NORTH, 2);
                    shelf(c, x + i, y, z + 1, Facing.SOUTH, 2);
                }
            }
        }
    }

    // ---------------------------------------------------------------- кафе

    /**
     * Зал кафе по образцам игрока. Первый этаж: стойка из полок под белым ковром в ряду barZ (у правой стены проход), за ней
     * кухня у задней стены — печи столбиком, столешницы, сундуки, леса, под потолком резные книжные полки; в зале столики
     * вдоль боковых стен и у витрин. Верхние этажи — кабинки рядами.
     */
    static void cafe(ComplexSite c, Box b, int barZ, int doorX) {
        int y = c.f + 1;
        int xa = b.x0() + 1, xb = b.x1() - 1, zb = b.z1() - 1;
        if (barZ < zb - 1) {
            for (int x = xa + 1; x <= xb - 2; x++) {
                if (put(c, x, y, barZ, Role.FRAME_SHELF, Facing.SOUTH, Variant.NONE, 0)) {
                    lit(c, x, y + 1, barZ, CARPET);
                }
            }
        }
        if (barZ - b.z0() >= 3) {
            // у двухэтажного кафе кухня — правее марша вдоль задней стены
            int kz = b.z0() + 1, kx = c.floors > 1 ? b.x0() + c.fh + 4 : xa;
            if (lit(c, kx, y, kz, SMOKER, Facing.SOUTH) && lit(c, kx, y + 1, kz, BLAST, Facing.SOUTH)) {
                lit(c, kx, y + 2, kz, FURNACE, Facing.SOUTH);
            }
            for (int x = kx + 1; x <= xb - 2; x++) {
                int m = Math.floorMod(x - kx, 5);
                if (m == 1 || m == 2) {
                    put(c, x, y, kz, Role.MODERN_STAIRS, Facing.NORTH, Variant.STAIRS_TOP, 0); // столешница
                    lit(c, x, y + 2, kz, CHISELED, Facing.SOUTH);
                } else if (m == 3) {
                    lit(c, x, y, kz, CHEST, Facing.SOUTH);
                } else if (m == 4) {
                    scaffold(c, x, y, kz, 2);
                } else {
                    lit(c, x, y, kz, BARREL);
                }
            }
        }
        // столики вдоль боковых стен: стул, столбик, стул — через клетку
        for (int z = barZ + 2; z + 1 <= zb - 1; z += 4) {
            table(c, xa, y, z, Facing.SOUTH, 1);
            table(c, xb, y, z, Facing.SOUTH, 1);
        }
        // в просторном зале посередине кабинки на четверых, проход от двери к стойке свободен
        if (zb - barZ >= 5) {
            for (int bx = xa + 3; bx + 1 <= xb - 3; bx += 5) {
                if (bx - 1 <= doorX && doorX <= bx + 2) {
                    continue;
                }
                booth(c, bx, y, barZ + 3);
            }
        }
        // у витрин — столики на двоих и на четверых, проход от двери свободен
        boolean wide = true;
        int x = xa + 1;
        while (x <= xb - 1) {
            int len = wide ? 2 : 1;
            if (x - 1 <= doorX + 1 && x + len >= doorX - 1) {
                x = doorX + 3;
                continue;
            }
            if (x + len > xb) {
                break;
            }
            table(c, x, y, zb, Facing.EAST, len);
            wide = !wide;
            x += len + 3;
        }
        for (int k = 1; k < c.floors; k++) {
            int yk = c.f + k * c.fh + 1;
            for (int z = b.z0() + 7; z + 1 <= zb - 1; z += 5) {
                for (int bx = xa + 1; bx + 1 <= xb - 1; bx += 4) {
                    booth(c, bx, yk, z);
                }
            }
        }
    }

    // ---------------------------------------------------------------- склад

    /**
     * Склад по образцу игрока: ряды стеллажей через проход от задней стены до зоны погрузки, перед воротами — штабеля груза
     * на полу (тюки, бочки, сундуки, улья).
     */
    static void warehouse(ComplexSite c, Box b) {
        int y = c.f + 1;
        int levels = Math.max(1, Math.min(2, (c.fh - 1) / 2));
        int z = b.z0() + (c.floors > 1 ? 6 : 2);
        int last = z;
        for (; z <= b.z1() - 7; z += 4) {
            rack(c, b.x0() + 2, b.x1() - 2, z, y, levels);
            last = z;
        }
        int zone0 = last + 3, zone1 = b.z1() - 3;
        if (zone1 < zone0) {
            return;
        }
        for (int x = b.x0() + 3; x <= b.x1() - 3; x += 5 + c.rnd.nextInt(4)) {
            pile(c, x, zone0 + c.rnd.nextInt(zone1 - zone0 + 1), y);
        }
    }
}
