package dev.anti.client;

import dev.anti.core.BlockOp;
import dev.anti.core.Facing;
import dev.anti.core.Pos;
import dev.anti.core.Role;
import dev.anti.core.Variant;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Сетка голограммы: наружные грани и контур без сетки по блокам на ровных плоскостях. */
class HologramMeshTest {
    private static BlockOp block(int x, int y, int z) {
        return new BlockOp(new Pos(x, y, z), Role.STRUCTURE, Facing.NORTH, Variant.NONE);
    }

    @Test
    void singleBlockIsACube() {
        HologramMesh m = HologramMesh.of(List.of(block(1000, 64, -2000)));
        assertEquals(new Pos(1000, 64, -2000), m.base);
        assertEquals(1, m.blocks);
        assertEquals(6, m.faceCount());
        assertEquals(12, m.lineCount());
    }

    @Test
    void flatWallHasOnlyItsOutline() {
        List<BlockOp> ops = new ArrayList<>();
        for (int x = 0; x < 4; x++) {
            for (int y = 0; y < 3; y++) {
                ops.add(block(x, y, 0));
            }
        }
        HologramMesh m = HologramMesh.of(ops);
        assertEquals(12, m.blocks);
        assertEquals(2 * 12 + 2 * 4 + 2 * 3, m.faceCount());
        // только 12 рёбер параллелепипеда (по единичным отрезкам: 4×4 + 4×3 + 4×1), без линий между блоками
        assertEquals(4 * 4 + 4 * 3 + 4 * 1, m.lineCount());
    }

    @Test
    void innerCornerOfAnLShapeIsDrawnOnce() {
        HologramMesh m = HologramMesh.of(List.of(block(0, 0, 0), block(1, 0, 0), block(0, 0, 1)));
        // контур L-фигуры: 6 вертикальных рёбер (в том числе внутренний угол) и периметр из 8 единичных отрезков
        // по низу и столько же по верху
        assertEquals(6 + 8 + 8, m.lineCount());
    }

    @Test
    void airAfterABlockRemovesIt() {
        BlockOp air = new BlockOp(new Pos(1, 0, 0), Role.AIR, Facing.NORTH, Variant.NONE);
        HologramMesh m = HologramMesh.of(List.of(block(0, 0, 0), block(1, 0, 0), air));
        assertEquals(1, m.blocks);
        assertEquals(6, m.faceCount());
    }

    @Test
    void onlyAirGivesAnEmptyMesh() {
        HologramMesh m = HologramMesh.of(List.of(new BlockOp(new Pos(0, 0, 0), Role.AIR, Facing.NORTH, Variant.NONE)));
        assertEquals(0, m.faceCount());
        assertEquals(0, m.lineCount());
    }

    @Test
    void insideOfAClosedBoxIsNotDrawn() {
        // коробка 5×5×5 со стенами в блок, внутри комната и «мебель» — блок посередине
        List<BlockOp> ops = new ArrayList<>();
        for (int x = 0; x < 5; x++) {
            for (int y = 0; y < 5; y++) {
                for (int z = 0; z < 5; z++) {
                    boolean wall = x == 0 || y == 0 || z == 0 || x == 4 || y == 4 || z == 4;
                    if (wall || x == 2 && y == 1 && z == 2) {
                        ops.add(block(x, y, z));
                    }
                }
            }
        }
        HologramMesh m = HologramMesh.of(ops);
        assertEquals(6 * 25, m.faceCount(), "только наружные грани коробки");
        assertEquals(12 * 5, m.lineCount(), "только рёбра коробки");
    }

    @Test
    void blockBehindAnotherAlongEveryAxisIsHidden() {
        // крест из 7 блоков: центральный закрыт со всех сторон, у лучей видны только торцы и бока
        List<BlockOp> ops = new ArrayList<>(List.of(block(1, 1, 1)));
        for (int[] d : new int[][] {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}}) {
            ops.add(block(1 + d[0], 1 + d[1], 1 + d[2]));
        }
        HologramMesh m = HologramMesh.of(ops);
        assertEquals(6 * 5, m.faceCount());
    }

    @Test
    void coarseMeshMergesBlocksIntoCubes() {
        // стена 4×4×1: полная — 4·4 граней спереди и сзади и 4·4 по краям, упрощённая из кубов 2 — четыре куба в ряд по 2×2
        List<BlockOp> ops = new ArrayList<>();
        for (int x = 0; x < 4; x++) {
            for (int y = 0; y < 4; y++) {
                ops.add(block(10 + x, 64 + y, 5));
            }
        }
        HologramMesh full = HologramMesh.of(ops);
        HologramMesh coarse = HologramMesh.of(ops, 2);
        assertEquals(2 * 16 + 4 * 4, full.faceCount());
        assertEquals(2 * 4 + 4 * 2, coarse.faceCount(), "кубы 2×2×2: спереди и сзади по 4, по краям по 2");
        assertEquals(new Pos(10, 64, 5), coarse.base, "нижний угол тот же");
        assertEquals(16, coarse.blocks);
        float maxX = 0;
        for (int i = 0; i < coarse.faces.length; i += 3) {
            maxX = Math.max(maxX, coarse.faces[i]);
        }
        assertEquals(4, maxX, 0.01, "грани кубов в блоках мира: стена шириной 4");
    }

    @Test
    void outlineIsOneBoxAndArrowPointsIntoTheHouse() {
        HologramMesh box = HologramMesh.outline(new Pos(0, 60, 0), new Pos(19, 79, 9));
        assertEquals(6, box.faceCount());
        assertEquals(12, box.lineCount());
        assertEquals(20, box.sizeX);
        HologramMesh arrow = HologramMesh.arrow(new Pos(5, 61, 5), Facing.NORTH);
        assertEquals(0, arrow.faceCount());
        assertEquals(3, arrow.lineCount());
        // древко: из клетки перед входом на север (к дому), острие — z меньше хвоста
        assertTrue(arrow.lines[5] < arrow.lines[2]);
    }
}
