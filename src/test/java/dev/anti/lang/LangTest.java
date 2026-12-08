package dev.anti.lang;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Язык надписей: русский — как в коде, английский — по словарю, целиком или кусками. */
class LangTest {
    @AfterEach
    void backToRussian() {
        Lang.set(Lang.Language.RU);
    }

    private static Map<String, String> load(String resource) throws Exception {
        Map<String, String> words = new HashMap<>();
        try (var in = LangTest.class.getResourceAsStream(resource)) {
            JsonObject root = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            for (Map.Entry<String, JsonElement> e : root.entrySet()) {
                words.put(e.getKey(), e.getValue().getAsString());
            }
        }
        return words;
    }

    @Test
    void russianStaysAsWritten() {
        Lang.set(Lang.Language.RU);
        assertEquals("Построить", Lang.tr("Построить"));
    }

    @Test
    void englishTranslatesWholeStringsAndGluedMessages() {
        Lang.set(Lang.Language.EN);
        assertEquals("Build", Lang.tr("Построить"));
        // склеенное сообщение: куски переводятся, имя остаётся
        assertEquals("Palette «brick» not found. Available: a, b", Lang.tr("Палитра «brick» не найдена. Доступно: a, b"));
        // неизвестное остаётся как есть
        assertEquals("Совсем новая надпись", Lang.tr("Совсем новая надпись"));
        assertEquals("seed 35AFCE", Lang.tr("seed 35AFCE"));
    }

    @Test
    void aWordInsideAnotherWordIsNotReplaced() {
        Lang.Dictionary d = new Lang.Dictionary(Map.of("дом", "house", "из", "of"));
        assertEquals("house", d.translate("дом"));
        assertEquals("доме и house и издание of", d.translate("доме и дом и издание из"));
        assertEquals("построй house", d.translate("построй дом"));
    }

    @Test
    void longestFragmentWins() {
        Lang.Dictionary d = new Lang.Dictionary(Map.of("Квартал: ", "Quarter: ", "Квартал: часть ", "Quarter: part "));
        assertEquals("Quarter: part 3", d.translate("Квартал: часть 3"));
    }

    @Test
    void gameLanguageCodes() {
        assertEquals(Lang.Language.RU, Lang.ofGameCode("ru_ru"));
        assertEquals(Lang.Language.RU, Lang.ofGameCode("uk_ua"));
        assertEquals(Lang.Language.EN, Lang.ofGameCode("en_us"));
        assertEquals(Lang.Language.EN, Lang.ofGameCode("de_de"));
        assertEquals(Lang.Language.EN, Lang.ofGameCode(null));
    }

    @Test
    void everyDictionaryEntryHasAnEnglishText() throws Exception {
        for (String resource : new String[] {"/assets/anti/lang/text_en.json", "/assets/anti/lang/text_en_more.json"}) {
            Map<String, String> words = load(resource);
            assertFalse(words.isEmpty(), resource);
            for (Map.Entry<String, String> e : words.entrySet()) {
                assertFalse(e.getValue().isBlank(), "пустой перевод у «" + e.getKey() + "»");
                assertFalse(e.getValue().matches(".*[А-Яа-яЁё].*"), "в переводе русские буквы: «" + e.getValue() + "»");
            }
        }
    }

    @Test
    void menuLabelsAreTranslatedInEnglish() {
        Lang.set(Lang.Language.EN);
        Class<?>[] enums = {dev.anti.config.BuildingType.class, dev.anti.config.ComplexKind.class,
                dev.anti.config.InfraOptions.Center.class, dev.anti.config.InfraOptions.LaneLine.class,
                dev.anti.config.InfraOptions.End.class, dev.anti.config.InfraOptions.Fence.class,
                dev.anti.config.CornerStyle.class, dev.anti.config.DecorStyle.class, dev.anti.config.ElementDensity.class,
                dev.anti.config.EndWall.class, dev.anti.config.FacadeMode.class, dev.anti.config.FootprintShape.class,
                dev.anti.config.HouseStyle.class, dev.anti.config.BuildingStyle.class, dev.anti.config.RoofShape.class,
                dev.anti.config.Terrain.class, dev.anti.config.Variability.class, dev.anti.config.WindowGlass.class,
                dev.anti.config.BalconyPattern.class};
        for (Class<?> type : enums) {
            for (Object constant : type.getEnumConstants()) {
                Enum<?> value = (Enum<?>) constant;
                if (dev.anti.menu.MenuLabels.has(value)) {
                    String label = dev.anti.menu.MenuLabels.of(value);
                    assertFalse(label.matches(".*[А-Яа-яЁё].*"), "не переведено: " + value + " → " + label);
                }
            }
        }
        for (var role : dev.anti.core.Role.values()) {
            if (role != dev.anti.core.Role.AIR) {
                String label = dev.anti.menu.RoleLabels.of(role);
                assertFalse(label.matches(".*[А-Яа-яЁё].*"), "не переведено: " + role + " → " + label);
            }
        }
        assertTrue(dev.anti.menu.InfraLabels.lamp(1).chars().noneMatch(c -> c >= 'А' && c <= 'я'));
    }
}
