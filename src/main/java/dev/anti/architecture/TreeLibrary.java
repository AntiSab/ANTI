package dev.anti.architecture;

import dev.anti.build.PaletteStore;
import dev.anti.core.BlockOp;
import dev.anti.core.Facing;
import dev.anti.core.Role;
import dev.anti.core.Variant;
import dev.anti.materials.Palette;
import dev.anti.materials.PaletteClimate;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.GZIPInputStream;

/**
 * Деревья по образцам игрока (treerepository10948005.schematic): 181 дерево до 17×17 в плане и 26 в высоту — дубы, ели,
 * берёзы, тропические, тёмные дубы, акация, сакура и сухие. Хранятся в ресурсе anti_trees.txt.gz (см. его заголовок).
 * Блоки деревьев не зависят от палитры: роль TREE_TRUNK или TREE_CROWN, а конкретный блок — по ключу операции
 * ({@link #blockId(int)}), ось лежащего бревна — вариантом AXIS_X / AXIS_Z.
 */
public final class TreeLibrary {
    private TreeLibrary() {}

    /** Дерево: порода, габарит, клетка ствола у земли (ox, oz) и клетки x | y &lt;&lt; 5 | z &lt;&lt; 10 | ключ блока &lt;&lt; 16. */
    public record Tree(int number, String species, int width, int height, int depth, int ox, int oz, int[] cells) {
        /** Насколько крона выходит от ствола в самую дальнюю сторону. */
        public int radius() {
            return Math.max(Math.max(ox, width - 1 - ox), Math.max(oz, depth - 1 - oz));
        }
    }

    private static final List<String> BLOCKS = new ArrayList<>();
    private static final List<Variant> AXES = new ArrayList<>();
    private static final List<Tree> TREES = new ArrayList<>();

    /**
     * Климат палитры: деревья спрашивают его на каждое дерево, а считается он по всем блокам шести ролей.
     * Блоки роли неизменяемы и входят в equals палитры, поэтому снимок корректен и после перезагрузки палитр.
     */
    private static final Map<Palette, PaletteClimate> CLIMATE = new ConcurrentHashMap<>();

    static {
        load();
    }

    private static void load() {
        try (InputStream raw = TreeLibrary.class.getResourceAsStream("/anti_trees.txt.gz")) {
            if (raw == null) {
                return;
            }
            BufferedReader in = new BufferedReader(new InputStreamReader(new GZIPInputStream(raw), StandardCharsets.UTF_8));
            Map<Character, Integer> keys = new HashMap<>();
            String line;
            while ((line = in.readLine()) != null) {
                if (line.startsWith("K ")) {
                    String[] p = line.split(" ");
                    BLOCKS.add(p[2]);
                    AXES.add(p.length > 3 ? (p[3].equals("x") ? Variant.AXIS_X : Variant.AXIS_Z) : Variant.NONE);
                    keys.put(p[1].charAt(0), BLOCKS.size());
                } else if (line.startsWith("T ")) {
                    String[] p = line.split(" ");
                    int w = Integer.parseInt(p[3]), h = Integer.parseInt(p[4]), d = Integer.parseInt(p[5]);
                    List<Integer> cells = new ArrayList<>();
                    for (int y = 0; y < h; y++) {
                        for (int z = 0; z < d; z++) {
                            String row = in.readLine();
                            for (int x = 0; x < w; x++) {
                                Integer k = keys.get(row.charAt(x));
                                if (k != null) {
                                    cells.add(x | y << 5 | z << 10 | k << 16);
                                }
                            }
                        }
                    }
                    TREES.add(new Tree(Integer.parseInt(p[1]), p[2], w, h, d, Integer.parseInt(p[6]), Integer.parseInt(p[7]),
                            cells.stream().mapToInt(Integer::intValue).toArray()));
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Не читается anti_trees.txt.gz", e);
        }
    }

    public static List<Tree> all() {
        return Collections.unmodifiableList(TREES);
    }

    /** Блок по ключу операции дерева (1…); 0 или неизвестный ключ — null. */
    public static String blockId(int key) {
        return key >= 1 && key <= BLOCKS.size() ? BLOCKS.get(key - 1) : null;
    }

    private static boolean trunk(String id) {
        return id.endsWith("_log") || id.endsWith("_wood") || id.endsWith("_fence") || id.endsWith("_planks");
    }

    /**
     * Случайное дерево, которое помещается: крона не дальше maxRadius от ствола, высота не больше maxHeight;
     * species — допустимые породы (пусто — любые, кроме сухих). Если ничего не подходит — null.
     */
    public static Tree pick(SplittableRandom rnd, int maxRadius, int maxHeight, Set<String> species) {
        List<Tree> fit = new ArrayList<>();
        for (Tree t : TREES) {
            boolean kind = species.isEmpty() ? !t.species().equals("dead") : species.contains(t.species());
            if (kind && t.radius() <= maxRadius && t.height() <= maxHeight) {
                fit.add(t);
            }
        }
        return fit.isEmpty() ? null : fit.get(rnd.nextInt(fit.size()));
    }

    /** Породы по климату палитры: тёплая — тропики, холодная — ели, нейтральная — дубы и берёзы. */
    static Set<String> speciesFor(PaletteClimate climate) {
        return switch (climate) {
            case WARM -> Set.of("jungle", "acacia");
            case COLD -> Set.of("spruce");
            case NEUTRAL -> Set.of("oak", "birch", "dark_oak", "cherry");
        };
    }

    /**
     * Дерево под климат палитры: в 90% случаев порода палитры, в 10% — любая другая (кроме сухих); если подходящей по размеру
     * нет, берётся любая. Рандом деревьев привязан к палитре, а не выбирается наугад.
     */
    public static Tree pick(SplittableRandom rnd, int maxRadius, int maxHeight, PaletteClimate climate) {
        Set<String> own = speciesFor(climate);
        boolean other = rnd.nextInt(100) < 10;
        Tree t = other ? pickOther(rnd, maxRadius, maxHeight, own) : pick(rnd, maxRadius, maxHeight, own);
        return t != null ? t : pick(rnd, maxRadius, maxHeight, Set.of());
    }

    private static Tree pickOther(SplittableRandom rnd, int maxRadius, int maxHeight, Set<String> exclude) {
        List<Tree> fit = new ArrayList<>();
        for (Tree t : TREES) {
            if (!exclude.contains(t.species()) && !t.species().equals("dead") && t.radius() <= maxRadius && t.height() <= maxHeight) {
                fit.add(t);
            }
        }
        return fit.isEmpty() ? null : fit.get(rnd.nextInt(fit.size()));
    }

    /** Климат палитры по её id (палитра не найдена — нейтральный). */
    public static PaletteClimate climateOf(String paletteId) {
        try {
            Palette palette = PaletteStore.get(paletteId).orElse(null);
            if (palette == null) {
                return PaletteClimate.NEUTRAL;
            }
            PaletteClimate climate = CLIMATE.get(palette);
            if (climate == null) {
                climate = PaletteClimate.of(palette);
                CLIMATE.put(palette, climate);
            }
            return climate;
        } catch (Throwable e) {
            return PaletteClimate.NEUTRAL; // палитры не загружены (тесты, до запуска мода)
        }
    }

    /**
     * Ставит дерево стволом в клетку (x, z), нижний блок ствола на высоте y, повёрнутым на rot четвертей.
     * Занимает только свободные клетки (или воздух): дерево не ломает постройки рядом. Под кроной два блока прохода.
     */
    public static void place(PlanGrid g, Tree t, int x, int y, int z, int rot) {
        place(g, t, x, y, z, rot, 2);
    }

    /**
     * То же; ниже clearance блоков от земли остаётся только ствол (брёвна у ствола и в соседних клетках): низкие ветви и листва
     * не перегораживают дорожки, входы и дворики, под кроной можно пройти.
     */
    public static void place(PlanGrid g, Tree t, int x, int y, int z, int rot, int clearance) {
        for (int c : t.cells()) {
            int cx = (c & 31) - t.ox(), cy = (c >> 5) & 31, cz = ((c >> 10) & 31) - t.oz();
            int key = c >>> 16;
            if (cy < clearance && (Math.abs(cx) > 1 || Math.abs(cz) > 1 || !trunk(BLOCKS.get(key - 1)))) {
                continue;
            }
            for (int i = 0; i < (rot & 3); i++) {
                int nx = -cz;
                cz = cx;
                cx = nx;
            }
            Variant axis = AXES.get(key - 1);
            if ((rot & 1) == 1 && axis != Variant.NONE) {
                axis = axis == Variant.AXIS_X ? Variant.AXIS_Z : Variant.AXIS_X;
            }
            BlockOp cur = g.get(x + cx, y + cy, z + cz);
            if (cur == null || cur.role() == Role.AIR) {
                g.put(x + cx, y + cy, z + cz, trunk(BLOCKS.get(key - 1)) ? Role.TREE_TRUNK : Role.TREE_CROWN, Facing.NORTH, axis, key);
            }
        }
    }
}
