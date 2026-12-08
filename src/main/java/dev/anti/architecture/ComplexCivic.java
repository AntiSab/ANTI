package dev.anti.architecture;

import dev.anti.architecture.ComplexSite.Box;
import dev.anti.architecture.ComplexSite.Wall;
import dev.anti.config.RoofShape;
import dev.anti.core.BlockOp;
import dev.anti.core.EntityOp;
import dev.anti.core.Facing;
import dev.anti.core.Role;
import dev.anti.core.Variant;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Общественные здания комплексов в стиле построек игрока («Ассеты комплексы»): больница, полицейский участок, пожарная часть,
 * супермаркет и АЗС. Здание не копируется, а собирается кодом из объёмов разной высоты, стоящих рядом (высокий корпус, низкие
 * крылья, выступающий вход), с приёмами ассетов: цоколь и пояса другого цвета, сетка или ленты окон, вертикальные рёбра,
 * козырьки на столбах, рамы ворот, каланча, навес над колонками, вывески из букв на кровле (люки, как «HOSPITAL» у игрока).
 * Размеры объёмов считаются от участка, этажности и высоты этажа, поэтому здание растёт вместе с участком.
 */
final class ComplexCivic {
    private ComplexCivic() {}

    /** Объём здания: коробка, этажей, высота этажа и уровень кровли. */
    record Vol(Box b, int floors, int fh, int top) {}

    // ---------------------------------------------------------------- общие приёмы

    /** Коробка объёма (стены, перекрытия, воздух внутри). Объёмы ставятся от низких к высоким: общая стена — у высокого. */
    private static Vol vol(ComplexSite c, Box b, int floors, int fh, Role wall) {
        return new Vol(b, floors, fh, c.box(b, floors, fh, wall));
    }

    /** Клетка (x, z) на высоте y закрыта другим объёмом (стена между объёмами — не фасад). */
    private static boolean covered(List<Vol> all, Vol self, int x, int z, int y) {
        for (Vol v : all) {
            if (v != self && v.b().contains(x, z) && y <= v.top()) {
                return true;
            }
        }
        return false;
    }

    /**
     * Окна на открытых стенах объёма: на каждом этаже группы по win окон через pier простенка, ряды lo..hi от перекрытия;
     * стены, к которым примыкает другой объём, остаются глухими. from — с какого этажа (0 — с первого).
     */
    private static void windows(ComplexSite c, Vol v, List<Vol> all, int from, int lo, int hi, int win, int pier) {
        for (Wall wl : v.b().walls()) {
            int a0 = wl.a0() + 2, a1 = wl.a1() - 2;
            int usable = a1 - a0 + 1;
            int n = (usable + pier) / (win + pier);
            if (n <= 0) {
                continue;
            }
            int start = a0 + (usable - (n * win + (n - 1) * pier)) / 2;
            for (int k = from; k < v.floors(); k++) {
                int slab = c.f + k * v.fh();
                for (int i = 0; i < n; i++) {
                    for (int j = 0; j < win; j++) {
                        int a = start + i * (win + pier) + j;
                        for (int y = slab + lo; y <= slab + Math.min(hi, v.fh() - 1); y++) {
                            if (c.isWall(wl, a, y) && !covered(all, v, wl.x(a, 1), wl.z(a, 1), y)) {
                                c.put(wl, a, 0, y, Role.WINDOW);
                            }
                        }
                    }
                }
            }
        }
    }

    /** Горизонтальная полоса role по открытым стенам объёма на высоте y (цоколь, пояс, фриз). */
    private static void band(ComplexSite c, Vol v, List<Vol> all, int y, Role role) {
        for (Wall wl : v.b().walls()) {
            for (int a = wl.a0(); a <= wl.a1(); a++) {
                BlockOp cur = c.g.get(wl.x(a, 0), y, wl.z(a, 0));
                boolean wall = cur != null && (cur.role() == Role.FACADE_PRIMARY || cur.role() == Role.FACADE_SECONDARY
                        || cur.role() == Role.STRUCTURE);
                if (wall && !covered(all, v, wl.x(a, 1), wl.z(a, 1), y)) {
                    c.put(wl, a, 0, y, role);
                }
            }
        }
    }

    /** Кровли всех объёмов (форма из меню) от низких к высоким. */
    private static void roofs(ComplexSite c, List<Vol> all) {
        List<Vol> sorted = new ArrayList<>(all);
        sorted.sort((a, b) -> Integer.compare(a.top(), b.top()));
        for (Vol v : sorted) {
            c.roof(v.b(), v.top(), c.s.roofShape(), UrbanRoofs.Parapet.SOLID);
        }
    }

    /** Проход между соседними объёмами на первом этаже: дверь в общей стене (line — линия стены, along — по x или по z). */
    private static void doorway(ComplexSite c, Facing out, int line, int a) {
        doorway(c, out, line, a, c.f + 1);
    }

    /** То же на этаже: низ двери — y. */
    private static void doorway(ComplexSite c, Facing out, int line, int a, int y) {
        c.door(new Wall(out, line, a - 2, a + 2), a, y);
    }

    /**
     * Общая палата в узком крыле больницы: кровати изголовьем к наружной стене через клетку вдоль всего крыла, между
     * ними тумбочки; у двери из корпуса (в конце крыла у фасада) свободно.
     */
    private static final Map<Character, String[]> FONT = Map.ofEntries(
            Map.entry('A', new String[] {".#.", "#.#", "###", "#.#", "#.#"}),
            Map.entry('C', new String[] {"###", "#..", "#..", "#..", "###"}),
            Map.entry('E', new String[] {"###", "#..", "##.", "#..", "###"}),
            Map.entry('F', new String[] {"###", "#..", "##.", "#..", "#.."}),
            Map.entry('G', new String[] {"###", "#..", "#.#", "#.#", "###"}),
            Map.entry('H', new String[] {"#.#", "#.#", "###", "#.#", "#.#"}),
            Map.entry('I', new String[] {"###", ".#.", ".#.", ".#.", "###"}),
            Map.entry('K', new String[] {"#.#", "#.#", "##.", "#.#", "#.#"}),
            Map.entry('L', new String[] {"#..", "#..", "#..", "#..", "###"}),
            Map.entry('M', new String[] {"#.#", "###", "#.#", "#.#", "#.#"}),
            Map.entry('O', new String[] {"###", "#.#", "#.#", "#.#", "###"}),
            Map.entry('P', new String[] {"###", "#.#", "###", "#..", "#.."}),
            Map.entry('R', new String[] {"##.", "#.#", "##.", "#.#", "#.#"}),
            Map.entry('S', new String[] {"###", "#..", "###", "..#", "###"}),
            Map.entry('T', new String[] {"###", ".#.", ".#.", ".#.", ".#."}),
            Map.entry('U', new String[] {"#.#", "#.#", "#.#", "#.#", "###"}));

    /** Люк букв: открытый, стоит вертикально у южной грани клетки. */
    private static final int LETTER = RoomTemplates.intern(
            "minecraft:iron_trapdoor[facing=north,half=bottom,open=true,powered=false,waterlogged=false]");

    static int wordWidth(String word) {
        return word.length() * 4 - 1;
    }

    /**
     * Слово из букв на кровле: по центру cx, в ряду z (лицом на юг), низ букв — y. role — роль пикселя; null — люки.
     * false — слово не поместилось между x0 и x1 и не ставится.
     */
    static boolean word(ComplexSite c, String word, int cx, int x0, int x1, int z, int y, Role role) {
        int width = wordWidth(word);
        int left = cx - width / 2;
        if (left < x0 || left + width - 1 > x1) {
            return false;
        }
        for (int i = 0; i < word.length(); i++) {
            String[] glyph = FONT.get(word.charAt(i));
            if (glyph == null) {
                continue; // пробел
            }
            for (int r = 0; r < 5; r++) {
                for (int col = 0; col < 3; col++) {
                    if (glyph[r].charAt(col) != '#') {
                        continue;
                    }
                    int x = left + i * 4 + col, yy = y + 4 - r;
                    if (role == null) {
                        c.g.put(x, yy, z, Role.FURNITURE, Facing.NORTH, Variant.NONE, LETTER);
                    } else {
                        c.g.put(x, yy, z, role);
                    }
                }
            }
        }
        return true;
    }

    /** Вывеска на плоской кровле объёма у фасада (за парапетом, на блок выше него); при скатной крыше — нет. */
    private static void roofWord(ComplexSite c, Vol v, String word, Role role) {
        if (c.s.roofShape() != RoofShape.FLAT) {
            return;
        }
        word(c, word, v.b().cx(), v.b().x0() + 1, v.b().x1() - 1, v.b().z1() - 1, v.top() + 2, role);
    }

    /** Козырёк на столбах перед входом: плита на высоте y от фасада z0 до z1 по x0..x1, столбы на внешних углах. */
    private static void canopy(ComplexSite c, int x0, int x1, int z0, int z1, int y, Role posts) {
        for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
                c.g.put(x, y, z, Role.ROOF_TRIM);
            }
        }
        for (int x : new int[] {x0, x1}) {
            for (int yy = c.f + 1; yy < y; yy++) {
                c.g.put(x, yy, z1, posts);
            }
        }
    }

    /** Стоянка: белые линии мест по фасаду через 4 блока от z0 до края участка, кроме прохода к входу. */
    private static void parking(ComplexSite c, int z0, int keepX0, int keepX1) {
        for (int x = 1; x + 3 < c.w - 1; x += 4) {
            if (x + 3 >= keepX0 && x <= keepX1) {
                continue;
            }
            for (int z = z0; z < c.d; z++) {
                c.g.put(x, c.f, z, Role.MURAL_WHITE);
            }
        }
    }

    // ---------------------------------------------------------------- больница

    /**
     * Больница: высокий корпус посередине с сеткой окон и поясами по перекрытиям, по бокам — низкие крылья на один-два этажа,
     * спереди — выступающий входной блок со стеклянным фасадом и козырьком на столбах для машин. Цоколь другого цвета,
     * красный крест на фасаде, буквы «HOSPITAL» на кровле, вертолётная площадка; внутри палаты.
     */
    static void hospital(ComplexSite c) {
        int ap = Math.min(7, Math.max(4, c.d / 5));
        int depth = c.d - ap;
        // крылья не шире, чем позволяет надпись на кровле корпуса (HOSPITAL — 31 блок)
        int wing = c.w >= 30 ? Math.max(6, Math.min(12, (c.w - wordWidth("HOSPITAL") - 4) / 2)) : 0;
        int mid = c.w / 2;
        c.ground(new Box(0, c.w - 1, 0, c.d - 1), Role.FLOOR);
        List<Vol> all = new ArrayList<>();
        int wf = Math.max(1, Math.min(2, c.floors - 1));
        Vol left = null, right = null;
        if (wing > 0 && depth >= 10) {
            left = vol(c, new Box(0, wing, 2, depth - 1), wf, c.fh, Role.FACADE_PRIMARY);
            right = vol(c, new Box(c.w - 1 - wing, c.w - 1, 2, depth - 1), wf, c.fh, Role.FACADE_PRIMARY);
            all.add(left);
            all.add(right);
        }
        int ef = Math.min(2, c.floors);
        Vol entry = vol(c, new Box(mid - 4, mid + 4, depth - 1, depth + 1), ef, c.fh, Role.FACADE_SECONDARY);
        all.add(entry);
        Vol main = vol(c, new Box(wing, c.w - 1 - wing, 0, depth - 1), c.floors, c.fh, Role.FACADE_PRIMARY);
        all.add(main);
        c.body = main.b();
        for (Vol v : all) {
            band(c, v, all, c.f + 1, Role.FACADE_SECONDARY); // цоколь
        }
        for (int k = 1; k < c.floors; k++) {
            band(c, main, all, c.f + k * c.fh, Role.FACADE_SECONDARY); // пояса по перекрытиям
        }
        windows(c, main, all, 0, 2, c.fh - 2, 2, 1);
        if (left != null) {
            windows(c, left, all, 0, 2, c.fh - 2, 2, 1);
            windows(c, right, all, 0, 2, c.fh - 2, 2, 1);
        }
        // вход: стеклянный фасад во всю высоту этажа, двойная дверь, проход в корпус
        Wall ef0 = entry.b().front();
        for (int k = 0; k < ef; k++) {
            c.windows(ef0, c.f + k * c.fh, 1, c.fh - 1, 3, 1);
        }
        c.door(ef0, mid, c.f + 1);
        c.door(ef0, mid + 1, c.f + 1);
        c.door(main.b().front(), mid, c.f + 1);
        c.entranceX = mid;
        int cy = c.f + c.fh;
        int cz1 = Math.min(c.d - 1, entry.b().z1() + 3);
        canopy(c, entry.b().x0() - 2, entry.b().x1() + 2, entry.b().z1() + 1, cz1, cy, Role.STRUCTURE);
        c.sign(new Wall(Facing.SOUTH, cz1, entry.b().x0() - 2, entry.b().x1() + 2), entry.b().x0(), entry.b().x1(), cy,
                Role.MURAL_BLUE);
        // красный крест на верхнем этаже над входом
        if (c.floors > ef) {
            int cyc = main.top() - 3;
            for (int da = -2; da <= 2; da++) {
                for (int dy = -2; dy <= 2; dy++) {
                    boolean red = da == 0 && Math.abs(dy) <= 1 || dy == 0 && Math.abs(da) <= 1;
                    c.put(main.b().front(), mid + da, 0, cyc + dy, red ? Role.MURAL_RED : Role.MURAL_WHITE);
                }
            }
        }
        roofs(c, all);
        roofWord(c, main, "HOSPITAL", null);
        if (c.s.roofShape() == RoofShape.FLAT && main.b().width() >= 13 && main.b().depth() >= 12) {
            ComplexPublic.helipad(c, new Box(main.b().x0(), main.b().x1(), main.b().z0(), main.b().z1() - 3), main.top());
        }
        c.roofTech(main.b(), main.top());
        // деревья по сторонам подъезда
        for (int x = 2; x < c.w - 2; x += 6) {
            if (x < entry.b().x0() - 4 || x > entry.b().x1() + 4) {
                c.tree(x, c.d - 2, 12, 2);
            }
        }
        c.flights(main.b(), c.floors, c.fh);
        if (left != null) {
            int dz = main.b().z1() - 2;
            for (int k = 0; k < wf; k++) { // крыло — общая палата на каждом этаже, вход из коридора корпуса
                int y = c.f + k * c.fh + 1;
                doorway(c, Facing.WEST, main.b().x0(), dz, y);
                doorway(c, Facing.EAST, main.b().x1(), dz, y);
            }
        }
    }

    // ---------------------------------------------------------------- полицейский участок

    /**
     * Полицейский участок: тёмный корпус с лентами окон и вертикальными рёбрами по верхним этажам, рядом — светлая лестничная
     * башня на этаж выше и низкое крыло, спереди — светлый входной блок с козырьком и синей вывеской. Буквы «POLICE» на
     * кровле, мигалки, флагшток, стоянка с патрульными машинами; внутри кабинеты, на первом этаже камеры.
     */
    static void policeStation(ComplexSite c) {
        int ap = Math.min(7, Math.max(5, c.d / 4));
        int depth = c.d - ap;
        boolean split = c.w >= 30 && depth >= 10;
        int mw = split ? Math.max(14, c.w * 3 / 5) : c.w - 1;
        c.ground(new Box(0, c.w - 1, 0, c.d - 1), Role.FLOOR);
        List<Vol> all = new ArrayList<>();
        Vol wing = null, core = null;
        if (split) {
            int cw = Math.min(5, c.w - 1 - mw - 6);
            if (cw >= 4) {
                wing = vol(c, new Box(mw + cw, c.w - 1, 3, depth - 1), Math.max(1, c.floors - 2), c.fh, Role.FACADE_SECONDARY);
                all.add(wing);
                core = vol(c, new Box(mw, mw + cw, 0, depth - 3), c.floors + 1, c.fh, Role.FACADE_PRIMARY);
                all.add(core);
            }
        }
        int ex = Math.max(4, mw / 2);
        Vol entry = vol(c, new Box(ex - 3, ex + 3, depth - 1, depth + 1), 1, c.fh, Role.FACADE_PRIMARY);
        all.add(entry);
        Vol main = vol(c, new Box(0, mw, 0, depth - 1), c.floors, c.fh, Role.FACADE_SECONDARY);
        all.add(main);
        c.body = main.b();
        // ленты окон: на первом этаже ниже и короче, выше — длинные; у крыла — одна длинная лента
        windows(c, main, all, 0, 2, c.fh - 3, 3, 2);
        windows(c, main, all, 1, 2, c.fh - 2, 5, 1);
        if (wing != null) {
            windows(c, wing, all, 0, 2, c.fh - 3, 7, 1);
            // башня: вертикальная полоса окон на всю высоту по фасаду
            Wall cf = core.b().front();
            for (int y = c.f + 2; y < core.top() - 1; y++) {
                for (int a = cf.mid(); a <= cf.mid() + 1; a++) {
                    if (c.isWall(cf, a, y)) {
                        c.put(cf, a, 0, y, Role.WINDOW);
                    }
                }
            }
        }
        // вертикальные рёбра по верхним этажам главного фасада
        Wall front = main.b().front();
        for (int a = front.a0() + 2; a < front.a1() - 1; a += 6) {
            if (Math.abs(a - ex) <= 4) {
                continue;
            }
            for (int y = c.f + c.fh; y < main.top(); y++) {
                c.g.putIfFree(front.x(a, 1), y, front.z(a, 1), Role.STRUCTURE, Facing.NORTH, Variant.NONE, 0);
            }
        }
        band(c, main, all, c.f + c.fh, Role.ROOF_TRIM);
        // вход: стекло, двойная дверь, козырёк с синей вывеской
        Wall ew = entry.b().front();
        c.windows(ew, c.f, 1, c.fh - 2, 1, 1);
        c.door(ew, ex, c.f + 1);
        c.door(ew, ex + 1, c.f + 1);
        c.door(front, ex, c.f + 1);
        c.entranceX = ex;
        int cy = c.f + c.fh;
        int cz1 = Math.min(c.d - 1, entry.b().z1() + 2);
        canopy(c, entry.b().x0() - 1, entry.b().x1() + 1, entry.b().z1() + 1, cz1, cy, Role.STRUCTURE);
        c.sign(new Wall(Facing.SOUTH, cz1, entry.b().x0() - 1, entry.b().x1() + 1), entry.b().x0(), entry.b().x1(), cy,
                Role.MURAL_BLUE);
        // флагшток и стоянка с патрульными машинами
        int fx = Math.max(1, entry.b().x0() - 3), fz = Math.min(c.d - 2, depth + 1);
        for (int y = c.f + 1; y <= c.f + 6; y++) {
            c.g.put(fx, y, fz, Role.INTERIOR_RAILING);
        }
        c.g.put(fx + 1, c.f + 6, fz, Role.MURAL_BLUE);
        c.g.put(fx + 2, c.f + 6, fz, Role.MURAL_WHITE);
        for (int x = 1; x + 3 < c.w - 1; x += 4) {
            if (x + 3 >= entry.b().x0() - 4 && x <= entry.b().x1() + 1) {
                continue;
            }
            for (int z = depth; z < c.d; z++) {
                c.g.put(x, c.f, z, Role.MURAL_WHITE);
            }
        }
        roofs(c, all);
        roofWord(c, main, "POLICE", null);
        if (c.s.roofShape() == RoofShape.FLAT) {
            c.g.put(main.b().x0() + 1, main.top() + 2, main.b().z1() - 1, Role.MURAL_BLUE);
            c.g.put(main.b().x1() - 1, main.top() + 2, main.b().z1() - 1, Role.MURAL_RED);
        }
        c.roofTech(main.b(), main.top());
        c.flights(main.b(), c.floors, c.fh);
        if (wing != null) {
            // коридор крыла продолжает коридор корпуса; проход — через лестничную башню на каждом этаже крыла
            int cz = main.b().z1() - 3;
            int dz = cz + 1; // средний ряд коридора: у его концов цветок и урна
            for (int k = 0; k < c.floors; k++) {
                doorway(c, Facing.EAST, main.b().x1(), dz, c.f + k * c.fh + 1);
                if (k < wing.floors()) {
                    doorway(c, Facing.EAST, core.b().x1(), dz, c.f + k * c.fh + 1);
                }
            }
            towerFlights(c, core.b(), core.floors(), dz);
            if (c.s.roofShape() == RoofShape.FLAT) {
                doorway(c, Facing.WEST, core.b().x0(), dz, main.top() + 1); // верхний этаж башни — выход на кровлю корпуса
            }
        }
    }

    /**
     * Марши лестничной башни: от коридора (ряд cz) чётные идут на север по западной колонке, нечётные — обратно на юг по
     * восточной; между ними проход вдоль перил к началу следующего марша. Нужно fh + 3 ряда к задней стене. В башне шириной
     * в три клетки проход — средняя колонка, поэтому перила у чётного марша не ставятся.
     */
    private static void towerFlights(ComplexSite c, Box t, int floors, int cz) {
        int zs = cz - 2; // первая ступень; ряд между ней и коридором — подход
        int west = t.x0() + 1, east = t.x1() - 1;
        if (east - west < 2 || zs - c.fh - 1 <= t.z0()) {
            return;
        }
        boolean narrow = east - west == 2;
        for (int k = 0; k + 1 < floors; k++) {
            int slab = c.f + k * c.fh;
            if (k % 2 == 0) {
                c.flight(west, zs, slab, c.fh, Facing.NORTH, Facing.EAST);
                for (int i = -1; narrow && i <= c.fh - 2; i++) {
                    c.g.put(west + 1, slab + c.fh + 1, zs - i, Role.AIR);
                }
            } else {
                c.flight(east, zs - c.fh, slab, c.fh, Facing.SOUTH, Facing.WEST);
            }
        }
    }

    // ---------------------------------------------------------------- пожарная часть

    /**
     * Пожарная часть: высокий гаражный зал с воротами в красных рамах, красный фриз по фасаду зала, рядом —
     * служебный корпус на два-три этажа с окнами и кирпичной каланчой над углом, перед воротами — площадка с разметкой.
     * Буквы «FIRE» красным на кровле зала; внутри шкафчики, комната отдыха, шест и спальня.
     */
    static void fireStation(ComplexSite c) {
        int ap = Math.min(7, Math.max(4, c.d / 4));
        int depth = c.d - ap;
        int ow = Math.max(c.fh + 6, Math.min(16, c.w / 4)); // корпус шире марша
        boolean office = c.w - ow >= 12;
        int hall = c.fh + 1; // зал выше этажа: ворота под машины
        c.ground(new Box(0, c.w - 1, 0, c.d - 1), Role.FLOOR);
        List<Vol> all = new ArrayList<>();
        Vol garage = vol(c, new Box(office ? ow : 0, c.w - 1, 0, depth - 1), 1, hall, Role.FACADE_SECONDARY);
        all.add(garage);
        Vol block = office ? vol(c, new Box(0, ow, 0, depth - 1), Math.max(2, c.floors), c.fh, Role.FACADE_PRIMARY) : garage;
        if (office) {
            all.add(block);
        }
        c.body = garage.b();
        Wall gf = garage.b().front();
        int gh = Math.min(4, hall - 2);
        for (int a = gf.a0() + 2; a + 2 <= gf.a1() - 2; a += 5) {
            c.gate(gf, a, a + 2, c.f + 1, gh);
            for (int y = c.f + 1; y <= c.f + gh + 1; y++) {
                c.put(gf, a - 1, 0, y, Role.MURAL_RED);
                c.put(gf, a + 3, 0, y, Role.MURAL_RED);
            }
            for (int x = a - 1; x <= a + 3; x++) {
                c.put(gf, x, 0, c.f + gh + 1, Role.MURAL_RED);
            }
            for (int z = depth; z < c.d; z++) {
                c.g.put(a - 1, c.f, z, Role.MURAL_WHITE);
                c.g.put(a + 3, c.f, z, Role.MURAL_WHITE);
            }
        }
        band(c, garage, all, garage.top() - 1, Role.MURAL_RED); // красный фриз
        windows(c, garage, all, 0, hall - 3, hall - 2, 3, 2); // высокие окна по бокам зала
        if (office) {
            band(c, block, all, c.f + 1, Role.FACADE_SECONDARY);
            windows(c, block, all, 0, 2, c.fh - 2, 2, 1);
            Wall of = block.b().front();
            c.door(of, of.mid(), c.f + 1);
            c.entranceX = of.mid();
            doorway(c, Facing.EAST, block.b().x1(), depth - 3);
        } else {
            c.door(gf, gf.a1() - 2, c.f + 1);
            c.entranceX = gf.a1() - 2;
        }
        roofs(c, all);
        roofWord(c, garage, "FIRE", Role.MURAL_RED);
        ComplexPublic.tower(c, new Box(block.b().x0(), block.b().x0() + 3, depth - 4, depth - 1), block.top());
        // внутри: шкафчики вдоль задней стены зала; в корпусе — комната отдыха, шест и спальни
        for (int x = garage.b().x0() + 2; x <= garage.b().x1() - 2; x++) {
            for (int y = c.f + 1; y <= c.f + 2; y++) {
                c.g.put(x, y, garage.b().z0() + 1, Role.CABINET, Facing.SOUTH, Variant.NONE);
            }
        }
        // у боковой стены зала — бочки с пенообразователем, верстак и компрессор
        int gx = garage.b().x1() - 1;
        for (int z = garage.b().z0() + 3; z <= garage.b().z0() + 5 && z < garage.b().z1() - 2; z++) {
            c.putIfAir(gx, c.f + 1, z, Role.FURNITURE, Facing.NORTH, Variant.NONE, FOAM);
        }
        c.putIfAir(gx, c.f + 2, garage.b().z0() + 3, Role.FURNITURE, Facing.NORTH, Variant.NONE, FOAM);
        c.putIfAir(gx, c.f + 1, garage.b().z0() + 7, Role.AC_UNIT, Facing.NORTH, Variant.NONE, 0);
        if (office) {
            crewQuarters(c, block);
        }
        parkFireTrucks(c, garage.b());
    }

    /**
     * Пожарные машины в зале: по одной в воротах, носом к выезду; берутся образцы класса FIRE, что помещаются по глубине зала
     * (за шкафчиками у задней стены), часть ворот остаётся пустой.
     */
    private static void parkFireTrucks(ComplexSite c, Box hall) {
        int room = hall.z1() - hall.z0() - 2; // от шкафчиков до ворот
        List<dev.anti.transport.VehicleModel> trucks = dev.anti.transport.VehicleLibrary.of(dev.anti.transport.TransportKind.WHEELED).stream()
                .filter(m -> m.vehicleClass() == dev.anti.transport.VehicleClass.FIRE && m.length() <= room).toList();
        if (trucks.isEmpty()) {
            return;
        }
        Wall gf = hall.front();
        for (int a = gf.a0() + 2; a + 2 <= gf.a1() - 2; a += 5) {
            if (c.rnd.nextInt(100) >= 70) {
                continue;
            }
            dev.anti.transport.VehicleModel truck = trucks.get(c.rnd.nextInt(trucks.size()));
            dev.anti.transport.VehicleSlot slot = new dev.anti.transport.VehicleSlot(truck, dev.anti.transport.VehicleScheme.ORIGINAL,
                    Facing.SOUTH, a - 1, hall.z1() - truck.length());
            for (BlockOp op : dev.anti.transport.VehiclePlans.plan(truck, slot.scheme()).placed(slot.origin(c.f + 1), slot.rotation())) {
                c.g.put(op.pos().x(), op.pos().y(), op.pos().z(), op.role(), op.facing(), op.variant(), op.variantKey());
            }
        }
    }

    /** Служебный корпус: на первом этаже стол с табуретами, выше — кровати; шест со скобами через все этажи, марши. */
    private static void crewQuarters(ComplexSite c, Vol v) {
        Box b = v.b();
        int tx = b.x0() + 2, tz = b.z0() + 3;
        if (b.width() >= 6 && tz + 3 < b.z1()) {
            for (int x = tx; x <= tx + 2 && x < b.x1(); x++) {
                for (int z = tz; z <= tz + 1; z++) {
                    c.g.put(x, c.f + 1, z, Role.TABLE, Facing.NORTH, Variant.SLAB_TOP);
                }
                c.g.put(x, c.f + 1, tz - 1, Role.STAIRS, Facing.SOUTH, Variant.NONE);
                c.g.put(x, c.f + 1, tz + 2, Role.STAIRS, Facing.NORTH, Variant.NONE);
            }
        }
        int px = b.x1() - 1, pz = b.z1() - 3;
        for (int y = c.f + 1; y < c.f + v.floors() * v.fh(); y++) {
            c.g.put(px, y, pz, Role.LADDER, Facing.WEST, Variant.NONE);
        }
        for (int k = 1; k < v.floors(); k++) {
            int y0 = c.f + k * v.fh();
            c.g.put(px, y0, pz, Role.AIR);
            c.g.put(px - 1, y0 + 1, pz, Role.INTERIOR_RAILING);
            c.g.put(px, y0 + 1, pz - 1, Role.INTERIOR_RAILING);
            c.g.put(px, y0 + 1, pz + 1, Role.INTERIOR_RAILING);
            for (int x = b.x0() + 1; x <= b.x1() - 3; x += 2) {
                for (int z = b.z0() + 5; z + 1 < pz - 1; z += 4) { // за маршами у задней стены
                    c.g.put(x, y0 + 1, z, Role.BED, Facing.NORTH, Variant.BED_HEAD);
                    c.g.put(x, y0 + 1, z + 1, Role.BED, Facing.NORTH, Variant.BED_FOOT);
                }
            }
        }
        int y = c.f + 1;
        if (b.depth() >= 12) {
            // кухня у левой стены ближе к фасаду: столешница, мойка, плита, холодильник
            c.putIfAir(b.x0() + 1, y, b.z1() - 1, Role.COUNTER, Facing.NORTH, Variant.NONE, 0);
            c.putIfAir(b.x0() + 1, y, b.z1() - 2, Role.SINK, Facing.NORTH, Variant.NONE, 0);
            c.putIfAir(b.x0() + 1, y, b.z1() - 3, Role.STOVE, Facing.EAST, Variant.NONE, 0);
            c.putIfAir(b.x0() + 1, y, b.z1() - 4, Role.APPLIANCE, Facing.NORTH, Variant.NONE, 0);
            c.putIfAir(b.x0() + 1, y + 1, b.z1() - 4, Role.APPLIANCE, Facing.NORTH, Variant.NONE, 0);
            // пульт диспетчера у прохода в зал: стол с монитором, стул, карта района на стене — шкаф с журналами
            int dz = b.z1() - 6;
            ComplexStyle.workplace(c, px, y, dz, Facing.WEST);
            c.putIfAir(px, y, dz - 1, Role.CABINET, Facing.WEST, Variant.NONE, 0);
            c.putIfAir(px, y + 1, dz - 1, Role.CABINET, Facing.WEST, Variant.NONE, 0);
        }
        for (int k = 1; k < v.floors(); k++) { // спальня: шкафчики с боёвками вдоль стены зала, цветок
            int y0 = c.f + k * v.fh() + 1;
            for (int z = b.z0() + 5; z <= pz - 3; z++) {
                c.putIfAir(px, y0, z, Role.CABINET, Facing.WEST, Variant.NONE, 0);
                c.putIfAir(px, y0 + 1, z, Role.CABINET, Facing.WEST, Variant.NONE, 0);
            }
            c.putIfAir(b.x0() + 1, y0, b.z1() - 1, Role.POT_PLANT, Facing.NORTH, Variant.NONE, 0);
        }
        c.flights(b, v.floors(), v.fh());
    }

    private static final int FOAM = RoomTemplates.intern("minecraft:barrel[facing=up,open=false]");

    // ---------------------------------------------------------------- супермаркет

    /**
     * Супермаркет (магазин на большом участке): низкий широкий зал во всю ширину, по фасаду витрины между светлыми простенками
     * и тёмный фриз, посередине — высокий входной блок второго цвета со стеклом и дверью, буквы «SUPER» и «MARKET» на кровле
     * по сторонам от него, стоянка с разметкой и фонарями; внутри стеллажи и кассы.
     */
    static void supermarket(ComplexSite c) {
        int ap = Math.min(9, Math.max(5, c.d / 4));
        int depth = c.d - ap;
        int hh = Math.max(6, c.fh + 2);
        int mid = c.w / 2;
        c.ground(new Box(0, c.w - 1, 0, c.d - 1), Role.FLOOR);
        List<Vol> all = new ArrayList<>();
        Vol hallV = vol(c, new Box(0, c.w - 1, 0, depth - 1), 1, hh, Role.FACADE_PRIMARY);
        all.add(hallV);
        Vol entry = vol(c, new Box(mid - 3, mid + 3, depth - 3, depth + 1), 1, hh + 4, Role.MURAL_BROWN);
        all.add(entry);
        c.body = hallV.b();
        windows(c, hallV, all, 0, 1, hh - 3, 3, 1); // витрины
        band(c, hallV, all, hallV.top() - 1, Role.FACADE_SECONDARY); // фриз
        Wall ew = entry.b().front();
        for (int y = c.f + 1; y < entry.top() - 1; y++) {
            for (int a = mid - 1; a <= mid + 1; a++) {
                if (c.isWall(ew, a, y)) {
                    c.put(ew, a, 0, y, Role.WINDOW);
                }
            }
        }
        c.door(ew, mid, c.f + 1);
        // проход из входного блока в зал (через его заднюю стену)
        for (int y = c.f + 1; y <= c.f + 3; y++) {
            for (int a = mid - 1; a <= mid + 1; a++) {
                c.g.put(a, y, entry.b().z0(), Role.AIR);
            }
        }
        c.entranceX = mid;
        roofs(c, all);
        int zw = hallV.b().z1() - 1;
        if (c.s.roofShape() == RoofShape.FLAT) { // по сторонам от входного блока — сколько поместится
            int lx0 = 1, lx1 = entry.b().x0() - 2, rx0 = entry.b().x1() + 2, rx1 = c.w - 2;
            word(c, "SUPER", (lx0 + lx1) / 2, lx0, lx1, zw, hallV.top() + 2, null);
            if (!word(c, "MARKET", (rx0 + rx1) / 2, rx0, rx1, zw, hallV.top() + 2, null)) {
                word(c, "SHOP", (rx0 + rx1) / 2, rx0, rx1, zw, hallV.top() + 2, null);
            }
        }
        parking(c, depth + 2, entry.b().x0() - 1, entry.b().x1() + 1);
        for (int x = 2; x < c.w - 2; x += 10) {
            if (x < entry.b().x0() - 2 || x > entry.b().x1() + 2) {
                c.lamp(x, c.d - 1, 5);
            }
        }
        aisles(c, hallV.b(), mid);
        c.roofTech(hallV.b(), hallV.top());
    }

    /**
     * Торговый зал: ряды двусторонних стеллажей поперёк зала с поперечными проходами, у входа — кассы из чёрных плит с
     * кассирами на подушках.
     */
    static void aisles(ComplexSite c, Box b, int entranceX) {
        int y = c.f + 1;
        int x0 = b.x0() + 2, x1 = b.x1() - 2;
        int front = b.z1() - 4;
        boolean fridges = b.depth() >= 14;
        if (fridges) {
            // холодильные витрины вдоль задней стены: корпус и стеклянная дверца; через каждые шесть — проход к подсобке
            for (int x = x0; x <= x1; x++) {
                if (Math.floorMod(x - x0, 7) != 6) {
                    c.putIfAir(x, y, b.z0() + 1, Role.APPLIANCE, Facing.NORTH, Variant.NONE, 0);
                    c.putIfAir(x, y + 1, b.z0() + 1, Role.WINDOW, Facing.NORTH, Variant.NONE, 0);
                }
            }
            // овощи и фрукты у левой стены: ящики с тыквами, арбузами и сеном, у правой — бочки
            for (int z = b.z0() + 4; z < front; z++) {
                if (z % 3 != 0) {
                    c.putIfAir(b.x0() + 1, y, z, Role.FURNITURE, Facing.NORTH, Variant.NONE, PRODUCE[Math.floorMod(z, PRODUCE.length)]);
                    c.putIfAir(b.x1() - 1, y, z, Role.FURNITURE, Facing.NORTH, Variant.NONE, FOAM);
                }
            }
        }
        for (int z = b.z0() + (fridges ? 4 : 2); z + 1 < front; z += 4) {
            for (int x = x0; x <= x1; x++) {
                if (Math.floorMod(x - x0, 9) == 8) {
                    continue; // поперечный проход
                }
                for (int yy = y; yy <= y + 1; yy++) {
                    c.g.put(x, yy, z, Role.FRAME_SHELF, Facing.NORTH, Variant.NONE);
                    c.g.put(x, yy, z + 1, Role.FRAME_SHELF, Facing.SOUTH, Variant.NONE);
                }
            }
        }
        int cz = front + 1;
        for (int x = x0 + 1; x + 1 <= x1; x += 5) {
            if (Math.abs(x - entranceX) <= 2 || Math.abs(x + 1 - entranceX) <= 2) {
                continue;
            }
            // касса: прилавок из чёрных плит, за ним стол с компьютером и кассир на подушке
            ComplexInteriors.black(c, x, y, cz, ComplexInteriors.BLACK_SLAB_TOP);
            ComplexStyle.workplace(c, x + 1, y, cz, Facing.NORTH, Role.FURNITURE, Variant.NONE, ComplexInteriors.BLACK_SLAB_TOP);
        }
        // корзины у входа
        for (int x : new int[] {entranceX - 3, entranceX + 4}) {
            c.putIfAir(x, y, b.z1() - 1, Role.FURNITURE, Facing.NORTH, Variant.NONE, BASKETS);
        }
    }

    private static final int BASKETS = RoomTemplates.intern("minecraft:composter[level=0]");
    private static final int[] PRODUCE = {RoomTemplates.intern("minecraft:pumpkin"), RoomTemplates.intern("minecraft:melon"),
            RoomTemplates.intern("minecraft:hay_block[axis=y]"), RoomTemplates.intern("minecraft:composter[level=6]")};

    // ---------------------------------------------------------------- АЗС

    private static final int LIGHT = RoomTemplates.intern("minecraft:sea_lantern");

    /**
     * АЗС по образцу заправок игрока: у задней границы — светлый магазин со стойками через 6 блоков и стеклом между ними,
     * над всем участком — общий навес (снизу полублоки с каймой и светильниками, сверху сплошная кровля), заходящий и на
     * магазин; под навесом ряды островков через 8 блоков, на каждом — колонки (тёмный корпус и бело-красная колонка со
     * стойкой шланга до навеса), спереди навес держат красные колонны 2×2 по концам островков, на углу навеса — фирменный
     * знак. Все размеры — от участка; в магазине стеллажи и касса.
     */
    static void gasStation(ComplexSite c) {
        c.ground(new Box(0, c.w - 1, 0, c.d - 1), Role.FLOOR);
        Role brand = c.signColor();
        int sx0 = Math.min(4, Math.max(1, c.w / 7)), sx1 = c.w - 1 - Math.min(3, Math.max(1, c.w / 8));
        int sd = Math.max(7, Math.min(12, c.d / 3));
        Box store = new Box(sx0, sx1, 2, 2 + sd - 1);
        int sh = 6; // стены магазина, выше — плита кровли
        for (int x = store.x0(); x <= store.x1(); x++) {
            for (int z = store.z0(); z <= store.z1(); z++) {
                boolean edge = store.edge(x, z);
                c.g.put(x, c.f, z, edge ? Role.FOUNDATION : Role.FLOOR);
                for (int y = c.f + 1; y <= c.f + sh; y++) {
                    boolean post = edge && (store.corner(x, z) || (z == store.z1() || x == store.x1())
                            && Math.floorMod((z == store.z1() ? x - store.x0() : z - store.z0()), 6) == 0);
                    Role r = !edge ? Role.AIR : y == c.f + sh || post ? Role.WALL_POST
                            : (z == store.z1() || x == store.x1()) && y < c.f + sh ? Role.WINDOW : Role.FACADE_PRIMARY;
                    c.g.put(x, y, z, r);
                }
                c.g.put(x, c.f + sh + 1, z, Role.SILL, Facing.NORTH, Variant.SLAB_BOTTOM);
            }
        }
        c.body = store;
        int door = store.cx();
        c.door(store.front(), door, c.f + 1);
        c.door(store.front(), door + 1, c.f + 1);
        c.entranceX = door;
        // навес: от середины магазина до края участка, во всю ширину кроме крайних клеток
        int cy = c.f + sh + 2;
        Box cb = new Box(1, c.w - 1, Math.min(store.z0() + 4, store.z1()), c.d - 1);
        for (int x = cb.x0(); x <= cb.x1(); x++) {
            for (int z = cb.z0(); z <= cb.z1(); z++) {
                boolean rim = x - cb.x0() < 2 || cb.x1() - x < 2 || z - cb.z0() < 2 || cb.z1() - z < 2;
                boolean light = !rim && Math.floorMod(x - cb.x0(), 8) == 4 && Math.floorMod(z - cb.z0(), 8) == 4;
                if (light) {
                    c.g.put(x, cy, z, Role.FURNITURE, Facing.NORTH, Variant.NONE, LIGHT);
                } else {
                    c.g.put(x, cy, z, rim ? Role.ROOF_TRIM : Role.SILL, Facing.NORTH, rim ? Variant.NONE : Variant.SLAB_TOP);
                }
                c.g.put(x, cy + 1, z, Role.ROOF_BLOCK);
            }
        }
        // фирменный знак на углу навеса: полоса цвета марки и светлая полоса
        for (int z = cb.z1() - 5; z <= cb.z1(); z++) {
            for (int x = cb.x0(); x <= cb.x0() + 2; x++) {
                c.g.put(x, cy + 2, z, z >= cb.z1() - 1 ? Role.MURAL_RED : x == cb.x0() + 1 ? Role.STRUCTURE : brand);
            }
        }
        // островки рядами через 8 блоков от магазина к въезду
        int ix0 = Math.max(cb.x0() + 2, store.x0() + 2), ix1 = Math.min(cb.x1() - 2, store.x1() - 2);
        List<Integer> rows = new ArrayList<>();
        for (int z = store.z1() + 6; z + 1 <= c.d - 3; z += 8) {
            rows.add(z);
        }
        for (int i = 0; i < rows.size(); i++) {
            int z = rows.get(i);
            for (int x = ix0; x <= ix1; x++) {
                for (int dz = 0; dz <= 1; dz++) {
                    c.g.put(x, c.f + 1, z + dz, Role.SILL, Facing.NORTH, Variant.SLAB_BOTTOM);
                }
            }
            for (int x = ix0 + 2; x + 5 <= ix1; x += 8) {
                pump(c, x, z, cy, brand);
            }
            // колонны 2×2 по концам переднего островка (и каждого второго от него)
            if ((rows.size() - 1 - i) % 2 == 0) {
                for (int cx : new int[] {ix0 - 2, ix1 + 1}) {
                    for (int dx = 0; dx <= 1; dx++) {
                        for (int dz = 0; dz <= 1; dz++) {
                            for (int y = c.f + 1; y < cy; y++) {
                                c.g.put(cx + dx, y, z + dz, y <= c.f + 4 ? Role.MURAL_RED : Role.FACADE_SECONDARY);
                            }
                        }
                    }
                }
            }
        }
        // разметка въезда
        for (int z = store.z1() + 2; z < c.d; z += 2) {
            c.g.put(ix0 - 4 >= 1 ? ix0 - 4 : 1, c.f, z, Role.MURAL_WHITE);
        }
        aisles(c, store, door);
    }

    /** Колонка на островке: тёмный корпус 2×1 со стойкой шланга до навеса и рядом бело-красная колонка с табло. */
    private static void pump(ComplexSite c, int x, int z, int cy, Role brand) {
        for (int y = c.f + 2; y <= c.f + 3; y++) {
            c.g.put(x, y, z, Role.MURAL_DARK);
            c.g.put(x + 1, y, z, Role.MURAL_DARK);
        }
        for (int y = c.f + 4; y < cy; y++) {
            c.g.put(x, y, z + 1, Role.WALL_POST); // стойка шланга
        }
        for (int dx = 3; dx <= 5; dx++) {
            c.g.put(x + dx, c.f + 2, z, brand);
            c.g.put(x + dx, c.f + 2, z + 1, brand);
            for (int y = c.f + 3; y <= c.f + 4; y++) {
                c.g.put(x + dx, y, z, Role.FACADE_PRIMARY);
                c.g.put(x + dx, y, z + 1, Role.FACADE_PRIMARY);
            }
            c.g.put(x + dx, c.f + 5, z, Role.SILL, Facing.NORTH, Variant.SLAB_BOTTOM);
        }
    }
}
