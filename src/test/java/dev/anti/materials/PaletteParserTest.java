package dev.anti.materials;

import dev.anti.core.Pos;
import dev.anti.core.Role;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class PaletteParserTest {
    private static String q(String s) {
        return s.replace('\'', '"');
    }

    @Test
    void parsesPaletteWithMaterialsAndWeightedVariants() {
        PaletteParser.Result r = PaletteParser.parse(q("""
                {'palettes': [{'id': 'brick', 'name': 'Кирпич',
                  'materials': {'facade_primary': 'minecraft:bricks', 'window': 'minecraft:glass'},
                  'variants': {'floor': [{'block': 'minecraft:oak_planks', 'weight': 3}, {'block': 'minecraft:birch_planks'}]}}]}
                """), "test.json");
        assertTrue(r.messages().isEmpty(), r.messages().toString());
        Palette p = r.palettes().get(0);
        assertEquals("brick", p.id());
        assertEquals("Кирпич", p.name());
        assertEquals("minecraft:bricks", p.blockFor(Role.FACADE_PRIMARY));
        assertEquals(Role.DOOR.defaultBlockId(), p.blockFor(Role.DOOR));
        assertEquals(2, p.variants().get(Role.FLOOR).size());
        assertEquals(1, p.variants().get(Role.FLOOR).get(1).weight(), "вес по умолчанию 1");
    }

    @Test
    void acceptsSinglePaletteFileWithoutWrapper() {
        PaletteParser.Result r = PaletteParser.parse(q("{'id': 'solo', 'materials': {'floor': 'minecraft:stone'}}"), "solo.json");
        assertEquals(1, r.palettes().size());
        assertEquals("solo", r.palettes().get(0).id());
    }

    @Test
    void badEntriesAreSkippedWithMessagesAndOthersSurvive() {
        PaletteParser.Result r = PaletteParser.parse(q("""
                {'palettes': [
                  {'id': 'ok', 'materials': {'floor': 'minecraft:stone', 'wall': 'minecraft:stone',
                       'window': 'Glass', 'door': 5}},
                  {'id': 'Bad Id', 'materials': {}},
                  {'materials': {}},
                  {'id': 'w', 'variants': {'floor': [{'block': 'minecraft:stone', 'weight': 0},
                                                      {'block': 'nope'}, {'block': 'minecraft:dirt', 'weight': 2.5}]}}
                ]}
                """), "bad.json");
        assertEquals(2, r.palettes().size());
        Palette ok = r.palettes().get(0);
        assertEquals("minecraft:stone", ok.blockFor(Role.FLOOR));
        assertEquals(Role.WINDOW.defaultBlockId(), ok.blockFor(Role.WINDOW));
        assertTrue(r.palettes().get(1).variants().isEmpty(), "все варианты некорректны");
        String all = String.join("\n", r.messages());
        assertTrue(all.contains("неизвестная роль «wall»"), all);
        assertTrue(all.contains("«Glass»"), all);
        assertTrue(all.contains("Bad Id") || all.contains("«id» палитры"), all);
        assertTrue(all.contains("weight"), all);
        assertTrue(r.messages().size() >= 6, all);
    }

    @Test
    void brokenJsonProducesOneMessageWithPosition() {
        PaletteParser.Result r = PaletteParser.parse("{ 'id': 1 }", "x.json");
        assertTrue(r.palettes().isEmpty());
        assertEquals(1, r.messages().size());
        assertTrue(r.messages().get(0).startsWith("x.json:"));
        assertTrue(PaletteParser.parse("[1,2]", "y.json").messages().get(0).contains("объект"));
        assertTrue(PaletteParser.parse("{}", "z.json").messages().get(0).contains("palettes"));
    }

    @Test
    void duplicateIdsInOneFileKeepTheLastOne() {
        PaletteParser.Result r = PaletteParser.parse(q("""
                {'palettes': [{'id': 'a', 'materials': {'floor': 'minecraft:stone'}},
                              {'id': 'a', 'materials': {'floor': 'minecraft:dirt'}}]}
                """), "dup.json");
        assertEquals(1, r.palettes().size());
        assertEquals("minecraft:dirt", r.palettes().get(0).blockFor(Role.FLOOR));
        assertEquals(1, r.messages().size());
    }

    @Test
    void shippedDefaultPalettesAreValidAndCoverEveryRole() throws IOException {
        String text = Files.readString(Path.of("src/main/resources/anti_palettes_default.json"));
        PaletteParser.Result r = PaletteParser.parse(text, "anti_palettes_default.json");
        assertTrue(r.messages().isEmpty(), r.messages().toString());
        assertEquals(223, r.palettes().size());
        for (Palette p : r.palettes()) {
            for (Role role : Role.values()) {
                if (role == Role.AIR) {
                    continue;
                }
                assertTrue(p.blocks().containsKey(role) || p.variants().containsKey(role), p.id() + ": нет роли " + role);
                for (String id : p.candidateBlocks(role)) {
                    assertTrue(Palette.isValidId(id), id);
                }
            }
            // ограждение балконов: только вощёные медные прутья (стадия по цвету облицовки) или заборчик, не блок решётки
            for (String id : p.candidateBlocks(Role.BALCONY_RAILING)) {
                assertTrue(id.matches("minecraft:waxed_(exposed_|weathered_|oxidized_)?copper_bars") || id.endsWith("_fence"),
                        p.id() + ": " + id);
            }
            assertEquals("minecraft:iron_block", p.blockFor(Role.AC_UNIT));
            assertEquals("minecraft:iron_trapdoor", p.blockFor(Role.AC_VENT));
        }
    }

    @Test
    void templateForUsersParsesAndEveryRoleIsDocumented() throws IOException {
        String text = Files.readString(Path.of("docs/palette_template.json"));
        PaletteParser.Result r = PaletteParser.parse(text, "palette_template.json");
        assertTrue(r.messages().isEmpty(), r.messages().toString());
        assertEquals("my_palette", r.palettes().get(0).id());
        Map<?, ?> roles = (Map<?, ?>) ((Map<?, ?>) Json.parse(text)).get("roles");
        for (Role role : Role.values()) {
            if (role != Role.AIR) {
                assertTrue(roles.containsKey(role.jsonName()), "в шаблоне нет роли " + role.jsonName());
            }
        }
    }

    @Test
    void weightedPickIsDeterministicProportionalAndSeedDependent() {
        Palette p = new Palette("w", "w", Map.of(), Map.of(Role.FACADE_PRIMARY, java.util.List.of(
                new Palette.WeightedBlock("minecraft:white_concrete", 9),
                new Palette.WeightedBlock("minecraft:quartz_block", 1))));
        Map<String, Integer> counts = new HashMap<>();
        for (int x = 0; x < 50; x++) {
            for (int z = 0; z < 40; z++) {
                String a = p.pick(Role.FACADE_PRIMARY, 7, new Pos(x, 3, z));
                assertEquals(a, p.pick(Role.FACADE_PRIMARY, 7, new Pos(x, 3, z)));
                counts.merge(a, 1, Integer::sum);
            }
        }
        int quartz = counts.getOrDefault("minecraft:quartz_block", 0);
        assertTrue(quartz > 120 && quartz < 280, "ожидалось около 10% из 2000, получено " + quartz);
        boolean differs = false;
        for (int x = 0; x < 100 && !differs; x++) {
            differs = !p.pick(Role.FACADE_PRIMARY, 1, new Pos(x, 0, 0)).equals(p.pick(Role.FACADE_PRIMARY, 2, new Pos(x, 0, 0)));
        }
        assertTrue(differs, "seed не влияет на выбор");
        assertEquals(Role.FLOOR.defaultBlockId(), p.pick(Role.FLOOR, 1, new Pos(0, 0, 0)));
    }

    @Test
    void balconyBarsAreWaxedCopperMatchedToFacadeColour() {
        String[][] cases = {
                {"minecraft:red_concrete", "minecraft:waxed_copper_bars"},
                {"minecraft:bricks", "minecraft:waxed_copper_bars"},
                {"minecraft:smooth_sandstone", "minecraft:waxed_exposed_copper_bars"},
                {"minecraft:yellow_terracotta", "minecraft:waxed_exposed_copper_bars"},
                {"minecraft:gray_concrete", "minecraft:waxed_weathered_copper_bars"},
                {"minecraft:stone_bricks", "minecraft:waxed_weathered_copper_bars"},
                {"minecraft:cyan_terracotta", "minecraft:waxed_oxidized_copper_bars"},
                {"minecraft:white_concrete", "minecraft:waxed_oxidized_copper_bars"}};
        for (String[] c : cases) {
            Palette p = new Palette("c", Map.of(Role.FACADE_PRIMARY, c[0], Role.BALCONY_RAILING, "minecraft:iron_bars"));
            assertEquals(c[1], p.blockFor(Role.BALCONY_RAILING), c[0]);
        }
        // забор остаётся забором
        Palette wood = new Palette("w", Map.of(Role.FACADE_PRIMARY, "minecraft:oak_planks", Role.BALCONY_RAILING, "minecraft:oak_fence"));
        assertEquals("minecraft:oak_fence", wood.blockFor(Role.BALCONY_RAILING));
    }

    @Test
    void keyedPickIsPositionIndependentSeedDependentAndUsesAllVariants() {
        Palette p = new Palette("r", "r", Map.of(), Map.of(Role.BALCONY_RAILING, java.util.List.of(
                new Palette.WeightedBlock("minecraft:iron_bars", 1),
                new Palette.WeightedBlock("minecraft:copper_grate", 1))));
        java.util.Set<String> seen = new java.util.HashSet<>();
        boolean seedMatters = false;
        for (int key = 1; key < 200; key++) {
            String a = p.pickByKey(Role.BALCONY_RAILING, 11, key);
            assertEquals(a, p.pickByKey(Role.BALCONY_RAILING, 11, key));
            seen.add(a);
            seedMatters |= !a.equals(p.pickByKey(Role.BALCONY_RAILING, 12, key));
        }
        assertEquals(2, seen.size());
        assertTrue(seedMatters);
        assertEquals(Role.FLOOR.defaultBlockId(), p.pickByKey(Role.FLOOR, 1, 5));
    }
}
