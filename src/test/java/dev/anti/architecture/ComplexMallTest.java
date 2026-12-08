package dev.anti.architecture;

import dev.anti.config.BuildingSpec;
import dev.anti.config.BuildingType;
import dev.anti.config.ComplexKind;
import dev.anti.config.SpecValidator;
import dev.anti.core.BlockOp;
import dev.anti.core.BuildingPlan;
import dev.anti.core.Pos;
import dev.anti.core.Role;
import dev.anti.core.Rotation;
import dev.anti.core.Variant;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Торговый центр: эскалаторы, лифт, магазины, туалеты, фудкорт, декор; к каждой двери можно подойти. */
class ComplexMallTest {
    private static BuildingSpec spec(int w, int d, int floors, int seed) {
        return SpecValidator.validate(BuildingSpec.forComplex(BuildingSpec.defaultsFor(BuildingType.COMPLEX), ComplexKind.MALL).toBuilder()
                .width(w).depth(d).floors(floors).seed(seed).build(), 1000).spec();
    }

    private static boolean state(BlockOp o, String part) {
        return o.role() == Role.FURNITURE && RoomTemplates.state(o.variantKey()).contains(part);
    }

    /** Глухая стена или борт эскалатора: через неё не пройти и не видно прохода. */
    private static boolean wallLike(BlockOp o) {
        if (o == null) {
            return false;
        }
        return switch (o.role()) {
            case FACADE_PRIMARY, FACADE_SECONDARY, STRUCTURE, WINDOW, BRICK_WALL -> true;
            case FURNITURE -> (state(o, "black_concrete") || state(o, "gray_concrete")) && !state(o, "slab");
            default -> false;
        };
    }

    private static long count(BuildingPlan p, String part) {
        return p.ops().stream().filter(o -> state(o, part)).count();
    }

    /** Знаки: вид сверху на этаж и разрез вдоль z по столбцам x (ANTI_DUMP=1). */
    private static void dump(BuildingPlan p, BuildingSpec s, int floor) {
        if (System.getenv("ANTI_DUMP") == null) {
            return;
        }
        int y = s.foundationDepth() + floor * s.floorHeight() + 1;
        char[][] m = new char[p.sizeZ()][p.sizeX()];
        for (char[] row : m) {
            java.util.Arrays.fill(row, ' ');
        }
        for (BlockOp o : p.ops()) {
            if (o.pos().y() != y) {
                continue;
            }
            m[o.pos().z()][o.pos().x()] = sign(o);
        }
        StringBuilder sb = new StringBuilder("\nMALL этаж " + floor + "\n");
        for (char[] row : m) {
            sb.append(new String(row).replaceAll("\\s+$", "")).append('\n');
        }
        System.out.println(sb);
    }

    private static void side(BuildingPlan p, BuildingSpec s, int x) {
        if (System.getenv("ANTI_DUMP") == null) {
            return;
        }
        char[][] m = new char[p.sizeY()][p.sizeZ()];
        for (char[] row : m) {
            java.util.Arrays.fill(row, ' ');
        }
        for (BlockOp o : p.ops()) {
            if (o.pos().x() == x && o.role() != Role.AIR) {
                m[o.pos().y()][o.pos().z()] = sign(o);
            }
        }
        StringBuilder sb = new StringBuilder("\nMALL разрез x=" + x + " (сверху вниз, z слева направо)\n");
        for (int y = p.sizeY() - 1; y >= 0; y--) {
            String row = new String(m[y]).replaceAll("\\s+$", "");
            if (!row.isEmpty()) {
                sb.append(String.format("%2d ", y)).append(row).append('\n');
            }
        }
        System.out.println(sb);
    }

    private static char sign(BlockOp o) {
        return switch (o.role()) {
            case AIR -> '.';
            case WINDOW -> 'w';
            case DOOR, INTERIOR_DOOR -> 'D';
            case FRAME_SHELF -> 'S';
            case MURAL_SUN -> 'Y';
            case FLOOR -> '_';
            case TABLE, FRAME_SLAB -> 'T';
            case CHAIR, STAIRS, MODERN_STAIRS -> 'h';
            case COUNTER -> '=';
            case SINK -> 'o';
            case CABINET, BOOKSHELF -> 'C';
            case INTERIOR_RAILING -> 'r';
            case YARD_LEAVES -> 'L';
            case POT_PLANT, PLANT -> 'p';
            case TRASH_BIN -> 'u';
            case AWNING, AWNING_ALT -> 'a';
            case FURNITURE -> {
                String st = RoomTemplates.state(o.variantKey());
                yield st.contains("black_concrete_slab") ? 'k' : st.contains("black_concrete") ? 'B' : st.contains("smooth_stone_slab") ? 's'
                        : st.contains("pale_oak") ? 'M' : st.contains("pressure_plate") ? 'm' : st.contains("scaffolding") ? 'x'
                        : st.contains("lantern") ? '*' : 'f';
            }
            default -> '#';
        };
    }

    @Test
    void escalatorsAreWalkableFromTheGroundToTheTopFloor() {
        BuildingSpec s = spec(48, 34, 3, 5);
        BuildingPlan p = new ComplexStrategy().plan(s);
        for (int f = 0; f < 3; f++) {
            dump(p, s, f);
        }
        int mid = p.margin() + 23;
        side(p, s, p.margin() + ComplexMall.bankX(23, -1));
        side(p, s, p.margin() + ComplexMall.bankX(23, -1) + ComplexMall.LANE + 1);
        int fl = s.foundationDepth(), fh = s.floorHeight(), run = 2 * fh;
        Pos origin = new Pos(0, 64, 0);
        PlanWalker walker = new PlanWalker(p.placed(origin, Rotation.R0), origin.y() + fl);
        int zf = p.margin() + ComplexMall.zf(new ComplexSite.Box(0, 47, 0, 28));
        for (int side : new int[] {-1, 1}) {
            int bx = p.margin() + ComplexMall.bankX(23, side);
            Pos start = new Pos(bx, origin.y() + fl + 1, zf - 1);
            var reach = walker.explore(start, 0, p.sizeX(), origin.y(), origin.y() + p.sizeY() + 2, 0, p.sizeZ());
            assertTrue(reach.contains(new Pos(bx, origin.y() + fl + fh + 1, zf + run)), "сторона " + side + ": на второй этаж не подняться");
            // со второго этажа обратным маршем (правая полоса) — на третий
            assertTrue(reach.contains(new Pos(bx + ComplexMall.LANE + 1, origin.y() + fl + 2 * fh + 1, zf - 1)),
                    "сторона " + side + ": на третий этаж не подняться");
        }
        assertTrue(mid > 0);
    }

    @Test
    void escalatorsAreHollowGlassedPairsWithYellowCombs() {
        BuildingSpec s = spec(48, 34, 2, 5);
        BuildingPlan p = new ComplexStrategy().plan(s);
        long steps = count(p, "black_concrete_slab[type=bottom") + count(p, "light_gray_concrete");
        assertTrue(steps >= 20, "нет ступеней");
        long yellow = p.ops().stream().filter(o -> o.role() == Role.MURAL_SUN).count();
        assertTrue(yellow >= 4, "нет жёлтых гребёнок у лент");
        // под лентой пусто: на полу под серединой полосы нет чёрного бетона (раньше всё заливалось)
        int fl = s.foundationDepth();
        int x = p.margin() + ComplexMall.bankX(23, -1);
        int zMid = p.margin() + ComplexMall.zf(new ComplexSite.Box(0, 47, 0, 28)) + 6;
        assertTrue(p.ops().stream().noneMatch(o -> o.pos().x() == x && o.pos().z() == zMid && o.pos().y() == fl + 1 && o.role() != Role.AIR),
                "под лентой эскалатора залито");
        assertTrue(p.ops().stream().anyMatch(o -> o.role() == Role.WINDOW && o.pos().x() == x - 1 && o.pos().z() == zMid), "нет стеклянного ограждения");
    }






    @Test
    void liftIsAScaffoldingShaftWithADoorOnEveryFloor() {
        BuildingSpec s = spec(48, 34, 3, 4);
        BuildingPlan p = new ComplexStrategy().plan(s);
        int f = s.foundationDepth(), fh = s.floorHeight();
        int mid = p.margin() + 23, doorZ = p.margin() + 4;
        for (int k = 0; k < 3; k++) {
            int y = f + k * fh + 1;
            assertTrue(p.ops().stream().anyMatch(o -> o.role() == Role.DOOR && o.variant() == Variant.DOOR_LOWER
                    && o.pos().x() == mid && o.pos().z() == doorZ && o.pos().y() == y), "нет двери лифта на этаже " + k);
        }
        long lift = p.ops().stream().filter(o -> state(o, "scaffolding") && o.pos().x() == mid && o.pos().z() == doorZ - 2).count();
        assertEquals(3 * fh - 1, lift, "подъёмник из лесов должен идти через все этажи");
    }

    /** Пешком без приседания: над идущим по ленте нет ни края перекрытия, ни фонарей — голова чистая на шаг вперёд. */
    @Test
    void thereIsHeadroomOverEveryStepAndNoLanternsOverTheLanes() {
        for (int floors : new int[] {2, 3}) {
            BuildingSpec s = spec(48, 34, floors, 0xFF20F1);
            BuildingPlan p = new ComplexStrategy().plan(s);
            int fl = s.foundationDepth(), fh = s.floorHeight(), run = 2 * fh;
            int zf = p.margin() + ComplexMall.zf(new ComplexSite.Box(0, 47, 0, 28));
            for (int side : new int[] {-1, 1}) {
                int bx = p.margin() + ComplexMall.bankX(23, side);
                for (int lane = 0; lane < (floors == 2 ? 2 : 1); lane++) {
                    int lx = bx + lane * (ComplexMall.LANE + 1);
                    for (int i = 0; i < run; i++) {
                        int z = zf + i;
                        double top = (i + 2) / 2.0; // высота следующей ступени над полом
                        int slabY = fl + fh;
                        boolean slab = p.ops().stream().anyMatch(o -> o.pos().x() == lx && o.pos().z() == z && o.pos().y() == slabY
                                && o.role() == Role.FLOOR);
                        if (slab) {
                            assertTrue(top + 1.8 <= fh - 1, "этаж " + floors + " сторона " + side + ": над ступенью " + i
                                    + " перекрытие в " + (fh - 1 - top) + " блоках от головы");
                        }
                        for (int y = fl + 1; y <= fl + fh; y++) {
                            int yy = y;
                            assertTrue(p.ops().stream().noneMatch(o -> o.pos().x() == lx && o.pos().z() == z && o.pos().y() == yy
                                    && state(o, "lantern")), "фонарь над лентой: z=" + z + " y=" + yy);
                        }
                    }
                }
            }
        }
    }
}
