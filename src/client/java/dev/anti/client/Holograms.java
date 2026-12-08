package dev.anti.client;

import dev.anti.build.BuildRequest;
import dev.anti.build.Placement;
import dev.anti.core.SeedCode;
import dev.anti.menu.MenuLabels;
import dev.anti.config.Terrain;
import dev.anti.core.BuildingPlan;
import dev.anti.core.Facing;
import dev.anti.core.Pos;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/** Предпросмотр и размещение схем построек. */
final class Holograms {
    /** Заливка граней и линии контура, ARGB: активная схема ярче остальных. */
    private static final int FACE_ACTIVE = 0x38A64DFF;
    private static final int LINE_ACTIVE = 0xD0C88CFF;
    private static final int FACE_OTHER = 0x205A3A99;
    private static final int LINE_OTHER = 0x80866CC0;
    /** Границы чанков при привязке. */
    private static final int GRID_COLOR = 0x9070E0FF;
    private static final float LINE_WIDTH = 2.0f;
    private static final float GRID_WIDTH = 1.5f;
    /** Шаг сдвига с зажатым бегом (Ctrl); с привязкой шаг — чанк. */
    private static final int FAST_STEP = 5;
    private static final int CHUNK = 16;

    private static final List<Hologram> ALL = new ArrayList<>();
    private static int active = -1;
    private static boolean chunkSnap;

    private Holograms() {}

    static Hologram active() {
        return active >= 0 && active < ALL.size() ? ALL.get(active) : null;
    }

    /** Схема из меню появляется перед игроком входом к нему (с привязкой — в ближайшем углу чанка) и становится активной. */
    static void add(Minecraft mc, String command, BuildingPlan plan, Terrain terrain) {
        if (mc.player == null) {
            return;
        }
        Facing looking = Facing.valueOf(mc.player.getDirection().name());
        var feet = mc.player.blockPosition();
        Placement placement = Placement.inFront(new Pos(feet.getX(), feet.getY(), feet.getZ()), looking);
        Hologram next = new Hologram(command, plan, terrain, chunkSnap ? placement.snappedToChunks(plan) : placement);
        next.rebuild(mc.level);
        ALL.add(next);
        active = ALL.size() - 1;
        hint(mc, "Схема поставлена");
    }

    static boolean chunkSnap() {
        return chunkSnap;
    }


    /** Активная схема получает новые параметры из меню и остаётся на своём месте. */
    static void update(Minecraft mc, String command, BuildingPlan plan, Terrain terrain) {
        Hologram current = active();
        if (current == null) {
            add(mc, command, plan, terrain);
            return;
        }
        Hologram next = current.withParams(command, plan, terrain);
        if (chunkSnap) {
            next.place(next.placement().snappedToChunks(plan), mc.level);
        } else {
            next.rebuild(mc.level);
        }
        ALL.set(active, next);
        hint(mc, "Схема обновлена");
    }

    /**
     * Сдвиг активной схемы относительно взгляда игрока на forward шагов от игрока (минус — к нему), right — вправо,
     * up — по высоте. Шаг — блок, с Ctrl — 5 блоков, с привязкой по горизонтали — чанк.
     */
    static void move(Minecraft mc, int forward, int right, int up, boolean fast) {
        Hologram h = active();
        if (h == null || mc.player == null) {
            return;
        }
        int step = chunkSnap ? CHUNK : fast ? FAST_STEP : 1;
        int lift = fast ? FAST_STEP : 1;
        Facing look = Facing.valueOf(mc.player.getDirection().name());
        Facing side = Facing.values()[(look.ordinal() + 1) & 3];
        int dx = (look.dx * forward + side.dx * right) * step;
        int dz = (look.dz * forward + side.dz * right) * step;
        int dy = up * lift;
        if (h.settles()) {
            h.raise(dy); // уровень по рельефу считается заново на каждом месте, ручная высота — поверх него
            dy = 0;
        }
        h.place(h.placement().moved(dx, dy, dz), mc.level);
        hint(mc, null);
    }

    static void turn(Minecraft mc) {
        Hologram h = active();
        if (h == null) {
            return;
        }
        Placement turned = h.placement().turned(true);
        h.place(chunkSnap ? turned.snappedToChunks(h.plan) : turned, mc.level);
        hint(mc, null);
    }

    static boolean pick(Minecraft mc) {
        if (mc.player == null || ALL.isEmpty()) {
            return false;
        }
        Vec3 eye = mc.player.getEyePosition();
        Vec3 to = eye.add(mc.player.getViewVector(1f).scale(256));
        int best = -1;
        double bestDist = Double.MAX_VALUE;
        for (int i = 0; i < ALL.size(); i++) {
            Pos[] b = ALL.get(i).box();
            var hit = new AABB(b[0].x(), b[0].y(), b[0].z(), b[1].x() + 1, b[1].y() + 1, b[1].z() + 1).clip(eye, to);
            // участки соседних частей касаются: при равном расстоянии берём меньшую (дом, а не перекрёсток под ним)
            if (hit.isPresent()) {
                double dist = hit.get().distanceTo(eye) + volume(b) * 1e-9;
                if (dist < bestDist) {
                    bestDist = dist;
                    best = i;
                }
            }
        }
        if (best < 0) {
            return false;
        }
        active = best;
        hint(mc, "Выбрана часть");
        return true;
    }

    private static double volume(Pos[] b) {
        return (double) (b[1].x() - b[0].x() + 1) * (b[1].y() - b[0].y() + 1) * (b[1].z() - b[0].z() + 1);
    }

    /** J: активная схема с новым seed — те же параметры, другая раскладка деталей. */
    static void regenerate(Minecraft mc) {
        Hologram h = active();
        if (h == null || mc.player == null || mc.level == null) {
            return;
        }
        var next = BuildRequest.parse(h.command)
                .map(r -> r.withOption("seed", SeedCode.format(SeedCode.random(ThreadLocalRandom.current()))));
        var planned = next.flatMap(r -> r.plan(mc.level.getMaxY() + 2 - h.placement().target().y()));
        if (next.isEmpty() || planned.isEmpty() || planned.get().plan() == null) {
            return;
        }
        Hologram updated = h.withParams(next.get().text(), planned.get().plan(), planned.get().spec().terrain());
        updated.rebuild(mc.level);
        ALL.set(active, updated);
        hint(mc, "Новый seed");
    }

    /** Следующая схема становится активной. */
    static void cycle(Minecraft mc) {
        if (ALL.isEmpty()) {
            return;
        }
        active = (active + 1) % ALL.size();
        hint(mc, null);
    }

    /**
     * B: детализация голограмм по кругу — полная, упрощённая, габариты (для слабых компьютеров). Сетки всех схем
     * пересчитываются сразу; выбор запоминается.
     */
    static void cycleDetail(Minecraft mc) {
        if (mc.player == null) {
            return;
        }
        HologramDetail d = HologramDetail.next();
        redetail();
        String text = "Детализация схем: " + d.label;
        if (active() != null) {
            hint(mc, text);
        } else {
            mc.player.sendOverlayMessage(dev.anti.lang.Lang.lit(text));
        }
    }

    /** Детализация сменилась (клавиша B или меню): сетки всех схем заново. */
    static void redetail() {
        for (Hologram h : ALL) {
            h.redetail();
        }
    }

    /** Привязка к сетке чанков; при включении активная схема сразу встаёт в ближайший угол чанка. */
    static void toggleSnap(Minecraft mc) {
        if (mc.player == null) {
            return;
        }
        chunkSnap = !chunkSnap;
        Hologram h = active();
        if (h != null && chunkSnap) {
            h.place(h.placement().snappedToChunks(h.plan), mc.level);
        }
        if (h != null) {
            hint(mc, chunkSnap ? "Привязка к чанкам включена" : "Привязка к чанкам выключена");
        } else {
            mc.player.sendOverlayMessage(dev.anti.lang.Lang.lit(chunkSnap ? "Привязка к чанкам включена" : "Привязка к чанкам выключена"));
        }
    }

    /** Строит активную схему, с Shift — все схемы. */
    static void build(Minecraft mc, boolean shift) {
        Hologram h = active();
        if (h == null || mc.player == null) {
            return;
        }
        boolean all = shift;
        if (all) {
            for (Hologram each : ALL) {
                mc.player.connection.sendCommand(each.buildCommand());
            }
            clear();
            return;
        }
        mc.player.connection.sendCommand(h.buildCommand());
        removeActive();
        hint(mc, "Строится, осталось схем: " + ALL.size());
    }

    static void remove(Minecraft mc, boolean shift) {
        Hologram h = active();
        if (h == null || mc.player == null) {
            return;
        }
        boolean all = shift;
        if (all) {
            clear();
            mc.player.sendOverlayMessage(dev.anti.lang.Lang.lit("Все схемы убраны"));
            return;
        }
        removeActive();
        if (active() != null) {
            hint(mc, "Схема убрана");
        } else {
            mc.player.sendOverlayMessage(dev.anti.lang.Lang.lit("Схема убрана"));
        }
    }

    private static void removeActive() {
        ALL.remove(active);
        active = ALL.isEmpty() ? -1 : Math.min(active, ALL.size() - 1);
    }

    /** Мир сменился (выход, другое измерение): схемы прежнего мира не переносятся. */
    static void clear() {
        ALL.clear();
        active = -1;
    }

    private static void hint(Minecraft mc, String head) {
        Hologram h = active();
        if (h == null || mc.player == null) {
            return;
        }
        Pos t = h.placement().target();
        String which = ALL.size() > 1 ? "схема " + (active + 1) + " из " + ALL.size() + ", " : "";
        String what = kind(h);
        HologramDetail detail = HologramDetail.current();
        String where = which + what + ", вход " + t.x() + " " + t.y() + " " + t.z() + (chunkSnap ? ", по чанкам" : "")
                + (detail != HologramDetail.FULL ? ", " + detail.label : "");
        String keys = "стрелки, PgUp/PgDn, R — повернуть, N — следующая, G — чанки, B — детализация, Enter (Shift — все), Delete";
        mc.player.sendOverlayMessage(dev.anti.lang.Lang.lit((head != null ? head + ": " : "") + where + ". " + keys));
    }

    /** Что это за часть: дом, дорога или перекрёсток. */
    private static String kind(Hologram h) {
        return BuildRequest.parse(h.command).map(r -> switch (r.type()) {
            case INFRASTRUCTURE -> r.hasOption("junction") ? "перекрёсток" : "дорога";
            case COMPLEX -> r.spec().map(s -> MenuLabels.of(s.complexKind()).toLowerCase(java.util.Locale.ROOT)).orElse("комплекс");
            case TRANSPORT -> "машина";
            default -> "дом";
        }).orElse("схема");
    }

    /** Рисует все схемы (полупрозрачные грани и контур) и при привязке — сетку чанков под активной. */
    static void render(LevelRenderContext ctx) {
        if (ALL.isEmpty()) {
            return;
        }
        Vec3 cam = ctx.levelState().cameraRenderState.pos;
        PoseStack poses = ctx.poseStack();
        Hologram current = active();
        HologramDetail detail = HologramDetail.current();
        for (Hologram h : ALL) {
            // упрощённо подробна только активная схема, остальные — коробками габаритов
            HologramMesh mesh = detail == HologramDetail.SIMPLE && h != current ? h.outline() : h.mesh();
            if (mesh == null || mesh.faces.length == 0) {
                continue;
            }
            drawMesh(ctx, cam, mesh, h == current ? FACE_ACTIVE : FACE_OTHER,
                    h == current ? LINE_ACTIVE : LINE_OTHER);
        }
        if (detail != HologramDetail.FULL && current != null) {
            // схема показана упрощённо: стрелка на земле от входа к дому — где вход и куда схема повёрнута
            drawMesh(ctx, cam, HologramMesh.arrow(current.placement().target(), current.placement().facing()), 0, LINE_ACTIVE);
        }
        if (chunkSnap && current != null) {
            ChunkGrid grid = ChunkGrid.around(current);
            poses.pushPose();
            poses.translate(grid.x0() - cam.x, grid.y() + 0.02 - cam.y, grid.z0() - cam.z); // чуть над землёй, чтобы не мерцала
            ctx.submitNodeCollector().submitCustomGeometry(poses, RenderTypes.linesTranslucent(),
                    (pose, out) -> lines(grid.lines(), GRID_COLOR, GRID_WIDTH, pose, out));
            poses.popPose();
        }
    }

    /** Сетка схемы: заливка граней и контур; ею же редактор F8 показывает дом, каким он станет. */
    static void drawMesh(LevelRenderContext ctx, Vec3 cam, HologramMesh mesh, int face, int line) {
        PoseStack poses = ctx.poseStack();
        poses.pushPose();
        poses.translate(mesh.base.x() - cam.x, mesh.base.y() - cam.y, mesh.base.z() - cam.z);
        if (mesh.faces.length > 0) {
            ctx.submitNodeCollector().submitCustomGeometry(poses, RenderTypes.debugQuads(), (pose, out) -> faces(mesh, face, pose, out));
        }
        ctx.submitNodeCollector().submitCustomGeometry(poses, RenderTypes.linesTranslucent(),
                (pose, out) -> lines(mesh.lines, line, LINE_WIDTH, pose, out));
        poses.popPose();
    }

    static final int GHOST_FACE = FACE_ACTIVE;
    static final int GHOST_LINE = LINE_ACTIVE;

    private static void faces(HologramMesh mesh, int color, PoseStack.Pose pose, VertexConsumer out) {
        float[] f = mesh.faces;
        for (int i = 0; i < f.length; i += 3) {
            out.addVertex(pose, f[i], f[i + 1], f[i + 2]).setColor(color);
        }
    }

    private static void lines(float[] l, int color, float width, PoseStack.Pose pose, VertexConsumer out) {
        for (int i = 0; i < l.length; i += 6) {
            float nx = l[i + 3] - l[i], ny = l[i + 4] - l[i + 1], nz = l[i + 5] - l[i + 2];
            out.addVertex(pose, l[i], l[i + 1], l[i + 2]).setColor(color).setNormal(pose, nx, ny, nz).setLineWidth(width);
            out.addVertex(pose, l[i + 3], l[i + 4], l[i + 5]).setColor(color).setNormal(pose, nx, ny, nz).setLineWidth(width);
        }
    }

    /**
     * Границы чанков под участком схемы и ещё на чанк вокруг, на уровне земли постройки; линии — от угла (x0, z0).
     */
    record ChunkGrid(int x0, int y, int z0, float[] lines) {
        static ChunkGrid around(Hologram h) {
            Placement p = h.placement();
            Pos origin = p.origin(h.plan);
            return of(origin.x(), origin.z(), p.sizeX(h.plan), p.sizeZ(h.plan), p.target().y());
        }

        static ChunkGrid of(int x, int z, int sizeX, int sizeZ, int y) {
            int cx0 = Math.floorDiv(x, CHUNK) - 1;
            int cz0 = Math.floorDiv(z, CHUNK) - 1;
            int cx1 = Math.floorDiv(x + sizeX - 1, CHUNK) + 2;
            int cz1 = Math.floorDiv(z + sizeZ - 1, CHUNK) + 2;
            float w = (cx1 - cx0) * CHUNK;
            float d = (cz1 - cz0) * CHUNK;
            float[] out = new float[((cx1 - cx0 + 1) + (cz1 - cz0 + 1)) * 6];
            int i = 0;
            for (int c = 0; c <= cx1 - cx0; c++) {
                float gx = c * CHUNK;
                out[i++] = gx; out[i++] = 0; out[i++] = 0;
                out[i++] = gx; out[i++] = 0; out[i++] = d;
            }
            for (int c = 0; c <= cz1 - cz0; c++) {
                float gz = c * CHUNK;
                out[i++] = 0; out[i++] = 0; out[i++] = gz;
                out[i++] = w; out[i++] = 0; out[i++] = gz;
            }
            return new ChunkGrid(cx0 * CHUNK, y, cz0 * CHUNK, out);
        }
    }
}
