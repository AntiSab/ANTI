package dev.anti.architecture;

import dev.anti.config.*;
import dev.anti.core.BlockOp;
import dev.anti.core.BuildingPlan;
import dev.anti.core.Pos;
import dev.anti.core.Role;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** Доходный дом: деревянные рамки окон по образцам игрока и угловые башенки с куполом; двери рамками не закрыты. */
class TenementFramesTest {
    /** Рамки не наслаиваются: боковина не стоит у стекла, у балконных дверей и лоджий рамок нет. */
    @Test
    void framesDoNotOverlapGlassOrBalconyDoors() {
        for (int t = 1; t <= 3; t++) {
            for (int seed = 1; seed <= 15; seed++) {
                BuildingSpec spec = SpecValidator.validate(BuildingSpec.defaultsFor(BuildingType.PANEL_BLOCK).toBuilder()
                        .buildingStyle(BuildingStyle.TENEMENT).width(36).depth(14).floors(5).floorHeight(5).wallThickness(t)
                        .balconies(BalconyPattern.ALL).balconyChance(100).seed(seed).build(), 1000).spec();
                BuildingPlan p = new PanelBlockStrategy().plan(spec);
                Map<Pos, BlockOp> at = new HashMap<>();
                for (BlockOp o : p.ops()) {
                    at.put(o.pos(), o);
                }
                for (BlockOp o : p.ops()) {
                    boolean frame = o.role() == Role.FRAME_SHELF || o.role() == Role.FRAME_STAIRS || o.role() == Role.FRAME_SLAB;
                    if (!frame) {
                        continue;
                    }
                    Pos q = o.pos();
                    if (o.role() == Role.FRAME_SHELF) {
                        // подпорка: под боковиной не пусто (полуплита, подоконник, стена или другая полка)
                        BlockOp below = at.get(new Pos(q.x(), q.y() - 1, q.z()));
                        assertTrue(below != null && below.role() != Role.AIR,
                                "t" + t + " seed " + seed + ": боковина " + q + " висит над пустотой");
                        for (int[] n : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                            BlockOp side = at.get(new Pos(q.x() + n[0], q.y(), q.z() + n[1]));
                            assertTrue(side == null || side.role() != Role.WINDOW,
                                    "t" + t + " seed " + seed + ": боковина " + q + " вплотную к стеклу");
                        }
                    }
                    for (int dx = -2; dx <= 2; dx++) {
                        for (int dz = -2; dz <= 2; dz++) {
                            for (int dy = -1; dy <= 0; dy++) { // на высоте двери (нижняя и верхняя половины)
                                BlockOp n = at.get(new Pos(q.x() + dx, q.y() + dy, q.z() + dz));
                                assertTrue(n == null || n.role() != Role.BALCONY_DOOR,
                                        "t" + t + " seed " + seed + ": рамка " + q + " у балконной двери " + n);
                            }
                        }
                    }
                }
            }
        }
    }

    /** Российский подвариант: колонны эркеров через этажи и балконы с балюстрадой (балясины, поручень, консоли). */
    @Test
    void russianVariantHasOrielStacksAndBalustrades() {
        int found = 0;
        for (int seed = 1; seed <= 30; seed++) {
            BuildingSpec spec = SpecValidator.validate(BuildingSpec.defaultsFor(BuildingType.PANEL_BLOCK).toBuilder()
                    .buildingStyle(BuildingStyle.TENEMENT).width(40).depth(14).floors(5).floorHeight(5).wallThickness(1)
                    .balconies(BalconyPattern.ALL).balconyChance(100).seed(seed).build(), 1000).spec();
            BuildingPlan p = new PanelBlockStrategy().plan(spec);
            Map<Pos, BlockOp> at = new HashMap<>();
            for (BlockOp o : p.ops()) {
                at.put(o.pos(), o);
            }
            // балясина — каменный столбик на плите балкона (столбы входных групп тоже из этой роли, но стоят на земле)
            java.util.function.Predicate<BlockOp> baluster = o -> {
                BlockOp below = at.get(new Pos(o.pos().x(), o.pos().y() - 1, o.pos().z()));
                return o.role() == Role.WALL_POST && below != null && below.role() == Role.BALCONY_FLOOR;
            };
            long posts = p.ops().stream().filter(baluster).count();
            if (posts == 0) {
                continue; // другой подвариант
            }
            found++;
            // поручень над каждой балясиной, проход от балконной двери свободен
            for (BlockOp o : p.ops()) {
                if (baluster.test(o)) {
                    BlockOp rail = at.get(new Pos(o.pos().x(), o.pos().y() + 1, o.pos().z()));
                    assertTrue(rail != null && rail.role() == Role.SILL, "seed " + seed + ": над балясиной " + o.pos() + " нет поручня");
                }
                if (o.role() == Role.BALCONY_DOOR && o.variant() == dev.anti.core.Variant.DOOR_LOWER) {
                    var out = o.facing().opposite();
                    BlockOp front = at.get(new Pos(o.pos().x() + out.dx, o.pos().y(), o.pos().z() + out.dz));
                    assertTrue(front == null || front.role() == Role.AIR, "seed " + seed + ": дверь " + o.pos() + " закрыта " + front);
                }
            }
            // колонна эркера: стекло перед фасадом на одной колонке минимум на трёх этажах
            int m = p.margin();
            Map<Integer, java.util.Set<Integer>> orielFloors = new HashMap<>();
            for (BlockOp o : p.ops()) {
                if (o.role() == Role.WINDOW && o.pos().z() - m == spec.depth()) {
                    orielFloors.computeIfAbsent(o.pos().x(), x -> new java.util.HashSet<>()).add(o.pos().y() / 5);
                }
            }
            assertTrue(orielFloors.values().stream().anyMatch(f -> f.size() >= 3), "seed " + seed + ": нет колонны эркеров");
        }
        assertTrue(found >= 3, "российский подвариант встретился " + found + " раз");
    }

    @Test
    void framesAndTurretsWithoutBlockingDoors() {
        for (int t = 1; t <= 3; t++) {
            for (int seed = 1; seed <= 6; seed++) {
                BuildingSpec spec = SpecValidator.validate(BuildingSpec.defaultsFor(BuildingType.PANEL_BLOCK).toBuilder()
                        .buildingStyle(BuildingStyle.TENEMENT).width(30).depth(14).floors(5).floorHeight(5).wallThickness(t)
                        .seed(seed).build(), 1000).spec();
                BuildingPlan p = new PanelBlockStrategy().plan(spec);
                Map<Pos, BlockOp> at = new HashMap<>();
                long shelves = 0, arches = 0;
                int maxY = 0;
                for (BlockOp o : p.ops()) {
                    at.put(o.pos(), o);
                    shelves += o.role() == Role.FRAME_SHELF ? 1 : 0;
                    arches += o.role() == Role.FRAME_STAIRS ? 1 : 0;
                    maxY = Math.max(maxY, o.pos().y());
                }
                assertTrue(shelves > 20 && arches > 10, "t" + t + " seed " + seed + ": полок " + shelves + ", ступеней " + arches);
                for (BlockOp o : p.ops()) {
                    if (o.role() != Role.DOOR && o.role() != Role.BALCONY_DOOR) {
                        continue;
                    }
                    var out = o.facing().opposite();
                    BlockOp front = at.get(new Pos(o.pos().x() + out.dx, o.pos().y(), o.pos().z() + out.dz));
                    assertTrue(front == null || front.role() != Role.FRAME_SHELF && front.role() != Role.FRAME_STAIRS
                            && front.role() != Role.FRAME_SLAB, "t" + t + " seed " + seed + ": рамка перед дверью " + o.pos());
                }
                long dome = p.ops().stream().filter(o -> o.role() == Role.ROOF_STAIRS || o.role() == Role.ROOF_BLOCK)
                        .filter(o -> o.pos().y() >= spec.foundationDepth() + 5 * 5 + 5).count();
                assertTrue(dome > 0, "t" + t + " seed " + seed + ": нет купола башенки");
            }
        }
    }
}
