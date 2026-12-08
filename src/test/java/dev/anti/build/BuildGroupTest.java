package dev.anti.build;

import java.util.Optional;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Отчёт по кварталу: группа строится из значения group=&lt;id&gt;/&lt;parts&gt;, счётчик печатает одну строку
 * на квартал и не теряет сорвавшиеся части.
 */
class BuildGroupTest {

    @Test
    void groupComesFromTheCommandValue() {
        Optional<BuildGroup> group = BuildGroup.parse("7/12");
        assertTrue(group.isPresent());
        assertEquals(7, group.get().id());
        assertEquals(12, group.get().parts());
        assertEquals("7/12", group.get().text());
        // пробелы вокруг дроби клиент не пишет, но разбор не должен на них спотыкаться
        assertEquals("7/12", BuildGroup.parse(" 7 / 12 ").orElseThrow().text());
    }

    @Test
    void brokenValueIsNotAGroup() {
        assertTrue(BuildGroup.parse(null).isEmpty());
        assertTrue(BuildGroup.parse("").isEmpty());
        assertTrue(BuildGroup.parse("7").isEmpty());
        assertTrue(BuildGroup.parse("7/").isEmpty());
        assertTrue(BuildGroup.parse("/12").isEmpty());
        assertTrue(BuildGroup.parse("house/12").isEmpty());
        assertTrue(BuildGroup.parse("0/12").isEmpty(), "нулевой номер квартала — не группа");
        assertTrue(BuildGroup.parse("7/0").isEmpty(), "квартал без частей — не группа");
        assertTrue(BuildGroup.parse("7/5000").isEmpty(), "битое число частей не должно держать счётчик");
    }

    @Test
    void startLineIsPrintedOncePerGroup() {
        BuildGroup.Progress progress = new BuildGroup.Progress(new BuildGroup(7, 3));
        assertTrue(progress.opened(), "первая часть квартала открывает отчёт");
        assertFalse(progress.opened());
        assertFalse(progress.opened());
        assertTrue(new BuildGroup.Progress(new BuildGroup(8, 3)).opened(), "у другой группы свой отчёт");
    }

    @Test
    void progressCountsPartsAcrossTheQuarter() {
        BuildGroup.Progress progress = new BuildGroup.Progress(new BuildGroup(7, 3));
        assertEquals(1, progress.running());
        progress.built(1000);
        assertEquals(2, progress.running());
        assertEquals(1, progress.built());
        assertEquals(1000, progress.blocks(), "итоговая строка считает блоки всех частей");

        progress.markSpoiled();
        assertEquals(1, progress.built(), "отменённая часть в построенные не записывается");
        assertEquals(1, progress.spoiled(), "сорвавшаяся часть не считается построенной");
        assertEquals(1000, progress.blocks(), "у сорвавшейся части блоков нет");
        assertEquals(3, progress.running());
        assertFalse(progress.complete(), "две части из трёх — квартал ещё строится");

        progress.built(500);
        assertTrue(progress.complete(), "всем частям выставлен итог");
        assertEquals(1500, progress.blocks());
    }

    @Test
    void runningPartNeverEscapesTheQuarter() {
        BuildGroup.Progress progress = new BuildGroup.Progress(new BuildGroup(7, 2));
        progress.built(10);
        progress.built(10);
        assertEquals(2, progress.running(), "после последних частей номера выше квартала не бывает");
    }
}
