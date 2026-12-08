package dev.anti.config;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;

/** Подсказки (Tab) для «хвоста» команды: ключи, значения и id палитр. Не зависит от Minecraft. */
public final class OptionCompletion {

    /** @param replaceFrom с какого символа введённого текста подставлять варианты */
    public record Result(int replaceFrom, List<String> items) {}

    private OptionCompletion() {}

    public static Result suggest(String text, Collection<String> paletteIds) {
        String input = text == null ? "" : text;
        int start = 0;
        for (int i = input.length() - 1; i >= 0; i--) {
            if (Character.isWhitespace(input.charAt(i))) {
                start = i + 1;
                break;
            }
        }
        String token = input.substring(start);
        int eq = token.indexOf('=');
        List<String> items = new ArrayList<>();
        if (eq < 0) {
            for (String key : SpecOptions.SORTED_KEYS) {
                if (key.regionMatches(true, 0, token, 0, token.length())) {
                    items.add(key + "=");
                }
            }
            return new Result(start, items);
        }
        String key = token.substring(0, eq).toLowerCase(Locale.ROOT);
        String prefix = token.substring(eq + 1);
        Collection<String> values = key.equals("palette") ? paletteIds : SpecOptions.choices(key);
        for (String value : values) {
            if (value.regionMatches(true, 0, prefix, 0, prefix.length())) {
                items.add(value);
            }
        }
        return new Result(start + eq + 1, items);
    }
}
