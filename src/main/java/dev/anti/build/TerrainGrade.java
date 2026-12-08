package dev.anti.build;

import dev.anti.core.Facing;
import dev.anti.core.Role;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Планировка участка при небольшом перепаде высот. Корпус постройки стоит на уровне земли (groundY), а покрытие участка
 * (газон, дорожки, у дороги — всё полотно) идёт за рельефом: каждый столбец получает свою высоту, соседние столбцы
 * отличаются не больше чем на блок. Вокруг участка земля срезается или подсыпается откосом (блок высоты на блок
 * в стороне), чтобы между постройкой и местностью не было обрыва.
 * <p>
 * Перепад больше {@link #STEEP} блоков не планируется: {@link #of} возвращает null, и всё, что выше уровня земли, срезается.
 * <p>
 * Дорога идёт по своему профилю, как в мире «Город»: поперёк полотно ровное, вдоль высота меняется на полблока не чаще,
 * чем раз в {@link RoadProfile#STEP} блоков (нечётный полублок — плита поверх полотна, её ставит {@link TerrainFit}). Профиль
 * подбирается как можно ближе к средней высоте земли поперёк дороги; где склон круче, полотно врезается в него или
 * идёт по подсыпке. Перепад у дороги не ограничен.
 */
final class TerrainGrade {
    /** Перепад высот участка (вместе с уровнем земли постройки), выше которого местность не подстраивается, а срезается. */
    static final int STEEP = 7;
    /** Ширина откоса вокруг участка. */
    static final int RING = 7;

    private static final int INF = 1 << 28;
    private static final byte RING_CELL = 0, OVERHANG = 1, FIXED = 2, FOLLOWER = 3;

    private final int x0, z0, w, d;
    private final byte[] kind;
    private final int[] level;
    private final int groundY;
    private final List<int[]> ring = new ArrayList<>();
    /** Профиль дороги: высота в полублоках над groundY для каждой координаты вдоль дороги (null — не дорога). */
    private int[] profile;
    private boolean alongX;
    private int along0;

    private TerrainGrade(int x0, int z0, int w, int d, int groundY) {
        this.x0 = x0;
        this.z0 = z0;
        this.w = w;
        this.d = d;
        this.groundY = groundY;
        this.kind = new byte[w * d];
        this.level = new int[w * d];
    }

    /**
     * @param columns столбцы плана: нижний y и роль на уровне земли (ordinal, -1 — нет земли: свесы, балконы)
     * @param anchors столбцы подхода к входу: высота, которую менять нельзя
     * @param road    дорога: всё полотно идёт за рельефом
     * @param soil    роли покрытия участка, которые идут за рельефом
     * @return планировка или null, если участок слишком крутой
     */
    static TerrainGrade of(TerrainFit.Probe world, Map<Long, int[]> columns, int groundY, Map<Long, Integer> anchors,
                           boolean road, Set<Role> soil) {
        return of(world, columns, groundY, anchors, road, soil, null, false);
    }

    static TerrainGrade of(TerrainFit.Probe world, Map<Long, int[]> columns, int groundY, Map<Long, Integer> anchors,
                           boolean road, Set<Role> soil, Facing along) {
        return of(world, columns, groundY, anchors, road, soil, along, false);
    }

    /**
     * @param along направление дороги в мире от дальнего конца к ближнему, где стоит игрок (точка привязки): на ближнем
     *              конце полотно лежит прямо на земле, а дальше уже по правилу; null — по длинной стороне участка, без привязки
     * @param joined ближний конец — не на земле, а на уровне groundY: стык с соседней дорогой, которая там уже лежит
     */
    static TerrainGrade of(TerrainFit.Probe world, Map<Long, int[]> columns, int groundY, Map<Long, Integer> anchors,
                           boolean road, Set<Role> soil, Facing along, boolean joined) {
        return of(world, columns, groundY, anchors, road, soil, along, joined, null);
    }

    /**
     * @param ramp уровень задан снаружи ({@link dev.anti.config.Terrain#LEVEL}): полотно дороги не следит за землёй и идёт
     *             от groundY на ramp полублоков к высокой координате вдоль дороги; null — по земле
     */
    static TerrainGrade of(TerrainFit.Probe world, Map<Long, int[]> columns, int groundY, Map<Long, Integer> anchors,
                           boolean road, Set<Role> soil, Facing along, boolean joined, Integer ramp) {
        int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
        for (Long k : concat(columns.keySet(), anchors.keySet())) {
            int x = x(k), z = z(k);
            minX = Math.min(minX, x);
            maxX = Math.max(maxX, x);
            minZ = Math.min(minZ, z);
            maxZ = Math.max(maxZ, z);
        }
        if (minX > maxX) {
            return null;
        }
        TerrainGrade g = new TerrainGrade(minX - RING, minZ - RING, maxX - minX + 1 + 2 * RING, maxZ - minZ + 1 + 2 * RING, groundY);
        int[] surf = new int[g.kind.length];
        int lo = groundY, hi = groundY;
        for (Map.Entry<Long, int[]> e : columns.entrySet()) {
            int x = x(e.getKey()), z = z(e.getKey()), i = g.idx(x, z);
            int[] c = e.getValue();
            if (c[1] < 0) {
                g.kind[i] = OVERHANG;
                continue;
            }
            int s = TerrainFit.surface(world, x, groundY + TerrainFit.CUT_HEIGHT, z);
            surf[i] = s == Integer.MIN_VALUE ? groundY : s;
            lo = Math.min(lo, surf[i]);
            hi = Math.max(hi, surf[i]);
            g.kind[i] = FOLLOWER;
            if (!road && !soil.contains(Role.values()[c[1]])) {
                g.kind[i] = FIXED;
                g.level[i] = groundY;
            }
        }
        if (!road && hi - lo > STEEP) {
            return null;
        }
        for (Map.Entry<Long, Integer> e : anchors.entrySet()) {
            int i = g.idx(x(e.getKey()), z(e.getKey()));
            g.kind[i] = FIXED;
            g.level[i] = e.getValue();
        }
        if (road && ramp != null) {
            g.alongX = along != null ? along.dx != 0 : maxX - minX > maxZ - minZ;
            g.gradeLevel(ramp);
        } else if (road) {
            g.alongX = along != null ? along.dx != 0 : maxX - minX > maxZ - minZ;
            g.gradeRoad(surf, along == null ? 0 : along.dx + along.dz, joined);
        } else {
            g.gradeFootprint(surf, 1);
        }
        g.gradeRing(world);
        return g;
    }

    /**
     * Профиль дороги: средняя высота земли поперёк полотна в каждой точке вдоль, затем ближайший к ней (по сумме отклонений)
     * профиль в полублоках, где высота меняется на полублок не чаще, чем раз в {@link RoadProfile#STEP} блоков. Все столбцы
     * поперёк получают одну высоту. toNear — знак направления к ближнему концу вдоль оси (0 — без привязки).
     */
    private void gradeRoad(int[] surf, int toNear, boolean joined) {
        int n = alongX ? w : d;
        along0 = alongX ? x0 : z0;
        long[] sum = new long[n];
        int[] count = new int[n];
        for (int x = 0; x < w; x++) {
            for (int z = 0; z < d; z++) {
                int i = x * d + z;
                if (kind[i] == FOLLOWER) {
                    int a = alongX ? x : z;
                    sum[a] += surf[i] - groundY;
                    count[a]++;
                }
            }
        }
        double[] target = new double[n];
        boolean any = false;
        for (int a = 0; a < n; a++) {
            if (count[a] > 0) {
                target[a] = 2.0 * sum[a] / count[a];
                any = true;
            } else {
                target[a] = Double.NaN;
            }
        }
        if (!any) {
            return;
        }
        int anchor = -1; // ближний конец полотна: там полотно прямо на земле
        for (int a = 0; a < n; a++) {
            if (count[a] > 0 && (anchor < 0 || toNear > 0)) {
                anchor = a;
            }
        }
        if (joined && toNear != 0) {
            target[anchor] = 0; // стык: полотно начинается вровень с соседней дорогой, дальше — по правилу
        }
        profile = RoadProfile.fit(target, toNear == 0 ? -1 : anchor);
        for (int x = 0; x < w; x++) {
            for (int z = 0; z < d; z++) {
                int i = x * d + z;
                if (kind[i] == FOLLOWER) {
                    level[i] = groundY + Math.floorDiv(profile[alongX ? x : z], 2);
                }
            }
        }
    }

    /**
     * Дорога между двумя уровнями, заданными снаружи (перекрёстки квартала): ровно ramp полублоков от низкой координаты к
     * высокой. Ступеней на полублок между концами ramp − 1 (последняя — на стыке с плитой перекрёстка), они разнесены на длину
     * полотна, делённую на ramp, то есть не чаще, чем раз в {@link RoadProfile#STEP} блоков, если ramp на это рассчитан.
     */
    private void gradeLevel(int ramp) {
        int n = alongX ? w : d;
        along0 = alongX ? x0 : z0;
        int first = n, last = -1;
        for (int x = 0; x < w; x++) {
            for (int z = 0; z < d; z++) {
                if (kind[x * d + z] == FOLLOWER) {
                    int a = alongX ? x : z;
                    first = Math.min(first, a);
                    last = Math.max(last, a);
                }
            }
        }
        profile = new int[n];
        if (last < first) {
            return;
        }
        int length = last - first + 1, steps = Math.abs(ramp), sign = Integer.signum(ramp);
        for (int a = 0; a < n; a++) {
            int s = Math.max(0, Math.min(a, last) - first);
            // ступень k стоит на расстоянии k·length/steps от начала полотна; последняя (steps-я) — уже на стыке с перекрёстком
            int done = steps == 0 ? 0 : Math.min(steps - 1, (int) ((long) s * steps / length));
            profile[a] = sign * done;
        }
        for (int x = 0; x < w; x++) {
            for (int z = 0; z < d; z++) {
                int i = x * d + z;
                if (kind[i] == FOLLOWER) {
                    level[i] = groundY + Math.floorDiv(profile[alongX ? x : z], 2);
                }
            }
        }
    }

    /** Высота полотна дороги в столбце в полублоках над нулём мира (для проверки стыков); без профиля — по уровню земли. */
    int halfHeight(int x, int z) {
        int a = (alongX ? x : z) - along0;
        return profile != null && a >= 0 && a < profile.length ? 2 * groundY + profile[a] : 2 * levelAt(x, z);
    }

    /** Полублок над полотном дороги: столбец стоит на нечётной высоте профиля, поверх его покрытия ложится плита. */
    boolean halfStep(int x, int z) {
        int a = (alongX ? x : z) - along0;
        return profile != null && a >= 0 && a < profile.length && (profile[a] & 1) != 0;
    }

    /** Высота столбца участка — для покрытия она своя, у корпуса и подхода — уровень земли. */
    int dy(int x, int z, Role role) {
        int i = idx(x, z);
        if (profile != null) {
            // у дороги высота зависит только от места вдоль неё: навесные части (плечи фонарей) едут вместе с полотном
            int a = (alongX ? x : z) - along0;
            return a >= 0 && a < profile.length ? Math.floorDiv(profile[a], 2) : 0;
        }
        if (i >= 0 && kind[i] == FOLLOWER) {
            return level[i] - groundY;
        }
        if (role == Role.TREE_CROWN || role == Role.TREE_TRUNK || role == Role.YARD_LEAVES || role == Role.YARD_LOG) {
            // крона дерева шире ствола: свисающие над соседним столбцом блоки едут вместе со стволом
            for (int r = 1; r <= 3; r++) {
                for (int dx = -r; dx <= r; dx++) {
                    for (int dz = -r; dz <= r; dz++) {
                        int j = idx(x + dx, z + dz);
                        if (j >= 0 && kind[j] == FOLLOWER) {
                            return level[j] - groundY;
                        }
                    }
                }
            }
        }
        return 0;
    }

    /** Уровень земли столбца; в столбцах вне планировки — groundY. */
    int levelAt(int x, int z) {
        int i = idx(x, z);
        return i >= 0 && (kind[i] == FOLLOWER || kind[i] == FIXED) ? level[i] : groundY;
    }

    /** Откос вокруг участка: x, z, естественная высота, высота после планировки. */
    List<int[]> ring() {
        return ring;
    }

    private void gradeFootprint(int[] surf, int smoothing) {
        int n = kind.length;
        int[] target = new int[n];
        for (int x = 0; x < w; x++) {
            for (int z = 0; z < d; z++) {
                int i = x * d + z;
                if (kind[i] != FOLLOWER) {
                    continue;
                }
                long sum = 0;
                int count = 0;
                for (int dx = -smoothing; dx <= smoothing; dx++) {
                    for (int dz = -smoothing; dz <= smoothing; dz++) {
                        int cx = x + dx, cz = z + dz;
                        if (cx >= 0 && cx < w && cz >= 0 && cz < d && kind[cx * d + cz] == FOLLOWER) {
                            sum += surf[cx * d + cz];
                            count++;
                        }
                    }
                }
                target[i] = (int) Math.round((double) sum / count);
            }
        }
        // верхняя граница: не круче блока на блок от соседей и от корпуса; нижняя — от корпуса
        int[] upper = new int[n], lower = new int[n];
        Arrays.fill(upper, INF);
        Arrays.fill(lower, -INF);
        for (int i = 0; i < n; i++) {
            if (kind[i] == FOLLOWER) {
                upper[i] = target[i];
            } else if (kind[i] == FIXED) {
                upper[i] = level[i];
                lower[i] = level[i];
            }
        }
        sweep(upper, true);
        sweep(lower, false);
        for (int i = 0; i < n; i++) {
            if (kind[i] == FOLLOWER) {
                level[i] = Math.max(lower[i], upper[i]);
            }
        }
    }

    private void gradeRing(TerrainFit.Probe world) {
        int n = kind.length;
        int[] upper = new int[n], lower = new int[n];
        Arrays.fill(upper, INF);
        Arrays.fill(lower, -INF);
        boolean any = false;
        for (int i = 0; i < n; i++) {
            if (kind[i] == FOLLOWER || kind[i] == FIXED) {
                upper[i] = level[i];
                lower[i] = level[i];
                any = true;
            }
        }
        if (!any) {
            return;
        }
        sweep(upper, true);
        sweep(lower, false);
        for (int x = 0; x < w; x++) {
            for (int z = 0; z < d; z++) {
                int i = x * d + z;
                if (kind[i] != RING_CELL) {
                    continue;
                }
                int s = TerrainFit.surface(world, x0 + x, groundY + TerrainFit.CUT_HEIGHT, z0 + z);
                if (s == Integer.MIN_VALUE) {
                    continue;
                }
                int h = Math.max(lower[i], Math.min(s, upper[i]));
                if (h != s && world.natural(x0 + x, s, z0 + z)) {
                    ring.add(new int[] {x0 + x, z0 + z, s, h});
                }
            }
        }
    }

    /** Расстояние в блоках по сетке: upper[i] = min(upper[j] + расстояние), lower[i] = max(lower[j] - расстояние). */
    private void sweep(int[] a, boolean min) {
        int step = min ? 1 : -1;
        for (int x = 0; x < w; x++) {
            for (int z = 0; z < d; z++) {
                relax(a, x * d + z, x > 0 ? (x - 1) * d + z : -1, z > 0 ? x * d + z - 1 : -1, step, min);
            }
        }
        for (int x = w - 1; x >= 0; x--) {
            for (int z = d - 1; z >= 0; z--) {
                relax(a, x * d + z, x < w - 1 ? (x + 1) * d + z : -1, z < d - 1 ? x * d + z + 1 : -1, step, min);
            }
        }
    }

    private static void relax(int[] a, int i, int p, int q, int step, boolean min) {
        a[i] = pull(a, i, p, step, min);
        a[i] = pull(a, i, q, step, min);
    }

    private static int pull(int[] a, int i, int from, int step, boolean min) {
        if (from < 0 || Math.abs(a[from]) >= INF) {
            return a[i];
        }
        int v = a[from] + step;
        return min ? Math.min(a[i], v) : Math.max(a[i], v);
    }

    private int idx(int x, int z) {
        int cx = x - x0, cz = z - z0;
        return cx < 0 || cx >= w || cz < 0 || cz >= d ? -1 : cx * d + cz;
    }

    private static List<Long> concat(Set<Long> a, Set<Long> b) {
        List<Long> all = new ArrayList<>(a.size() + b.size());
        all.addAll(a);
        all.addAll(b);
        return all;
    }

    private static int x(long key) {
        return (int) (key >> 32);
    }

    private static int z(long key) {
        return (int) key;
    }
}
