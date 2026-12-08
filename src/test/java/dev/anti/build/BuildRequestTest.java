package dev.anti.build;

import dev.anti.config.BuildingType;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Команда постройки как данные: реестр хранит её, редактор F8 меняет в ней размеры. */
class BuildRequestTest {
    @Test
    void parsesAndDropsPlacementAndReplace() {
        BuildRequest r = BuildRequest.parse("anti build panel 48 12 5 seed=86B5DD palette=dark_modern at=1,64,2,n replace=7").orElseThrow();
        assertEquals(BuildingType.PANEL_BLOCK, r.type());
        assertEquals(48, r.width());
        assertEquals(12, r.depth());
        assertEquals(5, r.floors());
        assertEquals("seed=86B5DD palette=dark_modern", r.rest());
        assertEquals("anti build panel 48 12 5 seed=86B5DD palette=dark_modern", r.text());
    }

    @Test
    void rejectsUnknownTypesAndBadNumbers() {
        assertTrue(BuildRequest.parse("anti build castle 10 10 2").isEmpty());
        assertTrue(BuildRequest.parse("anti build house ten 10 2").isEmpty());
        assertTrue(BuildRequest.parse("anti build house 10").isEmpty());
    }

    @Test
    void optionsAreReplacedOrAppended() {
        BuildRequest r = BuildRequest.parse("anti build house 16 14 3 seed=35AFCE palette=brick_classic").orElseThrow();
        assertEquals("seed=35AFCE palette=sand", r.withOption("palette", "sand").rest());
        assertEquals("seed=35AFCE palette=brick_classic roof=flat", r.withOption("roof", "flat").rest());
        assertTrue(r.hasOption("palette"));
        assertFalse(r.hasOption("roof"));
        assertEquals("anti build house 20 14 4 seed=35AFCE palette=brick_classic", r.withSize(20, 14, 4).text());
    }

    @Test
    void sameCommandGivesTheSameHouseAndWiderCommandAWiderOne() {
        // у частного дома не больше 3 этажей: берём 2, чтобы было куда расти
        BuildRequest r = BuildRequest.parse("anti build house 16 14 2 seed=35AFCE palette=brick_classic").orElseThrow();
        var a = r.plan(300).orElseThrow();
        var b = r.plan(300).orElseThrow();
        assertNotNull(a.plan());
        assertEquals(a.plan().ops(), b.plan().ops(), "seed в команде — дом тот же");
        var wider = r.withSize(22, 14, 2).plan(300).orElseThrow();
        assertNotNull(wider.plan());
        assertTrue(wider.plan().sizeX() > a.plan().sizeX());
        var taller = r.withSize(16, 14, 3).plan(300).orElseThrow();
        assertTrue(taller.plan().sizeY() > a.plan().sizeY());
    }

    @Test
    void withoutSeedThereIsNoSpec() {
        assertTrue(BuildRequest.parse("anti build house 16 14 3").orElseThrow().spec().isEmpty());
    }
}
