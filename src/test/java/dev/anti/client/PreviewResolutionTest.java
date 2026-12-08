package dev.anti.client;

import dev.anti.config.Variability;
import dev.anti.core.BuildingPlan;
import dev.anti.menu.MenuModel;
import dev.anti.menu.VoxelRenderer;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Разрешение картинки предпросмотра. В 1.21.1 картинка всегда считалась по 2+ пикселя экрана и
 * растягивалась на область билинейным фильтром; в 26.3 {@code DynamicTexture} отдаёт NEAREST-сэмплер,
 * и растянутая картинка превращается в «квадраты». Поэтому превью считается 1:1 к области,
 * а потолок числа лучей (оно считается на процессоре) фиксирован здесь же.
 */
class PreviewResolutionTest {

    /** Типичная область предпросмотра в окне меню (1920x1080, GUI scale 2). */
    private static final int AREA_W = 900;
    private static final int AREA_H = 520;

    @Test
    void previewMatchesScreenAreaOneToOne() {
        int[] size = BuilderScreen.previewSize(AREA_W, AREA_H);
        assertEquals(AREA_W, size[0]);
        assertEquals(AREA_H, size[1]);
    }

    /**
     * Огромная область упирается в бюджет лучей, но картинка всё равно не больше области:
     * растягивания (источник «пикселей») не должно появляться ни при каком размере окна.
     */
    @Test
    void oversizedWindowStaysInsideRayBudgetWithoutUpscaling() {
        int[] size = BuilderScreen.previewSize(3000, 2200);
        assertTrue((long) size[0] * size[1] <= BuilderScreen.PREVIEW_PIXEL_BUDGET,
                "лучей больше бюджета: " + size[0] + "x" + size[1]);
        assertTrue(size[0] <= 3000 && size[1] <= 2200, "картинка крупнее области — снова растягивание");
        // шаг — целое число пикселей экрана, минимально возможное при этом бюджете
        assertEquals(3000 / 3, size[0]);
        assertEquals(2200 / 3, size[1]);
    }

    @Test
    void tinyAreaKeepsTheMinimumTexture() {
        int[] size = BuilderScreen.previewSize(20, 20);
        assertEquals(32, size[0]);
        assertEquals(32, size[1]);
    }

    /** Кадр 1:1 должен оставаться кадром взаимодействия: превью пересобирается на каждое движение мыши. */
    @Test
    void oneToOneFrameIsInteractive() {
        int[] size = BuilderScreen.previewSize(AREA_W, AREA_H);
        MenuModel model = MenuModel.defaults();
        model.variability = Variability.STRICT;
        BuildingPlan plan = model.evaluate(1000).plan();
        VoxelRenderer renderer = VoxelRenderer.of(plan);
        int[] colors = VoxelRenderer.defaultColors();

        renderer.render(size[0], size[1], 30, 20, 1.0, colors, null); // прогрев
        long start = System.nanoTime();
        int[] pixels = renderer.render(size[0], size[1], 30, 20, 1.0, colors, null);
        long millis = (System.nanoTime() - start) / 1_000_000L;

        assertEquals(size[0] * size[1], pixels.length);
        assertTrue(millis < 200, "кадр предпросмотра 1:1 слишком долгий: " + millis + " мс");
    }
}
