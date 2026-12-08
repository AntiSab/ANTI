package dev.anti.materials;

import dev.anti.core.Role;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Изба всегда деревянная: какую бы палитру ни выбрал игрок, стены, перекрытия, кровля, двери и ограждения
 * заменяются деревом. Порода берётся по цвету облицовки выбранной палитры, так что шаблон игрока задаёт оттенок
 * дома. Цоколь остаётся каменным.
 */
public final class WoodenPalette {
    private WoodenPalette() {}

    /** Порода по названию блока облицовки: светлое — берёза, тёмное — тёмный дуб и так далее. */
    static String woodFor(String block) {
        String b = block == null ? "" : block.toLowerCase();
        for (String w : new String[] {"dark_oak", "spruce", "birch", "jungle", "acacia", "mangrove", "cherry", "oak"}) {
            if (b.contains(w)) {
                return w;
            }
        }
        if (b.contains("black") || b.contains("deepslate") || b.contains("gray") || b.contains("blackstone") || b.contains("basalt")) {
            return "dark_oak";
        }
        if (b.contains("white") || b.contains("quartz") || b.contains("sand") || b.contains("light") || b.contains("snow")
                || b.contains("end_stone") || b.contains("calcite")) {
            return "birch";
        }
        if (b.contains("red") || b.contains("brick") || b.contains("terracotta") || b.contains("orange") || b.contains("pink")) {
            return "mangrove";
        }
        if (b.contains("yellow") || b.contains("gold")) {
            return "acacia";
        }
        if (b.contains("green") || b.contains("lime") || b.contains("moss")) {
            return "jungle";
        }
        if (b.contains("brown") || b.contains("dirt") || b.contains("mud")) {
            return "oak";
        }
        return "spruce";
    }

    public static Palette of(Palette p) {
        String facade = p.blocks().get(Role.FACADE_PRIMARY);
        if (facade == null && p.variants().containsKey(Role.FACADE_PRIMARY)) {
            List<Palette.WeightedBlock> v = p.variants().get(Role.FACADE_PRIMARY);
            facade = v.get(v.size() / 2).block();
        }
        String w = woodFor(facade);
        Map<Role, String> wood = new EnumMap<>(Role.class);
        wood.put(Role.STRUCTURE, "minecraft:" + w + "_log");
        wood.put(Role.FACADE_PRIMARY, "minecraft:" + w + "_planks");
        wood.put(Role.FACADE_SECONDARY, "minecraft:stripped_" + w + "_log");
        wood.put(Role.FLOOR, "minecraft:" + w + "_planks");
        wood.put(Role.DOOR, "minecraft:" + w + "_door");
        wood.put(Role.STAIRS, "minecraft:" + w + "_stairs");
        wood.put(Role.ROOF_STAIRS, "minecraft:" + w + "_stairs");
        wood.put(Role.ROOF_BLOCK, "minecraft:" + w + "_planks");
        wood.put(Role.ROOF_TRIM, "minecraft:stripped_" + w + "_log");
        wood.put(Role.BALCONY_FLOOR, "minecraft:" + w + "_slab");
        wood.put(Role.BALCONY_RAILING, "minecraft:" + w + "_fence");
        wood.put(Role.BALCONY_DOOR, "minecraft:" + w + "_door");
        wood.put(Role.SILL, "minecraft:" + w + "_slab");
        wood.put(Role.INTERIOR_RAILING, "minecraft:" + w + "_fence");
        wood.put(Role.YARD_FENCE, "minecraft:" + w + "_fence");
        Map<Role, String> blocks = new EnumMap<>(Role.class);
        blocks.putAll(p.blocks());
        blocks.putAll(wood);
        Map<Role, List<Palette.WeightedBlock>> variants = new EnumMap<>(Role.class);
        variants.putAll(p.variants());
        Set<Role> gradient = EnumSet.noneOf(Role.class);
        gradient.addAll(p.gradient());
        for (Role r : wood.keySet()) {
            variants.remove(r);
            gradient.remove(r);
        }
        return new Palette(p.id(), p.name(), blocks, variants, gradient);
    }
}
