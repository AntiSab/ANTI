package dev.anti.menu;

import dev.anti.architecture.RoomTemplates;
import dev.anti.core.BlockOp;
import dev.anti.core.BuildingPlan;
import dev.anti.core.Role;

import java.util.ArrayList;
import java.util.List;

/**
 * Программный 3D-предпросмотр: лучи в ортографической проекции проходят по сетке блоков плана (обход по
 * вокселям), первый встреченный блок даёт цвет с затенением по грани. Не зависит от Minecraft и видеокарты,
 * поэтому проверяется тестами. Система координат плана: x на восток, y вверх, z на юг; фасад с входом — +z.
 * yaw 0 — вид спереди (камера с юга), положительный yaw поворачивает камеру вокруг дома, pitch — угол над горизонтом.
 */
public final class VoxelRenderer {
    public static final double MIN_PITCH = -60;
    public static final double MAX_PITCH = 89;
    public static final double MIN_ZOOM = 0.5;
    public static final double MAX_ZOOM = 4.0;

    private static final double[] FACE_SHADE = new double[6];

    static {
        FACE_SHADE[faceIndex(1, 1)] = 1.00;   // верх
        FACE_SHADE[faceIndex(1, -1)] = 0.50;  // низ
        FACE_SHADE[faceIndex(0, 1)] = 0.82;   // восточная грань
        FACE_SHADE[faceIndex(0, -1)] = 0.62;  // западная
        FACE_SHADE[faceIndex(2, 1)] = 0.92;   // южная (фасад)
        FACE_SHADE[faceIndex(2, -1)] = 0.72;  // северная
    }

    /**
     * Как рисовать: table — круглый стол-подставка под домом (узор на нём поворачивается вместе с домом, под домом — тень),
     * hologram — дом фиолетовой полупрозрачной голограммой с яркими рёбрами по силуэту, как схема в мире.
     */
    public record Style(boolean table, boolean hologram) {
        public static final Style PLAIN = new Style(false, false);
    }

    private static final int HOLO_FACE = 0xC89D6BFF;
    private static final int HOLO_EDGE = 0xFFEBDDFF;
    /** Доля грани у ребра, которая рисуется линией контура голограммы. */
    private static final double HOLO_LINE = 0.07;
    private static final int TABLE_TOP = 0xFF2A1B45;
    private static final int TABLE_RING = 0xFF3B2763;
    private static final int TABLE_GLOW = 0xFFB07CFF;
    private static final int TABLE_TICK = 0xFF7E57C2;
    private static final int TABLE_SIDE = 0xFF5A3A99;

    /**
     * Кадр крупнее этого числа пикселей рисуется строками в пуле: строки независимы, а ~0,5 млн лучей
     * в один поток считались дольше, чем кадр интерфейса.
     */
    private static final int PARALLEL_FROM_PIXELS = 200_000;
    /** Свой пул, чтобы предпросмотр не отбирал ядра у чанк-билдера и других задач клиента. */
    private static final java.util.concurrent.ForkJoinPool POOL = new java.util.concurrent.ForkJoinPool(
            Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors() - 2)));

    private final int sx;
    private final int sy;
    private final int sz;
    private final byte[] voxels; // 0 — пусто, иначе номер роли + 1; за ролями идут точные блоки образцов (литералы), без знака
    private final List<String> literals;
    /** Стол считается один раз на предпросмотр: `table()` вызывается на каждый пиксель фона, а `Math.hypot` не интринсится. */
    private final double tableRadius;
    private final double tableThickness;

    private VoxelRenderer(int sx, int sy, int sz, byte[] voxels, List<String> literals) {
        this.literals = literals;
        this.sx = sx;
        this.sy = sy;
        this.sz = sz;
        this.voxels = voxels;
        // радиус стола: дом с углами помещается на нём с запасом; толщина столешницы — от радиуса
        this.tableRadius = Math.sqrt((double) sx * sx + (double) sz * sz) / 2.0 + 1.5;
        this.tableThickness = Math.max(1.0, this.tableRadius * 0.08);
    }

    private static int faceIndex(int axis, int sign) {
        return axis * 2 + (sign > 0 ? 1 : 0);
    }

    public static VoxelRenderer of(BuildingPlan plan) {
        int sx = plan.sizeX();
        int sy = plan.sizeY();
        int sz = plan.sizeZ();
        byte[] voxels = new byte[sx * sy * sz];
        List<String> literals = new ArrayList<>();
        int first = Role.values().length + 1;
        for (BlockOp op : plan.ops()) {
            if (op.role() != Role.AIR) {
                int code = op.role().ordinal() + 1;
                if (op.role() == Role.FURNITURE && op.variantKey() > 0) {
                    // точный блок образца (дорога, фонарь, светофор...) рисуется своим блоком, а не цветом роли «мебель»
                    String state = RoomTemplates.state(op.variantKey());
                    String block = state == null ? null : state.contains("[") ? state.substring(0, state.indexOf('[')) : state;
                    int slot = block == null ? -1 : literals.indexOf(block);
                    if (slot < 0 && block != null && first + literals.size() <= 255) {
                        literals.add(block);
                        slot = literals.size() - 1;
                    }
                    if (slot >= 0) {
                        code = first + slot;
                    }
                }
                voxels[(op.pos().y() * sz + op.pos().z()) * sx + op.pos().x()] = (byte) code;
            }
        }
        return new VoxelRenderer(sx, sy, sz, voxels, List.copyOf(literals));
    }

    /** Блоки образцов в плане: цвет и текстура i-го лежат в массивах после ролей, по индексу Role.values().length + i. */
    public List<String> literals() {
        return literals;
    }

    /** Условный цвет точного блока для предпросмотра без текстур: по ключевым словам в названии, иначе по хешу. */
    public static int literalColor(String blockId) {
        String n = blockId.startsWith("minecraft:") ? blockId.substring(10) : blockId;
        String[][] table = {{"black", "1C1C20"}, {"yellow", "E8C32C"}, {"white", "E8E8E8"}, {"lime", "6CD02A"}, {"red", "B8302A"},
                {"magenta", "B24CD8"}, {"smooth_stone", "9A9A9A"}, {"iron_bars", "8C8F94"}, {"leaves", "4F8A3A"}, {"grass", "5E9D3A"},
                {"sand", "DBCF9B"}, {"path", "977E48"}, {"dirt", "86603F"}, {"stone", "7D7D7D"}, {"lantern", "F2D27A"}, {"lamp", "F2D27A"},
                {"sea_lantern", "CFE8E0"}, {"trapdoor", "8B6A45"}, {"fence", "8B6A45"}, {"wall", "86868A"}, {"bulb", "E0A070"}};
        for (String[] row : table) {
            if (n.contains(row[0])) {
                return 0xFF000000 | Integer.parseInt(row[1], 16);
            }
        }
        int h = n.hashCode() * 0x9E3779B1;
        return 0xFF000000 | 0x606060 | (h & 0x9F9F9F);
    }

    /** Условные цвета ролей (по одному ARGB на роль, индекс — ordinal роли). */
    public static int[] defaultColors() {
        int[] colors = new int[Role.values().length];
        for (Role r : Role.values()) {
            colors[r.ordinal()] = RoleColors.argb(r);
        }
        return colors;
    }

    public static double clampPitch(double pitch) {
        return Math.max(MIN_PITCH, Math.min(MAX_PITCH, pitch));
    }

    public static double clampZoom(double zoom) {
        return Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, zoom));
    }

    /**
     * @param size   сторона квадратного изображения в пикселях
     * @param colors цвета ролей (ARGB, индекс — ordinal роли)
     * @return ARGB-пиксели построчно сверху вниз; фон полностью прозрачный
     */
    public int[] render(int size, double yawDeg, double pitchDeg, double zoom, int[] colors) {
        return render(size, yawDeg, pitchDeg, zoom, colors, null);
    }

    /** Textured rendering: one 16x16 ARGB texture per role ordinal. Null entries fall back to role colours. */
    public int[] render(int size, double yawDeg, double pitchDeg, double zoom, int[] colors, int[][] textures) {
        return render(size, size, yawDeg, pitchDeg, zoom, colors, textures);
    }

    /**
     * Прямоугольное изображение width x height: масштаб задаётся по меньшей стороне, так что здание
     * помещается целиком, а лишнее место занимает фон. Пиксели построчно сверху вниз.
     */
    public int[] render(int width, int height, double yawDeg, double pitchDeg, double zoom, int[] colors, int[][] textures) {
        return render(width, height, yawDeg, pitchDeg, zoom, colors, textures, Style.PLAIN);
    }

    /**
     * Пишет кадр в переданный буфер (длина ≥ width*height). Предпросмотр пересобирается на каждое
     * движение мыши, и новый {@code int[]} на кадр — это ~2 МБ мусора на кадр.
     */
    public void renderInto(int[] target, int width, int height, double yawDeg, double pitchDeg, double zoom,
                           int[] colors, int[][] textures, Style style) {
        renderBody(target, width, height, yawDeg, pitchDeg, zoom, colors, textures, style);
    }

    /** То же, но в заданном стиле: со столом под домом и/или голограммой. */
    public int[] render(int width, int height, double yawDeg, double pitchDeg, double zoom, int[] colors, int[][] textures, Style style) {
        int[] pixels = new int[width * height];
        renderBody(pixels, width, height, yawDeg, pitchDeg, zoom, colors, textures, style);
        return pixels;
    }

    /**
     * Кадр в готовый буфер. Строки независимы, поэтому на больших кадрах рисуятся в пуле:
     * кадр 900×520 — это ~0,5 млн лучей, и в один поток они считались дольше кадра интерфейса.
     */
    private void renderBody(int[] pixels, int width, int height, double yawDeg, double pitchDeg, double zoom,
                            int[] colors, int[][] textures, Style style) {
        int shorter = Math.min(width, height);
        double yaw = Math.toRadians(yawDeg);
        double pitch = Math.toRadians(clampPitch(pitchDeg));
        double cy = Math.cos(yaw);
        double sny = Math.sin(yaw);
        double cp = Math.cos(pitch);
        double sp = Math.sin(pitch);
        double fx = -sny * cp;
        double fy = -sp;
        double fz = -cy * cp;
        double rx = cy;
        double ry = 0;
        double rz = -sny;
        double ux = ry * fz - rz * fy;
        double uy = rz * fx - rx * fz;
        double uz = rx * fy - ry * fx;

        // everything the row lambda touches has to be final
        final double diag;
        final double cxw = sx / 2.0;
        final double czw = sz / 2.0;
        final double cyw;
        final boolean[] shadow;
        if (style.table()) {
            // в кадр помещается и стол: сфера вокруг цилиндра от низа столешницы до верха дома
            double r = tableRadius, h = tableThickness;
            diag = 2 * Math.sqrt(r * r + (sy + h) * (sy + h) / 4.0);
            cyw = (sy - h) / 2.0;
            shadow = footprint();
        } else {
            diag = Math.sqrt((double) sx * sx + (double) sy * sy + (double) sz * sz);
            cyw = sy / 2.0;
            shadow = null;
        }
        double perPixel = diag * 1.08 / (shorter * clampZoom(zoom));

        final boolean holo = style.hologram();
        final int[][] map = holo ? null : textures;
        final boolean table = style.table();
        java.util.function.IntConsumer row = py -> {
            double v = (height / 2.0 - py - 0.5) * perPixel;
            int base = py * width;
            for (int px = 0; px < width; px++) {
                double u = (px + 0.5 - width / 2.0) * perPixel;
                double ox = cxw + rx * u + ux * v - fx * diag;
                double oy = cyw + ry * u + uy * v - fy * diag;
                double oz = czw + rz * u + uz * v - fz * diag;
                int c = cast(ox, oy, oz, fx, fy, fz, colors, map, holo);
                if (table && (c == 0 || fy > 0)) {
                    // сверху дом закрывает стол (он ниже дома), снизу — стол закрывает дом
                    int t = table(ox, oy, oz, fx, fy, fz, shadow);
                    if (t != 0) {
                        c = t;
                    }
                }
                pixels[base + px] = c;
            }
        };
        if ((long) width * height < PARALLEL_FROM_PIXELS || height < 8) {
            for (int py = 0; py < height; py++) {
                row.accept(py);
            }
        } else {
            final int h = height;
            POOL.submit(() -> java.util.stream.IntStream.range(0, h).parallel().forEach(row)).join();
        }
    }

    /** Клетки плана (x, z), над которыми есть блоки: на столе под ними тень. */
    private volatile boolean[] footprint;

    /** Воксели после постройки неизменны, поэтому тень считается один раз на предпросмотр. */
    private boolean[] footprint() {
        boolean[] out = footprint;
        if (out != null) {
            return out;
        }
        boolean[] fresh = new boolean[sx * sz];
        for (int y = 0; y < sy; y++) {
            for (int z = 0; z < sz; z++) {
                for (int x = 0; x < sx; x++) {
                    if (voxels[(y * sz + z) * sx + x] != 0) {
                        fresh[z * sx + x] = true;
                    }
                }
            }
        }
        // гонка benign: оба снимка одинаковы, а поле volatile — читатель видит или null, или готовый массив
        return footprint = fresh;
    }

    /**
     * Луч и стол — цилиндр под планом (верх на y = 0, ось — середина плана): столешница с ободком, кольцом и засечками по
     * краю (видно, как стол поворачивается), под домом — тень; боковина светлее с освещённой стороны. 0 — мимо.
     */
    private int table(double ox, double oy, double oz, double dx, double dy, double dz, boolean[] shadow) {
        double r = tableRadius, h = tableThickness;
        double cx = sx / 2.0, cz = sz / 2.0;
        double best = Double.POSITIVE_INFINITY;
        int kind = 0; // 1 — верх, 2 — низ, 3 — боковина
        if (Math.abs(dy) >= 1e-12) {
            double t = (0 - oy) / dy;
            double x = ox + dx * t - cx, z = oz + dz * t - cz;
            if (t > 0 && t < best && x * x + z * z <= r * r) {
                best = t;
                kind = 1;
            }
            t = (-h - oy) / dy;
            x = ox + dx * t - cx;
            z = oz + dz * t - cz;
            if (t > 0 && t < best && x * x + z * z <= r * r) {
                best = t;
                kind = 2;
            }
        }
        double a = dx * dx + dz * dz;
        if (a > 1e-12) {
            double px = ox - cx, pz = oz - cz;
            double b = 2 * (px * dx + pz * dz), c = px * px + pz * pz - r * r;
            double disc = b * b - 4 * a * c;
            if (disc >= 0) {
                double t = (-b - Math.sqrt(disc)) / (2 * a);
                double y = oy + dy * t;
                if (t > 0 && t < best && y <= 0 && y >= -h) {
                    best = t;
                    kind = 3;
                }
            }
        }
        if (kind == 0) {
            return 0;
        }
        double x = ox + dx * best - cx, z = oz + dz * best - cz;
        if (kind == 3) {
            double len = Math.max(1e-9, Math.sqrt(x * x + z * z));
            double light = 0.62 + 0.3 * ((x / len) * 0.45 + (z / len) * 0.89);
            return shade(TABLE_SIDE, light, 0);
        }
        if (kind == 2) {
            return shade(TABLE_SIDE, 0.45, 0);
        }
        double dist = Math.sqrt(x * x + z * z);
        int color;
        if (dist > r - 0.45) {
            color = TABLE_GLOW;
        } else if (dist > r - 1.4 && Math.floorMod((int) Math.round(Math.toDegrees(Math.atan2(z, x)) / 2.0), 15) == 0) {
            color = TABLE_TICK;
        } else if (Math.abs(dist - r * 0.62) < 0.25) {
            color = TABLE_RING;
        } else {
            color = TABLE_TOP;
        }
        int gx = (int) Math.floor(x + cx), gz = (int) Math.floor(z + cz);
        boolean under = gx >= 0 && gz >= 0 && gx < sx && gz < sz && shadow[gz * sx + gx];
        return shade(color, under ? 0.55 : 1.0, 0);
    }

    private boolean solid(int x, int y, int z) {
        return x >= 0 && y >= 0 && z >= 0 && x < sx && y < sy && z < sz && voxels[(y * sz + z) * sx + x] != 0;
    }

    /**
     * Голограмма: грань — полупрозрачный фиолетовый с затенением, у ребра — яркая линия, если поверхность там кончается
     * или переламывается (соседа в плоскости грани нет либо его грань закрыта); на ровной стене сетки по блокам нет.
     */
    private int hologram(int cx, int cy, int cz, int faceAxis, int faceSign, double hx, double hy, double hz) {
        int nX = faceAxis == 0 ? faceSign : 0;
        int nY = faceAxis == 1 ? faceSign : 0;
        int nZ = faceAxis == 2 ? faceSign : 0;
        if (faceAxis != 0) {
            double frac = hx - Math.floor(hx);
            int side = frac < HOLO_LINE ? -1 : frac > 1 - HOLO_LINE ? 1 : 0;
            if (side != 0) {
                int ax = cx + side;
                if (!solid(ax, cy, cz) || solid(ax + nX, cy + nY, cz + nZ)) {
                    return HOLO_EDGE;
                }
            }
        }
        if (faceAxis != 1) {
            double frac = hy - Math.floor(hy);
            int side = frac < HOLO_LINE ? -1 : frac > 1 - HOLO_LINE ? 1 : 0;
            if (side != 0) {
                int ay = cy + side;
                if (!solid(cx, ay, cz) || solid(cx + nX, ay + nY, cz + nZ)) {
                    return HOLO_EDGE;
                }
            }
        }
        if (faceAxis != 2) {
            double frac = hz - Math.floor(hz);
            int side = frac < HOLO_LINE ? -1 : frac > 1 - HOLO_LINE ? 1 : 0;
            if (side != 0) {
                int az = cz + side;
                if (!solid(cx, cy, az) || solid(cx + nX, cy + nY, az + nZ)) {
                    return HOLO_EDGE;
                }
            }
        }
        int c = shade(HOLO_FACE, FACE_SHADE[faceIndex(faceAxis, faceSign)], 0);
        return (HOLO_FACE & 0xFF000000) | (c & 0x00FFFFFF);
    }
    private int cast(double ox, double oy, double oz, double dx, double dy, double dz, int[] colors, int[][] textures, boolean holo) {
        double tMin = Double.NEGATIVE_INFINITY;
        double tMax = Double.POSITIVE_INFINITY;
        int entryAxis = 0;
        // X
        if (Math.abs(dx) < 1e-12) {
            if (ox < 0 || ox > sx) {
                return 0;
            }
        } else {
            double t1 = (0 - ox) / dx;
            double t2 = (sx - ox) / dx;
            double near = Math.min(t1, t2);
            double far = Math.max(t1, t2);
            if (near > tMin) {
                tMin = near;
                entryAxis = 0;
            }
            tMax = Math.min(tMax, far);
            if (tMin > tMax) {
                return 0;
            }
        }
        // Y
        if (Math.abs(dy) < 1e-12) {
            if (oy < 0 || oy > sy) {
                return 0;
            }
        } else {
            double t1 = (0 - oy) / dy;
            double t2 = (sy - oy) / dy;
            double near = Math.min(t1, t2);
            double far = Math.max(t1, t2);
            if (near > tMin) {
                tMin = near;
                entryAxis = 1;
            }
            tMax = Math.min(tMax, far);
            if (tMin > tMax) {
                return 0;
            }
        }
        // Z
        if (Math.abs(dz) < 1e-12) {
            if (oz < 0 || oz > sz) {
                return 0;
            }
        } else {
            double t1 = (0 - oz) / dz;
            double t2 = (sz - oz) / dz;
            double near = Math.min(t1, t2);
            double far = Math.max(t1, t2);
            if (near > tMin) {
                tMin = near;
                entryAxis = 2;
            }
            tMax = Math.min(tMax, far);
            if (tMin > tMax) {
                return 0;
            }
        }
        if (tMax < 0) {
            return 0;
        }
        double t0 = Math.max(tMin, 0) + 1e-9;
        double px = ox + dx * t0, py = oy + dy * t0, pz = oz + dz * t0;
        int cx = Math.max(0, Math.min(sx - 1, (int) Math.floor(px)));
        int cy = Math.max(0, Math.min(sy - 1, (int) Math.floor(py)));
        int cz = Math.max(0, Math.min(sz - 1, (int) Math.floor(pz)));
        double tnX, tnY, tnZ, tdX, tdY, tdZ;
        int stX, stY, stZ;
        if (Math.abs(dx) < 1e-12) {
            stX = 0;
            tnX = Double.POSITIVE_INFINITY;
            tdX = Double.POSITIVE_INFINITY;
        } else {
            stX = dx > 0 ? 1 : -1;
            double edge = dx > 0 ? cx + 1 : cx;
            tnX = t0 + (edge - px) / dx;
            tdX = Math.abs(1.0 / dx);
        }
        if (Math.abs(dy) < 1e-12) {
            stY = 0;
            tnY = Double.POSITIVE_INFINITY;
            tdY = Double.POSITIVE_INFINITY;
        } else {
            stY = dy > 0 ? 1 : -1;
            double edge = dy > 0 ? cy + 1 : cy;
            tnY = t0 + (edge - py) / dy;
            tdY = Math.abs(1.0 / dy);
        }
        if (Math.abs(dz) < 1e-12) {
            stZ = 0;
            tnZ = Double.POSITIVE_INFINITY;
            tdZ = Double.POSITIVE_INFINITY;
        } else {
            stZ = dz > 0 ? 1 : -1;
            double edge = dz > 0 ? cz + 1 : cz;
            tnZ = t0 + (edge - pz) / dz;
            tdZ = Math.abs(1.0 / dz);
        }
        int faceAxis = entryAxis;
        double entryD = entryAxis == 0 ? dx : entryAxis == 1 ? dy : dz;
        int faceSign = entryD > 0 ? -1 : 1; // грань, обращённая к лучу
        double cellEntryT = t0;
        while (true) {
            int role = voxels[(cy * sz + cz) * sx + cx] & 0xFF;
            if (role != 0) {
                double hx = ox + dx * cellEntryT, hy = oy + dy * cellEntryT, hz = oz + dz * cellEntryT;
                if (holo) {
                    return hologram(cx, cy, cz, faceAxis, faceSign, hx, hy, hz);
                }
                int base = role - 1 < colors.length ? colors[role - 1] : 0xFF808080;
                if (textures != null && role - 1 < textures.length && textures[role - 1] != null) {
                    // Строка 0 текстуры — её верх (NativeImage не флипается: offset = (x + y*width)*4),
                    // поэтому v берётся инвертированно от мировой высоты: верх текстуры совпадает с верхом
                    // блока; для верхней грани v инвертированно от z — верх текстуры смотрит на север.
                    int u, v;
                    if (faceAxis == 1) { u = texCoord(hx - Math.floor(hx)); v = texCoord(1.0 - (hz - Math.floor(hz))); }
                    else if (faceAxis == 0) { u = texCoord(hz - Math.floor(hz)); v = texCoord(1.0 - (hy - Math.floor(hy))); }
                    else { u = texCoord(hx - Math.floor(hx)); v = texCoord(1.0 - (hy - Math.floor(hy))); }
                    base = withAlpha(textures[role - 1][v * 16 + u], base);
                }
                return shade(base, FACE_SHADE[faceIndex(faceAxis, faceSign)], cx + cy + cz);
            }
            int axis = 0;
            double tNext = tnX;
            if (tnY < tNext) {
                axis = 1;
                tNext = tnY;
            }
            if (tnZ < tNext) {
                axis = 2;
                tNext = tnZ;
            }
            if (tNext == Double.POSITIVE_INFINITY) {
                return 0;
            }
            cellEntryT = tNext;
            if (axis == 0) {
                cx += stX;
                if (cx < 0 || cx >= sx) {
                    return 0;
                }
                tnX += tdX;
                faceSign = -stX;
            } else if (axis == 1) {
                cy += stY;
                if (cy < 0 || cy >= sy) {
                    return 0;
                }
                tnY += tdY;
                faceSign = -stY;
            } else {
                cz += stZ;
                if (cz < 0 || cz >= sz) {
                    return 0;
                }
                tnZ += tdZ;
                faceSign = -stZ;
            }
            faceAxis = axis;
        }
    }

    private static int texCoord(double fraction) {
        return Math.max(0, Math.min(15, (int) (fraction * 16.0)));
    }

    /** Текстура накладывается на цвет роли с её альфа-каналом (straight alpha, как в спрайтах). */
    private static int withAlpha(int texel, int base) {
        int a = texel >>> 24;
        if (a == 0) {
            return base;
        }
        if (a == 255) {
            return texel;
        }
        int inv = 255 - a;
        int r = (((texel >> 16) & 0xFF) * a + ((base >> 16) & 0xFF) * inv) / 255;
        int g = (((texel >> 8) & 0xFF) * a + ((base >> 8) & 0xFF) * inv) / 255;
        int b = ((texel & 0xFF) * a + (base & 0xFF) * inv) / 255;
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    private static int shade(int argb, double factor, int parity) {
        double f = factor * ((parity & 1) == 0 ? 1.0 : 0.96); // лёгкая шахматка помогает увидеть блоки
        int r = (int) Math.min(255, ((argb >> 16) & 0xFF) * f);
        int g = (int) Math.min(255, ((argb >> 8) & 0xFF) * f);
        int b = (int) Math.min(255, (argb & 0xFF) * f);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }
}
