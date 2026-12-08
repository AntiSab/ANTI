package dev.anti.menu;

import dev.anti.config.BalconyPattern;
import dev.anti.config.Variability;
import dev.anti.core.BuildingPlan;
import dev.anti.core.Role;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class VoxelRendererTest {
    private static final int SIZE = 160;

    private static BuildingPlan plan(MenuModel m) {
        return m.evaluate(1000).plan();
    }

    private static BuildingPlan housePlan() {
        MenuModel m = MenuModel.defaults();
        m.variability = Variability.STRICT;
        return plan(m);
    }

    /** Цвета, различимые после затенения: роль отличается своим каналом, остальные — серые. */
    private static int[] markerColors() {
        int[] c = new int[Role.values().length];
        Arrays.fill(c, 0xFF808080);
        c[Role.DOOR.ordinal()] = 0xFFFF0000;       // только красный
        c[Role.WINDOW.ordinal()] = 0xFF00FF00;     // только зелёный
        c[Role.ROOF_STAIRS.ordinal()] = 0xFF0000FF; // только синий
        return c;
    }

    /** Одна и та же 16x16 текстура (вместе с её альфа-каналом) для всех ролей. */
    private static int[][] allRoleTexture(int argb) {
        int[][] textures = new int[Role.values().length][];
        int[] texel = new int[16 * 16];
        Arrays.fill(texel, argb);
        for (Role role : Role.values()) {
            textures[role.ordinal()] = texel;
        }
        return textures;
    }



    private static int count(int[] px, int channelMask) {
        int n = 0;
        for (int p : px) {
            if ((p >>> 24) != 0xFF) {
                continue;
            }
            int r = (p >> 16) & 0xFF;
            int g = (p >> 8) & 0xFF;
            int b = p & 0xFF;
            boolean isRed = g == 0 && b == 0 && r > 0;
            boolean isGreen = r == 0 && b == 0 && g > 0;
            boolean isBlue = r == 0 && g == 0 && b > 0;
            if (((channelMask & 1) != 0 && isRed) || ((channelMask & 2) != 0 && isGreen) || ((channelMask & 4) != 0 && isBlue)) {
                n++;
            }
        }
        return n;
    }

    private static int opaque(int[] px) {
        int n = 0;
        for (int p : px) {
            if ((p >>> 24) == 0xFF) {
                n++;
            }
        }
        return n;
    }

    @Test
    void frontViewShowsTheDoorAndWindowsButTheBackDoesNot() {
        VoxelRenderer r = VoxelRenderer.of(housePlan());
        int[] front = r.render(SIZE, 0, 5, 1.0, markerColors());
        int[] back = r.render(SIZE, 180, 5, 1.0, markerColors());
        assertTrue(count(front, 1) > 0, "на фасаде нет двери");
        assertTrue(count(front, 2) > 0, "на фасаде нет окон");
        assertEquals(0, count(back, 1), "дверь видна с задней стороны");
        assertTrue(count(back, 2) > 0, "на задней стене нет окон");
    }

    @Test
    void topViewIsMostlyRoofAndTheBackgroundIsTransparent() {
        VoxelRenderer r = VoxelRenderer.of(housePlan());
        int[] top = r.render(SIZE, 0, 89, 1.0, markerColors());
        int roof = count(top, 4);
        assertTrue(roof * 100 > opaque(top) * 60, roof + " из " + opaque(top));
        assertEquals(0, top[0] >>> 24, "угол изображения должен быть прозрачным");
        assertEquals(0xFF, top[(SIZE / 2) * SIZE + SIZE / 2] >>> 24, "центр изображения — дом");
    }

    @Test
    void rotationChangesTheImageAndAFullTurnIsIdentity() {
        VoxelRenderer r = VoxelRenderer.of(housePlan());
        int[] colors = VoxelRenderer.defaultColors();
        int[] a = r.render(SIZE, 30, 25, 1.0, colors);
        assertArrayEquals(a, r.render(SIZE, 390, 25, 1.0, colors));
        assertFalse(Arrays.equals(a, r.render(SIZE, 120, 25, 1.0, colors)));
        assertFalse(Arrays.equals(a, r.render(SIZE, 30, 60, 1.0, colors)));
    }

    @Test
    void zoomEnlargesTheHouseAndIsClamped() {
        VoxelRenderer r = VoxelRenderer.of(housePlan());
        int[] colors = VoxelRenderer.defaultColors();
        int normal = opaque(r.render(SIZE, 30, 25, 1.0, colors));
        int near = opaque(r.render(SIZE, 30, 25, 1.8, colors));
        int far = opaque(r.render(SIZE, 30, 25, 0.6, colors));
        assertTrue(near > normal && normal > far, far + " " + normal + " " + near);
        assertEquals(VoxelRenderer.MAX_ZOOM, VoxelRenderer.clampZoom(100));
        assertEquals(VoxelRenderer.MIN_ZOOM, VoxelRenderer.clampZoom(0));
        assertEquals(VoxelRenderer.MAX_PITCH, VoxelRenderer.clampPitch(500));
        assertEquals(VoxelRenderer.MIN_PITCH, VoxelRenderer.clampPitch(-500));
    }

    @Test
    void facesAreShadedDifferentlySoTheShapeIsReadable() {
        VoxelRenderer r = VoxelRenderer.of(housePlan());
        int[] uniform = new int[Role.values().length];
        Arrays.fill(uniform, 0xFFC8C8C8);
        Set<Integer> shades = new HashSet<>();
        for (int p : r.render(SIZE, 35, 30, 1.0, uniform)) {
            if ((p >>> 24) == 0xFF) {
                shades.add(p & 0xFF);
            }
        }
        assertTrue(shades.size() >= 4, "слишком мало оттенков граней: " + shades);
    }

    @Test
    void paletteColoursAreUsedAndDeterministic() {
        VoxelRenderer r = VoxelRenderer.of(housePlan());
        int[] custom = VoxelRenderer.defaultColors();
        custom[Role.FACADE_PRIMARY.ordinal()] = 0xFFB03030;
        int[] defaults = r.render(SIZE, 20, 20, 1.0, VoxelRenderer.defaultColors());
        int[] painted = r.render(SIZE, 20, 20, 1.0, custom);
        assertFalse(Arrays.equals(defaults, painted));
        assertArrayEquals(painted, r.render(SIZE, 20, 20, 1.0, custom));
    }

    @Test
    void balconiesAreVisibleFromTheFront() {
        MenuModel m = MenuModel.defaults();
        m.variability = Variability.STRICT;
        m.floors = 3;
        m.depth = 14;
        m.balconies = BalconyPattern.ALL;
        m.balconyChance = 100;
        int[] colors = markerColors();
        colors[Role.BALCONY_DOOR.ordinal()] = 0xFFFF0000;
        int[] img = VoxelRenderer.of(plan(m)).render(SIZE, 0, 10, 1.0, colors);
        assertTrue(count(img, 1) > 50, "балконные двери не видны: " + count(img, 1));
    }

    @Test
    void emptyPlanGivesAFullyTransparentImageAndRenderingIsFast() {
        BuildingPlan empty = new BuildingPlan(4, 4, 4, List.of(), new dev.anti.core.Pos(0, 0, 0),
                dev.anti.core.Facing.SOUTH, 0);
        assertEquals(0, opaque(VoxelRenderer.of(empty).render(64, 10, 10, 1.0, VoxelRenderer.defaultColors())));

        MenuModel big = MenuModel.defaults();
        big.width = 40;
        big.depth = 40;
        big.floors = 3;
        VoxelRenderer r = VoxelRenderer.of(plan(big));
        r.render(SIZE, 0, 20, 1.0, VoxelRenderer.defaultColors()); // прогрев
        long t0 = System.nanoTime();
        r.render(192, 45, 30, 1.0, VoxelRenderer.defaultColors());
        long ms = (System.nanoTime() - t0) / 1_000_000;
        assertTrue(ms < 2000, "кадр 192×192 строится слишком долго: " + ms + " мс");
    }

    @Test
    void opaqueTextureReplacesTheRoleColours() {
        VoxelRenderer r = VoxelRenderer.of(housePlan());
        int[] img = r.render(SIZE, 0, 5, 1.0, markerColors(), allRoleTexture(0xFFFF0000));
        assertTrue(count(img, 1) > 0, "непрозрачная текстура не попала в кадр");
        assertEquals(0, count(img, 2), "окна должны быть крашены текстурой, а не цветом роли");
    }

    @Test
    void fullyTransparentTexelFallsBackToRoleColour() {
        VoxelRenderer r = VoxelRenderer.of(housePlan());
        int[] base = r.render(SIZE, 0, 5, 1.0, markerColors());
        // Так было до правки: альфа спрайта терялась, и все прозрачные тексели (стекло, решётки,
        // двери) становились чёрными квадратами вместо цвета роли.
        int[] img = r.render(SIZE, 0, 5, 1.0, markerColors(), allRoleTexture(0x00FF0000));
        assertArrayEquals(base, img, "полностью прозрачная текстура обязана давать ровно картинку без текстур");
    }

    @Test
    void halfTransparentTexelKeepsBothColours() {
        VoxelRenderer r = VoxelRenderer.of(housePlan());
        int[] grey = new int[Role.values().length];
        Arrays.fill(grey, 0xFFC8C8C8); // цвет роли со всеми живыми каналами: смешиваем именно с ним
        int[] img = r.render(SIZE, 0, 5, 1.0, grey, allRoleTexture(0x800000FF));
        boolean allColoursLive = true;
        for (int p : img) {
            if ((p >>> 24) != 0xFF) {
                continue;
            }
            int red = (p >> 16) & 0xFF;
            int green = (p >> 8) & 0xFF;
            int blue = p & 0xFF;
            // и цвет роли (красный/зелёный/синий), и текстура (синий) должны остаться в канале:
            // чёрный пиксель означает, что альфа-канал текстуры снова проигнорирован
            if (blue == 0 || red == 0 || green == 0) {
                allColoursLive = false;
                break;
            }
        }
        assertTrue(allColoursLive, "полупрозрачный тексель обязан смешивать цвет роли с текстурой: "
                + "игнорирование альфа-канала даёт чёрные пиксели");
    }
    @Test
    void theTurntableStandsUnderTheHouseAndTurnsWithIt() {
        VoxelRenderer r = VoxelRenderer.of(housePlan());
        int[] colors = VoxelRenderer.defaultColors();
        VoxelRenderer.Style table = new VoxelRenderer.Style(true, false);
        int[] plain = r.render(SIZE, SIZE, 30, 25, 1.0, colors, null);
        int[] onTable = r.render(SIZE, SIZE, 30, 25, 1.0, colors, null, table);
        assertTrue(opaque(onTable) > opaque(plain), "стол добавляет пиксели вокруг дома");
        // нижние строки картинки — стол, его нет без стола
        int lowPlain = 0, lowTable = 0;
        for (int y = SIZE * 3 / 4; y < SIZE; y++) {
            for (int x = 0; x < SIZE; x++) {
                lowPlain += plain[y * SIZE + x] != 0 ? 1 : 0;
                lowTable += onTable[y * SIZE + x] != 0 ? 1 : 0;
            }
        }
        assertTrue(lowTable > lowPlain, "под домом стол");
        assertFalse(Arrays.equals(onTable, r.render(SIZE, SIZE, 50, 25, 1.0, colors, null, table)), "узор стола поворачивается");
        assertArrayEquals(plain, r.render(SIZE, SIZE, 30, 25, 1.0, colors, null, VoxelRenderer.Style.PLAIN));
    }

    @Test
    void hologramIsTranslucentPurpleWithBrightEdges() {
        VoxelRenderer r = VoxelRenderer.of(housePlan());
        int[] holo = r.render(SIZE, SIZE, 30, 25, 1.0, VoxelRenderer.defaultColors(), null, new VoxelRenderer.Style(false, true));
        int translucent = 0, edges = 0;
        for (int c : holo) {
            if (c == 0) {
                continue;
            }
            int a = c >>> 24, red = (c >> 16) & 0xFF, blue = c & 0xFF;
            assertTrue(blue >= red, "фиолетовый: синего не меньше красного " + Integer.toHexString(c));
            if (a < 0xFF) {
                translucent++;
            } else {
                edges++;
            }
        }
        assertTrue(translucent > edges, "грани полупрозрачные, рёбер меньше: " + translucent + " / " + edges);
        assertTrue(edges > 0, "яркие рёбра по силуэту");
    }
}
