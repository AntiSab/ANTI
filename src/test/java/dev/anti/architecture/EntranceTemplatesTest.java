package dev.anti.architecture;

import dev.anti.config.*;
import dev.anti.core.BlockOp;
import dev.anti.core.BuildingPlan;
import dev.anti.core.Role;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class EntranceTemplatesTest {
    @Test
    void allPlayerSamplesAreLoaded() {
        assertEquals(75, EntranceTemplates.ALL.size());
        assertEquals(47, EntranceTemplates.ALL.stream().filter(t -> !t.modern()).count());
        assertEquals(28, EntranceTemplates.ALL.stream().filter(EntranceTemplates.Template::modern).count());
    }

    /** Новые варианты: все разные, дверь свободна, столбы и ограждение стоят на площадке, козырёк не ниже трёх блоков. */
    @Test
    void generatedVariantsAreDistinctAndKeepTheDoorwayClear() {
        java.util.List<EntranceTemplates.Template> all = EntranceTemplates.ALL.subList(25, 75);
        Set<java.util.List<EntranceTemplates.Cell>> distinct = new HashSet<>();
        for (EntranceTemplates.Template t : all) {
            distinct.add(t.cells());
            Set<String> at = new HashSet<>();
            for (EntranceTemplates.Cell c : t.cells()) {
                at.add(c.q() + "," + c.a() + "," + c.h());
                assertFalse(c.q() >= 1 && c.a() == 0 && (c.h() == 0 || c.h() == 1), "проход перед дверью занят: " + c);
            }
            for (EntranceTemplates.Cell c : t.cells()) {
                if (c.h() == 0 && "WIPG".indexOf(c.code()) >= 0) {
                    assertTrue(at.contains(c.q() + "," + c.a() + ",-1"), "висит над пустотой: " + c);
                }
                if (c.h() > 0 && c.h() < 3) {
                    assertTrue(at.contains(c.q() + "," + c.a() + "," + (c.h() - 1)), "столб без опоры: " + c);
                }
            }
            assertTrue(t.depth() <= 5, "слишком глубокая группа: " + t.depth());
        }
        assertTrue(distinct.size() >= 48, "одинаковые варианты: " + distinct.size());
    }

    private static int signature(BuildingPlan p, int margin, int depth) {
        int h = 0;
        for (BlockOp o : p.ops()) {
            if (o.pos().z() >= margin + depth) {
                h += o.pos().hashCode() * 31 + o.role().ordinal() + o.facing().ordinal() * 7 + o.variant().ordinal();
            }
        }
        return h;
    }

    @Test
    void entrancesVaryWithTheSeedForPrivateHousesPanelsAndTowers() {
        for (BuildingType type : new BuildingType[] {BuildingType.PRIVATE_HOUSE, BuildingType.PANEL_BLOCK, BuildingType.MODERN_TOWER}) {
            Set<Integer> seen = new HashSet<>();
            for (int seed = 1; seed <= 40; seed++) {
                BuildingSpec raw = BuildingSpec.defaultsFor(type).toBuilder().seed(seed).build();
                if (type == BuildingType.PANEL_BLOCK) {
                    raw = raw.toBuilder().buildingStyle(BuildingStyle.EUROPEAN_PANEL).build();
                }
                BuildingSpec s = SpecValidator.validate(raw, 1000).spec();
                BuildingPlan p = switch (type) {
                    case PRIVATE_HOUSE -> new PrivateHouseStrategy().plan(s);
                    case PANEL_BLOCK -> new PanelBlockStrategy().plan(s);
                    case MODERN_TOWER -> new ModernTowerStrategy().plan(s);
                    case COMPLEX -> new ComplexStrategy().plan(s);
                    case INFRASTRUCTURE -> new InfrastructureStrategy().plan(s);
                    case TRANSPORT -> new TransportStrategy().plan(s);
                };
                seen.add(signature(p, p.margin(), s.depth()));
            }
            assertTrue(seen.size() >= 8, type + ": входных групп мало: " + seen.size());
        }
    }

    @Test
    void modernTowerEntranceHasNoDoorBlockAndPrivateStoneOnesKeepTheirs() {
        BuildingSpec tower = SpecValidator.validate(BuildingSpec.defaultsFor(BuildingType.MODERN_TOWER), 1000).spec();
        assertTrue(new ModernTowerStrategy().plan(tower).ops().stream().noneMatch(o -> o.role() == Role.DOOR));
        BuildingSpec house = SpecValidator.validate(BuildingSpec.defaultsFor(BuildingType.PRIVATE_HOUSE), 1000).spec();
        assertTrue(new PrivateHouseStrategy().plan(house).ops().stream().anyMatch(o -> o.role() == Role.DOOR));
    }
}
