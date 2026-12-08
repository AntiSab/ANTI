package dev.anti.architecture;

import dev.anti.config.*;
import dev.anti.core.BlockOp;
import dev.anti.core.BuildingPlan;
import dev.anti.core.Facing;
import dev.anti.core.Pos;
import dev.anti.core.Role;
import dev.anti.core.Variant;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.Set;
import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Лавочки по образцам игрока: все виды встречаются в парках, ставятся в любую сторону, подушки разные. */
class BenchTemplatesTest {
    private static final Set<Role> BENCH = EnumSet.of(Role.SHUTTER, Role.STAIRS, Role.FRAME_SLAB, Role.CAMPFIRE_SEAT,
            Role.FRAME_SHELF, Role.BENCH_BUTTON, Role.CUSHION);

    /** Диван со спинкой с севера — ровно как в образце: спинка-люки открыты на север, подлокотники на запад и восток. */
    @Test
    void sofaMatchesTheSample() {
        BenchTemplates.Template sofa = BenchTemplates.ALL.stream().filter(t -> t.name().equals("диван")).findFirst().orElseThrow();
        assertEquals(4, sofa.width());
        for (BenchTemplates.Cell c : sofa.cells()) {
            assertEquals(Variant.TRAPDOOR_OPEN, c.variant());
            Facing expected = c.q() < 0 ? Facing.NORTH : c.a() == 0 ? Facing.WEST : Facing.EAST;
            assertEquals(expected, c.facing(), c.toString());
        }
    }

    /** В любую сторону: спинка всегда со стороны back, сиденье — на заданном отрезке. */
    @Test
    void benchesTurnWithTheirBack() {
        for (Facing back : Facing.values()) {
            for (int seed = 0; seed < 40; seed++) {
                PlanGrid g = new PlanGrid(20, 20, 4);
                Facing along = Facing.values()[(back.ordinal() + 1) % 4];
                BenchTemplates.place(g, new SplittableRandom(seed), 10, 10, 1, back, along, 4);
                for (BlockOp o : g.cells.values()) {
                    int rx = o.pos().x() - g.margin - 10, rz = o.pos().z() - g.margin - 10;
                    int q = -(rx * back.dx + rz * back.dz);
                    int a = rx * along.dx + rz * along.dz;
                    assertTrue(q == 0 || q == -1, back + ": клетка вне ряда сиденья и спинки " + o);
                    assertTrue(a >= 0 && a < 4, back + ": клетка вне отрезка " + o);
                    if (q == -1) {
                        assertEquals(back, o.facing(), "спинка смотрит назад " + o);
                    }
                }
            }
        }
    }

    @Test
    void parksUseEveryKindOfBenchAndDifferentCushions() {
        Set<Role> seen = new HashSet<>();
        int cushions = 0;
        for (int seed = 1; seed <= 80; seed++) {
            BuildingSpec s = SpecValidator.validate(BuildingSpec.forComplex(BuildingSpec.defaultsFor(BuildingType.COMPLEX),
                    ComplexKind.PARK).toBuilder().seed(seed).build(), 1000).spec();
            BuildingPlan p = new ComplexStrategy().plan(s);
            for (BlockOp o : p.ops()) {
                if (BENCH.contains(o.role()) && o.pos().y() == s.foundationDepth() + 1) {
                    seen.add(o.role());
                }
                // подушка — отметка в клетке над сиденьем
                if (o.role() == Role.CUSHION && o.pos().y() == s.foundationDepth() + 2) {
                    seen.add(o.role());
                    cushions++;
                }
            }
        }
        assertEquals(BENCH, seen, "не все виды лавочек встречаются");
        assertTrue(cushions >= 40, "подушек мало: " + cushions);
    }

    /** Подушки на высоте как в образце: над люками 3/16, ступенями 6/16, плитами 8/16, на кнопках +2/16; поворот по спинке. */
    @Test
    void cushionsSitAtTheSampleHeight() {
        java.util.Map<String, Integer> sample = java.util.Map.of("люки", 3, "ступени", 6, "ступени-подлокотники", 8, "плиты", 8,
                "высокие ступени", 12, "костры", 4, "кресло", 0, "диван", 0, "диван из полок", 0);
        for (BenchTemplates.Template t : BenchTemplates.ALL) {
            assertEquals(sample.get(t.name()), t.cushionY(), t.name());
        }
        Set<Integer> heights = new HashSet<>();
        for (int seed = 0; seed < 200; seed++) {
            PlanGrid g = new PlanGrid(20, 20, 4);
            BenchTemplates.place(g, new SplittableRandom(seed), 10, 10, 1, Facing.EAST, Facing.SOUTH, 4);
            for (BlockOp o : g.cells.values()) {
                if (o.role() == Role.CUSHION) {
                    assertEquals(2, o.pos().y(), "подушка не над сиденьем");
                    assertEquals(Facing.EAST, o.facing(), "подушка повёрнута по спинке");
                    heights.add(o.mask());
                }
            }
        }
        assertEquals(Set.of(0, 2, 3, 4, 6, 8, 12), heights);
    }

    /** Двойные двери открываются в разные стороны, и петли не сбиваются при повороте здания. */
    @Test
    void doubleDoorsGetOppositeHinges() {
        BuildingSpec s = SpecValidator.validate(BuildingSpec.forComplex(BuildingSpec.defaultsFor(BuildingType.COMPLEX),
                ComplexKind.SCHOOL).toBuilder().seed(4).build(), 1000).spec();
        BuildingPlan p = new ComplexStrategy().plan(s);
        for (dev.anti.core.Rotation rot : dev.anti.core.Rotation.values()) {
            java.util.Map<dev.anti.core.Pos, BlockOp> at = new java.util.HashMap<>();
            java.util.List<BlockOp> world = p.placed(new dev.anti.core.Pos(0, 0, 0), rot);
            world.forEach(o -> at.put(o.pos(), o));
            int pairs = 0;
            for (BlockOp o : world) {
                if (o.role() != Role.DOOR || o.variant() != Variant.DOOR_LOWER) {
                    continue;
                }
                Facing cw = Facing.values()[(o.facing().ordinal() + 1) & 3];
                BlockOp n = at.get(o.pos().add(cw.dx, 0, cw.dz));
                if (n != null && n.role() == Role.DOOR && n.facing() == o.facing()) {
                    pairs++;
                    assertEquals(0, o.mask() & 1, "левая створка — петли слева " + o);
                    assertEquals(1, n.mask() & 1, "правая створка — петли справа " + n);
                }
            }
            assertTrue(pairs >= 1, "у школы нет двойной двери при повороте " + rot);
        }
    }

    @Test
    void schoolParkHasBenches() {
        BuildingSpec s = SpecValidator.validate(BuildingSpec.forComplex(BuildingSpec.defaultsFor(BuildingType.COMPLEX),
                ComplexKind.SCHOOL).toBuilder().seed(4).build(), 1000).spec();
        BuildingPlan p = new ComplexStrategy().plan(s);
        long benches = p.ops().stream().filter(o -> BENCH.contains(o.role()) && o.pos().y() == s.foundationDepth() + 1
                && o.pos().z() - p.margin() >= 14).count();
        assertTrue(benches >= 6, "лавочек в сквере: " + benches);
    }
}
