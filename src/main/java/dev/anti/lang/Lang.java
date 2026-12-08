package dev.anti.lang;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Язык надписей мода: русский (исходный, он же в коде) или английский. Тексты в коде написаны по-русски, а перевод
 * делается на границе вывода: {@link #tr} и {@link #lit}. Словарь — {@code assets/anti/lang/text_en.json} и {@code text_en_more.json}, ключ — русская
 * строка ровно как в коде. Если строки в словаре нет целиком, она переводится кусками: склеенное сообщение
 * («Палитра «» + имя + «» не найдена») собирается из переведённых частей, а имена и числа остаются как есть.
 * Слово внутри другого слова не заменяется. Чего в словаре нет, остаётся по-русски.
 * <p>
 * Клиент выбирает язык по языку игры ({@link #setGameLanguage}); сервер без клиента — по {@code -Danti.lang=ru|en}
 * (по умолчанию русский).
 */
public final class Lang {
    public enum Language { RU, EN }

    private static final String[] RESOURCES = {"/assets/anti/lang/text_en.json", "/assets/anti/lang/text_en_more.json"};
    private static final int CACHE_LIMIT = 4096;

    private static volatile Language current = fromProperty();
    private static volatile Dictionary dictionary;
    private static final Map<String, String> CACHE = new ConcurrentHashMap<>();

    private Lang() {}

    public static Language current() {
        return current;
    }

    public static void set(Language language) {
        if (language != current) {
            current = language;
            CACHE.clear();
        }
    }

    /** Язык по коду языка игры: русский, украинский и белорусский — русские надписи, остальные — английские. */
    public static void setGameLanguage(String code) {
        set(ofGameCode(code));
    }

    public static Language ofGameCode(String code) {
        String c = code == null ? "" : code.toLowerCase(java.util.Locale.ROOT);
        return c.startsWith("ru") || c.startsWith("uk") || c.startsWith("be") ? Language.RU : Language.EN;
    }

    private static Language fromProperty() {
        return "en".equalsIgnoreCase(System.getProperty("anti.lang", "ru")) ? Language.EN : Language.RU;
    }

    /** Русский текст кода на текущем языке. */
    public static String tr(String ru) {
        if (ru == null || current == Language.RU || ru.isEmpty()) {
            return ru;
        }
        String cached = CACHE.get(ru);
        if (cached != null) {
            return cached;
        }
        String en = dictionary().translate(ru);
        if (CACHE.size() >= CACHE_LIMIT) {
            CACHE.clear();
        }
        CACHE.put(ru, en);
        return en;
    }

    /** Надпись для интерфейса и чата. */
    public static MutableComponent lit(String ru) {
        return Component.literal(tr(ru));
    }

    private static Dictionary dictionary() {
        Dictionary d = dictionary;
        if (d == null) {
            synchronized (Lang.class) {
                d = dictionary;
                if (d == null) {
                    d = load();
                    dictionary = d;
                }
            }
        }
        return d;
    }

    private static Dictionary load() {
        Map<String, String> words = new HashMap<>();
        for (String resource : RESOURCES) {
            try (InputStream in = Lang.class.getResourceAsStream(resource)) {
                if (in != null) {
                    JsonObject root = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
                    for (Map.Entry<String, JsonElement> e : root.entrySet()) {
                        words.put(e.getKey(), e.getValue().getAsString());
                    }
                }
            } catch (IOException | RuntimeException e) {
                System.err.println("[ANTI] Не удалось прочитать словарь " + resource + ": " + e.getMessage());
            }
        }
        return new Dictionary(words);
    }

    /** Словарь «русский кусок → английский» и перевод строки по кускам. */
    public static final class Dictionary {
        private final Map<String, String> words;
        /** Ключи по первой букве, длинные первыми: на каждой позиции строки пробуются от самого длинного. */
        private final Map<Character, List<String>> byFirst = new HashMap<>();

        public Dictionary(Map<String, String> words) {
            this.words = Map.copyOf(words);
            for (String key : words.keySet()) {
                if (!key.isEmpty()) {
                    byFirst.computeIfAbsent(key.charAt(0), k -> new ArrayList<>()).add(key);
                }
            }
            byFirst.values().forEach(list -> list.sort(Comparator.comparingInt(String::length).reversed()));
        }

        public String translate(String ru) {
            String whole = words.get(ru);
            if (whole != null) {
                return whole;
            }
            if (!hasCyrillic(ru)) {
                return ru;
            }
            StringBuilder out = new StringBuilder(ru.length() + 16);
            int i = 0;
            while (i < ru.length()) {
                String hit = match(ru, i);
                if (hit == null) {
                    out.append(ru.charAt(i++));
                } else {
                    out.append(words.get(hit));
                    i += hit.length();
                }
            }
            return out.toString();
        }

        private String match(String s, int at) {
            List<String> candidates = byFirst.get(s.charAt(at));
            if (candidates == null) {
                return null;
            }
            for (String key : candidates) {
                if (!s.startsWith(key, at)) {
                    continue;
                }
                // слово внутри другого слова не заменяем
                if (letter(key.charAt(0)) && at > 0 && letter(s.charAt(at - 1))) {
                    continue;
                }
                int end = at + key.length();
                if (letter(key.charAt(key.length() - 1)) && end < s.length() && letter(s.charAt(end))) {
                    continue;
                }
                return key;
            }
            return null;
        }

        private static boolean letter(char c) {
            return Character.isLetter(c);
        }

        private static boolean hasCyrillic(String s) {
            for (int i = 0; i < s.length(); i++) {
                char c = s.charAt(i);
                if (c >= 'А' && c <= 'я' || c == 'ё' || c == 'Ё') {
                    return true;
                }
            }
            return false;
        }
    }
}
