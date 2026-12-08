package dev.anti.client;

import dev.anti.build.PaletteStore;
import dev.anti.client.Theme.ThemedButton;
import dev.anti.core.Role;
import dev.anti.materials.Palette;
import dev.anti.menu.RoleLabels;
import net.minecraft.world.level.block.Block;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.world.item.ItemStack;
import net.minecraft.client.gui.screens.inventory.tooltip.DefaultTooltipPositioner;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Выбор палитры в двух видах: списком (строка — название и значки главных блоков) или плитками (прямоугольник на палитру:
 * название и 8 главных блоков сеткой 4×2 — стены, акцент, цоколь, крыша, пол, окна, дверь, прутья балкона). Оба вида
 * листаются колесом; при наведении на значок — роль и название блока. Двойной клик или «Выбрать» применяют палитру,
 * «Новая» и «Править» открывают редактор. Порядок — стандартный, от белого к чёрному или по цветам радуги (по цвету
 * основных стен палитры). Вид и порядок запоминаются до выхода из игры.
 */
final class PalettePickerScreen extends Screen {
    private record Icon(Role role, ItemStack stack, int color, Component blockName) {}

    private record Entry(Palette palette, List<Icon> icons) {}

    /**
     * Значки палитр на снимок {@link PaletteStore}: ~2000 {@code ItemStack} на каждое открытие экрана и на
     * каждый переключатель вида/сортировки — лишняя работа. Кеш отпадает по смене ссылки на снимок:
     * «Править палитру» сохраняет через {@code PaletteStore.save} → {@code reload()}, где снимок
     * пересобирается, поэтому устаревших значков возврат из редактора не покажет.
     */
    private static List<Palette> cachedSnapshot = List.of();
    private static Map<String, List<Icon>> cachedIcons = Map.of();

    /** Главных блоков на плитке. */
    private static final int TILE_ICONS = 8;
    private static final int TILE_W = 104;
    private static final int TILE_H = 62;
    private static final int TILE_GAP = 6;
    private static final int TOP = 34;

    private static boolean tiles = true;

    /** Порядок палитр: как в папке, от белого к чёрному (по яркости стен) или по цветам радуги (по оттенку стен). */
    private enum Sort {
        STANDARD("стандартная"), LIGHT_TO_DARK("от белого к чёрному"), RAINBOW("по цветам радуги");

        final String label;

        Sort(String label) {
            this.label = label;
        }
    }

    private static Sort sort = Sort.STANDARD;

    private final Screen parent;
    /** Выбранная сейчас палитра и что сделать с выбором (меню строителя, квартал). */
    private final String currentId;
    private final java.util.function.Consumer<String> onChoose;
    private final List<Entry> entries = new ArrayList<>();
    private ScrollList<Entry> list;
    private int selected = -1;
    private int gridScroll;
    private Component tooltip;
    private String status = "";
    private long lastClickAt;
    private int lastClickIndex = -1;

    PalettePickerScreen(Screen parent, String currentId, java.util.function.Consumer<String> onChoose) {
        super(dev.anti.lang.Lang.lit("Выбор палитры"));
        this.parent = parent;
        this.currentId = currentId;
        this.onChoose = onChoose;
    }

    @Override
    protected void init() {
        List<Palette> snapshot = PaletteStore.all();
        if (snapshot != cachedSnapshot) {
            Map<String, List<Icon>> built = new LinkedHashMap<>();
            for (Palette palette : snapshot) {
                built.put(palette.id(), iconsOf(palette));
            }
            cachedIcons = built;
            cachedSnapshot = snapshot;
        }
        entries.clear();
        for (Palette palette : snapshot) {
            entries.add(new Entry(palette, cachedIcons.getOrDefault(palette.id(), List.of())));
        }
        String keep = selectedId != null ? selectedId : currentId;
        sortEntries();
        selected = -1;
        for (int i = 0; i < entries.size(); i++) {
            if (entries.get(i).palette().id().equals(keep)) {
                selected = i;
            }
        }
        list = new ScrollList<>(40, this::drawRow);
        list.setBounds(12, TOP, width - 24, areaBottom() - TOP);
        list.setItems(entries);
        list.selected = selected;
        gridScroll = Math.min(gridScroll, maxGridScroll());

        // порядок и вид: список или плитки
        addRenderableWidget(ThemedButton.builder(dev.anti.lang.Lang.lit("Сортировка: " + sort.label), b -> {
            sort = Sort.values()[(sort.ordinal() + 1) % Sort.values().length];
            rebuildWidgets();
        }).bounds(width - 12 - 164 - 6 - 190, 8, 190, 18).build());
        ThemedButton asList = ThemedButton.builder(dev.anti.lang.Lang.lit("Список"), b -> setTiles(false)).bounds(width - 12 - 164, 8, 80, 18).build();
        asList.selected = !tiles;
        addRenderableWidget(asList);
        ThemedButton asTiles = ThemedButton.builder(dev.anti.lang.Lang.lit("Плитки"), b -> setTiles(true)).bounds(width - 12 - 80, 8, 80, 18).build();
        asTiles.selected = tiles;
        addRenderableWidget(asTiles);

        int by = height - 26;
        int bw = (width - 24 - 18) / 4;
        ThemedButton choose = ThemedButton.builder(dev.anti.lang.Lang.lit("Выбрать"), b -> choose()).bounds(12, by, bw, 20).build();
        choose.selected = true;
        addRenderableWidget(choose);
        addRenderableWidget(ThemedButton.builder(dev.anti.lang.Lang.lit("Новая палитра"), b -> create())
                .bounds(12 + (bw + 6), by, bw, 20).build());
        addRenderableWidget(ThemedButton.builder(dev.anti.lang.Lang.lit("Править"), b -> edit())
                .bounds(12 + 2 * (bw + 6), by, bw, 20).build());
        addRenderableWidget(ThemedButton.builder(dev.anti.lang.Lang.lit("Назад"), b -> onClose())
                .bounds(12 + 3 * (bw + 6), by, bw, 20).build());
    }

    /** Значки главных блоков палитры: предмет блока, а если блока нет в игре — квадрат цвета. */
    private static List<Icon> iconsOf(Palette palette) {
        List<Icon> icons = new ArrayList<>();
        for (Role role : RoleLabels.keyRoles()) {
            String id = palette.candidateBlocks(role).iterator().next();
            Optional<Block> block = BlockIcons.find(id);
            if (block.isPresent()) {
                icons.add(new Icon(role, BlockIcons.stackOf(block.get()), BlockIcons.mapColor(block.get()),
                        block.get().getName()));
            } else {
                icons.add(new Icon(role, ItemStack.EMPTY, 0xFF404040, Component.literal(id + " (нет в игре)")));
            }
        }
        return icons;
    }

    private void setTiles(boolean value) {
        tiles = value;
        rebuildWidgets();
    }

    /** Выбранная палитра по id: при смене порядка и пересборке экрана номер строки меняется, id — нет. */
    private String selectedId;

    private void sortEntries() {
        switch (sort) {
            case LIGHT_TO_DARK -> entries.sort(java.util.Comparator.comparingDouble((Entry e) -> -lightness(wallColor(e))));
            case RAINBOW -> entries.sort(java.util.Comparator.comparingDouble(PalettePickerScreen::rainbowKey));
            default -> { }
        }
    }

    /** Цвет основных стен палитры (первый главный блок). */
    private static int wallColor(Entry e) {
        return e.icons().isEmpty() ? 0xFF808080 : e.icons().get(0).color();
    }

    private static double lightness(int rgb) {
        return 0.299 * ((rgb >> 16) & 0xFF) + 0.587 * ((rgb >> 8) & 0xFF) + 0.114 * (rgb & 0xFF);
    }

    /**
     * Место в радуге: по оттенку от красного через жёлтый, зелёный и синий к фиолетовому; бесцветные (белые, серые,
     * чёрные) — после всех цветных, от светлых к тёмным.
     */
    private static double rainbowKey(Entry e) {
        int c = wallColor(e);
        double r = ((c >> 16) & 0xFF) / 255.0, g = ((c >> 8) & 0xFF) / 255.0, b = (c & 0xFF) / 255.0;
        double max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b)), d = max - min;
        if (max == 0 || d / max < 0.18) {
            return 1000 + (255 - lightness(c));
        }
        double hue;
        if (max == r) {
            hue = 60 * (((g - b) / d) % 6);
        } else if (max == g) {
            hue = 60 * ((b - r) / d + 2);
        } else {
            hue = 60 * ((r - g) / d + 4);
        }
        return hue < 0 ? hue + 360 : hue;
    }

    private int areaBottom() {
        return height - 46;
    }

    // ---------------------------------------------------------------- список

    private void drawRow(GuiGraphicsExtractor ctx, Font font, Entry entry, int x, int y, int w, int h,
                         boolean isSelected, boolean hovered, int mouseX, int mouseY) {
        if (isSelected) {
            ctx.fill(x, y, x + w, y + h, 0x806A3FD0);
        } else if (hovered) {
            ctx.fill(x, y, x + w, y + h, 0x40B48CFF);
        }
        String name = entry.palette().name();
        ctx.text(font, name, x + 8, y + 5, Theme.TEXT, false);
        ctx.text(font, "(" + entry.palette().id() + ")", x + 14 + font.width(name), y + 5, Theme.TEXT_OFF, false);
        int ix = x + 8;
        int iy = y + 19;
        for (Icon icon : entry.icons()) {
            drawIcon(ctx, icon, ix, iy, mouseX, mouseY);
            ix += 20;
        }
    }

    private void drawIcon(GuiGraphicsExtractor ctx, Icon icon, int x, int y, int mouseX, int mouseY) {
        BlockIcons.draw(ctx, icon.stack(), icon.color(), x, y);
        if (mouseX >= x && mouseX < x + 16 && mouseY >= y && mouseY < y + 16) {
            tooltip = dev.anti.lang.Lang.lit(RoleLabels.of(icon.role()) + ": ").append(icon.blockName());
        }
    }

    // ---------------------------------------------------------------- плитки

    private int columns() {
        return Math.max(1, (width - 24 + TILE_GAP) / (TILE_W + TILE_GAP));
    }

    /** Левый край сетки: плитки по центру ширины. */
    private int gridLeft() {
        int used = columns() * (TILE_W + TILE_GAP) - TILE_GAP;
        return (width - used) / 2;
    }

    private int maxGridScroll() {
        int rows = (entries.size() + columns() - 1) / columns();
        return Math.max(0, rows * (TILE_H + TILE_GAP) - TILE_GAP - (areaBottom() - TOP));
    }

    private int tileAt(double mx, double my) {
        if (my < TOP || my >= areaBottom()) {
            return -1;
        }
        int col = (int) Math.floor((mx - gridLeft()) / (TILE_W + TILE_GAP));
        int row = (int) Math.floor((my - TOP + gridScroll) / (TILE_H + TILE_GAP));
        if (col < 0 || col >= columns() || row < 0) {
            return -1;
        }
        double inX = mx - gridLeft() - col * (TILE_W + TILE_GAP);
        double inY = my - TOP + gridScroll - row * (TILE_H + TILE_GAP);
        int i = row * columns() + col;
        return inX < TILE_W && inY < TILE_H && i < entries.size() ? i : -1;
    }

    private void drawTiles(GuiGraphicsExtractor ctx, int mouseX, int mouseY) {
        int hover = tileAt(mouseX, mouseY);
        ctx.enableScissor(0, TOP, width, areaBottom());
        for (int i = 0; i < entries.size(); i++) {
            int col = i % columns(), row = i / columns();
            int x = gridLeft() + col * (TILE_W + TILE_GAP);
            int y = TOP + row * (TILE_H + TILE_GAP) - gridScroll;
            if (y + TILE_H < TOP || y > areaBottom()) {
                continue;
            }
            Theme.button(ctx, x, y, TILE_W, TILE_H, i == hover, false, true);
            if (i == selected) {
                ctx.fill(x + 1, y + 1, x + TILE_W - 1, y + TILE_H - 1, 0x606A3FD0);
                ctx.outline(x, y, TILE_W, TILE_H, Theme.ACCENT_LIGHT);
            }
            Entry e = entries.get(i);
            Theme.label(ctx, dev.anti.lang.Lang.lit(e.palette().name()), x, y + 2, TILE_W, 12, i == selected ? 0xFFFFFFFF : Theme.TEXT);
            // 8 главных блоков сеткой 4×2
            int gx = x + (TILE_W - (4 * 20 - 4)) / 2;
            int gy = y + 17;
            for (int k = 0; k < Math.min(TILE_ICONS, e.icons().size()); k++) {
                int ix = gx + (k % 4) * 20, iy = gy + (k / 4) * 20;
                ctx.fill(ix - 1, iy - 1, ix + 17, iy + 17, 0x60000000);
                if (mouseY >= TOP && mouseY < areaBottom()) {
                    drawIcon(ctx, e.icons().get(k), ix, iy, mouseX, mouseY);
                } else {
                    BlockIcons.draw(ctx, e.icons().get(k).stack(), e.icons().get(k).color(), ix, iy);
                }
            }
        }
        ctx.disableScissor();
        if (maxGridScroll() > 0) {
            int viewH = areaBottom() - TOP;
            int total = viewH + maxGridScroll();
            int barH = Math.max(12, viewH * viewH / total);
            int barY = TOP + (int) ((long) (viewH - barH) * gridScroll / maxGridScroll());
            ctx.fill(width - 8, barY, width - 5, barY + barH, Theme.ACCENT);
        }
    }

    // ---------------------------------------------------------------- отрисовка и мышь

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        Theme.background(ctx, width, height);
        tooltip = null;
        super.extractRenderState(ctx, mouseX, mouseY, delta);
        ctx.text(font, dev.anti.lang.Lang.lit("Палитра — из каких блоков будет дом. Двойной клик — выбрать."), 12, 13, Theme.TEXT, false);
        if (tiles) {
            drawTiles(ctx, mouseX, mouseY);
        } else {
            list.render(ctx, font, mouseX, mouseY);
        }
        if (!status.isEmpty()) {
            ctx.text(font, dev.anti.lang.Lang.lit(status), 12, height - 40, 0xFFFFD060, false);
        }
        if (tooltip != null) {
            // Все публичные setTooltipForNextFrame без replaceExisting не перекрывают уже поставленный
            // тултип (GuiGraphicsExtractor.java:1192-1195), а виджеты ставят свой внутри super
            // (:57-63) — поэтому просим заменить.
            ctx.setTooltipForNextFrame(font, font.split(tooltip, 150), DefaultTooltipPositioner.INSTANCE,
                    mouseX, mouseY, true);
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == ScrollList.PRIMARY_BUTTON) {
            int i = -1;
            if (tiles) {
                i = tileAt(event.x(), event.y());
            } else if (list.mouseClicked(event.x(), event.y())) {
                i = list.selected;
            }
            if (i >= 0) {
                selected = i;
                selectedId = entries.get(i).palette().id();
                list.selected = i;
                long now = System.currentTimeMillis();
                if (i == lastClickIndex && now - lastClickAt < 350) {
                    choose();
                    return true;
                }
                lastClickIndex = i;
                lastClickAt = now;
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        double amount = ScrollList.wheelAmount(verticalAmount);
        if (tiles && mouseY >= TOP && mouseY < areaBottom()) {
            gridScroll = Math.max(0, Math.min(maxGridScroll(), gridScroll - (int) Math.round(amount * (TILE_H + TILE_GAP) / 2.0)));
            return true;
        }
        if (!tiles && list.mouseScrolled(mouseX, mouseY, amount)) {
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, amount);
    }

    private Entry selectedEntry() {
        return selected >= 0 && selected < entries.size() ? entries.get(selected) : null;
    }

    private void choose() {
        Entry entry = selectedEntry();
        if (entry == null) {
            status = "Выберите палитру.";
            return;
        }
        onChoose.accept(entry.palette().id());
        minecraft.gui.setScreen(parent);
    }

    private void create() {
        Entry current = selectedEntry();
        Palette base = current != null ? current.palette() : Palette.defaults();
        minecraft.gui.setScreen(new PaletteEditorScreen(this, parent, onChoose, base, false));
    }

    private void edit() {
        Entry entry = selectedEntry();
        if (entry == null) {
            status = "Выберите палитру.";
            return;
        }
        if (entry.palette().id().equals(Palette.defaults().id())) {
            status = "Встроенную палитру править нельзя: нажмите «Новая палитра», она создастся как копия.";
            return;
        }
        minecraft.gui.setScreen(new PaletteEditorScreen(this, parent, onChoose, entry.palette(), true));
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(parent);
    }
}
