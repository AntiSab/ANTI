package dev.anti.materials;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class DefaultPalettesTest {
    private static String file(int version) {
        return "{\"generated_by\": \"anti-default\", \"version\": " + version + ", \"palettes\": []}";
    }

    @Test
    void readsVersionOnlyFromShippedFiles() {
        assertEquals(3, DefaultPalettes.version(file(3)));
        assertEquals(-1, DefaultPalettes.version("{\"palettes\": []}"));
        assertEquals(-1, DefaultPalettes.version("не json"));
        assertEquals(-1, DefaultPalettes.version("{\"generated_by\": \"someone\", \"version\": 9}"));
    }

    @Test
    void refreshesOnlyOlderShippedFilesNeverUserFiles() {
        assertTrue(DefaultPalettes.shouldRefresh(file(1), file(2)));
        assertFalse(DefaultPalettes.shouldRefresh(file(2), file(2)));
        assertFalse(DefaultPalettes.shouldRefresh(file(3), file(2)));
        assertFalse(DefaultPalettes.shouldRefresh("{\"palettes\": []}", file(2)), "файл от версии 4а без маркера не трогаем");
        assertFalse(DefaultPalettes.shouldRefresh("мусор", file(2)));
    }

    @Test
    void shippedFileCarriesTheMarkerAndAVersion() throws IOException {
        String shipped = Files.readString(Path.of("src/main/resources/anti_palettes_default.json"));
        assertTrue(DefaultPalettes.version(shipped) >= 3, "после замены прутьев версия должна быть повышена");
    }
}
