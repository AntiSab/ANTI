package dev.anti.client;

import dev.anti.transport.VehicleModel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicReferenceArray;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntFunction;

/**
 * Выбор машины шахматкой: плитки в несколько рядов, в каждой — картинка машины (в выбранных тоне и цвете) и подпись. Первая
 * плитка — «по seed». Колесо мыши листает ряды, щелчок по плитке выбирает и возвращает в меню. Картинки строятся в фоне и
 * только для тех рядов, что видны.
 */
final class VehicleGridScreen extends Screen {
    private static final int MAX_TILE = 92;
    private static final int MIN_TILE = 48;
    /** Рядов плиток на экране: столько помещается всегда, плитки подгоняются по высоте. */
    private static final int ROWS = 4;
    private static final int LABEL_H = 22;
    private static final int GAP = 8;
    private static final int TOP = 30;

    private static final ExecutorService WORKER = Executors.newFixedThreadPool(
            Math.max(1, Math.min(3, Runtime.getRuntime().availableProcessors() - 2)), r -> {
                Thread t = new Thread(r, "anti-vehicle-previews");
                t.setDaemon(true);
                t.setPriority(Thread.MIN_PRIORITY);
                return t;
            });
    private static final int[] FAILED = new int[0];

    private final Screen parent;
    private final String heading;
    private final List<VehicleModel> models;
    private final String current;
    private final Function<VehicleModel, IntFunction<int[]>> painter;
    private final Function<VehicleModel, String> caption;
    private final Consumer<String> onChoose;
    private Preview3D[] pictures;
    private AtomicReferenceArray<int[]> ready;
    private boolean[] requested;
    private boolean[] uploaded;
    private final List<Future<?>> jobs = new ArrayList<>();
    private int tile = MAX_TILE;
    private int pixels;
    private int cols = 1;
    private int firstRow;
    private int hovered = -1;

    /**
     * @param painter готовит картинку на потоке экрана (спрайты блоков берутся с атласа только здесь) и возвращает задачу, которая
     *                в фоновом потоке рисует картинку заданной стороны в пикселях
     * @param current номер выбранного образца или пусто («по seed»)
     * @param onChoose получает номер образца, пусто — «по seed»
     */
    VehicleGridScreen(Screen parent, String heading, List<VehicleModel> models, String current,
                      Function<VehicleModel, IntFunction<int[]>> painter, Function<VehicleModel, String> caption,
                      Consumer<String> onChoose) {
        super(dev.anti.lang.Lang.lit(heading));
        this.parent = parent;
        this.heading = heading;
        this.models = models;
        this.current = current;
        this.painter = painter;
        this.caption = caption;
        this.onChoose = onChoose;
    }

    /** Плиток всего: «по seed» и по одной на машину. */
    private int count() {
        return models.size() + 1;
    }

    @Override
    protected void init() {
        // плитки такого размера, чтобы по высоте помещалось ROWS рядов
        tile = Math.max(MIN_TILE, Math.min(MAX_TILE, (height - TOP - 34 + GAP) / ROWS - GAP - LABEL_H));
        cols = Math.max(1, (width - 24 + GAP) / (tile + GAP));
        int scale = Math.max(1, Minecraft.getInstance().getWindow().getGuiScale());
        pixels = tile * scale;
        closePictures();
        pictures = new Preview3D[count()];
        ready = new AtomicReferenceArray<>(count());
        requested = new boolean[count()];
        uploaded = new boolean[count()];
        for (int i = 0; i < count(); i++) {
            pictures[i] = new Preview3D("vehicle_tile_" + i);
        }
        firstRow = Math.max(0, Math.min(firstRow, maxFirstRow()));
        addRenderableWidget(Button.builder(dev.anti.lang.Lang.lit("Назад"), b -> onClose()).bounds(12, height - 26, width - 24, 20).build());
    }

    private int rowsVisible() {
        return Math.max(1, (height - TOP - 34 + GAP) / (tile + LABEL_H + GAP));
    }

    private int totalRows() {
        return (count() + cols - 1) / cols;
    }

    private int maxFirstRow() {
        return Math.max(0, totalRows() - rowsVisible());
    }

    private int gridLeft() {
        return (width - (cols * (tile + GAP) - GAP)) / 2;
    }

    private int tileX(int i) {
        return gridLeft() + (i % cols) * (tile + GAP);
    }

    private int tileY(int i) {
        return TOP + (i / cols - firstRow) * (tile + LABEL_H + GAP);
    }

    private boolean visible(int i) {
        int row = i / cols;
        return row >= firstRow && row < firstRow + rowsVisible();
    }

    private int tileAt(double mx, double my) {
        for (int i = 0; i < count(); i++) {
            if (visible(i) && mx >= tileX(i) && mx < tileX(i) + tile && my >= tileY(i) && my < tileY(i) + tile + LABEL_H) {
                return i;
            }
        }
        return -1;
    }

    private void request(int i) {
        if (i == 0 || requested[i]) {
            return;
        }
        requested[i] = true;
        IntFunction<int[]> task;
        try {
            task = painter.apply(models.get(i - 1));
        } catch (RuntimeException e) {
            ready.set(i, FAILED);
            return;
        }
        jobs.add(WORKER.submit(() -> {
            try {
                int[] px = task.apply(pixels);
                ready.set(i, px == null ? FAILED : px);
            } catch (RuntimeException e) {
                ready.set(i, FAILED);
            }
        }));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        ctx.fill(0, 0, width, height, 0xD0000000);
        super.extractRenderState(ctx, mouseX, mouseY, delta);
        Minecraft mc = Minecraft.getInstance();
        ctx.text(font, dev.anti.lang.Lang.lit(heading + ": щёлкните по машине, колесо мыши листает."), 12, 12, 0xFFFFFFFF, false);
        hovered = tileAt(mouseX, mouseY);
        for (int i = 0; i < count(); i++) {
            if (!visible(i)) {
                continue;
            }
            request(i);
            int[] done = ready.get(i);
            if (done != null && done != FAILED && !uploaded[i]) {
                pictures[i].update(mc, pixels, pixels, done);
                uploaded[i] = true;
            }
            int x = tileX(i), y = tileY(i);
            boolean chosen = i == 0 ? current.isEmpty() : models.get(i - 1).id().equals(current);
            Theme.button(ctx, x, y, tile, tile + LABEL_H, i == hovered, chosen && i != hovered, true);
            if (i == hovered) {
                ctx.outline(x - 1, y - 1, tile + 2, tile + LABEL_H + 2, 0xFFFFFFFF);
            }
            if (i == 0) {
                Theme.label(ctx, dev.anti.lang.Lang.lit("по seed"), x, y, tile, tile, Theme.TEXT);
            } else if (uploaded[i] && pictures[i].ready()) {
                pictures[i].draw(ctx, x, y, tile, tile);
            } else if (done != FAILED) {
                int dots = (int) (System.currentTimeMillis() / 300 % 4);
                ctx.text(font, ".".repeat(dots), x + tile / 2 - 5, y + tile / 2 - 4, Theme.TEXT_DIM, false);
            }
            if (i > 0) {
                VehicleModel m = models.get(i - 1);
                Theme.label(ctx, dev.anti.lang.Lang.lit(m.label()), x, y + tile - 1, tile, 10, i == hovered ? 0xFFFFFFFF : Theme.TEXT);
                Theme.label(ctx, dev.anti.lang.Lang.lit(caption.apply(m)), x, y + tile + 9, tile, 10, Theme.TEXT_DIM);
            }
        }
        if (totalRows() > rowsVisible()) {
            String pages = (firstRow + 1) + "–" + Math.min(totalRows(), firstRow + rowsVisible()) + " / " + totalRows();
            ctx.text(font, pages, width - 12 - font.width(pages), 12, Theme.TEXT_DIM, false);
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == ScrollList.PRIMARY_BUTTON) {
            int i = tileAt(event.x(), event.y());
            if (i >= 0) {
                onChoose.accept(i == 0 ? "" : models.get(i - 1).id());
                minecraft.gui.setScreen(parent);
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        double amount = ScrollList.wheelAmount(verticalAmount);
        if (amount != 0) {
            firstRow = Math.max(0, Math.min(maxFirstRow(), firstRow + (amount > 0 ? -1 : 1)));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, amount);
    }

    private void closePictures() {
        for (Future<?> job : jobs) {
            job.cancel(false);
        }
        jobs.clear();
        if (pictures != null && minecraft != null) {
            for (Preview3D p : pictures) {
                p.close(minecraft);
            }
        }
    }

    @Override
    public void removed() {
        closePictures();
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(parent);
    }
}
