package dev.anti.client;

import dev.anti.client.Theme.ThemedButton;
import dev.anti.config.BuildingType;
import dev.anti.lang.Lang;
import dev.anti.menu.MenuLabels;
import dev.anti.menu.MenuModel;
import dev.anti.menu.MenuSnapshot;
import dev.anti.menu.PresetStore;
import dev.anti.menu.PresetStore.Preset;
import dev.anti.menu.PresetStore.Thumbnail;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Библиотека домов игрока: плитки с превью в {@value #COLUMNS} столбца, по алфавиту названий. Клик выбирает дом,
 * двойной клик или «Загрузить» возвращает его параметры в меню (вместе с seed — тот же дом). «Переименовать» берёт
 * название из строки внизу, «Удалить» требует второго нажатия. Колесо листает ряды.
 */
final class LibraryScreen extends Screen {
    static final int COLUMNS = 4;
    private static final int GAP = 8;
    private static final int LABEL_H = 24;
    private static final int TOP = 44;

    private final Screen parent;
    private final MenuModel model;
    private final Runnable onLoaded;
    private final List<Preset> houses = new ArrayList<>();
    private final Map<String, Preview3D> pictures = new HashMap<>();
    private EditBox nameField;
    private Component status = Component.empty();
    private String typedName = "";
    private String selectedFile = "";
    /** Файл дома, который ждёт второго нажатия «Точно удалить?». */
    private String pending = "";
    private int firstRow;
    private long lastClickAt;
    private String lastClickFile = "";

    LibraryScreen(Screen parent, MenuModel model, Runnable onLoaded) {
        super(Lang.lit("Библиотека"));
        this.parent = parent;
        this.model = model;
        this.onLoaded = onLoaded;
    }

    @Override
    protected void init() {
        houses.clear();
        houses.addAll(HouseLibrary.STORE.list());
        closePictures();
        int by = height - 26;
        nameField = new EditBox(font, 12, height - 52, width - 24, 18, Lang.lit("Название"));
        nameField.setMaxLength(PresetStore.MAX_NAME);
        nameField.setHint(Lang.lit("новое название выбранного дома"));
        nameField.setValue(typedName);
        nameField.setResponder(text -> typedName = text);
        addRenderableWidget(nameField);

        int bw = (width - 24 - 3 * 6) / 4;
        ThemedButton load = ThemedButton.builder(Lang.lit("Загрузить"), b -> load()).bounds(12, by, bw, 20).build();
        load.selected = true;
        addRenderableWidget(load);
        addRenderableWidget(ThemedButton.builder(Lang.lit("Переименовать"), b -> rename()).bounds(12 + (bw + 6), by, bw, 20).build());
        addRenderableWidget(ThemedButton.builder(Lang.lit(pending.isEmpty() ? "Удалить" : "Точно удалить?"), b -> delete())
                .bounds(12 + 2 * (bw + 6), by, bw, 20).build());
        addRenderableWidget(ThemedButton.builder(Lang.lit("Назад"), b -> onClose()).bounds(12 + 3 * (bw + 6), by, bw, 20).build());
        clampScroll();
    }

    // ---------- раскладка шахматки ----------

    private int cellW() {
        return (width - 24 - (COLUMNS - 1) * GAP) / COLUMNS;
    }

    private int thumbH() {
        return cellW() * HouseLibrary.THUMB_H / HouseLibrary.THUMB_W;
    }

    private int cellH() {
        return thumbH() + LABEL_H;
    }

    private int gridBottom() {
        return height - 58;
    }

    private int visibleRows() {
        return Math.max(1, (gridBottom() - TOP + GAP) / (cellH() + GAP));
    }

    private int totalRows() {
        return (houses.size() + COLUMNS - 1) / COLUMNS;
    }

    private void clampScroll() {
        firstRow = Math.max(0, Math.min(firstRow, totalRows() - visibleRows()));
    }

    private int cellX(int column) {
        return 12 + column * (cellW() + GAP);
    }

    private int cellY(int row) {
        return TOP + (row - firstRow) * (cellH() + GAP);
    }

    /** Индекс дома под мышью или -1. */
    private int houseAt(double mx, double my) {
        for (int row = firstRow; row < Math.min(totalRows(), firstRow + visibleRows()); row++) {
            for (int col = 0; col < COLUMNS; col++) {
                int index = row * COLUMNS + col;
                if (index < houses.size() && mx >= cellX(col) && mx < cellX(col) + cellW()
                        && my >= cellY(row) && my < cellY(row) + cellH()) {
                    return index;
                }
            }
        }
        return -1;
    }

    // ---------- отрисовка ----------

    private static String summary(Preset preset) {
        MenuModel m = MenuModel.defaults();
        MenuSnapshot.restore(m, preset.values());
        List<String> parts = new ArrayList<>();
        parts.add(MenuLabels.of(m.type));
        if (m.type == BuildingType.INFRASTRUCTURE) {
            parts.add(Lang.tr("полос ") + m.infra.lanes());
        } else {
            parts.add(m.width + "×" + m.depth);
            parts.add(m.floors + Lang.tr(" эт."));
        }
        return String.join(" · ", parts);
    }

    private static String fit(Font font, String text, int maxWidth) {
        if (font.width(text) <= maxWidth) {
            return text;
        }
        String s = text;
        while (!s.isEmpty() && font.width(s + "…") > maxWidth) {
            s = s.substring(0, s.length() - 1);
        }
        return s + "…";
    }

    /** Текстура превью дома; создаётся при первой отрисовке и закрывается вместе с экраном. */
    private Preview3D pictureOf(Preset preset) {
        Preview3D existing = pictures.get(preset.fileName());
        if (existing != null) {
            return existing.ready() ? existing : null;
        }
        Preview3D created = new Preview3D("library_" + pictures.size());
        pictures.put(preset.fileName(), created);
        Thumbnail thumbnail = HouseLibrary.STORE.loadThumbnail(preset);
        if (thumbnail != null) {
            created.update(minecraft, thumbnail.width(), thumbnail.height(), thumbnail.argb());
        }
        return created.ready() ? created : null;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        Theme.background(ctx, width, height);
        super.extractRenderState(ctx, mouseX, mouseY, delta);
        ctx.text(font, Lang.lit("Библиотека домов — двойной клик по плитке загружает дом в меню."), 12, 13, Theme.TEXT, false);
        ctx.text(font, Lang.lit("Файлы лежат в config/anti/presets, их можно пересылать."), 12, 26, Theme.TEXT_DIM, false);
        if (houses.isEmpty()) {
            ctx.text(font, Lang.lit("Пока пусто: в меню строителя нажмите «В библиотеку» и дайте дому название."), 12, TOP + 8, Theme.TEXT_OFF, false);
        }
        int hovered = houseAt(mouseX, mouseY);
        for (int row = firstRow; row < Math.min(totalRows(), firstRow + visibleRows()); row++) {
            for (int col = 0; col < COLUMNS; col++) {
                int index = row * COLUMNS + col;
                if (index < houses.size()) {
                    drawCell(ctx, houses.get(index), cellX(col), cellY(row), index == hovered);
                }
            }
        }
        if (totalRows() > visibleRows()) {
            Component rows = Component.literal((firstRow + 1) + "–" + Math.min(totalRows(), firstRow + visibleRows())
                    + " / " + totalRows());
            ctx.text(font, rows, width - 12 - font.width(rows), 13, Theme.TEXT_DIM, false);
        }
        if (!status.getString().isEmpty()) {
            ctx.text(font, status, 12, TOP - 12, 0xFFFFD060, false);
        }
    }

    private void drawCell(GuiGraphicsExtractor ctx, Preset preset, int x, int y, boolean hovered) {
        int w = cellW();
        boolean selected = preset.fileName().equals(selectedFile);
        ctx.fill(x, y, x + w, y + cellH(), selected ? 0x806A3FD0 : hovered ? 0x40B48CFF : 0x801A0F33);
        int border = selected ? Theme.ACCENT : Theme.PANEL_BORDER;
        ctx.fill(x, y, x + w, y + 1, border);
        ctx.fill(x, y + cellH() - 1, x + w, y + cellH(), border);
        ctx.fill(x, y, x + 1, y + cellH(), border);
        ctx.fill(x + w - 1, y, x + w, y + cellH(), border);
        Preview3D picture = pictureOf(preset);
        if (picture != null) {
            picture.draw(ctx, x + 1, y + 1, w - 2, thumbH() - 1);
        } else {
            String none = Lang.tr("нет превью");
            ctx.text(font, none, x + (w - font.width(none)) / 2, y + thumbH() / 2 - 4, Theme.TEXT_OFF, false);
        }
        ctx.text(font, fit(font, preset.name(), w - 10), x + 5, y + thumbH() + 3, Theme.TEXT, false);
        ctx.text(font, fit(font, summary(preset), w - 10), x + 5, y + thumbH() + 14, Theme.TEXT_DIM, false);
    }

    // ---------- ввод ----------

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == ScrollList.PRIMARY_BUTTON) {
            int index = houseAt(event.x(), event.y());
            if (index >= 0) {
                Preset preset = houses.get(index);
                selectedFile = preset.fileName();
                typedName = preset.name();
                nameField.setValue(preset.name());
                if (!pending.isEmpty()) {
                    pending = "";
                    rebuildWidgets();
                }
                long now = System.currentTimeMillis();
                if (preset.fileName().equals(lastClickFile) && now - lastClickAt < 350) {
                    load();
                    return true;
                }
                lastClickFile = preset.fileName();
                lastClickAt = now;
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (mouseY >= TOP && mouseY < gridBottom() && totalRows() > visibleRows()) {
            firstRow -= (int) Math.signum(verticalAmount);
            clampScroll();
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    private Preset selected() {
        for (Preset preset : houses) {
            if (preset.fileName().equals(selectedFile)) {
                return preset;
            }
        }
        return null;
    }

    private void load() {
        Preset preset = selected();
        if (preset == null) {
            status = Lang.lit("Выберите дом в библиотеке.");
            return;
        }
        MenuSnapshot.restore(model, preset.values());
        onLoaded.run();
        minecraft.gui.setScreen(parent);
    }

    private void rename() {
        Preset preset = selected();
        if (preset == null) {
            status = Lang.lit("Выберите дом в библиотеке.");
            return;
        }
        String name = PresetStore.cleanName(nameField.getValue());
        if (name.isEmpty()) {
            status = Lang.lit("Введите новое название.");
            return;
        }
        try {
            Preset renamed = HouseLibrary.STORE.rename(preset, name);
            selectedFile = renamed.fileName();
            status = Lang.lit("Переименовано: ").append(Component.literal(renamed.name()));
        } catch (IllegalStateException e) {
            status = Lang.lit("Дом с таким названием уже есть.");
            return;
        } catch (IOException e) {
            status = Lang.lit("Не удалось переименовать: ").append(Component.literal(String.valueOf(e.getMessage())));
            return;
        }
        pending = "";
        rebuildWidgets();
    }

    private void delete() {
        Preset preset = selected();
        if (preset == null) {
            status = Lang.lit("Выберите дом в библиотеке.");
            return;
        }
        if (!pending.equals(preset.fileName())) {
            pending = preset.fileName();
            status = Lang.lit("Нажмите «Точно удалить?», чтобы убрать дом: ").append(Component.literal(preset.name()));
            rebuildWidgets();
            return;
        }
        status = HouseLibrary.STORE.delete(preset) ? Lang.lit("Удалено: ").append(Component.literal(preset.name()))
                : Lang.lit("Не удалось удалить файл.");
        selectedFile = "";
        pending = "";
        rebuildWidgets();
    }

    private void closePictures() {
        for (Preview3D picture : pictures.values()) {
            picture.close(minecraft);
        }
        pictures.clear();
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
