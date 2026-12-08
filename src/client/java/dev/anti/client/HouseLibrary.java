package dev.anti.client;

import dev.anti.menu.PresetStore;
import net.fabricmc.loader.api.FabricLoader;

/** Общее хранилище библиотеки домов игрока: {@code config/anti/presets}, рядом с параметрами лежит PNG-превью. */
final class HouseLibrary {
    static final PresetStore STORE = new PresetStore(FabricLoader.getInstance().getConfigDir().resolve("anti").resolve("presets"));
    /** Размер превью дома в пикселях (8:5), по нему же плитка в библиотеке. */
    static final int THUMB_W = 256;
    static final int THUMB_H = 160;

    private HouseLibrary() {}
}
