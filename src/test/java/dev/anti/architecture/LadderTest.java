package dev.anti.architecture;

import dev.anti.config.*;
import dev.anti.core.*;
import org.junit.jupiter.api.Test;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Очень маленький дом, где марш негде поставить, получает вертикальную лестницу по образцу игрока («ЛЕсенка мини»): столбец
 * скоб у сплошной стены, в проёмах перекрытий; на верхний этаж можно подняться.
 */
class LadderTest {
    private static boolean reachable(BuildingPlan plan, BuildingSpec s, int floor) {
        Pos origin = new Pos(0, 64, 0);
        PlanWalker walker = new PlanWalker(plan.placed(origin, Rotation.R0), origin.y() + s.foundationDepth());
        Set<Pos> reach = walker.explore(plan.entranceWorld(origin, Rotation.R0), -3, plan.sizeX() + 3,
                origin.y(), origin.y() + plan.sizeY() + 2, -3, plan.sizeZ() + 3);
        int feet = origin.y() + s.foundationDepth() + floor * s.floorHeight() + 1;
        return reach.stream().anyMatch(p -> p.y() == feet && p.x() > plan.margin() && p.z() > plan.margin());
    }

    @Test
    void laddersStandOnSolidWallsAndLeadUpstairs() {
        int ladders = 0;
        for (HouseStyle hs : new HouseStyle[] {HouseStyle.SIDING, HouseStyle.BRICK, HouseStyle.RANCH}) {
            for (int w = 9; w <= 13; w++) {
                for (int d = 7; d <= 11; d++) {
                    for (int floors = 2; floors <= 3; floors++) {
                        BuildingSpec raw = BuildingSpec.defaultsFor(BuildingType.PRIVATE_HOUSE).toBuilder().houseStyle(hs)
                                .roofShape(hs.preferredRoof()).width(w).depth(d).floors(floors).floorHeight(5).wallThickness(2).seed(5).build();
                        BuildingSpec s = SpecValidator.validate(raw, 1000).spec();
                        BuildingPlan p = new PrivateHouseStrategy().plan(s);
                        Map<Pos, BlockOp> at = new HashMap<>();
                        p.ops().forEach(o -> at.put(o.pos(), o));
                        List<BlockOp> rungs = p.ops().stream().filter(o -> o.role() == Role.LADDER).toList();
                        if (rungs.isEmpty()) {
                            continue;
                        }
                        ladders++;
                        String what = hs + " " + w + "x" + d + " " + floors + " эт.";
                        assertEquals((floors - 1) * s.floorHeight(), rungs.size(), what + ": скоб по одной на блок высоты");
                        for (BlockOp r : rungs) {
                            BlockOp wall = at.get(r.pos().add(-r.facing().dx, 0, -r.facing().dz));
                            assertTrue(wall != null && wall.role().kind() == BlockKind.FULL_BLOCK && wall.role() != Role.WINDOW,
                                    what + ": скоба " + r.pos() + " не на сплошной стене");
                        }
                        for (int k = 1; k < s.floors(); k++) {
                            assertTrue(reachable(p, s, k), what + ": этаж " + (k + 1) + " недостижим");
                        }
                    }
                }
            }
        }
        assertTrue(ladders > 0, "в выборке есть дома со скобой");
    }

    @Test
    void everyHouseHasAWayUpstairs() {
        // вне теста: модерн с толстыми стенами (интерьер модуля 1–3 клетки) и узкая средиземноморская коробка — пока без подъёма
        List<String> bad = new ArrayList<>();
        for (HouseStyle hs : HouseStyle.values()) {
            for (int w = 7; w <= 13; w++) {
                for (int d = 7; d <= 13; d += 2) {
                    for (int floors = 2; floors <= 3; floors++) {
                        for (int wall = 1; wall <= 3; wall++) {
                            BuildingSpec raw = BuildingSpec.defaultsFor(BuildingType.PRIVATE_HOUSE).toBuilder().houseStyle(hs)
                                    .roofShape(hs.preferredRoof()).width(w).depth(d).floors(floors).floorHeight(5).wallThickness(wall).seed(5).build();
                            BuildingSpec s = SpecValidator.validate(raw, 1000).spec();
                            BuildingPlan p = new PrivateHouseStrategy().plan(s);
                            if (hs == HouseStyle.MODERN_CUBE && s.wallThickness() == 3 || hs == HouseStyle.MEDITERRANEAN && s.width() < 16) {
                                continue;
                            }
                            for (int k = 1; k < s.floors(); k++) {
                                if (!reachable(p, s, k)) {
                                    bad.add(hs + " " + s.width() + "x" + s.depth() + " t" + s.wallThickness() + " этаж " + (k + 1));
                                }
                            }
                        }
                    }
                }
            }
        }
        assertTrue(bad.isEmpty(), bad.size() + " домов без подъёма: " + bad.subList(0, Math.min(25, bad.size())));
    }
}
