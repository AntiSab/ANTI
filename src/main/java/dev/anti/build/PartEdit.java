package dev.anti.build;

import dev.anti.config.BuildingSpec;
import dev.anti.config.BuildingType;
import dev.anti.config.Sculpt;
import dev.anti.core.BuildingPlan;
import dev.anti.core.Pos;

import java.util.Optional;

/**
 * Правка части готового дома (редактор F8, инструмент «Часть»): часть — коробка на плане дома, по вертикали — целые этажи.
 * Тянут её грань наружу — к лепке дома добавляется объём за этой гранью, внутрь — часть срезается; дом перестраивается
 * генератором целиком, поэтому новая часть получает те же окна, балконы, палитру и крышу, что и весь дом.
 * Лепку понимают панельные дома и башни; у остальных часть не тянется (дом тянут целиком).
 */
public final class PartEdit {
    /** Итог: новая команда, место (исходный корпус остаётся где был) и план; error — почему нельзя. */
    public record Result(BuildRequest request, Placement placement, BuildRequest.Planned planned, String error) {
        static Result fail(String error) {
            return new Result(null, null, null, error);
        }

        public boolean ok() {
            return error == null;
        }
    }

    /** Часть в координатах лепки: x0..x1, z0..z1 (включительно) и этажи k0..k1 (k1 не включается). */
    public record Part(int x0, int z0, int x1, int z1, int k0, int k1) {}

    private PartEdit() {}

    public static boolean supported(BuildRequest r) {
        return r.type() == BuildingType.PANEL_BLOCK || r.type() == BuildingType.MODERN_TOWER;
    }

    /**
     * Часть между двумя клетками мира a и b (углы выделения); по высоте — этажи, которых они касаются. Часть прижимается
     * к корпусу: клик по балкону или козырьку считается кликом по стене за ним, иначе стена уехала бы дальше, чем тянули.
     */
    public static Optional<Part> part(BuildRequest r, Placement p, BuildRequest.Planned planned, Pos a, Pos b) {
        Optional<BuildingSpec> requested = r.spec();
        if (requested.isEmpty() || planned.plan() == null) {
            return Optional.empty();
        }
        BuildingPlan plan = planned.plan();
        Sculpt sculpt = Sculpt.parse(requested.get().sculpt());
        int[] off = sculpt.origin(r.width(), r.depth(), r.floors());
        Sculpt.Shape shape = sculpt.build(r.width(), r.depth(), r.floors());
        int m = plan.margin();
        int f = planned.spec().foundationDepth();
        int fh = Math.max(1, planned.spec().floorHeight());
        int floors = planned.spec().floors();
        Pos la = p.toLocal(a, plan);
        Pos lb = p.toLocal(b, plan);
        int ka = Math.floorDiv(la.y() - f, fh);
        int kb = Math.floorDiv(lb.y() - f, fh);
        int k0 = Math.max(0, Math.min(ka, kb));
        int k1 = Math.min(floors, Math.max(ka, kb) + 1);
        if (k1 <= k0) {
            k1 = Math.min(floors, k0 + 1);
        }
        int xLo = off[0], xHi = off[0] + shape.width() - 1;
        int zLo = off[1], zHi = off[1] + shape.depth() - 1;
        int x0 = clamp(Math.min(la.x(), lb.x()) - m + off[0], xLo, xHi);
        int z0 = clamp(Math.min(la.z(), lb.z()) - m + off[1], zLo, zHi);
        int x1 = clamp(Math.max(la.x(), lb.x()) - m + off[0], xLo, xHi);
        int z1 = clamp(Math.max(la.z(), lb.z()) - m + off[1], zLo, zHi);
        return Optional.of(new Part(x0, z0, x1, z1, k0, k1));
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    /** Часть в мире: углы коробки (по высоте — от пола нижнего этажа части до потолка верхнего). */
    public static Pos[] world(BuildRequest r, Placement p, BuildRequest.Planned planned, Part part) {
        BuildingPlan plan = planned.plan();
        int[] off = Sculpt.parse(r.spec().map(BuildingSpec::sculpt).orElse("")).origin(r.width(), r.depth(), r.floors());
        int m = plan.margin();
        int f = planned.spec().foundationDepth();
        int fh = Math.max(1, planned.spec().floorHeight());
        Pos o = p.origin(plan);
        Pos a = p.rotation().toWorld(o, new Pos(part.x0() + m - off[0], 0, part.z0() + m - off[1]), plan.sizeX(), plan.sizeZ());
        Pos b = p.rotation().toWorld(o, new Pos(part.x1() + m - off[0], 0, part.z1() + m - off[1]), plan.sizeX(), plan.sizeZ());
        int y0 = o.y() + f + part.k0() * fh;
        int y1 = o.y() + f + part.k1() * fh - 1;
        return new Pos[] {new Pos(Math.min(a.x(), b.x()), y0, Math.min(a.z(), b.z())), new Pos(Math.max(a.x(), b.x()), y1, Math.max(a.z(), b.z()))};
    }

    /**
     * Тянет грань части в сторону dir (в мире) на blocks блоков: наружу — объём за гранью, внутрь (blocks &lt; 0) — срез.
     * Вверх — этажи над частью (по высоте этажа), вниз — этажи под ней; внутрь (blocks &lt; 0) — срезаются верхние или нижние
     * этажи части.
     */
    public static Result stretch(BuildRequest r, Placement p, BuildRequest.Planned planned, Part part, Stretch.Dir dir, int blocks,
                                 int availableHeight) {
        if (!supported(r)) {
            return Result.fail("Тянуть часть умеют панельные дома и башни: у остальных тяните дом целиком.");
        }
        if (blocks == 0) {
            return Result.fail("Тяните часть стрелкой.");
        }
        Optional<BuildingSpec> requested = r.spec();
        if (requested.isEmpty()) {
            return Result.fail("Не разобрал команду дома.");
        }
        Sculpt.Op op;
        if (dir.axis == 1) {
            int n = Math.round(blocks / (float) Math.max(1, planned.spec().floorHeight()));
            if (n == 0) {
                return Result.fail("Тяните дальше: этаж — " + planned.spec().floorHeight() + " блоков.");
            }
            if (dir == Stretch.Dir.UP) {
                op = n > 0 ? Sculpt.box(true, part.x0(), part.z0(), part.x1(), part.z1(), part.k1(), part.k1() + n)
                        : Sculpt.box(false, part.x0(), part.z0(), part.x1(), part.z1(), Math.max(part.k0(), part.k1() + n), part.k1());
            } else if (n > 0) {
                if (part.k0() == 0) {
                    return Result.fail("Часть уже стоит на земле: ниже тянуть некуда.");
                }
                op = Sculpt.box(true, part.x0(), part.z0(), part.x1(), part.z1(), Math.max(0, part.k0() - n), part.k0());
            } else {
                op = Sculpt.box(false, part.x0(), part.z0(), part.x1(), part.z1(), part.k0(), Math.min(part.k1(), part.k0() - n));
            }
        } else {
            // направление в мире — сторона в координатах плана (лепка считает в них)
            int[] v = p.toLocalVector(dir.axis == 0 ? dir.sign : 0, dir.axis == 2 ? dir.sign : 0);
            op = side(part, v[0], v[1], blocks);
        }
        BuildRequest next = r.withOption("sculpt", Sculpt.append(requested.get().sculpt(), op));
        Optional<BuildRequest.Planned> np = next.plan(availableHeight);
        if (np.isEmpty() || np.get().plan() == null) {
            String why = np.map(x -> x.validation().issues().isEmpty() ? "" : ": " + x.validation().issues().get(0).message()).orElse("");
            return Result.fail("Так дом не строится" + why);
        }
        return new Result(next, keepBody(r, p, planned.plan(), next, np.get().plan()), np.get(), null);
    }

    /** Объём за гранью части со стороны (lx, lz) на n блоков, или срез n последних блоков части с этой стороны. */
    private static Sculpt.Op side(Part q, int lx, int lz, int n) {
        boolean add = n > 0;
        int m = Math.abs(n);
        if (lx > 0) {
            return add ? Sculpt.box(true, q.x1() + 1, q.z0(), q.x1() + m, q.z1(), q.k0(), q.k1())
                    : Sculpt.box(false, Math.max(q.x0(), q.x1() - m + 1), q.z0(), q.x1(), q.z1(), q.k0(), q.k1());
        }
        if (lx < 0) {
            return add ? Sculpt.box(true, q.x0() - m, q.z0(), q.x0() - 1, q.z1(), q.k0(), q.k1())
                    : Sculpt.box(false, q.x0(), q.z0(), Math.min(q.x1(), q.x0() + m - 1), q.z1(), q.k0(), q.k1());
        }
        if (lz > 0) {
            return add ? Sculpt.box(true, q.x0(), q.z1() + 1, q.x1(), q.z1() + m, q.k0(), q.k1())
                    : Sculpt.box(false, q.x0(), Math.max(q.z0(), q.z1() - m + 1), q.x1(), q.z1(), q.k0(), q.k1());
        }
        return add ? Sculpt.box(true, q.x0(), q.z0() - m, q.x1(), q.z0() - 1, q.k0(), q.k1())
                : Sculpt.box(false, q.x0(), q.z0(), q.x1(), Math.min(q.z1(), q.z0() + m - 1), q.k0(), q.k1());
    }

    /** Место нового плана, при котором исходный корпус дома стоит там же, где стоял (лепка могла сдвинуть угол формы). */
    private static Placement keepBody(BuildRequest oldReq, Placement p, BuildingPlan oldPlan, BuildRequest newReq, BuildingPlan newPlan) {
        Pos before = bodyCorner(oldReq, p, oldPlan);
        Pos after = bodyCorner(newReq, p, newPlan);
        return p.moved(before.x() - after.x(), 0, before.z() - after.z());
    }

    /** Клетка мира, где угол (0, 0) исходного корпуса. */
    private static Pos bodyCorner(BuildRequest r, Placement p, BuildingPlan plan) {
        int[] off = Sculpt.parse(r.spec().map(BuildingSpec::sculpt).orElse("")).origin(r.width(), r.depth(), r.floors());
        int m = plan.margin();
        return p.rotation().toWorld(p.origin(plan), new Pos(m - off[0], 0, m - off[1]), plan.sizeX(), plan.sizeZ());
    }
}
