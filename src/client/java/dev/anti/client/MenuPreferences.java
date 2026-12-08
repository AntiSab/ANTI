package dev.anti.client;

import dev.anti.AntiMod;
import dev.anti.config.*;
import dev.anti.config.ComplexKind;
import dev.anti.config.InfraOptions;
import dev.anti.config.EndWall;
import dev.anti.config.FootprintShape;
import dev.anti.config.Terrain;
import dev.anti.config.WindowGlass;
import dev.anti.menu.MenuModel;
import dev.anti.menu.MenuSnapshot;
import dev.anti.menu.VoxelRenderer;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/** Persistent client-side builder menu preferences. */
final class MenuPreferences {
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("anti-menu.properties");
    private MenuPreferences() {}

    static void load(MenuModel m, UiState ui) {
        Properties p = new Properties();
        if (Files.isRegularFile(FILE)) {
            try (InputStream in = Files.newInputStream(FILE)) { p.load(in); }
            catch (IOException ignored) { return; }
        } else return;
        MenuSnapshot.restore(m, p);
        ui.page = clamp(intValue(p, "page", ui.page), 0, 2);
        // раньше был флажок «Текстуры блоков»: включён — вид Minecraft (2), выключен — цвета мода (1)
        ui.previewMode = clamp(intValue(p, "previewMode", boolValue(p, "minecraftPreview", true) ? 2 : 1), 0, 2);
        ui.yaw = doubleValue(p, "yaw", ui.yaw);
        ui.pitch = VoxelRenderer.clampPitch(doubleValue(p, "pitch", ui.pitch));
        // Диапазон зумa берём у того же клампера, который применяет ввод и рендер: свой диапазон при
        // загрузке молча съедает сохранённое значение (4.0 превращалось в 3.0).
        ui.zoom = VoxelRenderer.clampZoom(doubleValue(p, "zoom", ui.zoom));
        ui.autoRotate = boolValue(p, "autoRotate", ui.autoRotate);
    }

    static void save(MenuModel m, UiState ui) {
        Properties p = MenuSnapshot.capture(m);
        put(p,"page",ui.page); put(p,"previewMode",ui.previewMode);
        put(p,"yaw",ui.yaw); put(p,"pitch",ui.pitch); put(p,"zoom",ui.zoom); put(p,"autoRotate",ui.autoRotate);
        try {
            Files.createDirectories(FILE.getParent());
            try (OutputStream out = Files.newOutputStream(FILE)) { p.store(out, "ANTI builder menu preferences"); }
        } catch (IOException e) {
            AntiMod.LOGGER.warn("Не удалось сохранить настройки меню: {}", e.getMessage());
        }
    }

    private static void put(Properties p, String key, Object value) { p.setProperty(key, String.valueOf(value)); }
    private static int intValue(Properties p, String k, int d) { try { return Integer.parseInt(p.getProperty(k, "")); } catch (RuntimeException e) { return d; } }
    private static double doubleValue(Properties p, String k, double d) { try { return Double.parseDouble(p.getProperty(k, "")); } catch (RuntimeException e) { return d; } }
    private static boolean boolValue(Properties p, String k, boolean d) { String v=p.getProperty(k); return v==null?d:Boolean.parseBoolean(v); }
    private static int clamp(int v,int lo,int hi) { return Math.max(lo,Math.min(hi,v)); }

    private static <E extends Enum<E>> E enumValue(Properties p,String k,Class<E> type,E d) { try { return Enum.valueOf(type,p.getProperty(k,"")); } catch (RuntimeException e) { return d; } }

    static final class UiState {
        int page; int previewMode = 2;
        double yaw = 30, pitch = 25, zoom = 1.0; boolean autoRotate;
    }
}
