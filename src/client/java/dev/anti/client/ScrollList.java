package dev.anti.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.List;

/** Простой прокручиваемый список со ступенчатым выбором: без зависимости от виджетов списков Minecraft. */
final class ScrollList<T> {
    interface Row<T> {
        void draw(GuiGraphicsExtractor ctx, Font font, T item, int x, int y, int w, int h,
                  boolean selected, boolean hovered, int mouseX, int mouseY);
    }

    /**
     * Левая кнопка мыши. В 26.3 нумерация SDL: 1 — левая, 2 — правая, 3 — средняя; в 1.21.1 (LWJGL)
     * левая была 0. Ваниль 26.3 сверяется с 1 ({@code AbstractWidget#mouseClicked},
     * {@code ContainerEventHandler}). Все наши проверки кнопок обязаны брать эту константу —
     * сравнение с 0 молча выключает весь ручной выбор в списках.
     */
    static final int PRIMARY_BUTTON = 1;

    /**
     * Направление колеса. В 26.3 его отдаёт SDL3, и на этой системе (Plasma 6/Wayland, игра под
     * XWayland — см. лог «falling back to XWayland») колесо приходит в обратную сторону относительно
     * ванильной конвенции «scrollY &gt; 0 = прокрутка вверх» ({@code AbstractScrollArea#mouseScrolled},
     * {@code CycleButton#mouseScrolled}); в 1.21.1 LWJGL читал кнопки 4/5 и выдавал прямую. Проверено
     * запуском: без разворота колесо прокручивает список и зумит превью наперекосяк.
     * Set false — если игра начнёт отдавать обычное направление.
     */
    static final boolean WHEEL_INVERTED = false;

    /**
     * Перевод «сырой» дельты колеса 26.3 в конвенцию мода (вверх = положительно). Применяется один раз
     * в каждом экране: и к своим спискам, и к super, чтобы в одном окне свои списки и ванильные
     * виджеты не крутились в разные стороны.
     */
    static double wheelAmount(double verticalAmount) {
        return WHEEL_INVERTED ? -verticalAmount : verticalAmount;
    }

    private final int rowHeight;
    private final Row<T> row;
    private int x;
    private int y;
    private int w;
    private int h;
    private List<T> items = List.of();
    private int scroll;
    int selected = -1;

    ScrollList(int rowHeight, Row<T> row) {
        this.rowHeight = rowHeight;
        this.row = row;
    }

    void setBounds(int x, int y, int w, int h) {
        this.x = x;
        this.y = y;
        this.w = w;
        this.h = h;
        scroll = Math.min(scroll, maxScroll());
    }

    void setItems(List<T> list) {
        items = list;
        if (selected >= items.size()) {
            selected = -1;
        }
        scroll = Math.max(0, Math.min(scroll, maxScroll()));
    }

    List<T> items() {
        return items;
    }

    T selectedItem() {
        return selected >= 0 && selected < items.size() ? items.get(selected) : null;
    }

    private int maxScroll() {
        return Math.max(0, items.size() * rowHeight - h);
    }

    boolean contains(double mx, double my) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    int indexAt(double mx, double my) {
        if (!contains(mx, my)) {
            return -1;
        }
        int i = (int) ((my - y + scroll) / rowHeight);
        return i >= 0 && i < items.size() ? i : -1;
    }

    void render(GuiGraphicsExtractor ctx, Font font, int mouseX, int mouseY) {
        ctx.fill(x, y, x + w, y + h, 0x88000000);
        ctx.enableScissor(x, y, x + w, y + h);
        int hover = indexAt(mouseX, mouseY);
        for (int i = 0; i < items.size(); i++) {
            int ry = y + i * rowHeight - scroll;
            if (ry + rowHeight < y) {
                continue;
            }
            if (ry > y + h) {
                break;
            }
            row.draw(ctx, font, items.get(i), x, ry, w, rowHeight, i == selected, i == hover, mouseX, mouseY);
        }
        ctx.disableScissor();
        if (maxScroll() > 0) {
            int total = items.size() * rowHeight;
            int barH = Math.max(12, h * h / total);
            int barY = y + (int) ((long) (h - barH) * scroll / maxScroll());
            ctx.fill(x + w - 3, barY, x + w, barY + barH, 0xAAFFFFFF);
        }
    }

    /** Выбирает строку под курсором; возвращает true, если клик пришёлся на список. */
    boolean mouseClicked(double mx, double my) {
        int i = indexAt(mx, my);
        if (i < 0) {
            return false;
        }
        selected = i;
        return true;
    }

    boolean mouseScrolled(double mx, double my, double amount) {
        if (!contains(mx, my)) {
            return false;
        }
        scroll = Math.max(0, Math.min(maxScroll(), scroll - (int) Math.round(amount * rowHeight)));
        return true;
    }
}
