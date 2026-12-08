package dev.anti.architecture;

import dev.anti.core.BlockKind;
import dev.anti.core.BlockOp;
import dev.anti.core.Pos;
import dev.anti.core.Role;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Упрощённая модель прохода игрока по списку операций: твёрдые блоки, двери и мебель без столкновения проходимы,
 * ниже groundY (вне AIR-операций) — земля. Шаг вверх на 1 (на полный блок — только если над головой свободно для прыжка,
 * на ступень лестницы — всегда), спуск до 3 блоков, высота игрока 2.
 */
final class PlanWalker {
    private final Set<Pos> solid = new HashSet<>();
    private final Set<Pos> air = new HashSet<>();
    private final Set<Pos> stairs = new HashSet<>();
    private final Set<Pos> ladders = new HashSet<>();
    private final int groundY;
    private final Set<Pos> visited = new HashSet<>();

    PlanWalker(List<BlockOp> ops, int groundY) {
        this.groundY = groundY;
        for (BlockOp op : ops) {
            if (op.role() == Role.AIR) {
                air.add(op.pos());
            } else if (op.role() == Role.LADDER) {
                air.add(op.pos()); // скоба без столкновения: по ней лезут вверх и вниз
                ladders.add(op.pos());
            } else if (op.role() == Role.FURNITURE && thin(op)) {
                air.add(op.pos()); // кнопка, крюк, нажимная плита, ковёр — без столкновения
            } else if (op.role().kind() != BlockKind.DOOR) {
                solid.add(op.pos());
                if (op.role() == Role.STAIRS || op.role() == Role.ROOF_STAIRS) {
                    stairs.add(op.pos());
                }
            }
        }
    }

    boolean isSolid(int x, int y, int z) {
        Pos p = new Pos(x, y, z);
        return solid.contains(p) || (y <= groundY && !air.contains(p));
    }

    private boolean standable(int x, int y, int z) {
        return !isSolid(x, y, z) && !isSolid(x, y + 1, z) && isSolid(x, y - 1, z);
    }

    /** Обход в ширину от стартовой клетки (ноги игрока). Возвращает множество достижимых клеток. */
    Set<Pos> explore(Pos start, int minX, int maxX, int minY, int maxY, int minZ, int maxZ) {
        visited.clear();
        if (!standable(start.x(), start.y(), start.z())) {
            return visited;
        }
        ArrayDeque<Pos> queue = new ArrayDeque<>();
        queue.add(start);
        visited.add(start);
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        while (!queue.isEmpty()) {
            Pos cur = queue.poll();
            for (int[] dir : dirs) {
                int nx = cur.x() + dir[0];
                int nz = cur.z() + dir[1];
                if (nx < minX || nx > maxX || nz < minZ || nz > maxZ) {
                    continue;
                }
                for (int dy = 1; dy >= -3; dy--) {
                    int ny = cur.y() + dy;
                    if (ny < minY || ny > maxY || !standable(nx, ny, nz)) {
                        continue;
                    }
                    boolean onStair = stairs.contains(new Pos(nx, ny - 1, nz));
                    if (dy == 1 && !onStair && isSolid(cur.x(), cur.y() + 2, cur.z())) {
                        continue; // на полный блок нужен прыжок, на ступень лестницы — нет
                    }
                    boolean clear = true;
                    for (int k = ny; k <= cur.y() + 1; k++) {
                        if (isSolid(nx, k, nz)) {
                            clear = false;
                            break;
                        }
                    }
                    if (!clear) {
                        continue;
                    }
                    Pos next = new Pos(nx, ny, nz);
                    if (visited.add(next)) {
                        queue.add(next);
                    }
                    break; // берём самый высокий допустимый вариант
                }
                // соседняя клетка со скобой (на уровне ног или на блок ниже — спуск сверху): лезем по всему столбцу и сходим
                // на любой этаж, где рядом есть пол
                for (int yy = cur.y(); yy >= cur.y() - 1; yy--) {
                    if (!ladders.contains(new Pos(nx, yy, nz))) {
                        continue;
                    }
                    int lo = yy, hi = yy;
                    while (ladders.contains(new Pos(nx, lo - 1, nz))) {
                        lo--;
                    }
                    while (ladders.contains(new Pos(nx, hi + 1, nz))) {
                        hi++;
                    }
                    for (int y = lo; y <= hi; y++) {
                        for (int[] ex : dirs) {
                            int ax = nx + ex[0], az = nz + ex[1];
                            for (int ey = y; ey <= y + 1; ey++) {
                                if (ax >= minX && ax <= maxX && az >= minZ && az <= maxZ && ey >= minY && ey <= maxY
                                        && standable(ax, ey, az)) {
                                    Pos p = new Pos(ax, ey, az);
                                    if (visited.add(p)) {
                                        queue.add(p);
                                    }
                                }
                            }
                        }
                    }
                    break;
                }
            }
        }
        return visited;
    }
    /** Блок без столкновения (кнопка, крюк, нажимная плита, ковёр) или пусто: сквозь него можно пройти. */
    static boolean thin(BlockOp o) {
        return o == null || o.role() == Role.AIR || o.role() == Role.FURNITURE && thin(RoomTemplates.state(o.variantKey()));
    }

    private static boolean thin(String state) {
        return state != null && (state.contains("button") || state.contains("tripwire_hook") || state.contains("pressure_plate")
                || state.contains("carpet"));
    }

}
