package dev.anti.materials;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Минимальный разбор JSON без внешних зависимостей (чтобы работало в тестах без Minecraft).
 * Значения: Map&lt;String,Object&gt;, List&lt;Object&gt;, String, Double, Boolean, null.
 */
public final class Json {

    public static final class JsonException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        public JsonException(String message) {
            super(message);
        }
    }

    /** Строка в кавычках с экранированием по правилам JSON. */
    public static String quote(String text) {
        StringBuilder sb = new StringBuilder("\"");
        for (int k = 0; k < text.length(); k++) {
            char c = text.charAt(k);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        return sb.append('"').toString();
    }

    private final String s;
    private int i;

    private Json(String s) {
        this.s = s;
    }

    public static Object parse(String text) {
        Json p = new Json(text == null ? "" : text);
        p.skipWs();
        Object value = p.value();
        p.skipWs();
        if (p.i < p.s.length()) {
            throw p.error("лишние символы после значения");
        }
        return value;
    }

    private JsonException error(String message) {
        int line = 1;
        int col = 1;
        for (int k = 0; k < Math.min(i, s.length()); k++) {
            if (s.charAt(k) == '\n') {
                line++;
                col = 1;
            } else {
                col++;
            }
        }
        return new JsonException("ошибка JSON, строка " + line + ", столбец " + col + ": " + message);
    }

    private void skipWs() {
        while (i < s.length() && Character.isWhitespace(s.charAt(i))) {
            i++;
        }
    }

    private Object value() {
        if (i >= s.length()) {
            throw error("неожиданный конец файла");
        }
        char c = s.charAt(i);
        switch (c) {
            case '{':
                return object();
            case '[':
                return array();
            case '"':
                return string();
            case 't':
                return literal("true", Boolean.TRUE);
            case 'f':
                return literal("false", Boolean.FALSE);
            case 'n':
                return literal("null", null);
            default:
                if (c == '-' || (c >= '0' && c <= '9')) {
                    return number();
                }
                throw error("неожиданный символ «" + c + "»");
        }
    }

    private Object literal(String word, Object result) {
        if (!s.startsWith(word, i)) {
            throw error("ожидалось «" + word + "»");
        }
        i += word.length();
        return result;
    }

    private Map<String, Object> object() {
        Map<String, Object> map = new LinkedHashMap<>();
        i++; // {
        skipWs();
        if (i < s.length() && s.charAt(i) == '}') {
            i++;
            return map;
        }
        while (true) {
            skipWs();
            if (i >= s.length() || s.charAt(i) != '"') {
                throw error("ожидалось имя поля в кавычках");
            }
            String key = string();
            skipWs();
            if (i >= s.length() || s.charAt(i) != ':') {
                throw error("ожидалось «:» после имени поля");
            }
            i++;
            skipWs();
            map.put(key, value());
            skipWs();
            if (i >= s.length()) {
                throw error("неожиданный конец файла внутри объекта");
            }
            char c = s.charAt(i++);
            if (c == '}') {
                return map;
            }
            if (c != ',') {
                i--;
                throw error("ожидалось «,» или «}»");
            }
        }
    }

    private List<Object> array() {
        List<Object> list = new ArrayList<>();
        i++; // [
        skipWs();
        if (i < s.length() && s.charAt(i) == ']') {
            i++;
            return list;
        }
        while (true) {
            skipWs();
            list.add(value());
            skipWs();
            if (i >= s.length()) {
                throw error("неожиданный конец файла внутри массива");
            }
            char c = s.charAt(i++);
            if (c == ']') {
                return list;
            }
            if (c != ',') {
                i--;
                throw error("ожидалось «,» или «]»");
            }
        }
    }

    private String string() {
        StringBuilder sb = new StringBuilder();
        i++; // открывающая кавычка
        while (true) {
            if (i >= s.length()) {
                throw error("незакрытая строка");
            }
            char c = s.charAt(i++);
            if (c == '"') {
                return sb.toString();
            }
            if (c == '\n') {
                i--;
                throw error("перенос строки внутри строки");
            }
            if (c != '\\') {
                sb.append(c);
                continue;
            }
            if (i >= s.length()) {
                throw error("обрыв экранирования");
            }
            char e = s.charAt(i++);
            switch (e) {
                case '"' -> sb.append('"');
                case '\\' -> sb.append('\\');
                case '/' -> sb.append('/');
                case 'b' -> sb.append('\b');
                case 'f' -> sb.append('\f');
                case 'n' -> sb.append('\n');
                case 'r' -> sb.append('\r');
                case 't' -> sb.append('\t');
                case 'u' -> {
                    if (i + 4 > s.length()) {
                        throw error("неполная последовательность \\u");
                    }
                    try {
                        sb.append((char) Integer.parseInt(s.substring(i, i + 4), 16));
                    } catch (NumberFormatException ex) {
                        throw error("неверная последовательность \\u");
                    }
                    i += 4;
                }
                default -> {
                    i--;
                    throw error("неизвестное экранирование \\" + e);
                }
            }
        }
    }

    private Double number() {
        int start = i;
        if (s.charAt(i) == '-') {
            i++;
        }
        while (i < s.length() && (Character.isDigit(s.charAt(i)) || ".eE+-".indexOf(s.charAt(i)) >= 0)) {
            i++;
        }
        try {
            return Double.parseDouble(s.substring(start, i));
        } catch (NumberFormatException e) {
            i = start;
            throw error("неверное число");
        }
    }
}
