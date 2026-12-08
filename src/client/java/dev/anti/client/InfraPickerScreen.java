package dev.anti.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.tooltip.DefaultTooltipPositioner;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Block;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.IntConsumer;

/**
 * Список выбора материала дороги (покрытие тротуара, ограда, фонарь): в строке название и значки блоков образца, как в списке
 * палитр. Двойной клик или «Выбрать» применяют вариант, «Назад» закрывает без изменений.
 */
final class InfraPickerScreen extends Screen {
    record Option(String name, List<String> blocks) {}

    private record Icon(net.minecraft.world.item.ItemStack stack, int color, Component name) {}

    private record Row(String name, List<Icon> icons) {}

    private final Screen parent;
    private final String heading;
    private final List<Option> options;
    private final int current;
    private final IntConsumer onChoose;
    private ScrollList<Row> list;
    private Component tooltip;
    private long lastClickAt;
    private int lastClickIndex = -1;

    InfraPickerScreen(Screen parent, String heading, List<Option> options, int current, IntConsumer onChoose) {
        super(dev.anti.lang.Lang.lit(heading));
        this.parent = parent;
        this.heading = heading;
        this.options = options;
        this.current = current;
        this.onChoose = onChoose;
    }

    @Override
    protected void init() {
        List<Row> rows = new ArrayList<>();
        for (Option option : options) {
            List<Icon> icons = new ArrayList<>();
            for (String id : option.blocks()) {
                Optional<Block> block = BlockIcons.find(id);
                if (block.isPresent()) {
                    icons.add(new Icon(BlockIcons.stackOf(block.get()), BlockIcons.mapColor(block.get()), block.get().getName()));
                } else {
                    icons.add(new Icon(net.minecraft.world.item.ItemStack.EMPTY, 0xFF404040, dev.anti.lang.Lang.lit(id + " (нет в игре)")));
                }
            }
            rows.add(new Row(option.name(), icons));
        }
        list = new ScrollList<>(28, this::drawRow);
        list.setBounds(12, 30, width - 24, height - 30 - 40);
        list.setItems(rows);
        list.selected = Math.max(0, Math.min(rows.size() - 1, current));
        int by = height - 26;
        int bw = (width - 24 - 6) / 2;
        addRenderableWidget(Button.builder(dev.anti.lang.Lang.lit("Выбрать"), b -> choose()).bounds(12, by, bw, 20).build());
        addRenderableWidget(Button.builder(dev.anti.lang.Lang.lit("Назад"), b -> onClose()).bounds(12 + bw + 6, by, bw, 20).build());
    }

    private void drawRow(GuiGraphicsExtractor ctx, Font font, Row row, int x, int y, int w, int h,
                         boolean selected, boolean hovered, int mouseX, int mouseY) {
        if (selected) {
            ctx.fill(x, y, x + w, y + h, 0x664C7DFF);
        } else if (hovered) {
            ctx.fill(x, y, x + w, y + h, 0x33FFFFFF);
        }
        ctx.text(font, dev.anti.lang.Lang.tr(row.name()), x + 8, y + 10, 0xFFFFFFFF, false);
        int ix = x + w - 8 - row.icons().size() * 20;
        int iy = y + 6;
        for (Icon icon : row.icons()) {
            BlockIcons.draw(ctx, icon.stack(), icon.color(), ix, iy);
            if (mouseX >= ix && mouseX < ix + 16 && mouseY >= iy && mouseY < iy + 16) {
                tooltip = icon.name();
            }
            ix += 20;
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        ctx.fill(0, 0, width, height, 0xD0000000);
        tooltip = null;
        super.extractRenderState(ctx, mouseX, mouseY, delta);
        ctx.text(font, dev.anti.lang.Lang.lit(heading + ": двойной клик — выбрать."), 12, 12, 0xFFFFFFFF, false);
        list.render(ctx, font, mouseX, mouseY);
        if (tooltip != null) {
            ctx.setTooltipForNextFrame(font, font.split(tooltip, 150), DefaultTooltipPositioner.INSTANCE, mouseX, mouseY, true);
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == ScrollList.PRIMARY_BUTTON && list.mouseClicked(event.x(), event.y())) {
            long now = System.currentTimeMillis();
            if (list.selected == lastClickIndex && now - lastClickAt < 350) {
                choose();
                return true;
            }
            lastClickIndex = list.selected;
            lastClickAt = now;
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        double amount = ScrollList.wheelAmount(verticalAmount);
        if (list.mouseScrolled(mouseX, mouseY, amount)) {
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, amount);
    }

    private void choose() {
        if (list.selected >= 0) {
            onChoose.accept(list.selected);
        }
        minecraft.gui.setScreen(parent);
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(parent);
    }
}
