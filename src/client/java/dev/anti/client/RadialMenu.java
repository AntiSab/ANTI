package dev.anti.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicReferenceArray;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;

/**
 * Круговое меню выбора по центру экрана: на кольце — плитки вариантов, в каждой картинка (дом с этим вариантом) и название
 * под ней. Наводишь мышь в сторону плитки — она подсвечивается, а в середине кольца крупно её картинка и название; щелчок
 * выбирает. Щелчок в середину, правая кнопка или Escape — закрыть без выбора.
 * <p>
 * Картинки строятся в фоне по одной (у каждой — свой план генератора) и появляются по мере готовности; кольцо считается
 * в текстуру один раз.
 */
final class RadialMenu {
    /** Вариант: название и картинка — ARGB-пиксели квадрата заданной стороны (null — вариант без картинки). */
    record Option(String label, IntFunction<int[]> picture) {}

    /** Картинки строятся параллельно: каждая — свой план генератора, а процессор игры обычно многоядерный. */
    private static final ExecutorService WORKER = Executors.newFixedThreadPool(
            Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors() - 2)), r -> {
                Thread t = new Thread(r, "anti-radial-previews");
                t.setDaemon(true);
                t.setPriority(Thread.MIN_PRIORITY);
                return t;
            });

    private static final int SECTOR_A = 0xD82A1850;
    private static final int SECTOR_B = 0xD8221343;
    private static final int SECTOR_CURRENT = 0xE04A2C8C;
    private static final int DIVIDER = 0xFF6A45B8;
    private static final int RIM = 0xFFB48CFF;
    private static final int CENTER = 0xF0120A22;
    /** Высота подписи под плиткой. */
    private static final int LABEL_H = 11;

    private final String title;
    private final List<Option> options;
    private final int current;
    private final IntConsumer onPick;
    private final int cx, cy;
    /** Радиус, на котором стоят середины плиток; сторона плитки; внутренний и внешний радиусы кольца. */
    private final int r, tile, ri, ro;
    private final int picturePx;
    private final Preview3D ring = new Preview3D("radial_ring");
    private final Preview3D[] pictures;
    /** Готовые картинки из фонового потока; FAILED — картинки нет (план не строится или вариант без картинки). */
    private final AtomicReferenceArray<int[]> ready;
    private final boolean[] uploaded;
    private static final int[] FAILED = new int[0];
    private final List<Future<?>> jobs = new ArrayList<>();
    private int hovered = -1;

    RadialMenu(String title, List<Option> options, int current, int screenW, int screenH, IntConsumer onPick) {
        this.title = title;
        this.options = options;
        this.current = current;
        this.onPick = onPick;
        int n = Math.max(1, options.size());
        int half = Math.min(screenW, screenH) / 2;
        // колесо во всю высоту экрана; сторона плитки — сколько помещается по кругу без нахлёста, но не больше 84
        int s = (int) Math.max(22, Math.min(84, Math.min(2 * Math.PI * (half - 56) / n - 16, half / 3.2)));
        int maxR = half - s / 2 - LABEL_H - 6;
        this.tile = s;
        this.r = maxR;
        this.ri = Math.max(20, r - s / 2 - 10);
        this.ro = r + s / 2 + LABEL_H + 4;
        this.cx = screenW / 2;
        this.cy = screenH / 2;
        Minecraft mc = Minecraft.getInstance();
        int scale = Math.max(1, mc.getWindow().getGuiScale());
        // картинка крупнее плитки: в середине кольца она показывается увеличенной
        this.picturePx = Math.max(48, Math.min(224, Math.max(tile, (int) (ri * 1.2)) * scale));
        this.pictures = new Preview3D[options.size()];
        this.ready = new AtomicReferenceArray<>(options.size());
        this.uploaded = new boolean[options.size()];
        for (int i = 0; i < options.size(); i++) {
            pictures[i] = new Preview3D("radial_" + i);
            IntFunction<int[]> picture = options.get(i).picture();
            if (picture == null) {
                ready.set(i, FAILED);
                continue;
            }
            final int k = i;
            jobs.add(WORKER.submit(() -> {
                try {
                    int[] px = picture.apply(picturePx);
                    ready.set(k, px == null ? FAILED : px);
                } catch (RuntimeException e) {
                    ready.set(k, FAILED);
                }
            }));
        }
    }

    private double step() {
        return 2 * Math.PI / Math.max(1, options.size());
    }

    /** Угол от верха по часовой стрелке, 0…2π. */
    private static double angle(double dx, double dy) {
        double a = Math.atan2(dx, -dy);
        return a < 0 ? a + 2 * Math.PI : a;
    }

    /** Сектор в направлении (dx, dy): сектор 0 — вверху. */
    private int sectorAt(double dx, double dy) {
        double a = angle(dx, dy) + step() / 2;
        return (int) Math.floor((a % (2 * Math.PI)) / step()) % options.size();
    }

    /** Вариант под курсором: в сторону сектора от края середины и до чуть дальше кольца; в середине — ничего. */
    int indexAt(double mx, double my) {
        double dx = mx - cx, dy = my - cy, dist = Math.hypot(dx, dy);
        if (dist < ri * 0.75 || dist > ro + 60) {
            return -1;
        }
        return sectorAt(dx, dy);
    }

    /** Щелчок: выбранный вариант применяется; в любом случае меню закрывается. */
    boolean click(double mx, double my) {
        int i = indexAt(mx, my);
        if (i >= 0) {
            onPick.accept(i);
        }
        return true;
    }

    private int tileX(int i) {
        return cx + (int) Math.round(Math.sin(i * step()) * r) - tile / 2;
    }

    private int tileY(int i) {
        return cy - (int) Math.round(Math.cos(i * step()) * r) - (tile + LABEL_H) / 2;
    }

    void render(GuiGraphics ctx, Font font, int mouseX, int mouseY) {
        Minecraft mc = Minecraft.getInstance();
        hovered = indexAt(mouseX, mouseY);
        if (!ring.ready()) {
            int scale = Math.min(2, Math.max(1, mc.getWindow().getGuiScale()));
            int px = 2 * (ro + 2) * scale;
            ring.update(mc, px, px, ringPixels(px, scale));
        }
        ring.draw(ctx, cx - ro - 2, cy - ro - 2, 2 * (ro + 2), 2 * (ro + 2));
        for (int i = 0; i < options.size(); i++) {
            int[] done = ready.get(i);
            if (done != null && done != FAILED && !uploaded[i]) {
                pictures[i].update(mc, picturePx, picturePx, done);
                uploaded[i] = true;
            }
            int x = tileX(i), y = tileY(i);
            Theme.button(ctx, x - 2, y - 2, tile + 4, tile + 4, i == hovered, i == current && i != hovered, true);
            if (i == hovered) {
                ctx.renderOutline(x - 3, y - 3, tile + 6, tile + 6, 0xFFFFFFFF);
            }
            if (uploaded[i] && pictures[i].ready()) {
                pictures[i].draw(ctx, x, y, tile, tile);
            } else if (done != FAILED) {
                // картинка ещё строится: три точки
                int dots = (int) (System.currentTimeMillis() / 300 % 4);
                ctx.drawString(font, ".".repeat(dots), x + tile / 2 - 5, y + tile / 2 - 4, Theme.TEXT_DIM, false);
            } else {
                Theme.label(ctx, dev.anti.lang.Lang.lit(options.get(i).label()), x - 2, y, tile + 4, tile, Theme.TEXT);
            }
            String label = options.get(i).label();
            // подпись — во всю ширину между соседними плитками
            int lw = (int) Math.max(tile + 8, Math.min(150, 2 * Math.PI * r / options.size() - 6));
            int color = i == hovered ? 0xFFFFFFFF : i == current ? Theme.ACCENT_LIGHT : Theme.TEXT_DIM;
            Theme.label(ctx, dev.anti.lang.Lang.lit(label), x + tile / 2 - lw / 2, y + tile + 3, lw, 9, color);
        }
        // середина: крупно картинка и название наведённого варианта, иначе — заголовок
        int show = hovered >= 0 ? hovered : -1;
        if (show >= 0 && uploaded[show] && pictures[show].ready()) {
            int size = (int) (ri * 1.15);
            pictures[show].draw(ctx, cx - size / 2, cy - size / 2 - 8, size, size);
        }
        String middle = show >= 0 ? options.get(show).label() : title;
        List<FormattedCharSequence> lines = font.split(dev.anti.lang.Lang.lit(middle), Math.max(40, ri * 2 - 16));
        int ty = show >= 0 && uploaded[show] ? cy + (int) (ri * 0.575) - 2 : cy - lines.size() * 5;
        for (FormattedCharSequence line : lines) {
            ctx.drawString(font, line, cx - font.width(line) / 2, ty, show >= 0 ? 0xFFFFFFFF : Theme.ACCENT_LIGHT, true);
            ty += 10;
        }
        if (show < 0) {
            String hint = dev.anti.lang.Lang.tr("наведите и щёлкните");
            ctx.drawString(font, hint, cx - font.width(hint) / 2, ty + 2, Theme.TEXT_OFF, false);
        }
    }

    /** Кольцо: секторы с разделителями, сектор текущего варианта светлее, ободки; середина — тёмный круг. */
    private int[] ringPixels(int px, int scale) {
        int[] out = new int[px * px];
        double c = px / 2.0;
        double outer = ro * scale, inner = ri * scale;
        double step = step();
        for (int y = 0; y < px; y++) {
            for (int x = 0; x < px; x++) {
                double dx = x + 0.5 - c, dy = y + 0.5 - c, d = Math.hypot(dx, dy);
                if (d > outer + 1) {
                    continue;
                }
                int color;
                if (d < inner) {
                    color = inner - d < scale * 1.5 ? RIM : CENTER;
                } else if (outer - d < scale * 1.5) {
                    color = RIM;
                } else {
                    int s = sectorAt(dx, dy);
                    double off = (angle(dx, dy) + step / 2) % step;
                    double toBorder = Math.min(off, step - off) * d;
                    if (options.size() > 1 && toBorder < scale * 0.7) {
                        color = DIVIDER;
                    } else if (s == current) {
                        color = SECTOR_CURRENT;
                    } else {
                        color = s % 2 == 0 ? SECTOR_A : SECTOR_B;
                    }
                }
                double edge = Math.max(0, Math.min(1, outer + 1 - d));
                int alpha = (int) ((color >>> 24) * edge);
                out[y * px + x] = alpha << 24 | (color & 0x00FFFFFF);
            }
        }
        return out;
    }

    void close(Minecraft mc) {
        for (Future<?> job : jobs) {
            job.cancel(false);
        }
        ring.close(mc);
        for (Preview3D p : pictures) {
            p.close(mc);
        }
    }
}
