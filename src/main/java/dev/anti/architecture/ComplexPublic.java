package dev.anti.architecture;

import dev.anti.architecture.ComplexSite.Box;
import dev.anti.architecture.ComplexSite.Wall;
import dev.anti.config.RoofShape;
import dev.anti.core.Facing;
import dev.anti.core.Role;
import dev.anti.core.Variant;

/**
 * Общественные здания комплексов: школа, торговый центр, торговые ряды; общие детали для ComplexCivic (каланча,
 * вертолётная площадка, палата).
 */
final class ComplexPublic {
    private ComplexPublic() {}

    // ---------------------------------------------------------------- пожарная часть

    /** Каланча над углом корпуса: кирпичный ствол с узкими окнами, смотровая площадка с перилами, шатёр и флаг. */
    static void tower(ComplexSite c, Box t, int top) {
        int roofTop = top;
        for (int x = t.x0(); x <= t.x1(); x++) {
            for (int z = t.z0(); z <= t.z1(); z++) {
                roofTop = Math.max(roofTop, ComplexBuildings.highest(c, x, z, top));
            }
        }
        int tt = Math.max(top + 2 * c.fh, roofTop + 4);
        for (int x = t.x0(); x <= t.x1(); x++) {
            for (int z = t.z0(); z <= t.z1(); z++) {
                for (int y = top + 1; y < tt; y++) {
                    boolean edge = t.edge(x, z);
                    boolean slit = edge && !t.corner(x, z) && (x == t.x0() + 1 || z == t.z0() + 2) && (y - top) % 4 == 2;
                    c.g.put(x, y, z, !edge ? Role.AIR : slit ? Role.WINDOW : Role.BRICK_WALL);
                }
            }
        }
        // смотровая площадка шире ствола, перила по краю
        for (int x = t.x0() - 1; x <= t.x1() + 1; x++) {
            for (int z = t.z0() - 1; z <= t.z1() + 1; z++) {
                c.g.put(x, tt, z, Role.ROOF_TRIM);
                boolean ring = x == t.x0() - 1 || x == t.x1() + 1 || z == t.z0() - 1 || z == t.z1() + 1;
                if (ring) {
                    c.g.put(x, tt + 1, z, Role.INTERIOR_RAILING);
                }
            }
        }
        for (int x : new int[] {t.x0(), t.x1()}) {
            for (int z : new int[] {t.z0(), t.z1()}) {
                for (int y = tt + 1; y <= tt + 3; y++) {
                    c.g.put(x, y, z, Role.WALL_POST);
                }
            }
        }
        UrbanRoofs.pitched(c.g, RoofShape.HIP, t.rect(), tt + 3, 1, 1);
        int fx = t.cx(), fz = t.cz();
        int peak = ComplexBuildings.highest(c, fx, fz, tt + 3);
        for (int y = peak + 1; y <= peak + 3; y++) {
            c.g.put(fx, y, fz, Role.INTERIOR_RAILING);
        }
        c.g.put(fx + 1, peak + 3, fz, Role.MURAL_RED);
        c.g.put(fx + 2, peak + 3, fz, Role.MURAL_RED);
    }

    /** Вертолётная площадка на плоской кровле: серый круг, жёлтое кольцо, белая «H». */
    static void helipad(ComplexSite c, Box b, int deckY) {
        int r = Math.min(4, (Math.min(b.width(), b.depth()) - 3) / 2);
        int cx = b.x1() - r - 2, cz = b.cz();
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                int q = dx * dx + dz * dz;
                if (q > r * r + r) {
                    continue;
                }
                boolean ring = q > (r - 1) * (r - 1) + (r - 1);
                boolean h = Math.abs(dz) <= Math.max(1, r - 2) && (Math.abs(dx) == Math.max(1, r - 2) || dz == 0 && Math.abs(dx) < r - 2)
                        || r <= 3 && dz == 0 && dx == 0;
                c.g.put(cx + dx, deckY, cz + dz, ring ? Role.MURAL_SUN : h ? Role.MURAL_WHITE : Role.MURAL_GRAY);
            }
        }
    }

    // ---------------------------------------------------------------- школа

    /** Школа: корпус с большими окнами, крыльцо с козырьком и вывеской, перед школой сквер с площадью и скамейками. */
    static void school(ComplexSite c) {
        int bd = Math.min(14, Math.max(9, c.d / 2));
        if (c.s.shape().isLetter()) {
            // корпус-буква глубже, чтобы в него поместились крылья и двор; перед ним остаётся хотя бы полоса сквера
            bd = Math.max(bd, Math.min(c.d - 6, Footprints.minSide(c.s.shape(), 5)));
        }
        Box lot = new Box(0, c.w - 1, 0, c.d - 1);
        Box b = new Box(0, c.w - 1, 0, bd - 1);
        c.ground(lot, Role.FLOOR);
        int top = c.box(b, c.floors, c.fh, Role.FACADE_PRIMARY);
        c.body = b;
        c.windowsAll(b, c.floors, c.fh, 3, 1);
        Wall fr = b.front();
        int mid = fr.mid();
        c.door(fr, mid, c.f + 1);
        c.door(fr, mid + 1, c.f + 1);
        c.entranceX = mid;
        // козырёк на двух столбах
        for (int x = mid - 1; x <= mid + 2; x++) {
            for (int q = 1; q <= 2; q++) {
                c.put(fr, x, q, c.f + 3, Role.ROOF_TRIM);
            }
        }
        for (int x : new int[] {mid - 1, mid + 2}) {
            for (int y = c.f + 1; y <= c.f + 2; y++) {
                c.put(fr, x, 2, y, Role.WALL_POST);
            }
        }
        if (c.fh >= 5) {
            c.sign(fr, mid - 2, mid + 3, c.f + 4, Role.MURAL_BLUE);
        }
        // перед крыльцом мощёная полоса, дальше сквер до ограды
        schoolPark(c, new Box(1, c.w - 2, bd + 3, c.d - 2), mid);
        // ограда двора с калиткой напротив входа
        for (int x = 0; x < c.w; x++) {
            if (Math.abs(x - mid) > 1) {
                c.g.put(x, c.f + 1, c.d - 1, Role.YARD_FENCE);
            }
        }
        for (int z = bd; z < c.d; z++) {
            c.g.put(0, c.f + 1, z, Role.YARD_FENCE);
            c.g.put(c.w - 1, c.f + 1, z, Role.YARD_FENCE);
        }
        c.roof(b, top, c.s.roofShape(), UrbanRoofs.Parapet.SOLID);
        c.flights(b, c.floors, c.fh);
    }

    /**
     * Школьный сквер: газон, дорожка от крыльца к калитке, на ней мощёная площадь (с фонтаном, если просторно,
     * иначе с клумбой), скамейки по краям площади, фонари по углам, деревья вдоль ограды.
     * На мелком дворе — только дорожка со скамейками.
     */
    private static void schoolPark(ComplexSite c, Box y, int mid) {
        if (y.depth() < 1 || y.width() < 5) {
            return;
        }
        for (int x = y.x0(); x <= y.x1(); x++) {
            for (int z = y.z0(); z <= y.z1(); z++) {
                c.g.put(x, c.f, z, Role.YARD_GRASS);
            }
        }
        for (int z = y.z0(); z < c.d; z++) {
            c.g.put(mid, c.f, z, Role.FLOOR);
            c.g.put(mid + 1, c.f, z, Role.FLOOR);
        }
        int ph = Math.min(4, Math.min((y.depth() - 3) / 2, (y.width() - 8) / 2));
        int cz = y.cz();
        if (ph >= 2) {
            Box plaza = new Box(mid - ph, mid + 1 + ph, cz - ph, cz + ph);
            for (int x = plaza.x0(); x <= plaza.x1(); x++) {
                for (int z = plaza.z0(); z <= plaza.z1(); z++) {
                    c.g.put(x, c.f, z, Role.FLOOR);
                }
            }
            if (ph >= 3) {
                c.fountain(mid, cz, 2);
            } else {
                c.flowers(new Box(mid, mid + 1, cz, cz));
            }
            for (int x : new int[] {plaza.x0(), plaza.x1()}) {
                for (int z : new int[] {plaza.z0(), plaza.z1()}) {
                    c.lamp(x, z, 4);
                }
            }
            int len = Math.min(3, plaza.depth() - 2);
            c.bench(plaza.x0() - 1, cz - len / 2, Facing.WEST, Facing.SOUTH, len);
            c.bench(plaza.x1() + 1, cz - len / 2, Facing.EAST, Facing.SOUTH, len);
            c.bench(plaza.x0() + 1, plaza.z0() - 1, Facing.NORTH, Facing.EAST, Math.max(1, mid - plaza.x0() - 2));
            c.bench(mid + 3, plaza.z0() - 1, Facing.NORTH, Facing.EAST, Math.max(1, plaza.x1() - mid - 3));
        } else {
            for (int z = y.z0() + 1; z < y.z1(); z += 4) {
                c.bench(mid - 1, z, Facing.WEST, Facing.SOUTH, Math.min(2, y.z1() - z));
                c.bench(mid + 2, z, Facing.EAST, Facing.SOUTH, Math.min(2, y.z1() - z));
            }
        }
        // деревья вдоль боковых оград
        for (int z = y.z0() + 1; z < y.z1(); z += 4) {
            for (int x : new int[] {y.x0() + 1, y.x1() - 1}) {
                if (ComplexOpen.lawn(c, x, z, 1)) {
                    c.tree(x, z, 14, 4);
                }
            }
        }
    }

    // ---------------------------------------------------------------- торговый центр

    /** Торговый центр: стеклянный атриум с тамбуром, вывески брендов, витрины первого этажа, галерея со световым фонарём. */
    static void mall(ComplexSite c) {
        int pz = 5;
        Box lot = new Box(0, c.w - 1, 0, c.d - 1);
        Box b = new Box(0, c.w - 1, 0, c.d - 1 - pz);
        c.ground(lot, Role.FLOOR);
        int top = c.box(b, c.floors, c.fh, Role.FACADE_PRIMARY);
        c.body = b;
        Wall fr = b.front();
        int mid = fr.mid();
        // витрины первого этажа по фасаду и окна на торцах
        c.windows(fr, c.f, 1, Math.max(1, c.fh - 2), 5, 1);
        c.windows(b.left(), c.f, 2, Math.max(2, c.fh - 2), 3, 5);
        c.windows(b.right(), c.f, 2, Math.max(2, c.fh - 2), 3, 5);
        // стеклянный атриум во всю высоту
        for (int a = mid - 4; a <= mid + 4; a++) {
            for (int y = c.f + 1; y < top; y++) {
                boolean slab = (y - c.f) % c.fh == 0;
                c.put(fr, a, 0, y, slab || Math.abs(a - mid) == 4 ? Role.STRUCTURE : Role.WINDOW);
            }
        }
        // тамбур входа
        Box vb = new Box(mid - 3, mid + 3, b.z1(), b.z1() + 2);
        c.box(vb, 1, c.fh, Role.WINDOW);
        UrbanRoofs.flat(c.g, vb.rect(), c.f + c.fh, vb::contains, UrbanRoofs.Parapet.THIN);
        for (int x = vb.x0() + 1; x < vb.x1(); x++) {
            for (int y = c.f + 1; y < c.f + c.fh; y++) {
                c.g.put(x, y, b.z1(), Role.AIR);
            }
        }
        // вход — проём 3 на 3 без двери
        for (int a = mid - 1; a <= mid + 1; a++) {
            for (int y = c.f + 1; y <= c.f + 3; y++) {
                c.put(vb.front(), a, 0, y, Role.AIR);
            }
        }
        c.entranceX = mid;
        // вывески брендов слева и справа от атриума
        for (int side : new int[] {-1, 1}) {
            int sc = side < 0 ? (fr.a0() + mid - 4) / 2 : (mid + 4 + fr.a1()) / 2;
            int half = Math.min(4, Math.max(1, (mid - 4 - fr.a0()) / 2 - 1));
            Role color = c.signColor();
            int sy = top - 2;
            if (sy > c.f + c.fh) {
                for (int a = sc - half; a <= sc + half; a++) {
                    c.put(fr, a, 0, sy + 1, color);
                    c.put(fr, a, 0, sy - 1, color);
                }
                c.sign(fr, sc - half, sc + half, sy, color);
            }
        }
        // галерея: пустота через верхние этажи с перилами, световой фонарь над ней
        // два больших эскалатора из чёрного бетона на все этажи; если зал мал — галерея с обычными маршами у стены
        boolean escalators = ComplexMall.build(c, b);
        Box gal = new Box(b.x0() + 4 + c.fh, b.x1() - 4, b.cz() - 2, b.cz() + 2);
        if (!escalators && c.floors > 1 && gal.width() >= 3 && gal.z0() > b.z0() + 5) {
            for (int k = 1; k < c.floors; k++) {
                int slab = c.f + k * c.fh;
                for (int x = gal.x0() - 1; x <= gal.x1() + 1; x++) {
                    for (int z = gal.z0() - 1; z <= gal.z1() + 1; z++) {
                        if (gal.contains(x, z)) {
                            c.g.put(x, slab, z, Role.AIR);
                        } else {
                            c.g.put(x, slab + 1, z, Role.INTERIOR_RAILING);
                        }
                    }
                }
            }
        }
        c.roof(b, top, c.s.roofShape(), UrbanRoofs.Parapet.SOLID);
        if (!escalators && c.s.roofShape() == RoofShape.FLAT && gal.width() >= 3) {
            for (int x = gal.x0(); x <= gal.x1(); x++) {
                for (int z = gal.z0(); z <= gal.z1(); z++) {
                    c.g.put(x, top, z, Role.WINDOW);
                }
            }
        }
        ComplexMall.lift(c, b);
        c.roofTech(b, top);
        // парковка: белая разметка мест, фонари по краям
        for (int x = 1; x < c.w - 1; x += 3) {
            if (x >= vb.x0() - 1 && x <= vb.x1() + 1) {
                continue;
            }
            for (int z = c.d - 3; z < c.d; z++) {
                c.g.put(x, c.f, z, Role.MURAL_WHITE);
            }
        }
        c.lamp(0, c.d - 1, 5);
        c.lamp(c.w - 1, c.d - 1, 5);
        c.flights(b, c.floors, c.fh);
    }

    // ---------------------------------------------------------------- торговые ряды

    /** Торговые ряды: аркада по фасаду (столбы, арки из ступеней), лавки за ней с дверью и двумя окнами, пилястры выше. */
    static void marketRows(ComplexSite c) {
        int ar = 2;
        Box lot = new Box(0, c.w - 1, 0, c.d - 1);
        Box b = lot;
        c.ground(lot, Role.FLOOR);
        int top = c.box(b, c.floors, c.fh, Role.FACADE_PRIMARY);
        c.body = b;
        Wall fr = b.front();
        int inner = b.z1() - ar - 1;
        int archTop = c.f + c.fh - 1;
        // аркада: столбы через 4, проёмы, арки ступенями
        for (int x = b.x0() + 1; x < b.x1(); x++) {
            boolean column = (x - b.x0()) % 4 == 0;
            for (int y = c.f + 1; y < archTop; y++) {
                c.g.put(x, y, b.z1(), column ? Role.STRUCTURE : Role.AIR);
            }
            for (int z = inner + 1; z < b.z1(); z++) {
                c.g.put(x, c.f, z, Role.FLOOR);
            }
            if (!column && c.fh >= 5) {
                int off = (x - b.x0()) % 4;
                if (off == 1 && x + 2 < b.x1()) {
                    c.g.put(x, archTop - 1, b.z1(), Role.PORCH_STAIRS, Facing.WEST, Variant.STAIRS_TOP);
                } else if (off == 3) {
                    c.g.put(x, archTop - 1, b.z1(), Role.PORCH_STAIRS, Facing.EAST, Variant.STAIRS_TOP);
                }
            }
        }
        // фасад лавок за аркадой: в каждом пролёте дверь и два окна
        for (int x = b.x0() + 1; x < b.x1(); x++) {
            for (int y = c.f + 1; y < c.f + c.fh; y++) {
                c.g.put(x, y, inner, Role.FACADE_SECONDARY);
            }
        }
        Wall shops = new Wall(Facing.SOUTH, inner, b.x0(), b.x1());
        for (int a = b.x0(); a + 4 <= b.x1(); a += 4) {
            c.door(shops, a + 2, c.f + 1);
            for (int y = c.f + 2; y <= c.f + Math.max(2, c.fh - 2); y++) {
                c.put(shops, a + 1, 0, y, Role.WINDOW);
                c.put(shops, a + 3, 0, y, Role.WINDOW);
            }
            ComplexInteriors.stall(c, b, a, inner);
            // перегородка между лавками через пролёт
            if ((a - b.x0()) % 8 == 0 && a > b.x0()) {
                for (int z = b.z0() + 1; z < inner; z++) {
                    if (z <= b.z0() + 4 && a <= b.x0() + c.fh + 3) {
                        continue;
                    }
                    for (int y = c.f + 1; y < c.f + c.fh; y++) {
                        c.g.put(a, y, z, Role.FACADE_SECONDARY);
                    }
                }
            }
        }
        int center = b.x0() + 2 + 4 * ((b.width() - 5) / 8);
        c.entranceX = Math.min(center, b.x1() - 2);
        // верхние этажи: окна над арками, пилястры над столбами
        for (int k = 1; k < c.floors; k++) {
            int slab = c.f + k * c.fh;
            for (int x = b.x0() + 1; x < b.x1(); x++) {
                int off = (x - b.x0()) % 4;
                for (int y = slab + 1; y < slab + c.fh; y++) {
                    boolean win = off != 0 && y >= slab + 2 && y <= slab + Math.max(2, c.fh - 2);
                    c.put(fr, x, 0, y, off == 0 ? Role.FACADE_SECONDARY : win ? Role.WINDOW : Role.FACADE_PRIMARY);
                }
            }
        }
        for (Wall wl : new Wall[] {b.back(), b.left(), b.right()}) {
            for (int k = 0; k < c.floors; k++) {
                c.windows(wl, c.f + k * c.fh, 2, Math.max(2, c.fh - 2), 2, 2);
            }
        }
        if (c.fh >= 5) {
            int m = fr.mid();
            c.sign(new Wall(Facing.SOUTH, b.z1(), b.x0(), b.x1()), m - 3, m + 3, archTop, Role.MURAL_BLUE);
        }
        c.roof(b, top, c.s.roofShape(), UrbanRoofs.Parapet.BALUSTRADE);
        c.flights(b, c.floors, c.fh);
    }
}
