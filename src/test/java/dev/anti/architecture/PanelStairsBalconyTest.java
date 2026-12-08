package dev.anti.architecture;

import dev.anti.config.*;
import dev.anti.core.BlockOp;
import dev.anti.core.BuildingPlan;
import dev.anti.core.Pos;
import dev.anti.core.Role;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** Панелька с балконами и наличниками: лестницы у дальней стены в каждом подъезде, двери ничем не закрыты. */
class PanelStairsBalconyTest {
    private static BuildingPlan plan(int seed, DecorStyle decor) {
        BuildingSpec spec = SpecValidator.validate(BuildingSpec.defaultsFor(BuildingType.PANEL_BLOCK).toBuilder()
                .width(48).depth(12).floors(5).floorHeight(5).wallThickness(1).balconies(BalconyPattern.ALL)
                .balconyChance(100).decor(decor).seed(seed).build(), 1000).spec();
        return new PanelBlockStrategy().plan(spec);
    }

    @Test
    void stairsHugBackWallInEverySection() {
        for (int seed = 1; seed <= 30; seed++) {
            BuildingPlan p = plan(seed, DecorStyle.TRIM);
            int m = p.margin();
            // лестницы по подъездам: соседние ступени (по x) — один марш; у дальней стены площадка (z=1), ступени — с z=2
            List<BlockOp> stairs = p.ops().stream().filter(o -> o.role() == Role.STAIRS).toList();
            Map<Integer, Integer> minZByColumn = new HashMap<>();
            for (BlockOp o : stairs) {
                minZByColumn.merge(o.pos().x() - m, o.pos().z() - m, Math::min);
            }
            int x = -1, groupMin = Integer.MAX_VALUE;
            for (int c = 0; c <= 48; c++) {
                Integer z = minZByColumn.get(c);
                if (z != null) {
                    groupMin = Math.min(groupMin, z);
                    x = c;
                } else if (x >= 0) {
                    assertTrue(groupMin <= 2, "seed " + seed + ": марш у x=" + x + " отстоит от задней стены, z=" + groupMin);
                    x = -1;
                    groupMin = Integer.MAX_VALUE;
                }
            }
        }
    }

    @Test
    void trimKeepsWindowsAndBalconiesClear() {
        for (BuildingStyle style : BuildingStyle.values()) {
            if (style.name().startsWith("TOWER")) {
                continue;
            }
            for (int seed = 1; seed <= 15; seed++) {
                Map<Pos, BlockOp> none = index(plan(seed, DecorStyle.NONE, style));
                Map<Pos, BlockOp> trim = index(plan(seed, DecorStyle.TRIM, style));
                for (BlockOp o : trim.values()) {
                    BlockOp was = none.get(o.pos());
                    if (was != null && was.role() == o.role() || o.role() == Role.AIR) {
                        continue;
                    }
                    Pos p = o.pos();
                    for (int[] n : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                        BlockOp side = trim.get(new Pos(p.x() + n[0], p.y(), p.z() + n[1]));
                        assertTrue(side == null || side.role() != Role.WINDOW && side.role() != Role.DOOR
                                        && side.role() != Role.BALCONY_DOOR,
                                style + " seed " + seed + ": наличник " + o.role() + " " + p + " закрывает " + (side == null ? "" : side.role()));
                    }
                    for (int dy = 1; dy <= 4; dy++) {
                        BlockOp below = trim.get(new Pos(p.x(), p.y() - dy, p.z()));
                        assertTrue(below == null || below.role() != Role.BALCONY_FLOOR,
                                style + " seed " + seed + ": наличник " + o.role() + " " + p + " стоит на балконе");
                    }
                }
            }
        }
    }

    private static BuildingPlan plan(int seed, DecorStyle decor, BuildingStyle style) {
        BuildingSpec spec = SpecValidator.validate(BuildingSpec.defaultsFor(BuildingType.PANEL_BLOCK).toBuilder()
                .buildingStyle(style).width(48).depth(12).floors(5).floorHeight(5).wallThickness(1).balconies(BalconyPattern.ALL)
                .balconyChance(100).decor(decor).seed(seed).build(), 1000).spec();
        return new PanelBlockStrategy().plan(spec);
    }

    @Test
    void balconyDoorOpensOntoFloorNotRailing() {
        for (FacadeMode mode : FacadeMode.values()) {
            for (BalconyPattern pattern : new BalconyPattern[] {BalconyPattern.ALL, BalconyPattern.COLUMNS}) {
                for (int depth = 1; depth <= 3; depth++) {
                    for (int seed : new int[] {0x8BCAE3, 1, 2, 3, 4, 5, 6, 7}) {
                        BuildingSpec spec = SpecValidator.validate(BuildingSpec.defaultsFor(BuildingType.PANEL_BLOCK).toBuilder()
                                .width(85).depth(12).floors(5).floorHeight(5).facadeMode(mode).balconies(pattern)
                                .balconyChance(100).balconyDepth(depth).decor(DecorStyle.TRIM).seed(seed).build(), 1000).spec();
                        Map<Pos, BlockOp> at = index(new PanelBlockStrategy().plan(spec));
                        for (BlockOp o : at.values()) {
                            if (o.role() != Role.BALCONY_DOOR) {
                                continue;
                            }
                            var out = o.facing().opposite();
                            Pos p = o.pos();
                            for (int q = 1; q <= depth; q++) {
                                BlockOp front = at.get(new Pos(p.x() + out.dx * q, p.y(), p.z() + out.dz * q));
                                BlockOp floor = at.get(new Pos(p.x() + out.dx * q, p.y() - 1, p.z() + out.dz * q));
                                boolean lower = floor != null && floor.role() == Role.BALCONY_FLOOR;
                                if (!lower) {
                                    break;
                                }
                                assertTrue(q == depth || front == null || front.role() == Role.AIR,
                                        mode + " " + pattern + " depth " + depth + " seed " + seed + ": дверь " + p
                                                + " упирается в " + (front == null ? "" : front.role()) + " на шаге " + q);
                            }
                        }
                    }
                }
            }
        }
    }

    @Test
    void sillsAndLintelsOnFloorHighWindows() {
        // окна от самого пола: ленты окон и длинный дом (шире 60)
        for (FacadeMode mode : new FacadeMode[] {FacadeMode.WINDOW_STRIPS, FacadeMode.PLAIN}) {
            long[] count = new long[DecorStyle.values().length];
            for (DecorStyle decor : new DecorStyle[] {DecorStyle.NONE, DecorStyle.SILLS, DecorStyle.FRAMES}) {
                BuildingSpec spec = SpecValidator.validate(BuildingSpec.defaultsFor(BuildingType.PANEL_BLOCK).toBuilder()
                        .width(85).depth(12).floors(5).floorHeight(5).facadeMode(mode).decor(decor).seed(0x8BCAE3).build(), 1000).spec();
                count[decor.ordinal()] = new PanelBlockStrategy().plan(spec).ops().stream().filter(o -> o.role() == Role.SILL).count();
            }
            assertTrue(count[DecorStyle.SILLS.ordinal()] > count[DecorStyle.NONE.ordinal()], mode + ": нет подоконников");
            assertTrue(count[DecorStyle.FRAMES.ordinal()] > count[DecorStyle.SILLS.ordinal()], mode + ": нет перемычек");
        }
    }

    @Test
    void townhousesKeepWindowsWithThickWalls() {
        long[] win = new long[4];
        for (int t = 1; t <= 3; t++) {
            BuildingSpec spec = SpecValidator.validate(BuildingSpec.defaultsFor(BuildingType.PANEL_BLOCK).toBuilder()
                    .buildingStyle(BuildingStyle.TOWNHOUSES).width(40).depth(14).floors(5).floorHeight(5).wallThickness(t)
                    .seed(7).build(), 1000).spec();
            win[t] = new PanelBlockStrategy().plan(spec).ops().stream().filter(o -> o.role() == Role.WINDOW).count();
        }
        assertTrue(win[3] * 2 > win[1], "стены 3: окон " + win[3] + " против " + win[1] + " при стенах 1");
    }

    @Test
    void endWallsGetBalconies() {
        for (BuildingStyle style : new BuildingStyle[] {BuildingStyle.STALINKA, BuildingStyle.AMERICAN, BuildingStyle.BRUTALIST,
                BuildingStyle.TENEMENT, BuildingStyle.HAUSSMANN}) {
            // у стиля бывают подварианты без балконов (браунстоун): хотя бы один из домов получает балконы на торцах
            long ends = 0;
            for (int seed = 1; seed <= 8; seed++) {
                BuildingSpec spec = SpecValidator.validate(BuildingSpec.defaultsFor(BuildingType.PANEL_BLOCK).toBuilder()
                        .buildingStyle(style).width(40).depth(14).floors(5).floorHeight(5).wallThickness(1)
                        .balconies(BalconyPattern.ALL).balconyChance(100).seed(seed).build(), 1000).spec();
                BuildingPlan p = new PanelBlockStrategy().plan(spec);
                int m = p.margin();
                ends += p.ops().stream().filter(o -> o.role() == Role.BALCONY_FLOOR)
                        .filter(o -> o.pos().x() - m < 0 || o.pos().x() - m >= spec.width()).count();
            }
            assertTrue(ends > 0, style + ": на торцах нет балконов");
        }
    }

    @Test
    void balconyDoorPathClearWithThickWalls() {
        for (BuildingStyle style : BuildingStyle.forType(BuildingType.PANEL_BLOCK)) {
            for (int t = 1; t <= 3; t++) {
                for (int seed : new int[] {0x5492B2, 1, 2, 3}) {
                    BuildingSpec spec = SpecValidator.validate(BuildingSpec.defaultsFor(BuildingType.PANEL_BLOCK).toBuilder()
                            .buildingStyle(style).width(48).depth(16).floors(5).floorHeight(5).wallThickness(t)
                            .balconies(BalconyPattern.ALL).balconyChance(100).seed(seed).build(), 1000).spec();
                    Map<Pos, BlockOp> at = index(new PanelBlockStrategy().plan(spec));
                    for (BlockOp o : at.values()) {
                        if (o.role() != Role.BALCONY_DOOR || o.variant() != dev.anti.core.Variant.DOOR_LOWER) {
                            continue;
                        }
                        var out = o.facing().opposite();
                        Pos p = o.pos();
                        for (int i = 1; i <= t + 1; i++) {
                            int x = p.x() + out.dx * i, z = p.z() + out.dz * i;
                            // до площадки (ниша в толще стены) — пусто; на самой площадке проверяет balconyDoorOpensOntoFloorNotRailing
                            BlockOp below = at.get(new Pos(x, p.y() - 1, z));
                            if (below != null && below.role() == Role.BALCONY_FLOOR) {
                                break;
                            }
                            boolean closed = false;
                            for (int dy = 0; dy <= 1; dy++) {
                                BlockOp c = at.get(new Pos(x, p.y() + dy, z));
                                // закрытая лоджия (стены 3): ниша в толще стены остеклена снаружи, дальше прохода нет
                                boolean loggiaGlass = t == 3 && i == t - 1 && c != null && (c.role() == Role.WINDOW || c.role() == Role.BALCONY_RAILING);
                                closed |= loggiaGlass;
                                assertTrue(c == null || c.role() == Role.AIR || loggiaGlass, style + " t" + t + " seed " + seed + ": дверь " + p
                                        + " перекрыта " + c + " на шаге " + i);
                            }
                            if (closed) {
                                break;
                            }
                        }
                    }
                }
            }
        }
    }

    @Test
    void balconiesOnAllWindowsMeansAlmostAll() {
        // хрущёвка, «на всех окнах», 100 %: фасад целиком (и над козырьками подъездов), сзади — кроме окон у лестничных маршей
        BuildingSpec spec = SpecValidator.validate(BuildingSpec.defaultsFor(BuildingType.PANEL_BLOCK).toBuilder()
                .buildingStyle(BuildingStyle.KHRUSHCHEV).width(48).depth(12).floors(5).floorHeight(5)
                .facadeMode(FacadeMode.DIAMOND).balconies(BalconyPattern.ALL).balconyChance(100).balconyDepth(3)
                .acDensity(ElementDensity.MEDIUM).seed(0x62C36F).build(), 1000).spec();
        BuildingPlan p = new PanelBlockStrategy().plan(spec);
        int m = p.margin();
        long front = p.ops().stream().filter(o -> o.role() == Role.BALCONY_DOOR && o.variant() == dev.anti.core.Variant.DOOR_LOWER
                && o.pos().z() - m > 6).count();
        long back = p.ops().stream().filter(o -> o.role() == Role.BALCONY_DOOR && o.variant() == dev.anti.core.Variant.DOOR_LOWER
                && o.pos().z() - m <= 6).count();
        assertTrue(front >= 24, "фасад: балконов " + front);
        assertTrue(back >= 18, "задняя стена: балконов " + back);
    }

    private static Map<Pos, BlockOp> index(BuildingPlan p) {
        Map<Pos, BlockOp> at = new HashMap<>();
        for (BlockOp o : p.ops()) {
            at.put(o.pos(), o);
        }
        return at;
    }

    @Test
    void decorNeverBlocksDoors() {
        for (int seed = 1; seed <= 30; seed++) {
            for (DecorStyle decor : DecorStyle.values()) {
                BuildingPlan p = plan(seed, decor);
                Map<Pos, BlockOp> at = new HashMap<>();
                for (BlockOp o : p.ops()) {
                    at.put(o.pos(), o);
                }
                for (BlockOp o : p.ops()) {
                    if (o.role() != Role.DOOR && o.role() != Role.BALCONY_DOOR) {
                        continue;
                    }
                    var out = o.facing().opposite();
                    BlockOp front = at.get(new Pos(o.pos().x() + out.dx, o.pos().y(), o.pos().z() + out.dz));
                    assertTrue(front == null || front.role() == Role.AIR,
                            "seed " + seed + " " + decor + ": перед дверью " + o.pos() + " стоит " + (front == null ? "" : front.role()));
                }
            }
        }
    }
}
