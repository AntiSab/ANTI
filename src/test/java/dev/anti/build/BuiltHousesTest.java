package dev.anti.build;

import dev.anti.core.Pos;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Реестр домов: запись в файл мира и поиск дома по клетке. */
class BuiltHousesTest {
    @Test
    void entriesSurviveTheFile() {
        BuiltHouses.Entry a = new BuiltHouses.Entry(3, "minecraft:overworld", "anti build house 16 14 3 seed=35AFCE palette=\"x\"",
                "10,64,-5,n", new Pos(-3, 60, -20), new Pos(14, 80, -4));
        List<BuiltHouses.Entry> back = BuiltHouses.parse(BuiltHouses.format(List.of(a)));
        assertEquals(List.of(a), back);
        assertEquals(List.of(), BuiltHouses.parse(BuiltHouses.format(List.of())));
    }

    @Test
    void smallestHouseContainingTheCellWinsAndIdsGrow() throws Exception {
        Path dir = Files.createTempDirectory("anti-houses");
        try {
            BuiltHouses.load(dir);
            BuiltHouses.Entry big = BuiltHouses.add(new BuiltHouses.Entry(0, "minecraft:overworld", "c1", "0,64,0,n",
                    new Pos(0, 60, 0), new Pos(40, 90, 40)));
            BuiltHouses.Entry small = BuiltHouses.add(new BuiltHouses.Entry(0, "minecraft:overworld", "c2", "5,64,5,n",
                    new Pos(5, 60, 5), new Pos(10, 70, 10)));
            assertTrue(small.id() > big.id());
            assertEquals(small, BuiltHouses.at("minecraft:overworld", new Pos(7, 65, 7)).orElseThrow());
            assertEquals(big, BuiltHouses.at("minecraft:overworld", new Pos(30, 65, 30)).orElseThrow());
            assertTrue(BuiltHouses.at("minecraft:the_nether", new Pos(7, 65, 7)).isEmpty());

            BuiltHouses.load(dir); // перечитали из файла
            assertEquals(small, BuiltHouses.get(small.id()).orElseThrow());
            BuiltHouses.remove(small.id());
            BuiltHouses.load(dir);
            assertTrue(BuiltHouses.get(small.id()).isEmpty());
            assertEquals(small.id() + 0, BuiltHouses.add(small).id(), "запись с id (возврат по undo) сохраняет свой id");
        } finally {
            BuiltHouses.unload();
            try (var files = Files.list(dir)) {
                for (Path f : files.toList()) {
                    Files.delete(f);
                }
            }
            Files.delete(dir);
        }
    }

    @Test
    void junctionDoesNotTouchTheLotButAHouseInsideItsYardMay() throws Exception {
        Path dir = Files.createTempDirectory("anti-houses");
        try {
            BuiltHouses.load(dir);
            String ow = "minecraft:overworld";
            BuiltHouses.Entry yard = BuiltHouses.add(new BuiltHouses.Entry(0, ow, "yard", "0,64,0,n", new Pos(20, 63, 20), new Pos(100, 66, 100)));
            BuiltHouses.Entry junction = BuiltHouses.add(new BuiltHouses.Entry(0, ow, "junction", "0,64,0,n", new Pos(0, 63, 0), new Pos(44, 66, 44)));
            Pos corner = new Pos(30, 64, 30); // угол участка, куда заходит перекрёсток
            assertTrue(BuiltHouses.foreign(ow, junction.id(), junction.min(), junction.max(), corner));
            assertFalse(BuiltHouses.hosting(ow, junction.id(), junction.min(), junction.max(), corner));
            // дом внутри благоустройства: плитка под ним — своя
            Pos houseMin = new Pos(50, 63, 50), houseMax = new Pos(70, 90, 60);
            assertFalse(BuiltHouses.foreign(ow, 99, houseMin, houseMax, new Pos(55, 64, 55)));
            assertTrue(BuiltHouses.hosting(ow, 99, houseMin, houseMax, new Pos(55, 64, 55)));
            assertFalse(BuiltHouses.foreign(ow, yard.id(), yard.min(), yard.max(), new Pos(150, 64, 150)), "вне чужих рамок");
        } finally {
            BuiltHouses.unload();
            try (var files = Files.list(dir)) {
                for (Path f : files.toList()) {
                    Files.delete(f);
                }
            }
            Files.delete(dir);
        }
    }

    /** Чанковые корзины: рамка через границу чанка и отрицательные координаты не должны терять клетки. */
    @Test
    void cellLookupsSpanChunkBordersAndNegativeCoordinates() throws Exception {
        Path dir = Files.createTempDirectory("anti-houses");
        try {
            BuiltHouses.load(dir);
            String ow = "minecraft:overworld";
            // рамка лежит в четырёх чанках сразу: -33..-17 по X и Z (чанки -3 и -2)
            BuiltHouses.Entry wide = BuiltHouses.add(new BuiltHouses.Entry(0, ow, "wide", "0,64,0,n",
                    new Pos(-33, 60, -33), new Pos(-17, 70, -17)));
            Pos farCorner = new Pos(-32, 65, -32);
            Pos nearCorner = new Pos(-18, 65, -18);
            assertEquals(wide, BuiltHouses.at(ow, farCorner).orElseThrow(), "клетка в дальнем чанке рамки");
            assertEquals(wide, BuiltHouses.at(ow, nearCorner).orElseThrow(), "клетка в ближнем чанке рамки");
            assertTrue(BuiltHouses.at(ow, new Pos(-16, 65, -16)).isEmpty(), "клетка вне рамки, даже в том же чанке");
            Pos lot = new Pos(200, 64, 200);
            assertTrue(BuiltHouses.foreign(ow, 99, lot, new Pos(210, 64, 210), farCorner));
            assertFalse(BuiltHouses.hosting(ow, 99, lot, new Pos(210, 64, 210), nearCorner));

            BuiltHouses.remove(wide.id());
            assertTrue(BuiltHouses.at(ow, farCorner).isEmpty(), "снятая запись не остаётся в корзине чанка");
            assertFalse(BuiltHouses.foreign(ow, 99, lot, new Pos(210, 64, 210), nearCorner));
        } finally {
            BuiltHouses.unload();
            try (var files = Files.list(dir)) {
                for (Path f : files.toList()) {
                    Files.delete(f);
                }
            }
            Files.delete(dir);
        }
    }
}
