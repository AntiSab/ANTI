package dev.anti.materials;

import dev.anti.core.Role;

import java.util.List;
import java.util.Map;

/** Запись палитры в JSON в формате, который читает {@link PaletteParser} (docs/palette_template.json). */
public final class PaletteJson {
    private PaletteJson() {}

    public static String toJson(Palette palette) {
        StringBuilder sb = new StringBuilder();
        sb.append("{\n  \"schema\": 1,\n  \"palettes\": [\n    {\n");
        sb.append("      \"id\": ").append(Json.quote(palette.id())).append(",\n");
        sb.append("      \"name\": ").append(Json.quote(palette.name())).append(",\n");
        sb.append("      \"materials\": {");
        boolean first = true;
        for (Role role : Role.values()) {
            String block = palette.blocks().get(role);
            if (block == null || role == Role.AIR) {
                continue;
            }
            sb.append(first ? "\n" : ",\n").append("        ").append(Json.quote(role.jsonName()))
                    .append(": ").append(Json.quote(block));
            first = false;
        }
        sb.append(first ? "}" : "\n      }");
        if (!palette.variants().isEmpty()) {
            sb.append(",\n      \"variants\": {");
            boolean firstRole = true;
            for (Role role : Role.values()) {
                List<Palette.WeightedBlock> list = palette.variants().get(role);
                if (list == null || list.isEmpty()) {
                    continue;
                }
                sb.append(firstRole ? "\n" : ",\n").append("        ").append(Json.quote(role.jsonName())).append(": [");
                for (int i = 0; i < list.size(); i++) {
                    sb.append(i == 0 ? "" : ", ").append("{\"block\": ").append(Json.quote(list.get(i).block()))
                            .append(", \"weight\": ").append(list.get(i).weight()).append('}');
                }
                sb.append(']');
                firstRole = false;
            }
            sb.append("\n      }");
            if (!palette.gradient().isEmpty()) {
                sb.append(",\n      \"gradient\": [");
                boolean firstG = true;
                for (Role role : Role.values()) {
                    if (palette.gradient().contains(role)) {
                        sb.append(firstG ? "" : ", ").append(Json.quote(role.jsonName()));
                        firstG = false;
                    }
                }
                sb.append("]");
            }
        }
        sb.append("\n    }\n  ]\n}\n");
        return sb.toString();
    }

    /** Для проверки: те же блоки, что и в палитре, но в виде карты роль -> блок (только заданные роли). */
    public static Map<Role, String> explicitBlocks(Palette palette) {
        return palette.blocks();
    }
}
