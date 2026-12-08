package dev.anti.materials;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Версионирование поставляемого файла палитр: мод обновляет только свой собственный файл. */
public final class DefaultPalettes {
    public static final String MARKER = "anti-default";

    // Версия всегда стоит в шапке файла сразу за маркером, поэтому полный Json.parse на полмегабайта
    // (его гоняли по нескольку раз за один reload) здесь расточителен: хватает одного регулярного
    // выражения по первым строкам.
    private static final Pattern VERSION = Pattern.compile(
            "\"generated_by\"\\s*:\\s*\"" + MARKER + "\"\\s*,\\s*\"version\"\\s*:\\s*(-?\\d+)");

    private DefaultPalettes() {}

    /** Версия файла, если это поставляемый файл ANTI (есть маркер generated_by), иначе -1. */
    public static int version(String text) {
        Matcher m = VERSION.matcher(head(text));
        if (m.find()) {
            try {
                return Integer.parseInt(m.group(1));
            } catch (NumberFormatException e) {
                return -1; // версия за пределами int — файл не наш
            }
        }
        return -1;
    }

    /** Обновлять нужно только файл с маркером ANTI и меньшей версией: пользовательские правки в чужих файлах не трогаются. */
    public static boolean shouldRefresh(String existing, String shipped) {
        int old = version(existing);
        int now = version(shipped);
        return old >= 0 && now > old;
    }

    /** Начало файла: не больше первых 30 строк, целые строки целиком (маркер и версия всегда в шапке). */
    private static String head(String text) {
        int end = 0;
        for (int line = 0; line < 30 && end < text.length(); line++) {
            int nl = text.indexOf('\n', end);
            end = nl < 0 ? text.length() : nl + 1;
        }
        return text.substring(0, end);
    }
}
