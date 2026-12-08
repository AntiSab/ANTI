package dev.anti.architecture;

import dev.anti.config.FacadeMode;
import dev.anti.config.BuildingStyle;
import dev.anti.config.Sculpt;

import java.util.ArrayList;
import java.util.List;

/**
 * Планы небоскрёбов по реальным образцам: маска плана меняется с этажом (уступы, сужение, скрутка, связка труб и т. д.).
 * Координаты внутри формул нормированы: nx, nz лежат в [−1, 1] от центра плана, h — доля высоты от 0 до 1.
 */
final class TowerShapes {
    private TowerShapes() {}

    /** Скрутка «Эволюшн»: поворот плана на 90° каждые 50 блоков высоты. */
    static final int TWIST_BLOCKS = 50;
    private static int twistFloor = 4;

    /** Маски башни выбранной формы по этажам. */
    static Sculpt.Shape build(BuildingStyle shape, int w, int d, int floors) {
        return build(shape, w, d, floors, 4);
    }

    /** То же с высотой этажа в блоках: скрутка считается по блокам, а не по доле высоты. */
    static Sculpt.Shape build(BuildingStyle shape, int w, int d, int floors, int floorHeight) {
        twistFloor = Math.max(1, floorHeight);
        boolean[][][] by = new boolean[floors][w][d];
        double cx = (w - 1) / 2.0, cz = (d - 1) / 2.0;
        for (int k = 0; k < floors; k++) {
            double h = floors <= 1 ? 0 : k / (double) (floors - 1);
            for (int x = 0; x < w; x++) {
                for (int z = 0; z < d; z++) {
                    double nx = (x - cx) / (w / 2.0), nz = (z - cz) / (d / 2.0);
                    by[k][x][z] = cell(shape, w, d, floors, k, h, x, z, nx, nz);
                }
            }
            if (!any(by[k])) {
                by[k][(int) Math.round(cx)][(int) Math.round(cz)] = true;
            }
        }
        return Sculpt.Shape.fromLevels(w, d, floors, by);
    }

    /** Режим облицовки, который задаёт сама форма, если игрок оставил облицовку по умолчанию. */
    static FacadeMode preferredFacade(BuildingStyle shape) {
        return switch (shape) {
            case TOWER_HANCOCK, TOWER_DIAGRID, TOWER_GHERKIN, TOWER_NEEDLE, TOWER_BURJ -> FacadeMode.DIAGRID;
            case TOWER_CYLINDER -> FacadeMode.SCREEN;
            case TOWER_FRAME -> FacadeMode.GRID;
            case TOWER_SECTIONS, TOWER_JENGA, TOWER_NOTCH -> FacadeMode.PUNCHED;
            case TOWER_TWOTONE -> FacadeMode.PUNCHED;
            case TOWER_TWIST, TOWER_BOTTLE, TOWER_WTC -> FacadeMode.PLAIN;
            case TOWER_BUNDLE -> FacadeMode.GRID;
            case TOWER_PAGODA -> FacadeMode.BELTS;
            case TOWER_SETBACKS, TOWER_CLOCK -> FacadeMode.VERTICALS;
            default -> FacadeMode.FRAMES;
        };
    }

    /** Есть ли у формы шпиль (одна или несколько игл над верхним этажом). */
    static boolean hasSpire(BuildingStyle shape) {
        return switch (shape) {
            case TOWER_SETBACKS, TOWER_PAGODA, TOWER_TWIN, TOWER_WTC, TOWER_BURJ, TOWER_CLOCK, TOWER_NEEDLE, TOWER_HANCOCK -> true;
            default -> false;
        };
    }

    private static boolean any(boolean[][] m) {
        for (boolean[] col : m) {
            for (boolean b : col) {
                if (b) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Суперэллипс |x/a|^n + |z/b|^n ≤ 1. */
    private static boolean superEllipse(double dx, double dz, double a, double b, double n) {
        return Math.pow(Math.abs(dx) / Math.max(0.5, a), n) + Math.pow(Math.abs(dz) / Math.max(0.5, b), n) <= 1.0;
    }

    private static boolean cell(BuildingStyle shape, int w, int d, int floors, int k, double h, int x, int z, double nx, double nz) {
        double cx = (w - 1) / 2.0, cz = (d - 1) / 2.0;
        double dx = x - cx, dz = z - cz;
        double ax = w / 2.0, az = d / 2.0;
        switch (shape) {
            case TOWER_SETBACKS: {
                // Эмпайр-стейт: широкий подиум, затем уступы и узкая башенка
                double a = h < 0.16 ? 1.0 : h < 0.42 ? 0.80 : h < 0.68 ? 0.60 : h < 0.86 ? 0.42 : 0.26;
                return Math.abs(nx) <= a && Math.abs(nz) <= a;
            }
            case TOWER_PAGODA: {
                // Тайбэй 101: восемь расширяющихся вверх модулей на прямом основании, затем венец
                if (h < 0.12) {
                    return Math.abs(nx) <= 0.88 && Math.abs(nz) <= 0.88;
                }
                if (h > 0.9) {
                    return Math.abs(nx) <= 0.34 && Math.abs(nz) <= 0.34;
                }
                double u = (h - 0.12) / 0.78 * 8;
                int j = Math.min(7, (int) u);
                double f = u - j;
                double m = 0.92 - 0.045 * j;
                double a = m * (0.74 + 0.26 * f);
                return Math.abs(nx) <= a && Math.abs(nz) <= a;
            }
            case TOWER_TWIN: {
                // Петронас: две восьмигранные башни со ступенчатым завершением и мостом
                double r = Math.min(w * 0.22, d * 0.42);
                double f = h < 0.5 ? 1.0 : h < 0.68 ? 0.88 : h < 0.82 ? 0.74 : h < 0.93 ? 0.58 : 0.42;
                double ox = w * 0.26;
                for (int sgn = -1; sgn <= 1; sgn += 2) {
                    double px = dx - sgn * ox, pz = dz;
                    double rr = r * f;
                    if (Math.abs(px) <= rr && Math.abs(pz) <= rr && Math.abs(px) + Math.abs(pz) <= 1.4 * rr) {
                        return true;
                    }
                }
                boolean bridge = k >= (int) (floors * 0.55) && k <= (int) (floors * 0.55) + 1
                        && Math.abs(dx) <= ox && Math.abs(dz) <= 1.5;
                boolean podium = h < 0.05 && Math.abs(dx) <= w * 0.48 && Math.abs(dz) <= d * 0.3;
                return bridge || podium;
            }
            case TOWER_BUNDLE: {
                // Сирс-тауэр: девять труб 3×3, которые обрываются на разной высоте
                double[][] top = {{0.78, 1.0, 0.55}, {0.9, 1.0, 0.7}, {0.55, 0.78, 0.9}};
                int i = Math.min(2, (int) (x * 3.0 / w)), j = Math.min(2, (int) (z * 3.0 / d));
                return h <= top[j][i];
            }
            case TOWER_TWIST: {
                // Башня «Эволюшн»: этажи поворачиваются, сечение сужается
                double ang = k * twistFloor / (double) TWIST_BLOCKS * Math.PI / 2;
                double s = 1.0 - 0.34 * Math.pow(h, 1.25);
                double c = Math.cos(ang), sn = Math.sin(ang);
                double rx = dx * c + dz * sn, rz = -dx * sn + dz * c;
                return superEllipse(rx, rz, ax * 0.96 * s, az * 0.78 * s, 3.2);
            }
            case TOWER_NEEDLE: {
                // Лотте-тауэр: плавное сужение к игле
                double s = 1.0 - 0.7 * Math.pow(h, 1.15);
                return superEllipse(dx, dz, ax * s, az * s, 3.0);
            }
            case TOWER_HANCOCK: {
                // Хэнкок-центр: усечённая пирамида с диагональными связями
                double s = 1.0 - 0.32 * h;
                return Math.abs(dx) <= (w - 1) / 2.0 * s + 0.5 && Math.abs(dz) <= (d - 1) / 2.0 * s + 0.5;
            }
            case TOWER_WTC: {
                // 1 WTC: квадрат, который скашивается в восьмигранник и затем в повёрнутый квадрат
                double a = 0.97;
                double cc = Math.min(1.0, h * 1.7);
                double s = h < 0.62 ? 1.0 : 1.0 - 0.18 * (h - 0.62) / 0.38;
                return Math.abs(nx) <= a * s && Math.abs(nz) <= a * s && Math.abs(nx) + Math.abs(nz) <= a * s * (2.0 - cc);
            }
            case TOWER_BOTTLE: {
                // Шанхайский ВФЦ: трапеция по ширине и сквозное отверстие у вершины
                double a = 1.0 - 0.5 * h;
                if (Math.abs(nx) > a || Math.abs(nz) > 0.82) {
                    return false;
                }
                boolean hole = h >= 0.82 && h < 0.93 && Math.abs(nx) <= 0.2 + 0.05 * (0.93 - h) / 0.11;
                return !hole;
            }
            case TOWER_BURJ: {
                // Бурдж-Халифа: три крыла Y-образного плана уступами по спирали вокруг ядра
                double r = Math.min(w, d) / 2.0 - 1;
                int tiers = 7;
                int tier = Math.min(tiers - 1, (int) (h * tiers));
                double core = Math.max(2.5, 0.3 * r);
                if (dx * dx + dz * dz <= core * core) {
                    return true;
                }
                double half = Math.max(1.6, 0.17 * r);
                for (int i = 0; i < 3; i++) {
                    double ang = Math.PI / 2 + i * 2 * Math.PI / 3;
                    double ux = Math.cos(ang), uz = Math.sin(ang);
                    int steps = (tier + 2 - i) / 3;
                    double len = r * (1.0 - 0.2 * steps);
                    double along = dx * ux + dz * uz, across = -dx * uz + dz * ux;
                    if (along >= 0 && along <= len && Math.abs(across) <= half) {
                        return true;
                    }
                }
                return false;
            }
            case TOWER_CLOCK: {
                // Абрадж-аль-Бейт: высокая центральная башня, низкие крылья и угловые корпуса
                if (h < 0.08) {
                    return Math.abs(nx) <= 1.0 && Math.abs(nz) <= 1.0;
                }
                double t = h > 0.9 ? 0.22 : 0.3;
                if (Math.abs(nx) <= t && Math.abs(nz) <= t) {
                    return true;
                }
                if (h < 0.4 && (Math.abs(nx) <= 0.96 && Math.abs(nz) <= 0.26 || Math.abs(nz) <= 0.96 && Math.abs(nx) <= 0.26)) {
                    return true;
                }
                return h < 0.3 && Math.abs(nx) >= 0.58 && Math.abs(nz) >= 0.58;
            }
            case TOWER_ARCH: {
                // Башня с большой аркой у основания и лёгким сужением
                double s = 1.0 - 0.12 * h;
                if (Math.abs(nx) > s || Math.abs(nz) > s) {
                    return false;
                }
                double archH = 0.26;
                if (h < archH) {
                    double half = 0.42 * Math.sqrt(Math.max(0, 1 - (h / archH) * (h / archH)));
                    return Math.abs(nx) > half;
                }
                return true;
            }
            case TOWER_GHERKIN: {
                // «Огурец»: сечение раздувается к середине и сужается к куполу
                double r = 0.38 + 0.62 * Math.sin(Math.PI * (0.12 + 0.78 * h));
                return superEllipse(dx, dz, ax * r, az * r, 2.0);
            }
            case TOWER_CYLINDER: {
                // Цилиндр под ширмой (Аль-Бахар): лёгкое сужение к вершине
                double s = 1.0 - 0.22 * h * h;
                return superEllipse(dx, dz, ax * s, az * s, 2.0);
            }
            case TOWER_SECTIONS: {
                // три секции разной высоты рядом, как у жилых комплексов
                double[] top = {0.55, 1.0, 0.75};
                int i = Math.min(2, (int) (x * 3.0 / w));
                return h <= top[i];
            }
            case TOWER_JENGA: {
                // стопка объёмов, сдвинутых по ширине
                int band = Math.min(3, (int) (h * 4));
                double[] off = {0.0, 0.3, 0.12, 0.3};
                double x0 = off[band] * w, x1 = x0 + 0.7 * w;
                return x >= x0 - 0.5 && x <= x1 - 0.5;
            }
            case TOWER_NOTCH: {
                // диагональные вырезы по углам, чередующиеся по ярусам
                int band = Math.min(3, (int) (h * 4));
                double phase = h * 4 - band;
                double c = 0.9 * phase;
                int sx = band % 2 == 0 ? 1 : -1, sz = (band / 2) % 2 == 0 ? -1 : 1;
                return sx * nx + sz * nz <= 2.0 - c;
            }
            case TOWER_TWOTONE, TOWER_FRAME:
                return true;
            case TOWER_SLANT: {
                // Призма со скошенной вершиной
                if (h < 0.78) {
                    return true;
                }
                double cut = (h - 0.78) / 0.22 * 2.0 - 1.0; // от −1 до 1 по глубине
                return nz >= cut;
            }
            default:
                return true;
        }
    }

    /** Центры шпилей над верхним этажом: по одному на связную группу (для двух башен — по башне). */
    static List<int[]> spireCenters(BuildingStyle shape, Sculpt.Shape sh) {
        List<int[]> out = new ArrayList<>();
        int k = sh.floors() - 1;
        int w = sh.width(), d = sh.depth();
        int parts = shape == BuildingStyle.TOWER_TWIN ? 2 : 1;
        for (int part = 0; part < parts; part++) {
            int x0 = part * w / parts, x1 = (part + 1) * w / parts;
            long sx = 0, sz = 0, n = 0;
            for (int x = x0; x < x1; x++) {
                for (int z = 0; z < d; z++) {
                    if (sh.has(x, z, k)) {
                        sx += x;
                        sz += z;
                        n++;
                    }
                }
            }
            if (n > 0) {
                out.add(new int[] {(int) (sx / n), (int) (sz / n)});
            }
        }
        return out;
    }
}
