package dev.anti.architecture;

import dev.anti.config.*;
import dev.anti.core.BuildingPlan;
import dev.anti.core.Role;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Окна стеклянными панелями: у кирпичной фабрики по умолчанию, у остальных — по выбору в меню. */
class GlassPanesTest {
    private static BuildingPlan panel(BuildingStyle style, WindowGlass glass, int wall) {
        return new PanelBlockStrategy().plan(SpecValidator.validate(BuildingSpec.defaultsFor(BuildingType.PANEL_BLOCK).toBuilder()
                .buildingStyle(style).windowGlass(glass).wallThickness(wall).seed(5).build(), 1000).spec());
    }

    private static long count(BuildingPlan p, Role role) {
        return p.ops().stream().filter(o -> o.role() == role).count();
    }

    @Test
    void brickFactoryWindowsArePanesByDefault() {
        for (int wall = 1; wall <= 3; wall++) {
            BuildingPlan p = panel(BuildingStyle.BRICK_FACTORY, WindowGlass.AUTO, wall);
            long panes = count(p, Role.WINDOW_PANE), blocks = count(p, Role.WINDOW);
            assertTrue(panes > 100 && blocks * 10 < panes, "стена " + wall + ": панелей " + panes + ", блоков стекла " + blocks);
            // панель без соединений выглядит столбиком: у оконных панелей есть соседи по сторонам
            long posts = p.ops().stream().filter(o -> o.role() == Role.WINDOW_PANE && o.mask() == 0).count();
            assertEquals(0, posts, "стена " + wall + ": панели-столбики");
        }
        assertTrue(count(panel(BuildingStyle.BRICK_FACTORY, WindowGlass.BLOCKS, 1), Role.WINDOW) > 100, "выбраны блоки стекла");
    }

    @Test
    void otherStylesKeepGlassBlocksUnlessPanesChosen() {
        BuildingPlan auto = panel(BuildingStyle.KHRUSHCHEV, WindowGlass.AUTO, 1);
        assertEquals(auto.ops(), panel(BuildingStyle.KHRUSHCHEV, WindowGlass.BLOCKS, 1).ops());
        BuildingPlan panes = panel(BuildingStyle.KHRUSHCHEV, WindowGlass.PANES, 1);
        assertTrue(count(panes, Role.WINDOW) * 10 < count(panes, Role.WINDOW_PANE));

        for (HouseStyle hs : HouseStyle.values()) {
            BuildingSpec spec = SpecValidator.validate(BuildingSpec.defaultsFor(BuildingType.PRIVATE_HOUSE).toBuilder()
                    .houseStyle(hs).windowGlass(WindowGlass.PANES).seed(3).build(), 1000).spec();
            BuildingPlan p = new PrivateHouseStrategy().plan(spec);
            BuildingPlan blocks = new PrivateHouseStrategy().plan(spec.toBuilder().windowGlass(WindowGlass.AUTO).build());
            assertTrue(count(p, Role.WINDOW_PANE) > count(blocks, Role.WINDOW_PANE), hs + ": окна не стали панелями");
        }
    }

    @Test
    void glassOptionParses() {
        SpecOptions.Result r = SpecOptions.apply(BuildingSpec.defaultsFor(BuildingType.PANEL_BLOCK), "glass=panes");
        assertEquals(java.util.List.of(), r.errors());
        assertEquals(WindowGlass.PANES, r.spec().windowGlass());
    }
}
