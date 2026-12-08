package dev.anti.architecture;

import dev.anti.core.Role;

import java.util.HashMap;
import java.util.Map;

/**
 * 100 сюжетов для росписей торцов панельных домов: животные, природа, города, фэнтези, история, абстракции, космос, портреты
 * и «обманки». Сюжет = фон (одна из 18 заготовок) + схема цветов (роли росписи палитры) + спрайты-силуэты, расставленные по
 * полотну {@link MuralArt#WIDTH} × {@link MuralArt#HEIGHT} (строка 0 — верх). Всё детерминировано: один и тот же номер даёт ту же картину.
 */
final class MuralScenes {
    private MuralScenes() {}

    static final int COUNT = 100;

    // ---------------------------------------------------------------- схемы цветов: фон 1–3, основной, акцент, тёмный, светлый
    private static final Role[][] SCHEMES = {
            {Role.MURAL_LBLUE, Role.MURAL_SUN, Role.MURAL_BROWN, Role.MURAL_RAY, Role.MURAL_BROWN, Role.MURAL_DARK, Role.MURAL_SUN},      // 0 саванна
            {Role.MURAL_DARK, Role.MURAL_PURPLE, Role.MURAL_BLUE, Role.MURAL_WHITE, Role.MURAL_GRAY, Role.MURAL_DARK, Role.MURAL_SUN},    // 1 ночь
            {Role.MURAL_LBLUE, Role.MURAL_ZOMBIE, Role.MURAL_DARK, Role.MURAL_BROWN, Role.MURAL_ZOMBIE, Role.MURAL_DARK, Role.MURAL_WHITE}, // 2 лес
            {Role.MURAL_LBLUE, Role.MURAL_BLUE, Role.MURAL_DARK, Role.MURAL_WHITE, Role.MURAL_CYAN, Role.MURAL_BLUE, Role.MURAL_WHITE},  // 3 океан
            {Role.MURAL_RAY, Role.MURAL_RED, Role.MURAL_PURPLE, Role.MURAL_DARK, Role.MURAL_SUN, Role.MURAL_DARK, Role.MURAL_SUN},         // 4 закат
            {Role.MURAL_WHITE, Role.MURAL_LBLUE, Role.MURAL_GRAY, Role.MURAL_WHITE, Role.MURAL_GRAY, Role.MURAL_DARK, Role.MURAL_BLUE},   // 5 снег
            {Role.MURAL_LBLUE, Role.MURAL_PINK, Role.MURAL_BROWN, Role.MURAL_PINK, Role.MURAL_WHITE, Role.MURAL_BROWN, Role.MURAL_SUN},   // 6 сакура
            {Role.MURAL_CREEPER, Role.MURAL_ZOMBIE, Role.MURAL_DARK, Role.MURAL_RAY, Role.MURAL_DARK, Role.MURAL_DARK, Role.MURAL_SUN},   // 7 джунгли
            {Role.MURAL_PURPLE, Role.MURAL_PINK, Role.MURAL_DARK, Role.MURAL_GRAY, Role.MURAL_SUN, Role.MURAL_DARK, Role.MURAL_WHITE},    // 8 город на закате
            {Role.MURAL_DARK, Role.MURAL_PURPLE, Role.MURAL_BLUE, Role.MURAL_CYAN, Role.MURAL_WHITE, Role.MURAL_PINK, Role.MURAL_SUN},    // 9 космос
            {Role.MURAL_DARK, Role.MURAL_RED, Role.MURAL_RAY, Role.MURAL_RAY, Role.MURAL_SUN, Role.MURAL_RED, Role.MURAL_WHITE},          // 10 огонь
            {Role.MURAL_LBLUE, Role.MURAL_GRAY, Role.MURAL_ZOMBIE, Role.MURAL_GRAY, Role.MURAL_BROWN, Role.MURAL_DARK, Role.MURAL_WHITE}, // 11 камень
            {Role.MURAL_LBLUE, Role.MURAL_SUN, Role.MURAL_BROWN, Role.MURAL_SUN, Role.MURAL_BROWN, Role.MURAL_DARK, Role.MURAL_WHITE},    // 12 пустыня
            {Role.MURAL_DARK, Role.MURAL_PURPLE, Role.MURAL_CYAN, Role.MURAL_PINK, Role.MURAL_CYAN, Role.MURAL_DARK, Role.MURAL_WHITE},   // 13 неон
            {Role.MURAL_SUN, Role.MURAL_RAY, Role.MURAL_RED, Role.MURAL_CYAN, Role.MURAL_BLUE, Role.MURAL_DARK, Role.MURAL_WHITE},        // 14 абстракция A
            {Role.MURAL_PINK, Role.MURAL_PURPLE, Role.MURAL_BLUE, Role.MURAL_SUN, Role.MURAL_CYAN, Role.MURAL_DARK, Role.MURAL_WHITE},    // 15 абстракция B
            {Role.MURAL_WHITE, Role.MURAL_GRAY, Role.MURAL_DARK, Role.MURAL_DARK, Role.MURAL_GRAY, Role.MURAL_DARK, Role.MURAL_WHITE},    // 16 чёрно-белый
            {Role.MURAL_RAY, Role.MURAL_SUN, Role.MURAL_BROWN, Role.MURAL_PINK, Role.MURAL_BROWN, Role.MURAL_DARK, Role.MURAL_WHITE},     // 17 тёплый портрет
            {Role.MURAL_BLUE, Role.MURAL_CYAN, Role.MURAL_LBLUE, Role.MURAL_WHITE, Role.MURAL_CYAN, Role.MURAL_DARK, Role.MURAL_WHITE},   // 18 холодный
            {Role.MURAL_LBLUE, Role.MURAL_CREEPER, Role.MURAL_ZOMBIE, Role.MURAL_ZOMBIE, Role.MURAL_BROWN, Role.MURAL_DARK, Role.MURAL_WHITE}, // 19 луг
            {Role.MURAL_PURPLE, Role.MURAL_BLUE, Role.MURAL_DARK, Role.MURAL_PINK, Role.MURAL_CYAN, Role.MURAL_DARK, Role.MURAL_SUN},     // 20 фэнтези
            {Role.MURAL_RED, Role.MURAL_DARK, Role.MURAL_PURPLE, Role.MURAL_GRAY, Role.MURAL_RED, Role.MURAL_DARK, Role.MURAL_WHITE},     // 21 красная луна
    };

    // ---------------------------------------------------------------- фоны
    private static final int FLAT = 0, SKY3 = 1, HORIZON = 2, NIGHT = 3, WATER = 4, FOREST = 5, CITY = 6, SPACE = 7, STRIPES_V = 8,
            STRIPES_H = 9, CHECKER = 10, DIAG = 11, RINGS = 12, MOSAIC = 13, WAVES = 14, TUNNEL = 15, CUBES = 16, MOUNTAINS = 17,
            SUNBURST = 18;

    // ---------------------------------------------------------------- спрайты: m — основной, a — акцент, d — тёмный, l — светлый
    private static final Map<String, Integer> BACKGROUND_IDS = Map.ofEntries(
            Map.entry("FLAT", FLAT), Map.entry("SKY3", SKY3), Map.entry("HORIZON", HORIZON), Map.entry("NIGHT", NIGHT), Map.entry("WATER", WATER),
            Map.entry("FOREST", FOREST), Map.entry("CITY", CITY), Map.entry("SPACE", SPACE), Map.entry("STRIPES_V", STRIPES_V),
            Map.entry("STRIPES_H", STRIPES_H), Map.entry("CHECKER", CHECKER), Map.entry("DIAG", DIAG), Map.entry("RINGS", RINGS),
            Map.entry("MOSAIC", MOSAIC), Map.entry("WAVES", WAVES), Map.entry("TUNNEL", TUNNEL), Map.entry("CUBES", CUBES),
            Map.entry("MOUNTAINS", MOUNTAINS), Map.entry("SUNBURST", SUNBURST));

    private static final Map<String, String[]> SPRITES = new HashMap<>();

    private static void sprite(String name, String... rows) {
        SPRITES.put(name, rows);
    }

    static {
        sprite("LION", "..aaaaaaaa..", ".aaaaaaaaaa.", "aaammmmmmaaa", "aammmmmmmmaa", "aamldmmdlmaa", "aammmmmmmmaa", "aaammddmmaaa",
                ".aaammmmaaa.", "..aaamddaa..", "...aaaaaa...");
        sprite("WOLF", "..d......d..", ".dmd....dmd.", ".dmmdddddmmd", "..dmmmmmmmd.", "..dmlmmlmmd.", "..dmmmmmmmd.", "...dmmddmd..",
                "....dmmmd...", ".....ddd....");
        sprite("BEAR", "..dd....dd..", ".dmmdddddmmd", ".dmmmmmmmmmd", "dmmmmmmmmmmd", "dmmdmmmmdmmd", "dmmmmllmmmmd", ".dmmmldmmmd.",
                "..dmmmmmmd..", "...dddddd...");
        sprite("DEER", "a..a....a..a", "aa.a....a.aa", ".aaa....aaa.", "..aaaddaaa..", "...dmmmmd...", "..dmlmmlmd..", "..dmmmmmmd..",
                "...dmmmmd...", "....dmmd....", ".....dd.....");
        sprite("EAGLE", "d..........d", "dd........dd", "mdd..dd..dmm", "mmmddmmddmmm", ".mmmmmmmmmm.", "..mmmmmmmm..", "...mmlmmm...",
                "....mmaa....", ".....aa.....");
        sprite("WHALE", "....mmmmm.....", "..mmmmmmmmmm..", ".mmmmmmmmmmmm.", "mmmldmmmmmmmmm", "mmmmmmmmmmmmam", ".llllmmmmmmaa.", "..lllllmmmm.a.");
        sprite("DOLPHIN", "....mmmm....", "..mmmmmmmm..", "mmmmmmmmmmmm", "mmmlmmmmmmmm", "ammmmmmmm..a", ".aamllllm...", "...a....a...");
        sprite("TIGER", "..dm....md..", ".dmmdddddmmd", ".dmmmmmmmmmd", "dmdmmmmmmdmd", "dmmlmmmmlmmd", "dmmmmddmmmmd", ".dmdmmmmdmd.", "..dmmlllmd..", "...ddddddd..");
        sprite("ELEPHANT", "..mmmm......", ".mmmmmmmmmm.", "mlmmmmmmmmmm", "mmmmmmmmmmmm", "mm.mmmmmmmmm", "mm.mm.mm.mm.", "m..mm.mm.mm.", "...dd.dd.dd.");
        sprite("OWL", "d..mmmm..d..", "dmmmmmmmmmd.", "mmlllmmlllm.", "mmldlmmldlm.", "mmlllaalllm.", "mmmmmaammmm.", ".mmmmmmmmmm.", ".mmaammaamm.", "..mmaammaam.", "...dd..dd...");
        sprite("CAT", "m..m.........", "mmmm.........", "mmlmm........", "mmmmmmmmmm...", ".mmmmmmmmmm..", ".mmmmmmmmmmm.", ".dm.dm.dm.dm.");
        sprite("PINE", ".....a.....", "....aaa....", "...aaaaa...", "....aaa....", "...aaaaa...", "..aaaaaaa..", "...aaaaa...", "..aaaaaaa..", ".aaaaaaaaa.", ".....d.....", ".....d.....");
        sprite("PALM", "..aa.aa..", ".aaaaaaa.", "aa.aaa.aa", "...a.a...", "....d....", "....d....", "...d.....", "...d.....", "..d......");
        sprite("CHERRY", "..mmmaaa..", ".maaammam.", "mmmammmmam", ".mmmmaamm.", "..mmmmmm..", "....d.....", "...dd.....", "...d......", "...d......");
        sprite("SUNFLOWER", "..aaaaa..", ".aamdmaa.", "aamdddmaa", ".aamdmaa.", "..aaaaa..", "....d....", "..d.d.d..", "...ddd...", "....d....", "....d....");
        sprite("LEAF", "....aaaa....", "..aaammaaa..", ".aammmmmaaa.", "aammmmmmmaaa", ".aammmmmaa..", "..aaammaa...", "....aad.....", ".....d......");
        sprite("HOUSE", "....dd....", "...dmmd...", "..dmmmmd..", ".dmmmmmmd.", "dmmmmmmmmd", ".aallaalm.", ".aallaalm.", ".aaaddaaa.");
        sprite("TOWER", ".....a.....", "....aaa....", "...ammma...", "...ammma...", "...mllmm...", "...mmmmm...", "...mlldm...", "...mmmdm...", "..mmmmmmm..", "..mmmmmmm..");
        sprite("CASTLE", "m.m.m.m.m.m.", "mmmmmmmmmmmm", ".mmmlmmlmmm.", ".mmmmmmmmmm.", ".mmmmddmmmm.", ".mmmmddmmmm.", ".mmmmddmmmm.");
        sprite("SKYSCRAPER", "....a...", "...mm...", "..mmmm..", "..mlml..", "..mmmm..", "..mlml..", "..mmmm..", "..mlml..", "..mmmm..", "..mlml..", "..mmmm..");
        sprite("PYRAMID", "....aa....", "...aamm...", "..aamlmm..", ".aamllmmm.", "aamlllmmmm");
        sprite("TEMPLE", "aaaaaaaaaa", ".mmmmmmmm.", ".m.m..m.m.", ".m.m..m.m.", ".m.m..m.m.", "mmmmmmmmmm");
        sprite("SHIP", ".....d....", "....ddl...", "...dddll..", ".....d....", "mmmmmmmmmm", ".mmmmmmmm.", "..mmmmmm..");
        sprite("GATE", "mmmmmmmmmmmm", ".mmmmmmmmmm.", "..m......m..", "..mmmmmmmm..", "..m......m..", "..m......m..", "..m......m..");
        sprite("KNIGHT", "...dd...", "..dmmd..", "..dmmd..", ".dmmmmd.", "dmmmmmmd", "dmmddmmd", ".mm..mm.", ".mm..mm.");
        sprite("FIGURE", "...mm...", "..mmmm..", "...mm...", "..aaaa..", ".aaaaaa.", ".aaaaaa.", "..a..a..", "..a..a..", "..d..d..");
        sprite("FACE", "..dddddd..", ".dmmmmmmd.", "dmmmmmmmmd", "dmlmmmmlmd", "dmmmmmmmmd", "dmmmaammmd", "dmmmmmmmmd", ".dmmaammd.", "..dmmmmd..", "...dddd...");
        sprite("DRAGON", "...dd..........", "..dmmd.....aa..", ".dmlmmdddddmma.", "dmmmmmmmmmmmma.", "dmm..mmmmmm.aa.", ".d...mm..mm....", ".....d....d....");
        sprite("PHOENIX", "..a....a..", ".aaa..aaa.", "aaamaamaaa", ".aammmmaa.", "..aammaa..", "...aamm...", "..aa.aa...", ".aa...aa..");
        sprite("MUSHROOM", "..mmmmmm..", ".mmlmmlmm.", "mmmmmmmmmm", ".mmmmmmmm.", "...llll...", "...llll...", "...llll...");
        sprite("PORTAL", "..aaaaaa..", ".aamllmaa.", "aamllllmaa", "amllddllma", "amlddddlma", "amllddllma", "aamllllmaa", ".aamllmaa.", "..aaaaaa..");
        sprite("PLANET", "..aaaa..", ".aamaaa.", "aamlmaaa", "aammmmaa", ".aammaa.", "..aaaa..");
        sprite("SATURN", "..mmmm..", ".mmlmmm.", "aaaaaaaaaa", ".mmmmmm.", "..mmmm..");
        sprite("ROCKET", "....a...", "...aaa..", "..ammma.", "..mllmm.", "..mllmm.", "..mmmmm.", ".amdddma", "aa.mmm.aa", "...aaa...", "...a.a...");
        sprite("ASTRONAUT", "..mmmm..", ".mllllm.", ".mlddlm.", ".mllllm.", "..mmmm..", ".mmmmmm.", "mmmmmmmm", ".mm..mm.", ".mm..mm.", ".dd..dd.");
        sprite("ROBOT", "..mmmm..", ".mlmmlm.", ".mmmmmm.", "..mmmm..", ".mmmmmm.", "mmmmmmmm", "m.mmmm.m", "..m..m..", "..d..d..");
        sprite("STATION", "a.a.mm.a.a", "aaammmmaaa", "a.a.mm.a.a", "...mmmm...", "....mm....");
        sprite("EYE", "..mmmmmmmm..", ".mmllllllmm.", "mmllaaaallmm", "mllaaddaallm", "mmllaaaallmm", ".mmllllllmm.", "..mmmmmmmm..");
        sprite("HAND", "...m.m.m...", "..mm.mmm.m.", "..mm.mmm.mm", ".mmmmmmmmmm", "mmmmmmmmmm.", ".mmmmmmmm..", "..mmmmmm...", "...mmmm....");
        sprite("BALLOON", "..aaaaaa..", ".aamaamaa.", "aammaammaa", "aammaammaa", ".aammammaa", "..aammaa..", "...a..a...", "....dd....", "....dd....");
        sprite("BOOK", "mmmmmmmmmmmm", "mllllmmllllm", "mllllmmllllm", "mllllmmllllm", "mllllmmllllm", "mmmmmmmmmmmm");
        sprite("STAIRS", "..........mm", ".........mmm", "........mmmm", ".......mmmmm", "......mmmmmm", ".....mmmmmmm", "....mmmmmmmm", "...mmmmmmmmm", "..mmmmmmmmmm", ".mmmmmmmmmmm", "mmmmmmmmmmmm");
        sprite("WINDOW", "dddddddddd", "dllllllllld", "dllllllllld", "dllaaaalld", "dlaaaaaald", "dllllllllld", "dddddddddd");
        sprite("WATERFALL", "mm....mm", "mmllllmm", "mllllllm", ".llllll.", ".llllll.", ".llllll.", ".llllll.", "..llll..", "..llll..", "...ll...");
        sprite("MOON", "..mmmm..", ".mmlmmm.", "mmmmmmmm", "mmlmmmmm", ".mmmmmm.", "..mmmm..");
        sprite("SUN", "..aaaa..", ".aaaaaa.", "aaaaaaaa", "aaaaaaaa", ".aaaaaa.", "..aaaa..");
        sprite("CLOUD", "..mmm.....", ".mmmmmm...", "mmmmmmmmm.", ".mmmmmmm..");
        sprite("FISH", "..mmm..a", ".mmlmmaa", "mmmmmmm.", ".mmmmmaa", "..mmm..a");
        sprite("BIRD", "m.m", ".m.");
        sprite("TREE", "..aaaa..", ".aaaaaa.", "aaaaaaaa", ".aaaaaa.", "...dd...", "...dd...", "...dd...");
        sprite("ROOTS", "...dd...", "..dddd..", ".d.dd.d.", "d..dd..d", "...dd...");
        sprite("ISLAND", "aaaaaaaaaa", ".aaaaaaaa.", "..dddddd..", "...dddd...", "....dd....");
        sprite("TROLL", "..dmmmd....", ".dmmmmmd...", "dmlmmlmmd..", "dmmmmmmmd..", "dmmddmmmmd.", ".dmmmmmmmmd", "..dmm.dmmd.", "..dd..dddd.");
        sprite("WATER", "...m...m...", "..mmm.mmm..", "mmmmmmmmmmm");
        sprite("MOUNTAIN", ".....mm.....", "....mmmm....", "...mmlmmm...", "..mmlllmmm..", ".mmmmlmmmmm.", "mmmmmmmmmmmm");
    }

    // ---------------------------------------------------------------- сюжеты: фон, схема, спрайты «ИМЯ@x,y» (! в конце — зеркально)
    private static final String[] SCENES = {
            // 1–15: животные и природа
            "HORIZON|0|LION@2,6", "NIGHT|1|WOLF@2,10;MOON@6,3", "FOREST|2|BEAR@2,9", "FOREST|2|DEER@2,8",
            "MOUNTAINS|3|EAGLE@2,5;CLOUD@2,1", "SKY3|3|WHALE@1,8;CLOUD@0,3;CLOUD@8,14", "WATER|3|DOLPHIN@1,8;DOLPHIN@3,15;FISH@10,19!",
            "FOREST|7|TIGER@2,10;LEAF@0,3;LEAF@11,17", "HORIZON|0|ELEPHANT@2,12;SUN@10,2;PALM@0,10", "NIGHT|1|OWL@2,7;MOON@10,2",
            "FOREST|7|WATERFALL@6,5;PALM@1,8;LEAF@9,16", "MOUNTAINS|5|MOUNTAIN@2,6;CLOUD@4,1", "HORIZON|6|CHERRY@3,5;CHERRY@9,12",
            "HORIZON|19|SUNFLOWER@0,8;SUNFLOWER@6,6;SUNFLOWER@11,10", "FLAT|7|LEAF@1,3;LEAF@8,8!;LEAF@3,14",
            // 16–30: города
            "CITY|8|HOUSE@1,12;HOUSE@8,14;TOWER@5,6", "HORIZON|3|HOUSE@0,12;HOUSE@8,10;SUN@10,2", "WATER|3|HOUSE@1,10;SHIP@3,17;HOUSE@9,8",
            "CITY|8|SKYSCRAPER@0,6;SKYSCRAPER@8,4;SKYSCRAPER@4,9", "SKY3|8|TOWER@4,3;HOUSE@0,13;HOUSE@10,14", "SKY3|6|HOUSE@1,11;GATE@2,5;CHERRY@10,14",
            "SKY3|4|HOUSE@0,11;GATE@2,4;HOUSE@9,13", "MOUNTAINS|11|CASTLE@2,9", "HORIZON|3|HOUSE@1,13;HOUSE@7,11;HOUSE@11,14",
            "HORIZON|12|TEMPLE@3,12;PALM@0,14;PALM@12,15", "CITY|0|HOUSE@1,13;HOUSE@8,11;TREE@5,15",
            "CITY|13|SKYSCRAPER@1,5;SKYSCRAPER@8,2;SKYSCRAPER@5,10", "CITY|16|HOUSE@1,14;HOUSE@8,12;TOWER@4,6",
            "HORIZON|16|GATE@2,10;HOUSE@9,13", "CITY|4|HOUSE@0,12;HOUSE@5,10;HOUSE@10,13;TOWER@8,5",
            // 31–45: фэнтези
            "NIGHT|20|DRAGON@0,8;TOWER@5,12", "SKY3|20|ISLAND@3,12;CASTLE@4,6;ISLAND@0,3", "NIGHT|20|TREE@3,4;ROOTS@3,14",
            "FOREST|20|MUSHROOM@2,10;MUSHROOM@9,13;TREE@5,3", "MOUNTAINS|11|MOUNTAIN@2,12;CASTLE@4,5", "SPACE|9|PORTAL@3,6",
            "HORIZON|11|KNIGHT@4,10;HOUSE@7,14", "SUNBURST|10|PHOENIX@3,6", "FLAT|20|BOOK@2,12;TOWER@5,3",
            "WATER|3|FISH@1,6;WHALE@2,12;CASTLE@4,17", "SKY3|9|ISLAND@2,6;WATERFALL@5,10;ISLAND@9,2", "FOREST|2|HOUSE@0,14;TREE@4,6;HOUSE@10,13",
            "MOUNTAINS|11|TROLL@2,8", "NIGHT|21|CASTLE@3,10;MOON@6,2", "SPACE|9|TOWER@5,8;PLANET@0,2;SATURN@8,4",
            // 46–60: история
            "HORIZON|12|FIGURE@5,8;PYRAMID@3,16", "HORIZON|12|PYRAMID@2,12;PYRAMID@9,15;SUN@10,2", "HORIZON|11|KNIGHT@2,10;KNIGHT@9,10;TEMPLE@3,4",
            "SKY3|11|TEMPLE@3,5;FIGURE@4,16", "HORIZON|11|KNIGHT@1,10;KNIGHT@8,10;CASTLE@3,3", "WATER|3|SHIP@2,10", "SKY3|17|FIGURE@5,9;GATE@2,3",
            "HORIZON|6|HOUSE@1,12;HOUSE@8,14;CHERRY@5,6", "FOREST|7|TEMPLE@3,8;PYRAMID@2,16", "HORIZON|12|HOUSE@1,12;PALM@11,10;FIGURE@6,14",
            "WATER|3|SHIP@1,6;SHIP@6,14;CLOUD@6,2", "WATER|0|SHIP@2,9;FISH@10,19", "CITY|4|FIGURE@3,10;FIGURE@9,11;HOUSE@5,14",
            "HORIZON|0|HOUSE@1,12;FIGURE@6,15;HOUSE@9,12", "FLAT|12|MOUNTAIN@2,6;SHIP@2,16;PALM@12,14",
            // 61–70: абстракции
            "CHECKER|14|", "TUNNEL|15|", "WAVES|14|", "MOSAIC|15|FACE@3,4", "MOSAIC|14|", "STRIPES_H|15|", "DIAG|14|", "RINGS|16|", "CUBES|14|", "WAVES|9|",
            // 71–80: космос
            "SPACE|9|PLANET@2,3;PLANET@8,10;SATURN@4,17", "SPACE|13|SATURN@4,9;PLANET@10,3", "SPACE|9|ASTRONAUT@4,8;PLANET@0,1",
            "SKY3|9|ROCKET@5,6;CLOUD@0,19;CLOUD@8,20", "SPACE|13|ROCKET@4,5;PLANET@10,13", "CITY|16|ROBOT@4,10;HOUSE@0,16",
            "CITY|13|SKYSCRAPER@0,8;SKYSCRAPER@8,5;ROBOT@5,15", "SPACE|9|STATION@3,6;PLANET@6,13", "RINGS|9|", "HORIZON|20|TREE@3,5;LEAF@9,14;MUSHROOM@2,16",
            // 81–90: люди
            "SKY3|17|FACE@3,4", "HORIZON|6|FACE@3,5;CHERRY@10,12", "HORIZON|0|FIGURE@3,10;FIGURE@10,11", "NIGHT|13|FIGURE@5,9",
            "STRIPES_V|14|FIGURE@3,8;FIGURE@10,10", "HORIZON|11|FIGURE@5,10;BOOK@3,17", "HORIZON|19|FIGURE@3,10;FIGURE@6,10;FIGURE@10,12",
            "FLAT|17|FACE@3,3", "SUNBURST|4|FIGURE@5,9;SUN@10,2", "CITY|13|FIGURE@5,10;WINDOW@2,2",
            // 91–100: обманки
            "FLAT|18|HAND@2,8", "FLAT|16|WINDOW@2,5;WATER@0,16", "FLAT|11|WINDOW@2,6;MOUNTAIN@3,18", "SKY3|9|STAIRS@2,8;CLOUD@2,2",
            "FLAT|2|BOOK@2,14;TREE@5,5;TREE@10,8", "CITY|13|EYE@2,5", "FOREST|7|WATERFALL@5,3;TREE@1,12;TREE@10,12", "FLAT|0|CAT@2,10;WINDOW@1,3",
            "SKY3|8|TREE@5,3;HOUSE@0,15;HOUSE@10,15", "SKY3|3|BALLOON@3,5;HOUSE@0,16;HOUSE@10,16",
    };

    // 18 фоновых номеров в таблице выше записаны с запасом: реальный фон = номер % 19 (ниже — защита от выхода за таблицу)
    private static final int BACKGROUNDS = 19;

    private record Placed(String[] rows, int x, int y, boolean flip) {}

    /** Разобранные спрайты сцен: картинки вариантов в меню строятся в нескольких потоках сразу. */
    private static final Map<Integer, Placed[]> PLACED = new java.util.concurrent.ConcurrentHashMap<>();

    /** Сцена разбирается один раз: `pixel()` вызывается на каждый пиксель фрески, а split("\\|") каждый раз компилировал регулярку. */
    private static final int[] BG = new int[COUNT];
    private static final Role[][] SCHEME_OF = new Role[COUNT][];

    static {
        for (int i = 0; i < COUNT; i++) {
            String[] parts = SCENES[i].split("\\|", -1);
            BG[i] = BACKGROUND_IDS.get(parts[0]);
            SCHEME_OF[i] = SCHEMES[Math.floorMod(Integer.parseInt(parts[1]), SCHEMES.length)];
            PLACED.put(i, parse(parts[2]));
        }
    }

    static Role pixel(int scene, int x, int y) {
        int i = Math.floorMod(scene, COUNT);
        Role[] c = SCHEME_OF[i];
        Role base = background(BG[i], i, x, y, c);
        for (Placed p : PLACED.get(i)) {
            Role r = spritePixel(p, x, y, c);
            if (r != null) {
                return r;
            }
        }
        return base;
    }

    private static Placed[] parse(String spec) {
        if (spec.isEmpty()) {
            return new Placed[0];
        }
        String[] items = spec.split(";");
        Placed[] out = new Placed[items.length];
        for (int k = 0; k < items.length; k++) {
            String item = items[k];
            boolean flip = item.endsWith("!");
            if (flip) {
                item = item.substring(0, item.length() - 1);
            }
            String[] at = item.split("@");
            String[] xy = at[1].split(",");
            String[] rows = SPRITES.getOrDefault(at[0], new String[] {"m"});
            out[k] = new Placed(rows, Integer.parseInt(xy[0]), Integer.parseInt(xy[1]), flip);
        }
        return out;
    }

    private static Role spritePixel(Placed p, int x, int y, Role[] c) {
        int w = p.rows()[0].length();
        int lx = x - p.x(), ly = y - p.y();
        if (ly < 0 || ly >= p.rows().length || lx < 0 || lx >= w) {
            return null;
        }
        String row = p.rows()[ly];
        char ch = row.charAt(p.flip() ? Math.min(row.length() - 1, w - 1 - lx) : Math.min(row.length() - 1, lx));
        return switch (ch) {
            case 'm' -> c[3];
            case 'a' -> c[4];
            case 'd' -> c[5];
            case 'l' -> c[6];
            default -> null;
        };
    }

    // ---------------------------------------------------------------- фоны
    private static int hash(int a, int b, int c) {
        int h = a * 73856093 ^ b * 19349663 ^ c * 83492791;
        return (h ^ (h >>> 13)) & 0x7fffffff;
    }

    private static Role background(int bg, int scene, int x, int y, Role[] c) {
        int w = MuralArt.WIDTH, h = MuralArt.HEIGHT;
        Role b1 = c[0], b2 = c[1], b3 = c[2], m = c[3], a = c[4], l = c[6];
        switch (bg) {
            case FLAT:
                return b1;
            case SKY3:
                return y < h / 3 ? b1 : y < 2 * h / 3 ? b2 : b3;
            case HORIZON: {
                int hill = h * 2 / 3 + (int) Math.round(1.5 * Math.sin((x + scene) * 0.6));
                return y >= hill ? (y == hill ? b2 : b3) : b1;
            }
            case NIGHT:
                return hash(x, y, scene) % 23 == 0 ? l : y < h / 2 ? b1 : b2;
            case WATER: {
                if (y < h / 4) {
                    return b1;
                }
                double wave = Math.sin((x + scene) * 0.9 + y * 0.7);
                return y > h * 3 / 4 ? b3 : wave > 0.4 ? b2 : b1;
            }
            case FOREST: {
                int local = Math.floorMod(x + scene, 5);
                int top = h * 2 / 3 - 3 + (x * 7 + scene) % 3;
                boolean tree = y >= top && Math.abs(local - 2) <= (y - top) / 2;
                return tree || y >= h - 3 ? b3 : y > h / 2 ? b2 : b1;
            }
            case CITY: {
                int block = (x + scene) / 3;
                int top = h / 2 + hash(block, scene, 1) % 6;
                boolean wall = y >= top;
                boolean win = wall && (x % 3 == 1) && (y % 2 == 0) && hash(x, y, scene) % 3 > 0;
                return win ? l : wall ? b3 : y < h / 3 ? b1 : b2;
            }
            case SPACE: {
                if (hash(x, y, scene) % 17 == 0) {
                    return l;
                }
                double dx = x - (w * 0.7), dy = y - (h * 0.3);
                return dx * dx + dy * dy < 14 ? b3 : (x + y * 2 + scene) % 9 < 2 ? b2 : b1;
            }
            case STRIPES_V:
                return (x + scene) % 4 < 2 ? b1 : b2;
            case STRIPES_H:
                return (y + scene) % 4 < 2 ? b1 : b3;
            case CHECKER:
                return ((x / 2) + (y / 2) + scene) % 2 == 0 ? b1 : b3;
            case DIAG:
                return (x + y + scene) % 6 < 3 ? b1 : (x + y) % 6 == 3 ? m : b2;
            case RINGS: {
                double dx = x - w / 2.0, dy = y - h / 2.0;
                int ring = (int) (Math.sqrt(dx * dx + dy * dy) / 2.0);
                return ring % 3 == 0 ? b1 : ring % 3 == 1 ? b2 : b3;
            }
            case MOSAIC: {
                int v = hash(x / 2, y / 2, scene) % 5;
                return v == 0 ? b1 : v == 1 ? b2 : v == 2 ? b3 : v == 3 ? m : a;
            }
            case WAVES:
                return Math.sin(x * 0.7 + y * 0.9 + scene) > 0 ? b1 : Math.sin(x * 0.5 - y * 0.6) > 0.3 ? b3 : b2;
            case TUNNEL: {
                int d = Math.min(Math.min(x, w - 1 - x), Math.min(y / 2, (h - 1 - y) / 2));
                return d % 3 == 0 ? b1 : d % 3 == 1 ? b2 : b3;
            }
            case CUBES: {
                int px = x % 4, py = y % 4;
                return Math.abs(px - 2) + Math.abs(py - 2) <= 2 ? ((x / 4 + y / 4) % 2 == 0 ? b1 : b2) : b3;
            }
            case MOUNTAINS: {
                int far = h / 2 - (int) Math.round(4 * Math.abs(Math.sin((x + scene) * 0.35)));
                int near = h * 2 / 3 - (int) Math.round(3 * Math.abs(Math.sin((x - scene) * 0.5 + 1)));
                return y >= near ? b3 : y >= far ? (y < far + 2 ? l : b2) : b1;
            }
            default: {
                double ang = Math.atan2(y - h + 1, x - w / 2.0);
                return ((int) Math.floor((ang + Math.PI) / (Math.PI / 8))) % 2 == 0 ? b1 : b2;
            }
        }
    }
}
