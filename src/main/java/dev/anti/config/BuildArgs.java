package dev.anti.config;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Разбор «хвоста» команды после этажей. Допустимы:
 *   35AFCE palette=brick balconies=checker     seed первым словом (как раньше)
 *   - palette=brick                            «-» или random — случайный seed
 *   palette=brick seed=35AFCE                  seed как опция, в любом месте
 *   palette=brick balconies=checker            seed не указан — случайный
 *   palette=brick at=10,64,-5,n                место и поворот (голограмма), см. Placement
 *   ... replace=7                              перестроить дом 7 из реестра (редактор F8): старый убирается
 *   ... group=7/12                             часть квартала (клиент квартала): отчёт по группе, а не по частям
 * Всё остальное — ключ=значение (см. SpecOptions).
 */
public record BuildArgs(String seedText, String options, String at, String replace, String group, List<String> errors) {

    // String.split("\s+") компилирует регулярку на каждый вызов — одной статической достаточно
    private static final Pattern WS = Pattern.compile("\\s+");

    public static BuildArgs parse(String text) {
        List<String> errors = new ArrayList<>();
        List<String> options = new ArrayList<>();
        String seed = null;
        String at = null;
        String replace = null;
        String group = null;
        if (text != null && !text.isBlank()) {
            String[] tokens = WS.split(text.trim());
            for (int i = 0; i < tokens.length; i++) {
                String token = tokens[i];
                int eq = token.indexOf('=');
                if (eq < 0) {
                    if (i == 0) {
                        seed = token;
                    } else {
                        errors.add("«" + token + "» непонятно: опции пишутся как ключ=значение, а seed — первым словом "
                                + "или как seed=35AFCE.");
                    }
                } else {
                    String key = token.substring(0, eq).toLowerCase(Locale.ROOT);
                    switch (key) {
                        case "seed" -> {
                            String value = token.substring(eq + 1);
                            if (value.isEmpty()) {
                                errors.add("После seed= нужно значение (1–6 hex-цифр или «-»).");
                            } else if (seed != null) {
                                errors.add("Seed указан дважды: «" + seed + "» и «" + value + "».");
                            } else {
                                seed = value;
                            }
                        }
                        case "at" -> at = token.substring(eq + 1);
                        case "replace" -> replace = token.substring(eq + 1);
                        case "group" -> group = token.substring(eq + 1);
                        default -> options.add(token);
                    }
                }
            }
        }
        return new BuildArgs(seed, String.join(" ", options), at, replace, group, List.copyOf(errors));
    }

    public boolean randomSeed() {
        return seedText == null || seedText.equals("-") || seedText.equalsIgnoreCase("random");
    }
}
