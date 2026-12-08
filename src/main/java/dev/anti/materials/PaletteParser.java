package dev.anti.materials;

import dev.anti.core.Role;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Разбор палитр из JSON (формат: docs/palette_template.json). Ошибки в отдельных записях не ломают
 * остальные: запись пропускается с понятным сообщением, роль берёт запасной блок.
 */
public final class PaletteParser {

    public record Result(List<Palette> palettes, List<String> messages) {}

    private static final Map<String, Role> ROLES = new HashMap<>();

    static {
        for (Role r : Role.values()) {
            if (r != Role.AIR) {
                ROLES.put(r.jsonName(), r);
            }
        }
    }

    private PaletteParser() {}

    public static Result parse(String text, String source) {
        List<String> messages = new ArrayList<>();
        List<Palette> palettes = new ArrayList<>();
        Object root;
        try {
            root = Json.parse(text);
        } catch (Json.JsonException e) {
            messages.add(source + ": " + e.getMessage());
            return new Result(palettes, messages);
        }
        if (!(root instanceof Map<?, ?> top)) {
            messages.add(source + ": в корне файла должен быть объект { ... }.");
            return new Result(palettes, messages);
        }
        Object list = top.get("palettes");
        if (list instanceof List<?> items) {
            int n = 0;
            for (Object item : items) {
                n++;
                readPalette(item, source + ", палитра №" + n, palettes, messages);
            }
        } else if (top.containsKey("id")) {
            readPalette(top, source, palettes, messages); // файл с одной палитрой
        } else {
            messages.add(source + ": не найдено поле «palettes» (список палитр) или «id» (одна палитра).");
        }
        // повторы id внутри файла: побеждает последняя
        Map<String, Palette> unique = new LinkedHashMap<>();
        for (Palette p : palettes) {
            if (unique.put(p.id(), p) != null) {
                messages.add(source + ": палитра «" + p.id() + "» встречается несколько раз, используется последняя.");
            }
        }
        return new Result(new ArrayList<>(unique.values()), messages);
    }

    private static void readPalette(Object item, String where, List<Palette> out, List<String> messages) {
        if (!(item instanceof Map<?, ?> map)) {
            messages.add(where + ": палитра должна быть объектом { ... }.");
            return;
        }
        Object idValue = map.get("id");
        if (!(idValue instanceof String id) || !Palette.PALETTE_ID.matcher(id).matches()) {
            messages.add(where + ": «id» палитры должен состоять из строчных латинских букв, цифр, «_» и «-» (до 40 символов), получено: "
                    + idValue + ".");
            return;
        }
        String label = where + " («" + id + "»)";
        String name = map.get("name") instanceof String s ? s : id;

        Map<Role, String> blocks = new EnumMap<>(Role.class);
        if (map.get("materials") instanceof Map<?, ?> materials) {
            for (Map.Entry<?, ?> e : materials.entrySet()) {
                Role role = role(String.valueOf(e.getKey()), label, messages);
                if (role == null) {
                    continue;
                }
                if (!(e.getValue() instanceof String block) || !Palette.isValidId(block)) {
                    messages.add(label + ": роль «" + e.getKey() + "»: «" + e.getValue()
                            + "» не похоже на идентификатор блока вида namespace:block_id, использован запасной.");
                    continue;
                }
                blocks.put(role, block);
            }
        } else if (map.containsKey("materials")) {
            messages.add(label + ": «materials» должен быть объектом «роль»: «блок».");
        }

        Map<Role, List<Palette.WeightedBlock>> variants = new EnumMap<>(Role.class);
        if (map.get("variants") instanceof Map<?, ?> variantMap) {
            for (Map.Entry<?, ?> e : variantMap.entrySet()) {
                Role role = role(String.valueOf(e.getKey()), label, messages);
                if (role == null) {
                    continue;
                }
                if (!(e.getValue() instanceof List<?> entries)) {
                    messages.add(label + ": variants." + e.getKey() + " должен быть списком {block, weight}.");
                    continue;
                }
                List<Palette.WeightedBlock> weighted = new ArrayList<>();
                for (Object entry : entries) {
                    readVariant(entry, label + ", variants." + e.getKey(), weighted, messages);
                }
                if (!weighted.isEmpty()) {
                    variants.put(role, weighted);
                }
            }
        }
        Set<Role> gradient = EnumSet.noneOf(Role.class);
        if (map.get("gradient") instanceof List<?> names) {
            for (Object o : names) {
                Role role = role(String.valueOf(o), label, messages);
                if (role == null) {
                    continue;
                }
                if (!variants.containsKey(role)) {
                    messages.add(label + ": gradient «" + o + "» работает только для роли со списком variants (блоки снизу вверх), пропущено.");
                    continue;
                }
                gradient.add(role);
            }
        }
        out.add(new Palette(id, name, blocks, variants, gradient));
    }

    private static void readVariant(Object entry, String where, List<Palette.WeightedBlock> out, List<String> messages) {
        if (!(entry instanceof Map<?, ?> v)) {
            messages.add(where + ": элемент списка должен быть объектом {\"block\": ..., \"weight\": ...}.");
            return;
        }
        Object block = v.get("block");
        if (!(block instanceof String b) || !Palette.isValidId(b)) {
            messages.add(where + ": «block» «" + block + "» не похож на идентификатор вида namespace:block_id, вариант пропущен.");
            return;
        }
        int weight = 1;
        if (v.containsKey("weight")) {
            Object w = v.get("weight");
            if (!(w instanceof Double d) || d != Math.rint(d) || d < 1 || d > 1000) {
                messages.add(where + ": «weight» должен быть целым числом от 1 до 1000, получено: " + w + "; вариант пропущен.");
                return;
            }
            weight = d.intValue();
        }
        out.add(new Palette.WeightedBlock(b, weight));
    }

    private static Role role(String name, String where, List<String> messages) {
        Role role = ROLES.get(name);
        if (role == null) {
            messages.add(where + ": неизвестная роль «" + name + "», запись пропущена. Допустимо: "
                    + String.join(", ", new TreeSet<>(ROLES.keySet())) + ".");
        }
        return role;
    }
}
