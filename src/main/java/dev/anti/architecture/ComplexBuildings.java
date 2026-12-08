package dev.anti.architecture;

import dev.anti.architecture.ComplexSite.Box;
import dev.anti.architecture.ComplexSite.Wall;
import dev.anti.config.ComplexKind;
import dev.anti.config.FootprintShape;
import dev.anti.config.RoofShape;
import dev.anti.core.BlockOp;
import dev.anti.core.Facing;
import dev.anti.core.Role;
import dev.anti.core.Variant;

/** Небольшие постройки комплексов: баня, склад, магазин, ларьки, кафе, гаражи, АЗС. */
final class ComplexBuildings {
    private ComplexBuildings() {}

    /**
     * Здание по образцу игрока (ComplexSamples), если есть образец под размеры, этажи, высоту этажа и крышу участка. Форма плана
     * образцов — прямоугольник; для остальных форм и размеров здание строится кодом, как раньше.
     */
    private static boolean fromSample(ComplexSite c, ComplexKind kind) {
        if (c.s.shape() != FootprintShape.BOX) {
            return false;
        }
        var sample = ComplexSamples.pick(kind, c.w, c.d, c.floors, c.fh, c.s.roofShape());
        if (sample.isEmpty()) {
            return false;
        }
        c.ground(new Box(0, c.w - 1, 0, c.d - 1), Role.FLOOR);
        ComplexSamples.place(c, sample.get());
        return true;
    }

    // ---------------------------------------------------------------- баня

    /** На малом участке — бревенчатая баня с предбанником под общей крышей, на большом — городская баня. */
    static void bathhouse(ComplexSite c) {
        if (c.w <= 12 && c.d <= 11) {
            logBath(c);
        } else {
            publicBath(c);
        }
    }

    /** Сруб: стены из брёвен с выпусками на углах, крыльцо под общей крышей, печь с трубой, полки в парилке. */
    private static void logBath(ComplexSite c) {
        int pd = 2;
        Box lot = new Box(0, c.w - 1, 0, c.d - 1);
        Box b = new Box(0, c.w - 1, 0, c.d - 1 - pd);
        c.ground(lot, Role.YARD_GRASS);
        int top = c.box(b, c.floors, c.fh, Role.YARD_LOG);
        // углы сруба «в обло»: брёвна выходят за угол через ряд то вдоль x, то вдоль z
        for (int x : new int[] {b.x0(), b.x1()}) {
            for (int z : new int[] {b.z0(), b.z1()}) {
                int sx = x == b.x0() ? -1 : 1, sz = z == b.z0() ? -1 : 1;
                for (int y = c.f + 1; y < top; y++) {
                    c.g.put(x, y, z, Role.YARD_LOG);
                    if ((y & 1) == 0) {
                        c.g.putIfFree(x + sx, y, z, Role.YARD_LOG, Facing.NORTH, Variant.NONE, 0);
                    } else {
                        c.g.putIfFree(x, y, z + sz, Role.YARD_LOG, Facing.NORTH, Variant.NONE, 0);
                    }
                }
            }
        }
        // маленькие окна
        for (Wall wl : b.walls()) {
            for (int k = 0; k < c.floors; k++) {
                c.windows(wl, c.f + k * c.fh, 2, 2, 1, 3);
            }
        }
        // предбанник слева, парилка справа за перегородкой
        int door = b.x0() + 2;
        c.door(b.front(), door, c.f + 1);
        c.entranceX = door;
        int px = Math.max(door + 2, b.cx());
        // у двухэтажной бани вдоль задней стены идёт марш наверх, перегородка и полки ему мешали бы
        if (c.floors == 1 && px < b.x1() - 2 && b.depth() >= 4) {
            for (int z = b.z0() + 1; z < b.z1(); z++) {
                for (int y = c.f + 1; y < c.f + c.fh; y++) {
                    c.g.put(px, y, z, Role.YARD_LOG);
                }
            }
            // дверь в парилку ближе к фасаду, полки — у задней стены
            int dz = b.z1() - 1;
            c.g.put(px, c.f + 1, dz, Role.DOOR, Facing.EAST, Variant.DOOR_LOWER);
            c.g.put(px, c.f + 2, dz, Role.DOOR, Facing.EAST, Variant.DOOR_UPPER);
            // полки в два яруса вдоль задней стены
            for (int x = px + 1; x < b.x1(); x++) {
                c.g.put(x, c.f + 2, b.z0() + 1, Role.FRAME_SLAB, Facing.NORTH, Variant.SLAB_TOP);
                if (b.depth() >= 6) {
                    c.g.put(x, c.f + 1, b.z0() + 2, Role.FRAME_SLAB, Facing.NORTH, Variant.SLAB_TOP);
                }
            }
            // лавка в предбаннике
            c.g.put(b.x0() + 1, c.f + 1, b.z0() + 1, Role.FRAME_SLAB, Facing.NORTH, Variant.SLAB_TOP);
            // веники и шайки: бочка в предбаннике, каменка обложена камнем, на полке парилки — ковш
            c.putIfAir(b.x0() + 1, c.f + 1, b.z1() - 1, Role.FURNITURE, Facing.NORTH, Variant.NONE, CARGO[0]);
            c.putIfAir(px + 1, c.f + 1, b.z0() + 1, Role.FURNITURE, Facing.NORTH, Variant.NONE, GARAGE_STUFF[3]);
        }
        // каменка у правой стены, труба выше крыши
        int sx = b.x1() - 1, sz = b.z1() - 1;
        c.g.put(sx, c.f + 1, sz, Role.FOUNDATION);
        c.g.put(sx, c.f + 2, sz, Role.FOUNDATION);
        // крыльцо: настил, столбы и балка
        for (int x = lot.x0(); x <= lot.x1(); x++) {
            for (int z = b.z1() + 1; z <= lot.z1(); z++) {
                c.g.put(x, c.f, z, Role.FRAME_SLAB, Facing.NORTH, Variant.SLAB_TOP);
            }
        }
        boolean pitched = c.s.roofShape() != RoofShape.FLAT;
        for (int x : new int[] {lot.x0(), lot.x1()}) {
            for (int y = c.f + 1; y < top; y++) {
                c.g.put(x, y, lot.z1(), Role.YARD_LOG);
            }
        }
        for (int x = lot.x0(); x <= lot.x1(); x++) {
            c.g.put(x, top, lot.z1(), Role.YARD_LOG);
        }
        for (int z = b.z1() + 1; z <= lot.z1(); z++) {
            c.g.put(lot.x0(), top, z, Role.YARD_LOG);
            c.g.put(lot.x1(), top, z, Role.YARD_LOG);
        }
        c.roof(pitched ? lot : b, top, c.s.roofShape(), UrbanRoofs.Parapet.THIN);
        chimney(c, sx, sz, c.f + 3, Role.FOUNDATION);
        c.flights(b, c.floors, c.fh);
    }

    /** Городская баня: кирпичный корпус, портик с вывеской, бассейн в зале, высокая труба котельной. */
    private static void publicBath(ComplexSite c) {
        Box lot = new Box(0, c.w - 1, 0, c.d - 1);
        Box b = new Box(0, c.w - 1, 0, c.d - 3);
        c.ground(lot, Role.FLOOR);
        int top = c.box(b, c.floors, c.fh, Role.FACADE_PRIMARY);
        c.body = b;
        c.windowsAll(b, c.floors, c.fh, 2, 2);
        Wall fr = b.front();
        int mid = fr.mid();
        c.door(fr, mid, c.f + 1);
        c.door(fr, mid + 1, c.f + 1);
        c.entranceX = mid;
        if (c.fh >= 5) {
            c.sign(fr, mid - 3, mid + 4, c.f + c.fh - 1, Role.MURAL_BLUE);
        }
        // портик: две колонны и плита над входом
        for (int x : new int[] {mid - 2, mid + 3}) {
            for (int y = c.f + 1; y < c.f + c.fh - 1; y++) {
                c.g.put(x, y, b.z1() + 2, Role.WALL_POST);
            }
        }
        for (int x = mid - 3; x <= mid + 4; x++) {
            for (int z = b.z1() + 1; z <= b.z1() + 2; z++) {
                c.g.put(x, c.f + c.fh - 1, z, Role.ROOF_TRIM);
            }
        }
        // бассейн в зале первого этажа
        int pz0 = b.z0() + (c.floors > 1 ? 6 : 3);
        Box pool = new Box(b.x0() + 3, b.x1() - 3, pz0, b.z1() - 3);
        if (pool.width() >= 3 && pool.depth() >= 3) {
            for (int x = pool.x0(); x <= pool.x1(); x++) {
                for (int z = pool.z0(); z <= pool.z1(); z++) {
                    c.g.put(x, c.f + 1, z, pool.edge(x, z) ? Role.FOUNDATION : Role.WATER);
                }
            }
        }
        c.roof(b, top, c.s.roofShape(), UrbanRoofs.Parapet.SOLID);
        // труба котельной в заднем правом углу
        for (int x = b.x1() - 2; x <= b.x1() - 1; x++) {
            for (int z = b.z0() + 1; z <= b.z0() + 2; z++) {
                chimney(c, x, z, c.f + 1, Role.BRICK_WALL);
            }
        }
        int ct = highest(c, b.x1() - 2, b.z0() + 1, c.f);
        for (int x = b.x1() - 3; x <= b.x1(); x++) {
            for (int z = b.z0(); z <= b.z0() + 3; z++) {
                if (x == b.x1() - 3 || x == b.x1() || z == b.z0() || z == b.z0() + 3) {
                    c.g.put(x, ct, z, Role.ROOF_TRIM);
                }
            }
        }
        c.roofTech(b, top);
        c.flights(b, c.floors, c.fh);
    }

    /** Самая высокая занятая клетка столбца начиная с fromY. */
    static int highest(ComplexSite c, int x, int z, int fromY) {
        int top = fromY;
        for (int y = fromY; y < fromY + 120; y++) {
            BlockOp op = c.g.get(x, y, z);
            if (op != null && op.role() != Role.AIR) {
                top = y;
            }
        }
        return top;
    }

    /** Труба: столб от fromY до двух блоков выше всего, что над ним (крыши). */
    static void chimney(ComplexSite c, int x, int z, int fromY, Role role) {
        int top = Math.max(highest(c, x, z, fromY), fromY) + 2;
        for (int y = fromY; y <= top; y++) {
            c.g.put(x, y, z, role);
        }
    }

    // ---------------------------------------------------------------- склад

    /** Склад: рифлёные стены, ворота с сигнальной разметкой, окна под карнизом, стеллажи с ящиками. */
    static void warehouse(ComplexSite c) {
        if (fromSample(c, ComplexKind.WAREHOUSE)) {
            return;
        }
        int ad = 3;
        Box lot = new Box(0, c.w - 1, 0, c.d - 1);
        Box b = new Box(0, c.w - 1, 0, c.d - 1 - ad);
        c.ground(lot, Role.FLOOR);
        int top = c.box(b, c.floors, c.fh, Role.FACADE_PRIMARY);
        c.body = b;
        // профлист: вертикальные рёбра через блок
        for (Wall wl : b.walls()) {
            for (int a = wl.a0() + 1; a < wl.a1(); a += 2) {
                for (int y = c.f + 1; y < top; y++) {
                    if (c.isWall(wl, a, y)) {
                        c.put(wl, a, 0, y, Role.FACADE_SECONDARY);
                    }
                }
            }
        }
        // ленты окон под карнизом каждого этажа
        for (Wall wl : b.walls()) {
            for (int k = 0; k < c.floors; k++) {
                c.windows(wl, c.f + k * c.fh, c.fh - 2, c.fh - 2, 2, 2);
            }
        }
        Wall fr = b.front();
        int gh = Math.min(4, c.fh - 2);
        int doorA = b.x0() + 2;
        c.door(fr, doorA, c.f + 1);
        c.entranceX = doorA;
        for (int a = b.x0() + 4; a + 2 <= b.x1() - 2; a += 7) {
            c.gate(fr, a, a + 2, c.f + 1, gh);
            for (int y = c.f + 1; y <= c.f + gh; y++) {
                Role stripe = (y & 1) == 0 ? Role.MURAL_SUN : Role.MURAL_DARK;
                c.put(fr, a - 1, 0, y, stripe);
                c.put(fr, a + 3, 0, y, stripe);
            }
            for (int z = b.z1() + 1; z < c.d; z++) {
                c.g.put(a - 1, c.f, z, Role.MURAL_SUN);
                c.g.put(a + 3, c.f, z, Role.MURAL_SUN);
            }
        }
        // стеллажи и штабеля груза — по образцу склада игрока
        ComplexStyle.warehouse(c, b);
        // стол кладовщика у входной двери: монитор, стул, шкаф с накладными
        int oy = c.f + 1;
        ComplexStyle.workplace(c, b.x0() + 1, oy, b.z1() - 3, Facing.EAST);
        c.putIfAir(b.x0() + 1, oy, b.z1() - 4, Role.CABINET, Facing.EAST, Variant.NONE, 0);
        c.putIfAir(b.x0() + 1, oy + 1, b.z1() - 4, Role.CABINET, Facing.EAST, Variant.NONE, 0);
        c.roof(b, top, c.s.roofShape(), UrbanRoofs.Parapet.SOLID);
        c.roofTech(b, top);
        c.flights(b, c.floors, c.fh);
    }

    /** Груз на поддонах и в гаражах. */
    private static final int[] CARGO = {RoomTemplates.intern("minecraft:barrel[facing=up,open=false]"),
            RoomTemplates.intern("minecraft:hay_block[axis=y]"), RoomTemplates.intern("minecraft:composter[level=0]"),
            RoomTemplates.intern("minecraft:barrel[facing=up,open=false]")};
    /** Что стоит у задней стены гаражного бокса. */
    private static final int[] GARAGE_STUFF = {RoomTemplates.intern("minecraft:crafting_table"),
            RoomTemplates.intern("minecraft:smithing_table"), RoomTemplates.intern("minecraft:barrel[facing=up,open=false]"),
            RoomTemplates.intern("minecraft:cauldron"), RoomTemplates.intern("minecraft:anvil[facing=north]"),
            RoomTemplates.intern("minecraft:coal_block")};

    // ---------------------------------------------------------------- магазин

    /** Магазин: витрины между колоннами, вывеска и полосатый навес, стеллажи и касса, тротуар с фонарями. */
    static void shop(ComplexSite c) {
        if (c.w >= 28 && c.d >= 18 && c.s.shape() == FootprintShape.BOX) {
            ComplexCivic.supermarket(c); // большой участок — супермаркет в стиле построек игрока
            return;
        }
        if (fromSample(c, ComplexKind.SHOP)) {
            return;
        }
        Box lot = new Box(0, c.w - 1, 0, c.d - 1);
        Box b = new Box(0, c.w - 1, 0, c.d - 3);
        c.ground(lot, Role.FLOOR);
        int top = c.box(b, c.floors, c.fh, Role.FACADE_PRIMARY);
        c.body = b;
        storefront(c, b, c.signColor());
        for (Wall wl : b.walls()) {
            for (int k = wl.out() == Facing.SOUTH ? 1 : 0; k < c.floors; k++) {
                c.windows(wl, c.f + k * c.fh, 2, Math.max(2, c.fh - 2), 2, 1);
            }
        }
        // полки, стеллажи из лесов и касса — по образцу магазина игрока
        for (int k = 0; k < c.floors; k++) {
            ComplexStyle.shopFloor(c, b, k, c.entranceX);
        }
        c.roof(b, top, c.s.roofShape(), UrbanRoofs.Parapet.SOLID);
        c.roofTech(b, top);
        c.lamp(lot.x0(), lot.z1(), 4);
        c.lamp(lot.x1(), lot.z1(), 4);
        c.flights(b, c.floors, c.fh);
    }

    /**
     * Витрина первого этажа на фасаде коробки: колонны через 5 блоков, низ — цоколь, выше стекло, под перекрытием
     * вывеска; дверь посередине, над витринами полосатый навес.
     */
    static void storefront(ComplexSite c, Box b, Role color) {
        Wall fr = b.front();
        int signY = c.f + c.fh - 1;
        boolean signRow = c.fh >= 5;
        for (int a = fr.a0() + 1; a < fr.a1(); a++) {
            boolean pier = (a - fr.a0()) % 5 == 0;
            for (int y = c.f + 1; y < c.f + c.fh; y++) {
                Role r = pier ? Role.STRUCTURE
                        : y == c.f + 1 ? Role.FACADE_SECONDARY
                        : y < signY || !signRow ? Role.WINDOW : color;
                c.put(fr, a, 0, y, r);
            }
        }
        if (signRow) {
            c.sign(fr, fr.a0() + 1, fr.a1() - 1, signY, color);
        }
        int mid = fr.mid();
        if ((mid - fr.a0()) % 5 == 0) {
            mid++;
        }
        c.door(fr, mid, c.f + 1);
        c.entranceX = mid;
        c.awning(fr, fr.a0() + 1, fr.a1() - 1, Math.max(c.f + 3, signY - 1), 2);
    }

    // ---------------------------------------------------------------- ларьки

    /** Ряд ларьков: цветной низ, остекление, окно выдачи с прилавком, козырёк и вывеска на крыше, дверь сзади. */
    static void kiosks(ComplexSite c) {
        Box lot = new Box(0, c.w - 1, 0, c.d - 1);
        c.ground(lot, Role.FLOOR);
        int kw = Math.min(5, c.w), kd = Math.min(4, c.d - 1);
        int n = Math.max(1, (c.w + 1) / (kw + 1));
        int span = n * kw + (n - 1);
        int x0 = (c.w - span) / 2;
        int z1 = c.d - 2;
        for (int i = 0; i < n; i++) {
            int kx = x0 + i * (kw + 1);
            kiosk(c, new Box(kx, kx + kw - 1, z1 - kd + 1, z1), c.signColor());
            if (i + 1 < n && c.rnd.nextBoolean()) {
                c.lamp(kx + kw, c.d - 1, 4);
            }
        }
        c.entranceX = c.w / 2;
    }

    private static void kiosk(ComplexSite c, Box k, Role color) {
        int top = c.f + 4;
        for (int x = k.x0(); x <= k.x1(); x++) {
            for (int z = k.z0(); z <= k.z1(); z++) {
                boolean edge = k.edge(x, z);
                c.g.put(x, c.f, z, Role.FLOOR);
                for (int y = c.f + 1; y < top; y++) {
                    Role r;
                    if (!edge) {
                        r = Role.AIR;
                    } else if (k.corner(x, z)) {
                        r = Role.STRUCTURE;
                    } else if (z == k.z0()) {
                        r = Role.FACADE_PRIMARY;
                    } else {
                        r = y == c.f + 1 ? color : Role.WINDOW;
                    }
                    c.g.put(x, y, z, r);
                }
                c.g.put(x, top, z, Role.ROOF_BLOCK);
            }
        }
        // козырёк по кругу
        for (int x = k.x0() - 1; x <= k.x1() + 1; x++) {
            for (int z = k.z0() - 1; z <= k.z1() + 1; z++) {
                if (!k.contains(x, z)) {
                    c.g.put(x, top, z, Role.SILL, Facing.NORTH, Variant.SLAB_BOTTOM);
                }
            }
        }
        Wall fr = k.front();
        int mid = fr.mid();
        // окно выдачи и прилавок снаружи и внутри
        c.put(fr, mid, 0, c.f + 2, Role.AIR);
        c.put(fr, mid, 0, c.f + 1, Role.SILL, Facing.NORTH, Variant.SLAB_TOP);
        c.put(fr, mid, 1, c.f + 1, Role.SILL, Facing.NORTH, Variant.SLAB_TOP);
        c.put(fr, mid, -1, c.f + 1, Role.SILL, Facing.NORTH, Variant.SLAB_TOP);
        c.g.put(fr.x(mid, 1), c.f + 2, fr.z(mid, 1), Role.FURNITURE, Facing.SOUTH, Variant.NONE,
                ComplexInteriors.STATIONS[c.rnd.nextInt(ComplexInteriors.STATIONS.length)]);
        // внутри: полки с товаром по углам у задней стены, бочка под прилавком сбоку
        if (k.depth() >= 4 && k.width() >= 5) {
            for (int x : new int[] {k.x0() + 1, k.x1() - 1}) {
                c.g.put(x, c.f + 1, k.z0() + 1, Role.CABINET, Facing.SOUTH, Variant.NONE);
                c.g.put(x, c.f + 2, k.z0() + 1, Role.CABINET, Facing.SOUTH, Variant.NONE);
            }
            c.g.put(k.x0() + 1, c.f + 1, k.z1() - 1, Role.FURNITURE, Facing.NORTH, Variant.NONE, CARGO[0]);
        }
        c.sign(new Wall(Facing.SOUTH, k.z1(), k.x0(), k.x1()), k.x0(), k.x1(), top + 1, color);
        if (k.depth() >= 3) {
            c.door(k.back(), k.back().mid(), c.f + 1);
        }
    }

    // ---------------------------------------------------------------- кафе

    /** Кафе: витрины и полосатый навес, вывеска на крыше, летняя веранда с оградой, столиками и зонтами. */
    static void cafe(ComplexSite c) {
        if (fromSample(c, ComplexKind.CAFE)) {
            return;
        }
        int td = c.d >= 12 ? 4 : 3;
        Box lot = new Box(0, c.w - 1, 0, c.d - 1);
        Box b = new Box(0, c.w - 1, 0, c.d - 1 - td);
        c.ground(lot, Role.FLOOR);
        int top = c.box(b, c.floors, c.fh, Role.FACADE_PRIMARY);
        c.body = b;
        Wall fr = b.front();
        int mid = fr.mid();
        c.windows(fr, c.f, 1, Math.max(1, c.fh - 2), 3, 1);
        for (Wall wl : b.walls()) {
            for (int k = wl.out() == Facing.SOUTH ? 1 : 0; k < c.floors; k++) {
                c.windows(wl, c.f + k * c.fh, 2, Math.max(2, c.fh - 2), 2, 1);
            }
        }
        c.door(fr, mid, c.f + 1);
        c.entranceX = mid;
        c.awning(fr, fr.a0(), fr.a1(), Math.max(c.f + 3, c.f + c.fh - 1), 2);
        // стойка, кухня и столики — по образцам кафе игрока
        int bz = b.z0() + (c.floors > 1 ? 5 : b.depth() >= 9 ? 3 : 2);
        ComplexStyle.cafe(c, b, bz, mid);
        // веранда: ограда с проходом, столики под зонтами
        for (int x = lot.x0(); x <= lot.x1(); x++) {
            if (Math.abs(x - mid) > 1) {
                c.g.put(x, c.f + 1, lot.z1(), Role.YARD_FENCE);
            }
        }
        for (int z = b.z1() + 1; z <= lot.z1(); z++) {
            c.g.put(lot.x0(), c.f + 1, z, Role.YARD_FENCE);
            c.g.put(lot.x1(), c.f + 1, z, Role.YARD_FENCE);
        }
        int tz = b.z1() + 1 + td / 2;
        for (int x = lot.x0() + 2; x <= lot.x1() - 2; x += 4) {
            if (Math.abs(x - mid) <= 1) {
                continue;
            }
            for (int y = c.f + 1; y <= c.f + 3; y++) {
                c.g.put(x, y, tz, Role.INTERIOR_RAILING);
            }
            ComplexStyle.seat(c, x - 1, c.f + 1, tz, Facing.WEST);
            ComplexStyle.seat(c, x + 1, c.f + 1, tz, Facing.EAST);
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    c.g.putIfFree(x + dx, c.f + 4, tz + dz, (dx + dz & 1) == 0 ? Role.AWNING : Role.AWNING_ALT,
                            Facing.NORTH, Variant.NONE, 0);
                }
            }
        }
        c.roof(b, top, c.s.roofShape(), UrbanRoofs.Parapet.SOLID);
        if (c.s.roofShape() == RoofShape.FLAT) {
            c.sign(new Wall(Facing.SOUTH, b.z1(), b.x0(), b.x1()), mid - 2, mid + 2, top + 1, c.signColor());
        }
        c.flights(b, c.floors, c.fh);
    }

    // ---------------------------------------------------------------- гаражи

    /** Гаражи: ряды боксов по 3 блока внутри с металлическими воротами; при глубоком участке — два ряда через проезд. */
    /** Асфальт и разметка гаражного кооператива — как у дорог. */
    private static final int ASPHALT = RoomTemplates.intern("minecraft:black_concrete");
    private static final int MARKING = RoomTemplates.intern("minecraft:white_concrete");
    private static final int GARAGE_ROW = 6;
    private static final int GARAGE_LANE = 6;

    /**
     * Гаражи: асфальт, ряды боксов воротами к проездам — «ряд, проезд, ряд», блоки идут вплотную друг за другом, через один
     * блок вместо боксов размечены места стоянки (половина гаражи, половина парковка). Вдоль восточного края — поперечный
     * проезд во всю глубину: в него выходят все проезды (в квартале к нему подходит подъезд с улицы).
     */
    static void garages(ComplexSite c) {
        Box lot = new Box(0, c.w - 1, 0, c.d - 1);
        c.ground(lot, Role.FLOOR);
        for (int x = 0; x < c.w; x++) {
            for (int z = 0; z < c.d; z++) {
                c.g.put(x, c.f, z, Role.FURNITURE, Facing.NORTH, Variant.NONE, ASPHALT);
            }
        }
        int aisle = c.w >= 4 * 4 + GARAGE_LANE ? GARAGE_LANE : 0;
        int x1 = c.w - 1 - aisle;
        int z = 0;
        int block = 0;
        while (z + GARAGE_ROW + GARAGE_LANE <= c.d) {
            boolean parking = block % 2 == 1;
            bay(c, new Box(0, x1, z, z + GARAGE_ROW - 1), Facing.SOUTH, parking);
            laneLine(c, x1, z + GARAGE_ROW + GARAGE_LANE / 2);
            int z2 = z + GARAGE_ROW + GARAGE_LANE;
            if (z2 + GARAGE_ROW <= c.d) {
                bay(c, new Box(0, x1, z2, z2 + GARAGE_ROW - 1), Facing.NORTH, parking);
                z = z2 + GARAGE_ROW;
            } else {
                z = z2;
            }
            block++;
        }
        if (block == 0) {
            // мелкий участок: один ряд боксов воротами на юг
            row(c, new Box(0, x1, 0, Math.max(3, c.d - 3)), Facing.SOUTH);
        }
        // фонари по краю поперечного проезда
        if (aisle > 0) {
            for (int lz = 2; lz < c.d - 1; lz += 10) {
                c.lamp(c.w - 1, lz, 5);
            }
        }
        c.entranceX = c.w / 2;
    }

    /** Ряд боксов воротами в сторону gates или ряд размеченных мест стоянки той же глубины. */
    private static void bay(ComplexSite c, Box r, Facing gates, boolean parking) {
        if (!parking) {
            row(c, r, gates);
            return;
        }
        // места 3 блока шириной: белые линии от дальней стены ряда на всю его глубину, кроме блока у проезда
        int z0 = gates == Facing.SOUTH ? r.z0() : r.z0() + 1;
        int z1 = gates == Facing.SOUTH ? r.z1() - 1 : r.z1();
        for (int x = r.x0(); x <= r.x1(); x += 3) {
            for (int z = z0; z <= z1; z++) {
                c.g.put(x, c.f, z, Role.FURNITURE, Facing.NORTH, Variant.NONE, MARKING);
            }
        }
    }

    /** Пунктир посередине проезда. */
    private static void laneLine(ComplexSite c, int x1, int z) {
        for (int x = 1; x <= x1; x++) {
            if (x % 4 < 2) {
                c.g.put(x, c.f, z, Role.FURNITURE, Facing.NORTH, Variant.NONE, MARKING);
            }
        }
    }

    private static void row(ComplexSite c, Box r, Facing gates) {
        int n = (r.width() - 1) / 4;
        if (n <= 0) {
            return;
        }
        int x0 = r.x0() + (r.width() - (4 * n + 1)) / 2;
        int top = c.f + 4;
        for (int i = 0; i < n; i++) {
            Box gb = new Box(x0 + 4 * i, x0 + 4 * i + 4, r.z0(), r.z1());
            Role wall = c.rnd.nextInt(4) == 0 ? Role.BRICK_WALL : Role.FACADE_PRIMARY;
            c.box(gb, 1, 4, wall);
            Wall gw = gates == Facing.SOUTH ? gb.front() : gb.back();
            if (c.rnd.nextInt(7) == 0) {
                // открытый бокс
                for (int a = gb.x0() + 1; a <= gb.x1() - 1; a++) {
                    c.put(gw, a, 0, c.f + 1, Role.AIR);
                    c.put(gw, a, 0, c.f + 2, Role.AIR);
                }
            } else {
                c.gate(gw, gb.x0() + 1, gb.x1() - 1, c.f + 1, 2);
            }
            // у задней стены бокса: верстак, бочка, наковальня или покрышки, над ними полка
            int back = gates == Facing.SOUTH ? gb.z0() + 1 : gb.z1() - 1;
            if (gb.depth() >= 5) {
                int sx = c.rnd.nextBoolean() ? gb.x0() + 1 : gb.x1() - 1;
                c.putIfAir(sx, c.f + 1, back, Role.FURNITURE, Facing.NORTH, Variant.NONE, GARAGE_STUFF[c.rnd.nextInt(GARAGE_STUFF.length)]);
                if (c.rnd.nextBoolean()) {
                    c.putIfAir(gb.x0() + 2, c.f + 1, back, Role.FURNITURE, Facing.NORTH, Variant.NONE, GARAGE_STUFF[c.rnd.nextInt(GARAGE_STUFF.length)]);
                }
                c.putIfAir(sx, c.f + 2, back, Role.CABINET, gates, Variant.NONE, 0);
            }
        }
        Box all = new Box(x0, x0 + 4 * n, r.z0(), r.z1());
        UrbanRoofs.flat(c.g, all.rect(), top, all::contains, UrbanRoofs.Parapet.THIN);
    }
}
