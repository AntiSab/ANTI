package dev.anti.menu;

import dev.anti.config.BalconyPattern;
import dev.anti.config.BuildArgs;
import dev.anti.config.BuildingSpec;
import dev.anti.config.BuildingType;
import dev.anti.config.DecorStyle;
import dev.anti.config.ElementDensity;
import dev.anti.config.FacadeMode;
import dev.anti.config.RoofShape;
import dev.anti.config.SpecOptions;
import dev.anti.config.SpecValidator;
import dev.anti.config.Variability;
import dev.anti.core.SeedCode;
import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class MenuModelTest {
    private static final int HEIGHT = 1000;

    /** Повторяет разбор команды на сервере (AntiCommands.run) без Minecraft. */
    private static BuildingSpec serverSide(String command) {
        assertTrue(command.startsWith("anti build house "), command);
        String[] t = command.split(" ", 7);
        int w = Integer.parseInt(t[3]);
        int d = Integer.parseInt(t[4]);
        int f = Integer.parseInt(t[5]);
        BuildArgs args = BuildArgs.parse(t.length > 6 ? t[6] : "");
        assertTrue(args.errors().isEmpty(), args.errors().toString());
        assertFalse(args.randomSeed(), "в команде меню seed указан всегда");
        int seed = SeedCode.parse(args.seedText()).orElseThrow();
        BuildingSpec withSize = BuildingSpec.defaultsFor(BuildingType.PRIVATE_HOUSE).toBuilder()
                .width(w).depth(d).floors(f).seed(seed).paletteId("default").build();
        SpecOptions.Result options = SpecOptions.apply(withSize, args.options());
        assertTrue(options.ok(), options.errors().toString());
        return SpecValidator.validate(options.spec(), HEIGHT).spec();
    }

    private static <E extends Enum<E>> E pick(Random r, Class<E> type) {
        E[] all = type.getEnumConstants();
        return all[r.nextInt(all.length)];
    }

    @Test
    void defaultsGiveABuildableHouseWithSummary() {
        MenuModel m = MenuModel.defaults();
        MenuModel.Evaluation e = m.evaluate(HEIGHT);
        assertTrue(e.buildable());
        assertTrue(e.lines().get(0).contains("12×10"), e.lines().toString());
        assertTrue(e.lines().get(1).contains("×"), e.lines().toString());
        assertTrue(e.lines().get(2).contains("seed " + m.seedText()));
        assertTrue(e.plan().solidCount() > 500);
    }

    @Test
    void selectingUrbanTypesUpdatesPreviewAndCommandType() {
        MenuModel m = MenuModel.defaults();
        m.setSeedText("35AFCE");

        m.setType(BuildingType.PANEL_BLOCK);
        assertEquals(BuildingType.PANEL_BLOCK, m.type);
        assertTrue(m.evaluate(HEIGHT).buildable());
        assertTrue(m.commandText(true).startsWith("anti build panel 48 12 5 "), m.commandText(true));

        m.setType(BuildingType.MODERN_TOWER);
        assertEquals(BuildingType.MODERN_TOWER, m.type);
        assertTrue(m.evaluate(HEIGHT).buildable());
        assertTrue(m.commandText(true).startsWith("anti build tower 24 24 16 "), m.commandText(true));
        assertTrue(m.commandText(true).endsWith("seed=35AFCE"), m.commandText(true));

        m.setType(BuildingType.PRIVATE_HOUSE);
        assertTrue(m.commandText(true).startsWith("anti build house 12 10 2 "), m.commandText(true));
    }

    @Test
    void commandForDefaultsIsShortAndOnlyAddsTheSeed() {
        MenuModel m = MenuModel.defaults();
        assertTrue(m.setSeedText("35AFCE"));
        assertEquals("anti build house 12 10 2 seed=35AFCE", m.commandText(true));
        assertEquals("anti check house 12 10 2 seed=35AFCE", m.commandText(false));
    }

    @Test
    void commandRoundTripGivesExactlyThePreviewedHouseForManyRandomMenus() {
        Random r = new Random(12345);
        String[] palettes = {"default", "brick_classic", "modern_white", "dark_modern"};
        SpecValidator.Ranges range = SpecValidator.rangesFor(BuildingType.PRIVATE_HOUSE);
        for (int i = 0; i < 300; i++) {
            MenuModel m = MenuModel.defaults();
            m.width = range.minWidth() + r.nextInt(range.maxWidth() - range.minWidth() + 1);
            m.depth = range.minDepth() + r.nextInt(range.maxDepth() - range.minDepth() + 1);
            m.floors = range.minFloors() + r.nextInt(range.maxFloors() - range.minFloors() + 1);
            m.floorHeight = range.minFloorHeight() + r.nextInt(range.maxFloorHeight() - range.minFloorHeight() + 1);
            m.wallThickness = 1 + r.nextInt(3);
            m.roof = r.nextBoolean() ? RoofShape.GABLE : RoofShape.FLAT;
            m.roofOverhang = r.nextInt(range.maxOverhang() + 1);
            m.facade = r.nextBoolean() ? FacadeMode.PLAIN : FacadeMode.BELTS;
            m.decor = pick(r, DecorStyle.class);
            m.balconies = pick(r, BalconyPattern.class);
            m.balconyChance = r.nextInt(101);
            m.balconyDepth = 2 + r.nextInt(2);
            m.ac = pick(r, ElementDensity.class);
            m.variability = pick(r, Variability.class);
            m.paletteId = palettes[r.nextInt(palettes.length)];
            m.rerollSeed();
            String command = m.commandText(true);
            assertTrue(command.length() <= 256, "команда длиннее предела чата: " + command.length());
            assertEquals(m.evaluate(HEIGHT).validation().spec(), serverSide(command), command);
        }
    }

    @Test
    void worstCaseCommandStillFitsTheChatLimit() {
        MenuModel m = MenuModel.defaults();
        m.width = 40; m.depth = 40; m.floors = 3; m.floorHeight = 6; m.wallThickness = 3;
        m.roof = RoofShape.FLAT; m.roofOverhang = 2; m.facade = FacadeMode.BELTS; m.decor = DecorStyle.FRAMES;
        m.balconies = BalconyPattern.CHECKER; m.balconyChance = 100; m.balconyDepth = 3; m.ac = ElementDensity.HIGH;
        m.variability = Variability.STRICT; m.paletteId = "very_long_palette_name_for_the_test_0123456789";
        assertTrue(m.commandText(true).length() <= 256, "" + m.commandText(true).length());
    }

    @Test
    void seedFieldAcceptsOnlyValidHexAndKeepsThePreviousSeedOtherwise() {
        MenuModel m = MenuModel.defaults();
        assertTrue(m.setSeedText("a1b2c3"));
        assertEquals("A1B2C3", m.seedText());
        assertFalse(m.setSeedText("XYZ"));
        assertFalse(m.setSeedText("1234567"));
        assertEquals("A1B2C3", m.seedText());
        for (int i = 0; i < 50; i++) {
            m.rerollSeed();
            assertTrue(m.seed() >= 0 && m.seed() <= SeedCode.MASK);
        }
    }

    @Test
    void invalidValuesAreCorrectedWithExplanationAndStillBuildable() {
        MenuModel m = MenuModel.defaults();
        m.width = 3;
        m.floors = 2;
        m.depth = 7; // для лестницы глубина будет увеличена
        MenuModel.Evaluation e = m.evaluate(HEIGHT);
        assertTrue(e.buildable());
        assertTrue(e.lines().stream().anyMatch(l -> l.startsWith("Исправлено")), e.lines().toString());
    }

    @Test
    void notEnoughWorldHeightIsReportedAndNothingIsPlanned() {
        MenuModel m = MenuModel.defaults();
        MenuModel.Evaluation e = m.evaluate(3);
        assertFalse(e.buildable());
        assertNull(e.plan());
        assertTrue(e.lines().stream().anyMatch(l -> l.startsWith("Ошибка")), e.lines().toString());
    }

    @Test
    void previewPlanIsTheSamePlanTheServerWouldBuild() {
        MenuModel m = MenuModel.defaults();
        m.balconies = BalconyPattern.ALL;
        m.balconyChance = 50;
        m.floors = 3;
        m.depth = 14;
        MenuModel.Evaluation e = m.evaluate(HEIGHT);
        BuildingSpec built = serverSide(m.commandText(true));
        assertEquals(e.plan(), new dev.anti.architecture.PrivateHouseStrategy().plan(built));
    }

    @Test
    void townhouseGetsOnePalettePerEntranceAndCommandCarriesTheList() {
        MenuModel m = MenuModel.defaults();
        m.setType(BuildingType.PANEL_BLOCK);
        m.buildingStyle = dev.anti.config.BuildingStyle.TOWNHOUSES;
        m.width = 40;
        m.paletteId = "brick_classic";
        java.util.List<String> all = java.util.List.of("default", "brick_classic", "modern_white", "dark_modern", "sand", "teal");
        MenuModel.Evaluation e = m.evaluate(1000, all);
        assertTrue(e.buildable(), e.lines().toString());
        int sections = e.plan().sectionCount();
        assertTrue(sections >= 4, "на ширине 40 должно быть 4–5 подъездов: " + sections);
        assertEquals(sections, m.sectionPalettes().size());
        assertEquals("brick_classic", m.sectionPalettes().get(0));
        assertEquals(sections, m.sectionPalettes().stream().distinct().count());
        assertTrue(m.commandText(true).contains("palette=" + String.join(",", m.sectionPalettes())));
        assertTrue(e.lines().stream().anyMatch(l -> l.startsWith("Подъездов: " + sections)));

        // с выключенным флажком — одна палитра на всё здание
        m.mixSections = false;
        m.evaluate(1000, all);
        assertTrue(m.sectionPalettes().isEmpty());
        assertTrue(m.commandText(true).contains("palette=brick_classic"));
        assertFalse(m.commandText(true).contains(","));

        // другие стили не делятся на секции с разными палитрами
        m.mixSections = true;
        m.buildingStyle = dev.anti.config.BuildingStyle.KHRUSHCHEV;
        m.evaluate(1000, all);
        assertTrue(m.sectionPalettes().isEmpty());
    }

    @Test
    void paletteOptionAcceptsAListAndRejectsBadIds() {
        BuildingSpec ok = SpecOptions.apply(BuildingSpec.defaultsFor(BuildingType.PANEL_BLOCK), "palette=a,b_2,c-3").spec();
        assertEquals("a,b_2,c-3", ok.paletteId());
        assertFalse(SpecOptions.apply(BuildingSpec.defaultsFor(BuildingType.PANEL_BLOCK), "palette=a,B").errors().isEmpty());
        assertFalse(SpecOptions.apply(BuildingSpec.defaultsFor(BuildingType.PANEL_BLOCK), "palette=,").errors().isEmpty());
    }
    @Test
    void copyBuildsTheSameHouseAndChangesDoNotLeakBack() {
        MenuModel m = MenuModel.defaults();
        m.setType(dev.anti.config.BuildingType.PANEL_BLOCK);
        MenuModel c = m.copy();
        assertEquals(m.commandText(true), c.commandText(true), "копия строит тот же дом");
        c.roof = dev.anti.config.RoofShape.GABLE;
        c.floors = m.floors + 2;
        assertNotEquals(m.commandText(true), c.commandText(true));
        assertNotEquals(c.floors, m.floors, "правка копии не меняет меню");
    }
}
