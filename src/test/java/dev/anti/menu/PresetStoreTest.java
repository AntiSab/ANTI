package dev.anti.menu;

import dev.anti.config.BuildingType;
import dev.anti.config.RoofShape;
import dev.anti.menu.PresetStore.Preset;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Библиотека сохранений: файлы в папке, имя внутри файла, параметры меню возвращаются как были. */
class PresetStoreTest {
    @TempDir
    Path dir;

    @Test
    void savedParametersComeBackWithTheSameSeed() throws Exception {
        MenuModel model = MenuModel.defaults();
        model.setType(BuildingType.PANEL_BLOCK);
        model.width = 24;
        model.floors = 7;
        model.setSeedText("35AFCE");
        PresetStore store = new PresetStore(dir.resolve("presets"));
        store.save("Мой дом на холме", MenuSnapshot.capture(model));

        List<Preset> found = store.list();
        assertEquals(1, found.size());
        assertEquals("Мой дом на холме", found.get(0).name());

        MenuModel other = MenuModel.defaults();
        MenuSnapshot.restore(other, found.get(0).values());
        assertEquals(BuildingType.PANEL_BLOCK, other.type);
        assertEquals(24, other.width);
        assertEquals(7, other.floors);
        assertEquals("35AFCE", other.seedText());
    }

    @Test
    void theSameNameReplacesTheSaveAndTheListIsAlphabetical() throws Exception {
        PresetStore store = new PresetStore(dir);
        Properties a = new Properties();
        a.setProperty("width", "10");
        Properties b = new Properties();
        b.setProperty("width", "20");
        store.save("Школа", a);
        store.save("Баня", a);
        store.save("школа", b);
        List<Preset> found = store.list();
        assertEquals(2, found.size());
        assertEquals("Баня", found.get(0).name());
        assertEquals("20", found.get(1).values().getProperty("width"));
        assertTrue(store.exists("ШКОЛА"));
    }

    @Test
    void renameKeepsTheContentAndRefusesToOverwriteAnotherSave() throws Exception {
        PresetStore store = new PresetStore(dir);
        Properties p = new Properties();
        p.setProperty("floors", "5");
        Preset first = store.save("Один", p);
        Preset second = store.save("Два", p);
        Preset renamed = store.rename(first, "Три");
        assertEquals("Три", renamed.name());
        assertEquals("5", renamed.values().getProperty("floors"));
        assertFalse(store.exists("Один"));
        assertThrows(IllegalStateException.class, () -> store.rename(renamed, "Два"));
        assertTrue(store.exists("Два"));
        assertEquals(2, store.list().size());
        assertTrue(store.delete(second));
        assertEquals(1, store.list().size());
    }

    @Test
    void namesBecomeSafeFileNames() {
        assertEquals("a_b", PresetStore.slug("a/b"));
        assertEquals("con_", PresetStore.slug("CON"));
        assertEquals("preset", PresetStore.slug("///"));
        assertEquals("мой_дом", PresetStore.slug("  Мой   дом "));
        assertEquals(PresetStore.MAX_NAME, PresetStore.cleanName("x".repeat(100)).length());
        assertThrows(IllegalArgumentException.class, () -> new PresetStore(Path.of("x")).save("   ", new Properties()));
    }

    @Test
    void aBrokenFileIsSkipped() throws Exception {
        PresetStore store = new PresetStore(dir);
        store.save("Годный", new Properties());
        Files.writeString(dir.resolve("broken.properties"), "\\uZZZZ=1");
        Files.writeString(dir.resolve("notes.txt"), "не набор");
        assertEquals(1, store.list().stream().filter(p -> p.name().equals("Годный")).count());
    }

    @Test
    void unknownValuesLeaveTheModelAsItWas() {
        MenuModel model = MenuModel.defaults();
        RoofShape roof = model.roof;
        Properties junk = new Properties();
        junk.setProperty("roof", "NO_SUCH_ROOF");
        junk.setProperty("width", "много");
        int width = model.width;
        MenuSnapshot.restore(model, junk);
        assertEquals(roof, model.roof);
        assertEquals(width, model.width);
    }
}
