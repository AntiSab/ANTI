package dev.anti.materials;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class JsonTest {
    @Test
    void parsesObjectsArraysStringsNumbersAndLiterals() {
        Object v = Json.parse("{\"a\": [1, 2.5, -3e2], \"b\": {\"c\": \"x\\ny\\u0041\"}, \"t\": true, \"f\": false, \"n\": null}");
        Map<?, ?> m = (Map<?, ?>) v;
        assertEquals(List.of(1.0, 2.5, -300.0), m.get("a"));
        assertEquals("x\nyA", ((Map<?, ?>) m.get("b")).get("c"));
        assertEquals(Boolean.TRUE, m.get("t"));
        assertEquals(Boolean.FALSE, m.get("f"));
        assertTrue(m.containsKey("n") && m.get("n") == null);
    }

    @Test
    void parsesEmptyContainersAndUnicodeText() {
        assertEquals(Map.of(), Json.parse(" { } "));
        assertEquals(List.of(), Json.parse("[]"));
        assertEquals("Тёмный", Json.parse("\"Тёмный\""));
    }

    private static String errorOf(String text) {
        try {
            Json.parse(text);
        } catch (Json.JsonException e) {
            return e.getMessage();
        }
        return null;
    }

    @Test
    void reportsErrorsWithLineAndColumn() {
        String e = errorOf("{\n  \"a\": 1,\n  \"b\" 2\n}");
        assertNotNull(e);
        assertTrue(e.contains("строка 3"), e);
        assertNotNull(errorOf("{\"a\": }"));
        assertNotNull(errorOf("[1, 2"));
        assertNotNull(errorOf("\"abc"));
        assertNotNull(errorOf("{} лишнее"));
        assertNotNull(errorOf("{\"a\": tru}"));
        assertNotNull(errorOf(""));
    }
}
