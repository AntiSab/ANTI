package dev.anti.architecture;

import dev.anti.core.BlockOp;
import dev.anti.core.BuildingPlan;
import dev.anti.core.Facing;
import dev.anti.core.Pos;
import dev.anti.core.Role;
import dev.anti.materials.PaletteClimate;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

/**
 * Лес на участке: деревья из образцов библиотеки (вид — по климату палитры участка, иногда чужой), стоящие не впритык
 * друг к другу, и редкие цветы под ними. Земля (трава) уже есть под планом, план лежит поверх неё: слой 0 — первый блок над
 * травой. Деревья не выходят кроной за границу участка, поэтому соседние участки и дороги остаются чистыми.
 */
public final class Forest {
    /** Деревьев на участок не меньше: даже самая редкая роща — не пустырь. */
    private static final int ATTEMPTS_PER_CELL_DIVISOR = 5;

    private Forest() {}

    /**
     * @param width      ширина участка по X
     * @param depth      глубина участка по Z
     * @param seed       seed участка: тот же участок — тот же лес
     * @param paletteId  палитра участка (по ней выбирается климат деревьев)
     */
    public static BuildingPlan plan(int width, int depth, long seed, String paletteId) {
        PlanGrid g = new PlanGrid(width, depth, 0);
        SplittableRandom rnd = new SplittableRandom(seed * 0x9E3779B97F4A7C15L + 0x7F0E57);
        PaletteClimate climate = TreeLibrary.climateOf(paletteId);
        List<int[]> trees = new ArrayList<>();
        for (int attempt = 0; attempt < width * depth / ATTEMPTS_PER_CELL_DIVISOR; attempt++) {
            int x = 2 + rnd.nextInt(Math.max(1, width - 4));
            int z = 2 + rnd.nextInt(Math.max(1, depth - 4));
            TreeLibrary.Tree t = TreeLibrary.pick(rnd, 7, 22, climate);
            if (t == null) {
                continue;
            }
            int r = t.radius();
            boolean ok = x - r >= 0 && x + r < width && z - r >= 0 && z + r < depth;
            for (int[] o : trees) {
                ok &= Math.hypot(o[0] - x, o[1] - z) >= Math.max(4, (r + o[2]) * 0.6);
            }
            if (ok) {
                trees.add(new int[] {x, z, r});
                TreeLibrary.place(g, t, x, 0, z, rnd.nextInt(4));
            }
        }
        // подлесок: редкие цветы там, где ничего не стоит
        for (int x = 0; x < width; x++) {
            for (int z = 0; z < depth; z++) {
                if (rnd.nextInt(100) < 3) {
                    g.putIfFree(x, 0, z, Role.PLANT, Facing.NORTH, dev.anti.core.Variant.NONE, 0);
                }
            }
        }
        List<BlockOp> ops = g.sortedOps();
        return new BuildingPlan(g.sizeX, Math.max(1, g.maxY() + 1), g.sizeZ, List.copyOf(ops), new Pos(width / 2, 0, depth),
                Facing.SOUTH, 0, g.entities, false);
    }
}
