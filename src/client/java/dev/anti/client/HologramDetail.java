package dev.anti.client;

import dev.anti.AntiMod;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * Детализация голограмм (клавиша B), для слабых компьютеров. Выбор хранится в config/anti-hologram.properties.
 * <ul>
 *   <li>полная — оболочка постройки по блокам, с посадкой на рельеф;</li>
 *   <li>упрощённая — активная схема из кубов 2×2×2 (у больших 4×4×4), остальные — коробками габаритов;</li>
 *   <li>габариты — у всех схем только коробка: блоки и рельеф не считаются, схема двигается мгновенно.</li>
 * </ul>
 * Кроме полной, у активной схемы на земле стрелка от входа к дому: видно, где вход и куда схема повёрнута.
 */
enum HologramDetail {
    FULL("полная"),
    SIMPLE("упрощённая"),
    BOX("габариты");

    /** Больше стольких блоков — упрощённая схема из кубов 4×4×4, иначе 2×2×2. */
    private static final int BIG = 60_000;
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("anti-hologram.properties");
    private static HologramDetail current;

    final String label;

    HologramDetail(String label) {
        this.label = label;
    }

    static HologramDetail current() {
        if (current == null) {
            current = load();
        }
        return current;
    }

    /** Следующая по кругу: полная → упрощённая → габариты → полная; выбор сохраняется. */
    static HologramDetail next() {
        return set(values()[(current().ordinal() + 1) % values().length]);
    }

    /** Подробнее на шаг (more) или проще, не дальше полной и габаритов; выбор сохраняется. */
    static HologramDetail step(boolean more) {
        int i = Math.max(0, Math.min(values().length - 1, current().ordinal() + (more ? -1 : 1)));
        return set(values()[i]);
    }

    private static HologramDetail set(HologramDetail d) {
        if (d != current) {
            current = d;
            save(d);
        }
        return d;
    }

    /** Размер куба упрощённой схемы по числу блоков постройки. */
    static int cell(int blocks) {
        return blocks > BIG ? 4 : 2;
    }

    private static HologramDetail load() {
        if (!Files.isRegularFile(FILE)) {
            return FULL;
        }
        Properties p = new Properties();
        try (InputStream in = Files.newInputStream(FILE)) {
            p.load(in);
            return valueOf(p.getProperty("detail", FULL.name()));
        } catch (IOException | IllegalArgumentException e) {
            return FULL;
        }
    }

    private static void save(HologramDetail d) {
        Properties p = new Properties();
        p.setProperty("detail", d.name());
        try {
            Files.createDirectories(FILE.getParent());
            try (OutputStream out = Files.newOutputStream(FILE)) {
                p.store(out, "ANTI hologram detail: FULL, SIMPLE, BOX");
            }
        } catch (IOException e) {
            AntiMod.LOGGER.warn("Не удалось сохранить детализацию голограмм: {}", e.getMessage());
        }
    }
}
