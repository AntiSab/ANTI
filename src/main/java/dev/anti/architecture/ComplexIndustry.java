package dev.anti.architecture;

import dev.anti.architecture.ComplexSite.Box;
import dev.anti.architecture.ComplexSite.Wall;
import dev.anti.core.Facing;
import dev.anti.core.Role;
import dev.anti.core.Variant;

import java.util.EnumSet;

/** Промышленные комплексы: электростанция и трансформатор (будка или открытая подстанция). */
final class ComplexIndustry {
    private ComplexIndustry() {}

    // ---------------------------------------------------------------- электростанция

    /**
     * Тепловая электростанция: машинный зал с ленточными окнами и воротами, кирпичная котельная выше зала,
     * две трубы в красно-белую полоску за котельной, градирни справа от въезда, открытая подстанция слева,
     * бетонная ограда с воротами по середине фасада и проезд к залу.
     */
    static void powerPlant(ComplexSite c) {
        Box lot = new Box(0, c.w - 1, 0, c.d - 1);
        c.ground(lot, Role.FLOOR);
        int mx = (c.w - 1) / 2;
        c.fence(lot, Role.WALL_POST, 5, EnumSet.of(Facing.SOUTH));
        c.entranceX = mx;
        int hw = Math.max(12, c.w * 11 / 20), hd = Math.max(10, c.d / 2);
        // справа от зала должны поместиться котельная (7) и трубы (5) с проходами
        Box hall = new Box(2, Math.min(c.w - 19, 2 + hw - 1), 2, 2 + hd - 1);
        int top = c.box(hall, c.floors, c.fh, Role.FACADE_PRIMARY);
        c.body = hall;
        for (Wall wl : hall.walls()) {
            for (int k = 0; k < c.floors; k++) {
                c.windows(wl, c.f + k * c.fh, 2, Math.max(2, c.fh - 2), 2, 2);
            }
        }
        Wall fr = hall.front();
        int doorA = mx >= fr.a0() + 2 && mx <= fr.a1() - 2 ? mx : fr.a0() + 3;
        c.door(fr, doorA, c.f + 1);
        if (doorA - 5 > fr.a0()) {
            c.gate(fr, doorA - 5, doorA - 3, c.f + 1, Math.min(4, c.fh - 2));
        }
        c.roof(hall, top, c.s.roofShape(), UrbanRoofs.Parapet.SOLID);
        c.roofTech(hall, top);
        c.flights(hall, c.floors, c.fh);
        // котельная: кирпичный объём на два этажа выше зала
        Box boiler = new Box(hall.x1() + 1, Math.min(c.w - 6, hall.x1() + 7), hall.z0(), hall.z1());
        int high = top;
        if (boiler.width() >= 4) {
            high = c.box(boiler, c.floors + 2, c.fh, Role.BRICK_WALL);
            for (Wall wl : boiler.walls()) {
                for (int k = 0; k < c.floors + 2; k++) {
                    c.windows(wl, c.f + k * c.fh, 2, Math.max(2, c.fh - 2), 1, 2);
                }
            }
            UrbanRoofs.flat(c.g, boiler.rect(), high, boiler::contains, UrbanRoofs.Parapet.SOLID);
            c.door(boiler.front(), boiler.x1() - 1, c.f + 1);
        }
        // трубы за котельной, к ним дымоходы-короба от котельной
        int chx = boiler.x1() + 4;
        int chTop = high + 16;
        for (int chz = hall.z0() + 3; chz + 2 <= hall.z1(); chz += 7) {
            chimney(c, chx, chz, chTop);
            for (int x = boiler.x1() + 1; x <= chx - 3; x++) {
                for (int y = high - 3; y <= high - 2; y++) {
                    c.g.put(x, y, chz, Role.STRUCTURE);
                }
            }
        }
        // проезд от ворот к залу
        for (int z = hall.z1() + 1; z < c.d; z++) {
            for (int x = mx - 2; x <= mx + 2; x++) {
                c.g.put(x, c.f, z, Math.abs(x - mx) == 2 && z % 3 == 0 ? Role.MURAL_WHITE : Role.FLOOR);
            }
        }
        // градирни справа от проезда
        int z0 = hall.z1() + 3, z1 = c.d - 3;
        int x0 = mx + 4, x1 = c.w - 3;
        int r = Math.min(8, Math.min((z1 - z0) / 2, (x1 - x0) / 2));
        if (r >= 4) {
            int n = Math.max(1, Math.min(2, (x1 - x0 + 2) / (2 * r + 3)));
            for (int i = 0; i < n; i++) {
                coolingTower(c, x1 - r - i * (2 * r + 3), (z0 + z1) / 2, r);
            }
        }
        // открытая подстанция слева от проезда
        Box yard = new Box(3, mx - 4, z0, z1);
        if (yard.width() >= 8 && yard.depth() >= 6) {
            substation(c, yard, yard.cz());
        }
    }

    /** Круглая труба радиусом 2 до высоты top: кирпич, наверху красно-белые полосы. */
    private static void chimney(ComplexSite c, int x, int z, int top) {
        for (int y = c.f + 1; y <= top; y++) {
            Role band = top - y < 8 ? ((top - y) / 2 % 2 == 0 ? Role.MURAL_RED : Role.MURAL_WHITE) : Role.BRICK_WALL;
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    int q = dx * dx + dz * dz;
                    if (q >= 2 && q <= 5) {
                        c.g.put(x + dx, y, z + dz, band);
                    } else if (q <= 1) {
                        c.g.put(x + dx, y, z + dz, Role.AIR);
                    }
                }
            }
        }
    }

    /** Градирня: бетонная оболочка-гиперболоид радиусом r у земли, сужается к двум третям высоты; внизу опоры с проёмами. */
    private static void coolingTower(ComplexSite c, int cx, int cz, int r) {
        int h = (int) Math.round(r * 2.6);
        for (int i = 0; i < h; i++) {
            double t = i / (double) (h - 1);
            double rr = r * (0.62 + 0.38 * Math.pow((t - 0.7) / 0.7, 2));
            for (int dx = -r - 1; dx <= r + 1; dx++) {
                for (int dz = -r - 1; dz <= r + 1; dz++) {
                    double dist = Math.hypot(dx, dz);
                    if (Math.abs(dist - rr) <= 0.6) {
                        boolean leg = i < 2 && ((dx + dz) & 1) == 0;
                        c.g.put(cx + dx, c.f + 1 + i, cz + dz, leg ? Role.AIR : Role.FACADE_SECONDARY);
                    } else if (dist < rr - 0.6) {
                        c.g.put(cx + dx, c.f + 1 + i, cz + dz, Role.AIR);
                    }
                }
            }
        }
    }

    // ---------------------------------------------------------------- трансформатор

    /** Трансформатор: на малом участке — кирпичная будка, иначе — открытая подстанция с будкой управления. */
    static void transformer(ComplexSite c) {
        if (c.w <= 8 || c.d <= 7) {
            booth(c);
            return;
        }
        Box lot = new Box(0, c.w - 1, 0, c.d - 1);
        c.ground(lot, Role.FLOOR);
        int row = (c.d - 1) / 2;
        if (c.w >= 12 && c.d >= 12) {
            // будка управления в заднем левом углу, трансформаторы — ближе к воротам
            Box control = new Box(1, 5, 1, 4);
            int top = c.box(control, 1, 4, Role.BRICK_WALL);
            c.door(control.front(), control.front().mid(), c.f + 1);
            UrbanRoofs.flat(c.g, control.rect(), top, control::contains, UrbanRoofs.Parapet.THIN);
            row = Math.max(row, 7);
        }
        substation(c, lot, row);
        c.entranceX = (c.w - 1) / 2;
    }

    /**
     * Открытая подстанция: ограда из прутьев с воротами на юг, ряд трансформаторов (корпус, рёбра-радиаторы
     * из люков, изоляторы сверху) и портал над ними — стойки и балка с подвешенными изоляторами.
     */
    private static void substation(ComplexSite c, Box yard, int row) {
        int mid = (yard.x0() + yard.x1()) / 2;
        for (Wall wl : yard.walls()) {
            for (int a = wl.a0(); a <= wl.a1(); a++) {
                if (!(wl.out() == Facing.SOUTH && Math.abs(a - mid) <= 1)) {
                    c.put(wl, a, 0, c.f + 1, Role.BALCONY_RAILING);
                }
            }
        }
        int first = -1, last = -1;
        for (int x = yard.x0() + 2; x + 2 <= yard.x1() - 2; x += 6) {
            if (x + 2 >= mid - 1 && x <= mid + 1 && yard.width() >= 14) {
                continue; // проход от ворот
            }
            unit(c, x, row);
            first = first < 0 ? x : first;
            last = x + 2;
        }
        if (first < 0) {
            return;
        }
        // портал над трансформаторами
        int gz = row - 2, top = c.f + 7;
        if (gz <= yard.z0()) {
            return;
        }
        for (int x : new int[] {first - 1, last + 1}) {
            for (int y = c.f + 1; y < top; y++) {
                c.g.put(x, y, gz, Role.WALL_POST);
            }
        }
        for (int x = first - 1; x <= last + 1; x++) {
            c.g.put(x, top, gz, Role.WALL_POST);
            if (x >= first && x <= last && (x - first) % 2 == 0) {
                c.g.put(x, top - 1, gz, Role.INSULATOR);
            }
        }
    }

    /** Трансформатор 3×2: бетонная подушка, железный корпус в два блока, рёбра-радиаторы спереди и сзади, три изолятора. */
    private static void unit(ComplexSite c, int x, int z) {
        for (int dx = 0; dx <= 2; dx++) {
            for (int dz = -1; dz <= 2; dz++) {
                c.g.put(x + dx, c.f, z + dz, Role.FOUNDATION);
            }
            for (int dz = 0; dz <= 1; dz++) {
                for (int y = c.f + 1; y <= c.f + 2; y++) {
                    c.g.put(x + dx, y, z + dz, Role.AC_UNIT);
                }
            }
            for (int y = c.f + 1; y <= c.f + 2; y++) {
                c.g.put(x + dx, y, z + 2, Role.AC_VENT, Facing.SOUTH, Variant.TRAPDOOR_OPEN);
                c.g.put(x + dx, y, z - 1, Role.AC_VENT, Facing.NORTH, Variant.TRAPDOOR_OPEN);
            }
            c.g.put(x + dx, c.f + 3, z, Role.INSULATOR);
        }
        c.g.put(x + 1, c.f + 2, z + 1, Role.MURAL_SUN); // табличка «Осторожно, напряжение»
    }

    /** Трансформаторная будка: кирпич, двустворчатые железные ворота, табличка, решётки-жалюзи по бокам, изоляторы на крыше. */
    private static void booth(ComplexSite c) {
        Box lot = new Box(0, c.w - 1, 0, c.d - 1);
        c.ground(lot, Role.FLOOR);
        int bw = Math.min(5, c.w), bd = Math.min(4, c.d - 1);
        int x0 = (c.w - bw) / 2;
        Box b = new Box(x0, x0 + bw - 1, c.d - 1 - bd, c.d - 2);
        int top = c.box(b, 1, 4, Role.BRICK_WALL);
        Wall fr = b.front();
        int mid = fr.mid();
        int g1 = bw >= 4 ? mid + 1 : mid;
        c.gate(fr, mid, Math.min(g1, fr.a1() - 1), c.f + 1, 2);
        c.put(fr, mid, 0, c.f + 3, Role.MURAL_SUN);
        for (Wall side : new Wall[] {b.left(), b.right()}) {
            if (side.len() >= 3) {
                c.put(side, side.mid(), 0, c.f + 2, Role.AC_VENT, side.out(), Variant.TRAPDOOR_OPEN);
            }
        }
        // внутри — трансформатор у задней стены: бак с радиатором и изоляторами
        for (int x = b.x0() + 1; x <= b.x1() - 1 && bd >= 4; x++) {
            c.putIfAir(x, c.f + 1, b.z0() + 1, Role.APPLIANCE, Facing.NORTH, Variant.NONE, 0);
            if (x == b.cx()) {
                c.putIfAir(x, c.f + 2, b.z0() + 1, Role.INSULATOR, Facing.NORTH, Variant.NONE, 0);
            }
        }
        UrbanRoofs.flat(c.g, b.rect(), top, b::contains, UrbanRoofs.Parapet.THIN);
        for (int x = b.x0() + 1; x <= b.x1() - 1; x += Math.max(1, (bw - 2) / 2)) {
            c.g.put(x, top + 1, b.cz(), Role.INSULATOR);
        }
        c.entranceX = mid;
    }
}
