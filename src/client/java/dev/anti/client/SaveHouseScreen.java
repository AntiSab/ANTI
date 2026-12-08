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
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.io.IOException;

/**
 * Диалог «Сохранить в библиотеку»: игрок называет дом, и параметры меню вместе с превью уходят в библиотеку.
 * Дом с уже занятым названием заменяется только вторым нажатием.
 */
final class SaveHouseScreen extends Screen {
    private final Screen parent;
    private final MenuModel model;
    private final Thumbnail thumbnail;
    private final Preview3D picture = new Preview3D("save_preview");
    private EditBox nameField;
    private Component status = Component.empty();
    private String typedName = "";
    private String pendingReplace = "";

    SaveHouseScreen(Screen parent, MenuModel model, Thumbnail thumbnail) {
        super(Lang.lit("Сохранить в библиотеку"));
        this.parent = parent;
        this.model = model;
        this.thumbnail = thumbnail;
    }

    @Override
    protected void init() {
        int cx = width / 2;
        int fieldY = height / 2 + 30;
        nameField = new EditBox(font, cx - 120, fieldY, 240, 18, Lang.lit("Название"));
        nameField.setMaxLength(PresetStore.MAX_NAME);
        nameField.setHint(Lang.lit("название дома"));
        nameField.setValue(typedName.isEmpty() ? suggestion() : typedName);
        nameField.setResponder(text -> {
            typedName = text;
            pendingReplace = "";
        });
        addRenderableWidget(nameField);
        setInitialFocus(nameField);
        ThemedButton save = ThemedButton.builder(Lang.lit("Сохранить"), b -> save()).bounds(cx - 120, fieldY + 26, 116, 20).build();
        save.selected = true;
        addRenderableWidget(save);
        addRenderableWidget(ThemedButton.builder(Lang.lit("Отмена"), b -> onClose()).bounds(cx + 4, fieldY + 26, 116, 20).build());
    }

    /** Название по умолчанию: тип и размер текущего дома. */
    private String suggestion() {
        StringBuilder b = new StringBuilder(MenuLabels.of(model.type));
        if (model.type != BuildingType.INFRASTRUCTURE) {
            b.append(' ').append(model.width).append('×').append(model.depth);
        }
        return PresetStore.cleanName(b.toString());
    }

    private void save() {
        String name = PresetStore.cleanName(nameField.getValue());
        if (name.isEmpty()) {
            status = Lang.lit("Введите название дома.");
            return;
        }
        if (HouseLibrary.STORE.exists(name) && !pendingReplace.equals(name)) {
            pendingReplace = name;
            status = Lang.lit("Дом с таким названием уже есть: нажмите «Сохранить» ещё раз, чтобы заменить его.");
            return;
        }
        try {
            Preset saved = HouseLibrary.STORE.save(name, MenuSnapshot.capture(model));
            if (thumbnail != null) {
                HouseLibrary.STORE.saveThumbnail(saved, thumbnail);
            }
        } catch (IOException e) {
            status = Lang.lit("Не удалось сохранить: ").append(Component.literal(String.valueOf(e.getMessage())));
            return;
        }
        onClose();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        Theme.background(ctx, width, height);
        if (thumbnail != null) {
            if (!picture.ready()) {
                picture.update(minecraft, thumbnail.width(), thumbnail.height(), thumbnail.argb());
            }
            int w = HouseLibrary.THUMB_W * 3 / 4;
            int h = HouseLibrary.THUMB_H * 3 / 4;
            picture.draw(ctx, width / 2 - w / 2, height / 2 - 30 - h, w, h);
        }
        super.extractRenderState(ctx, mouseX, mouseY, delta);
        Component title = Lang.lit("Название дома в библиотеке");
        ctx.text(font, title, width / 2 - font.width(title) / 2, height / 2 + 16, Theme.TEXT, false);
        if (!status.getString().isEmpty()) {
            ctx.text(font, status, width / 2 - font.width(status) / 2, height / 2 + 82, 0xFFFFD060, false);
        }
    }

    @Override
    public void removed() {
        picture.close(minecraft);
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(parent);
    }
}
