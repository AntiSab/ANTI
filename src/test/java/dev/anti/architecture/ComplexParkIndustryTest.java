package dev.anti.architecture;

import dev.anti.config.*;
import dev.anti.core.BlockOp;
import dev.anti.core.BuildingPlan;
import dev.anti.core.Pos;
import dev.anti.core.Role;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Формы парков, одинаковые лавочки с урнами, электростанция и трансформатор. */
class ComplexParkIndustryTest {
    private static BuildingSpec spec(ComplexKind kind, int w, int d, FootprintShape shape, int seed) {
        return SpecValidator.validate(BuildingSpec.forComplex(BuildingSpec.defaultsFor(BuildingType.COMPLEX), kind).toBuilder()
                .width(w).depth(d).shape(shape).seed(seed).build(), 1000).spec();
    }

    /**
     * Струя фонтана — источник воды на колонне; Axiom не тикает воду, поэтому мод будит её сам, и растечётся она так, как
     * в обычной игре: по четырём соседним клеткам и вниз. Значит, вокруг струи и под ней до самой чаши должно быть пусто,
     * а чаша — с водой, иначе вода уйдёт на кромку и дальше по участку.
     */
    @Test
    void fountainJetsFallStraightIntoTheWaterOfTheBowl() {
        Set<Integer> heights = new HashSet<>();
        int jets = 0;
        for (int seed = 1; seed <= 24; seed++) {
            int w = 36 + seed % 5 * 6, d = 34 + seed % 3 * 5;
            BuildingSpec s = spec(ComplexKind.PARK, w, d, FootprintShape.BOX, seed);
            BuildingPlan p = new ComplexStrategy().plan(s);
            Map<Pos, BlockOp> at = new HashMap<>();
            p.ops().forEach(o -> at.put(o.pos(), o));
            int f = s.foundationDepth(); // вода чаши вровень с газоном, дно и каёмка врезаны под него
            for (BlockOp o : p.ops()) {
                BlockOp under = at.get(new Pos(o.pos().x(), o.pos().y() - 1, o.pos().z()));
                if (o.role() != Role.WATER || o.pos().y() <= f + 1 || under == null || under.role() != Role.WALL_POST) {
                    continue;
                }
                jets++;
                heights.add(o.pos().y() - f);
                for (int[] n : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                    for (int y = o.pos().y(); y > f; y--) {
                        BlockOp side = at.get(new Pos(o.pos().x() + n[0], y, o.pos().z() + n[1]));
                        assertTrue(side == null || side.role() == Role.AIR, "seed " + seed + ": струя упирается в " + side);
                    }
                    BlockOp bowl = at.get(new Pos(o.pos().x() + n[0], f, o.pos().z() + n[1]));
                    assertTrue(bowl != null && bowl.role() == Role.WATER, "seed " + seed + ": струя падает не в воду: " + bowl);
                }
            }
        }
        assertTrue(jets >= 12, "мало фонтанов в парках: " + jets);
        assertTrue(heights.size() >= 2, "у фонтанов один и тот же вид: " + heights);
    }

    @Test
    void parkShapesCutTheLotKeepAGateAndFenceTheEdge() {
        for (FootprintShape shape : FootprintShape.values()) {
            if (!shape.isLetter()) {
                continue;
            }
            BuildingSpec s = spec(ComplexKind.PARK, 48, 44, shape, 3);
            assertEquals(shape, s.shape());
            BuildingPlan p = new ComplexStrategy().plan(s);
            Map<Pos, BlockOp> at = new HashMap<>();
            p.ops().forEach(o -> at.put(o.pos(), o));
            int m = p.margin(), f = s.foundationDepth();
            int lawn = 0, cut = 0;
            for (int x = 0; x < s.width(); x++) {
                for (int z = 0; z < s.depth(); z++) {
                    BlockOp g = at.get(new Pos(m + x, f, m + z));
                    if (g == null) {
                        cut++;
                    } else {
                        lawn++;
                    }
                }
            }
            assertTrue(cut > 100, shape + ": форма не вырезана (" + cut + ")");
            assertTrue(lawn > 300, shape + ": парк пустой");
            // главный вход: дорожка, к которой снаружи пусто
            Pos gate = p.entranceOutside();
            BlockOp path = at.get(new Pos(gate.x(), f, gate.z() - 1));
            assertTrue(path != null && path.role() == Role.PATH, shape + ": у входа нет дорожки " + gate);
            BlockOp front = at.get(gate);
            assertTrue(front == null || front.role() == Role.AIR, shape + ": вход занят");
            assertTrue(p.ops().stream().anyMatch(o -> o.role() == Role.YARD_FENCE), shape + ": нет ограды");
            assertTrue(p.ops().stream().anyMatch(o -> o.role() == Role.TREE_TRUNK), shape + ": нет деревьев");
        }
    }

    /** В одном парке все лавочки одного вида: одна высота подушек, один цвет (ключ); у лавочек стоят урны. */
    @Test
    void benchesInAParkMatchAndHaveBins() {
        for (int seed = 1; seed <= 12; seed++) {
            BuildingPlan p = new ComplexStrategy().plan(spec(ComplexKind.PARK, 40, 36, FootprintShape.BOX, seed));
            Set<Integer> keys = new HashSet<>(), heights = new HashSet<>();
            for (BlockOp o : p.ops()) {
                if (o.role() == Role.CUSHION) {
                    keys.add(o.variantKey());
                    heights.add(o.mask());
                }
            }
            assertTrue(keys.size() <= 1, "seed " + seed + ": подушки разных цветов " + keys);
            assertTrue(heights.size() <= 1, "seed " + seed + ": лавочки разных видов " + heights);
            long bins = p.ops().stream().filter(o -> o.role() == Role.TRASH_BIN).count();
            assertTrue(bins >= 2, "seed " + seed + ": урн мало (" + bins + ")");
        }
    }

    @Test
    void powerPlantHasStripedChimneysAndCoolingTower() {
        BuildingSpec s = spec(ComplexKind.POWER_PLANT, 52, 40, FootprintShape.BOX, 5);
        BuildingPlan p = new ComplexStrategy().plan(s);
        int maxRed = p.ops().stream().filter(o -> o.role() == Role.MURAL_RED).mapToInt(o -> o.pos().y()).max().orElse(0);
        int hallTop = s.foundationDepth() + s.floors() * s.floorHeight();
        assertTrue(maxRed > hallTop + 15, "трубы низкие");
        long tower = p.ops().stream().filter(o -> o.role() == Role.FACADE_SECONDARY && o.pos().y() > s.foundationDepth() + 5
                && o.pos().z() - p.margin() > 25).count();
        assertTrue(tower > 100, "нет градирни (" + tower + ")");
        // минимальный участок тоже строится
        new ComplexStrategy().plan(spec(ComplexKind.POWER_PLANT, 30, 24, FootprintShape.BOX, 2));
    }

    @Test
    void smallTransformerIsABoothAndLargeIsASubstation() {
        BuildingPlan booth = new ComplexStrategy().plan(spec(ComplexKind.TRANSFORMER, 6, 6, FootprintShape.BOX, 1));
        assertTrue(booth.ops().stream().anyMatch(o -> o.role() == Role.GATE_PANEL), "у будки нет ворот");
        assertTrue(booth.ops().stream().anyMatch(o -> o.role() == Role.BRICK_WALL));
        assertTrue(booth.ops().stream().noneMatch(o -> o.role() == Role.AC_UNIT), "в будке трансформаторы снаружи");
        BuildingPlan sub = new ComplexStrategy().plan(spec(ComplexKind.TRANSFORMER, 20, 14, FootprintShape.BOX, 1));
        assertTrue(sub.ops().stream().filter(o -> o.role() == Role.INSULATOR).count() >= 6);
        assertTrue(sub.ops().stream().anyMatch(o -> o.role() == Role.DOOR), "нет будки управления");
    }
}
