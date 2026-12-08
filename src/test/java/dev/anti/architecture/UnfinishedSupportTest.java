package dev.anti.architecture;

import dev.anti.config.BalconyPattern;
import dev.anti.config.BuildingSpec;
import dev.anti.config.BuildingType;
import dev.anti.config.DecorStyle;
import dev.anti.config.ElementDensity;
import dev.anti.config.InteriorMode;
import dev.anti.config.SpecValidator;
import dev.anti.core.BlockOp;
import dev.anti.core.BuildingPlan;
import dev.anti.core.Pos;
import dev.anti.core.Role;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** Недостроенный дом стоит: каждый блок держится за землю через соседей по граням, висящих в воздухе нет. */
class UnfinishedSupportTest {
    private static final int[][] FACES = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

    /** Как в квартале «Стройка»: без помещений, декора, балконов, кондиционеров и света. */
    private static BuildingSpec bare(BuildingType type, int floors, int built, int seed) {
        return SpecValidator.validate(BuildingSpec.defaultsFor(type).toBuilder().floors(floors).built(built).seed(seed)
                .interiorMode(InteriorMode.SHELL).decor(DecorStyle.NONE).balconies(BalconyPattern.NONE).acDensity(ElementDensity.NONE)
                .lighting(false).build(), 1000).spec();
    }

    /**
     * Блоки, что висят в воздухе: последний op в клетке решает, что там стоит; опора — нижний слой плана и земля участка (всё, что
     * стоит на уровне ground + 1, держится на грунте, как леса у стены).
     */
    static List<Pos> floating(BuildingPlan plan, int ground) {
        Map<Pos, BlockOp> last = new HashMap<>();
        for (BlockOp op : plan.ops()) {
            last.put(op.pos(), op);
        }
        Set<Pos> solid = new HashSet<>();
        int low = Integer.MAX_VALUE;
        for (BlockOp op : last.values()) {
            if (op.role() != Role.AIR) {
                solid.add(op.pos());
                low = Math.min(low, op.pos().y());
            }
        }
        ArrayDeque<Pos> queue = new ArrayDeque<>();
        Set<Pos> held = new HashSet<>();
        for (Pos p : solid) {
            if (p.y() == low || p.y() <= ground + 1) {
                queue.add(p);
                held.add(p);
            }
        }
        while (!queue.isEmpty()) {
            Pos p = queue.poll();
            for (int[] f : FACES) {
                Pos n = p.add(f[0], f[1], f[2]);
                if (solid.contains(n) && held.add(n)) {
                    queue.add(n);
                }
            }
        }
        List<Pos> out = new ArrayList<>();
        for (Pos p : solid) {
            if (!held.contains(p)) {
                out.add(p);
            }
        }
        return out;
    }

    @Test
    void unfinishedHousesHaveNoFloatingBlocks() {
        List<String> bad = new ArrayList<>();
        for (BuildingType type : new BuildingType[] {BuildingType.PRIVATE_HOUSE, BuildingType.PANEL_BLOCK, BuildingType.MODERN_TOWER}) {
            int floors = type == BuildingType.PRIVATE_HOUSE ? 3 : type == BuildingType.PANEL_BLOCK ? 6 : 14;
            for (int built : new int[] {10, 35, 60, 85}) {
                for (int seed = 1; seed <= 6; seed++) {
                    BuildingSpec s = bare(type, floors, built, seed);
                    BuildingPlan p = Strategies.forType(type).orElseThrow().plan(s);
                    List<Pos> f = floating(p, s.foundationDepth());
                    if (!f.isEmpty()) {
                        bad.add(type + " built=" + built + " seed=" + seed + ": " + f.size() + " блоков, например "
                                + f.stream().limit(4).map(q -> q + "=" + roleAt(p, q)).toList());
                    }
                }
            }
        }
        assertTrue(bad.isEmpty(), "висят в воздухе:\n" + String.join("\n", bad.subList(0, Math.min(15, bad.size()))) + "\nвсего случаев " + bad.size());
    }

    private static String roleAt(BuildingPlan p, Pos q) {
        BlockOp found = null;
        for (BlockOp op : p.ops()) {
            if (op.pos().equals(q)) {
                found = op;
            }
        }
        return found == null ? "?" : found.role().name();
    }
}
