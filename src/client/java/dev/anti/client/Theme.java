package dev.anti.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.function.Consumer;

/**
 * Фиолетовая тема меню строителя: тёмный «космический» фон со звёздами, полупрозрачные панели с фиолетовой рамкой и
 * свои кнопки (у ванильных кнопок спрайт рисуется в final-методе, перекрасить их нельзя). Выбор из вариантов — круговым
 * меню ({@link RadialMenu}).
 */
final class Theme {
    static final int BG_TOP = 0xF0140A26;
    static final int BG_BOTTOM = 0xF02A1347;
    static final int PANEL = 0xB01A0F33;
    static final int PANEL_BORDER = 0xFF4A2D85;
    static final int ACCENT = 0xFF9D6BFF;
    static final int ACCENT_LIGHT = 0xFFD9C2FF;
    static final int TEXT = 0xFFF1E9FF;
    static final int TEXT_DIM = 0xFFB9A8D9;
    static final int TEXT_OFF = 0xFF7A6A90;

    private Theme() {}

    /** Фон экрана: вертикальный градиент от почти чёрного к фиолетовому и неподвижные звёзды. */
    static void background(GuiGraphicsExtractor ctx, int w, int h) {
        ctx.fillGradient(0, 0, w, h, BG_TOP, BG_BOTTOM);
        stars(ctx, 0, 0, w, h, 140);
    }

    /** Звёзды в прямоугольнике: одни и те же при каждом кадре (хеш от номера), разной яркости. */
    static void stars(GuiGraphicsExtractor ctx, int x0, int y0, int x1, int y1, int count) {
        int w = x1 - x0, h = y1 - y0;
        if (w <= 0 || h <= 0) {
            return;
        }
        for (int i = 0; i < count; i++) {
            int r = i * 0x9E3779B1 ^ (i * 0x85EBCA6B >>> 7);
            int x = x0 + Math.floorMod(r, w);
            int y = y0 + Math.floorMod(r * 31 + (r >>> 11), h);
            int alpha = 0x40 + Math.floorMod(r >>> 3, 0xA0);
            int color = alpha << 24 | (Math.floorMod(r, 5) == 0 ? 0xD9C2FF : 0xFFFFFF);
            ctx.fill(x, y, x + 1, y + 1, color);
        }
    }

    /** Панель: полупрозрачная подложка, рамка и светлая полоса сверху. */
    static void panel(GuiGraphicsExtractor ctx, int x0, int y0, int x1, int y1) {
        ctx.fill(x0, y0, x1, y1, PANEL);
        ctx.outline(x0, y0, x1 - x0, y1 - y0, PANEL_BORDER);
        ctx.fill(x0 + 1, y0 + 1, x1 - 1, y0 + 2, ACCENT);
    }

    /** Подложка кнопки: градиент, рамка, блик сверху; выбранная — ярко-фиолетовая, недоступная — тусклая. */
    static void button(GuiGraphicsExtractor ctx, int x, int y, int w, int h, boolean hovered, boolean selected, boolean active) {
        int top, bottom, border;
        if (!active) {
            top = 0xFF1E1630;
            bottom = 0xFF181126;
            border = 0xFF332650;
        } else if (selected) {
            top = 0xFF8A5CF0;
            bottom = 0xFF6A3FD0;
            border = ACCENT_LIGHT;
        } else if (hovered) {
            top = 0xFF4C2E8A;
            bottom = 0xFF331E60;
            border = 0xFFB48CFF;
        } else {
            top = 0xFF34205E;
            bottom = 0xFF241542;
            border = 0xFF5B3A9E;
        }
        ctx.fillGradient(x, y, x + w, y + h, top, bottom);
        ctx.outline(x, y, w, h, border);
        ctx.fill(x + 1, y + 1, x + w - 1, y + 2, 0x30FFFFFF);
    }

    static int textColor(boolean active, boolean selected) {
        return !active ? TEXT_OFF : selected ? 0xFFFFFFFF : TEXT;
    }

    /** Подпись по центру, длинная — обрезается с многоточием. */
    static void label(GuiGraphicsExtractor ctx, Component text, int x, int y, int w, int h, int color) {
        Font font = Minecraft.getInstance().font;
        String s = text.getString();
        if (font.width(s) > w - 8) {
            while (s.length() > 1 && font.width(s + "…") > w - 8) {
                s = s.substring(0, s.length() - 1);
            }
            s = s + "…";
        }
        ctx.text(font, s, x + (w - font.width(s)) / 2, y + (h - 8) / 2, color, false);
    }

    /** Кнопка темы; selected — подсвечена как выбранная (вкладка, вид предпросмотра). */
    static final class ThemedButton extends AbstractWidget {
        private final Consumer<ThemedButton> onPress;
        boolean selected;

        ThemedButton(int x, int y, int w, int h, Component label, Consumer<ThemedButton> onPress) {
            super(x, y, w, h, label);
            this.onPress = onPress;
        }

        static Builder builder(Component label, Consumer<ThemedButton> onPress) {
            return new Builder(label, onPress);
        }

        @Override
        public void onClick(MouseButtonEvent event, boolean doubleClick) {
            onPress.accept(this);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }

        @Override
        protected void extractWidgetRenderState(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
            button(ctx, getX(), getY(), getWidth(), getHeight(), isHoveredOrFocused(), selected, active);
            label(ctx, getMessage(), getX(), getY(), getWidth(), getHeight(), textColor(active, selected));
        }

        /** Как у ванильной кнопки: builder(...).bounds(...).build(). */
        static final class Builder {
            private final Component label;
            private final Consumer<ThemedButton> onPress;
            private int x, y, w = 150, h = 20;

            private Builder(Component label, Consumer<ThemedButton> onPress) {
                this.label = label;
                this.onPress = onPress;
            }

            Builder bounds(int x, int y, int w, int h) {
                this.x = x;
                this.y = y;
                this.w = w;
                this.h = h;
                return this;
            }

            ThemedButton build() {
                return new ThemedButton(x, y, w, h, label, onPress);
            }
        }
    }
}
