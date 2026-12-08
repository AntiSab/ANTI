package dev.anti.client;

import dev.anti.build.BuildRequest;
import dev.anti.build.PartEdit;
import dev.anti.build.PlacementCheck;
import dev.anti.build.Placement;
import dev.anti.build.Stretch;
import dev.anti.config.BuildingSpec;
import dev.anti.config.BuildingType;
import dev.anti.config.InfraOptions;
import dev.anti.config.Terrain;
import dev.anti.core.BlockOp;
import dev.anti.core.BuildingPlan;
import dev.anti.core.Facing;
import dev.anti.core.Pos;
import dev.anti.core.Role;
import dev.anti.core.SeedCode;
import dev.anti.net.HouseInfoPayload;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Редактор готовых построек (F8), в духе Axiom. Персонаж становится наблюдателем (летает сквозь стены), вверху экрана —
 * панель инструментов, R переключает инструмент:
 * <ul>
 * <li>«Дом» — ЛКМ по дому выделяет его, на гранях стрелки; ЛКМ на стрелке и тянуть взглядом — дом меняет размер и
 * перестраивается генератором (тот же тип, шаблон, палитра, seed). У перекрёстка с четырёх сторон золотые «+» и «−»:
 * «+» строит с этой стороны дорогу (её потом так же выделяют и тянут), «−» сносит дорогу с этой стороны. Кубик над
 * выделенным домом (у дороги и перекрёстка — посередине) перестраивает его заново.</li>
 * <li>«Часть» — ЛКМ и ПКМ по блокам дома отмечают углы части (по высоте — целые этажи), стрелки на её гранях: тянешь
 * наружу — часть вырастает в стиле дома (лепка объёма), внутрь — срезается. У домов не из реестра часть повторяется или
 * вырезается копированием блоков.</li>
 * <li>У дороги и перекрёстка рядом с кубиком блок «машины»: зелёная половина «+» ставит машины на дорогу (если уже есть — раскладывает заново), красная «−» убирает; то же клавиша V.</li>
 * <li>«Движение» — ЛКМ по дому выделяет его, стрелки на четырёх сторонах и сбоку вверх-вниз: тянешь — дом (дорога,
 * перекрёсток) переезжает целиком тем же планом и seed, форма не меняется. Вертикальные стрелки — у угла дома, ближнего
 * к игроку: на крыше и под землёй их не видно.</li>
 * </ul>
 * Пока тянешь, будущий дом виден голограммой. Всё отменяется /anti undo.
 */
final class EditMode {
    private static final int BOX_LINE = 0xA0A070E0;
    private static final int PART_FACE = 0x40FFA030;
    private static final int PART_LINE = 0xE0FFC060;
    private static final int X_COLOR = 0xFFE05050;
    private static final int Y_COLOR = 0xFF50D060;
    private static final int Z_COLOR = 0xFF5080FF;
    private static final int HOT_COLOR = 0xFFFFE040;
    private static final int GOLD = 0xFFFFC020;
    private static final int GOLD_HOT = 0xFFFFF080;
    /** Стрелка: древко от грани до головки, головка — куб со стороной HEAD. */
    private static final double SHAFT = 2.5;
    private static final double HEAD = 1.0;
    private static final double REACH = 128;
    /** Длина дороги, которую «+» пристраивает к перекрёстку. */
    private static final int NEW_ROAD = 36;

    enum Tool {
        HOUSE("Дом"), PART("Часть"), MOVE("Движение");

        final String label;

        Tool(String label) {
            this.label = label;
        }
    }

    private enum Kind { NONE, KNOWN, BLOCKS }

    /** Ручка: направление, точка на середине грани, откуда растёт стрелка, и что она тянет — дом или часть. */
    record Handle(Stretch.Dir dir, Vec3 base, boolean part) {
        Vec3 axis() {
            return new Vec3(dir.axis == 0 ? dir.sign : 0, dir.axis == 1 ? dir.sign : 0, dir.axis == 2 ? dir.sign : 0);
        }

        Vec3 head(double shift) {
            return base.add(axis().scale(SHAFT + HEAD / 2 + shift));
        }
    }

    /** Блок «машины»: сдвиг по x от середины дороги до его центра и ширина половины («+» слева, «−» справа). */
    private static final double CARS_X = 3.6;
    private static final double CARS_HALF = 1.1;
    private static final int GREEN = 0xFF50D060;
    private static final int GREEN_HOT = 0xFFA0F0A8;
    private static final int RED = 0xFFE05050;
    private static final int RED_HOT = 0xFFF8A0A0;

    /** Знак у дороги: сторона (у кубика — нет), что это ('+', '-', '?' — кубик, 'C' и 'c' — машины «+» и «−») и середина знака. */
    record Sign(Stretch.Dir side, char what, Vec3 center) {}

    private static boolean on;
    private static GameType modeBefore;
    private static Tool tool = Tool.HOUSE;
    private static Kind kind = Kind.NONE;
    private static boolean pendingSelect;
    private static boolean awaitingRebuild;
    // дом из реестра
    private static int houseId;
    private static BuildRequest request;
    private static Placement placement;
    private static BuildRequest.Planned planned;
    // дом по блокам
    private static Pos boxMin;
    private static Pos boxMax;
    // часть: углы выделения в мире
    private static Pos partA;
    private static Pos partB;
    // перетаскивание
    private static Handle hovered;
    private static Sign hoveredSign;
    private static Handle dragging;
    private static double dragStart;
    private static int delta;
    private static Hologram ghost;
    private static BuildRequest ghostRequest;
    private static boolean attackWas;
    private static boolean useWas;

    private EditMode() {}

    static boolean on() {
        return on;
    }

    static void toggle(Minecraft mc) {
        if (mc.player == null) {
            return;
        }
        on = !on;
        dragging = null;
        ghost = null;
        // в редакторе персонаж — наблюдатель (летает сквозь стены), на выходе — прежний режим игры
        if (on && mc.gameMode != null && mc.gameMode.getPlayerMode() != GameType.SPECTATOR) {
            modeBefore = mc.gameMode.getPlayerMode();
            mc.player.connection.sendCommand("gamemode spectator");
        } else if (!on && modeBefore != null) {
            mc.player.connection.sendCommand("gamemode " + modeBefore.getName());
            modeBefore = null;
        }
        mc.player.sendOverlayMessage(dev.anti.lang.Lang.lit(on ? hintFor(tool) : "Редактор выключен"));
    }

    /** R в редакторе: следующий инструмент. */
    static void nextTool(Minecraft mc) {
        if (!on || mc.player == null) {
            return;
        }
        tool = Tool.values()[(tool.ordinal() + 1) % Tool.values().length];
        dragging = null;
        ghost = null;
        mc.player.sendOverlayMessage(dev.anti.lang.Lang.lit(hintFor(tool)));
    }

    private static String hintFor(Tool t) {
        return switch (t) {
            case HOUSE -> "Дом: ЛКМ по дому — выделить, стрелки — размер, кубик — перестроить заново; у дорог «+» — пристроить, «−» — снести";
            case PART -> "Часть: ЛКМ и ПКМ по блокам дома — углы части, тянуть стрелки — часть растёт в стиле дома или срезается";
            case MOVE -> "Движение: ЛКМ по дому — выделить, тянуть стрелки — дом переезжает целиком (в стороны, вверх и вниз)";
        };
    }

    /** Блок под прицелом издалека: у наблюдателя обычный прицел по блокам короткий. */
    private static HitResult aim(Minecraft mc) {
        return mc.player.pick(REACH, 1f, false);
    }

    private static Optional<Pos> aimedBlock(Minecraft mc) {
        if (aim(mc) instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
            BlockPos b = hit.getBlockPos();
            return Optional.of(new Pos(b.getX(), b.getY(), b.getZ()));
        }
        return Optional.empty();
    }

    /** Клики в редакторе ничего не ломают и не ставят: их разбирает tick по состоянию кнопок мыши. */
    static InteractionResult click() {
        return InteractionResult.FAIL;
    }

    /** H или ЛКМ по блоку: какой это дом — спрашиваем сервер (ответ — HouseInfoPayload). */
    static void selectHouse(Minecraft mc) {
        if (!on || mc.player == null) {
            return;
        }
        Optional<Pos> at = aimedBlock(mc);
        if (at.isEmpty()) {
            mc.player.sendOverlayMessage(dev.anti.lang.Lang.lit("Наведите прицел на дом"));
            return;
        }
        pendingSelect = true;
        mc.player.connection.sendCommand("anti house " + at.get().x() + " " + at.get().y() + " " + at.get().z());
    }

    /** Ответ сервера: дом из реестра — правка генератором; нет — дом ищется по блокам, правка копированием. */
    static void onHouse(Minecraft mc, HouseInfoPayload info) {
        if (!on || mc.player == null || mc.level == null || !pendingSelect && !awaitingRebuild) {
            return;
        }
        boolean rebuilt = awaitingRebuild && !pendingSelect;
        pendingSelect = false;
        awaitingRebuild = false;
        partA = partB = null;
        Optional<BuildRequest> req = info.id() > 0 ? BuildRequest.parse(info.command()) : Optional.empty();
        Optional<Placement> at = info.id() > 0 ? Placement.parse(info.at()) : Optional.empty();
        Optional<BuildRequest.Planned> plan = req.isPresent() && at.isPresent()
                ? req.get().plan(mc.level.getMaxY() + 1 - at.get().groundY()) : Optional.empty();
        if (plan.isPresent() && plan.get().plan() != null) {
            kind = Kind.KNOWN;
            houseId = info.id();
            request = req.get();
            placement = at.get();
            planned = plan.get();
            solidBox();
            mc.player.sendOverlayMessage(dev.anti.lang.Lang.lit((rebuilt ? "Перестроено: " : "Выделено: ") + describe(request)
                    + (tool == Tool.PART ? (PartEdit.supported(request) ? ". ЛКМ и ПКМ — углы части"
                    : ". ЛКМ и ПКМ — углы части, стрелки повторят или вырежут её копированием блоков")
                    : tool == Tool.MOVE ? ". Тяните стрелки — дом переедет целиком"
                    : ". Тяните стрелки — дом перестроится по своему шаблону и палитре")));
            return;
        }
        kind = Kind.BLOCKS;
        var level = mc.level;
        HouseFinder.Bounds b = HouseFinder.find(info.min(),
                p -> !PlacementCheck.overwritable(level.getBlockState(new BlockPos(p.x(), p.y(), p.z()))));
        if (b == null) {
            kind = Kind.NONE;
            mc.player.sendOverlayMessage(dev.anti.lang.Lang.lit("Под прицелом не постройка (земля, трава или дерево)"));
            return;
        }
        boxMin = b.min();
        boxMax = b.max();
        mc.player.sendOverlayMessage(dev.anti.lang.Lang.lit("Дом построен до реестра — известны только блоки (" + size(boxMin, boxMax)
                + (tool == Tool.MOVE ? "). Перенести его нельзя: переезжают только дома из реестра"
                : "). Инструмент «Часть»: углы части, стрелки — повторить или вырезать её")));
    }

    /** Застройка выделенного дома из реестра в мире (без пустых отступов плана): по ней часть копируется блоками. */
    private static void solidBox() {
        int[] lo = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE};
        int[] hi = {Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        for (BlockOp op : placement.ops(planned.plan(), null)) {
            if (op.role() != Role.AIR) {
                int[] c = coords(op.pos());
                for (int i = 0; i < 3; i++) {
                    lo[i] = Math.min(lo[i], c[i]);
                    hi[i] = Math.max(hi[i], c[i]);
                }
            }
        }
        if (lo[0] > hi[0]) {
            Pos[] b = houseBox();
            boxMin = b[0];
            boxMax = b[1];
            return;
        }
        boxMin = new Pos(lo[0], lo[1], lo[2]);
        boxMax = new Pos(hi[0], hi[1], hi[2]);
    }

    /**
     * Часть тянется копированием блоков: у домов до реестра и у тех, чью лепку генератор не понимает (частные дома,
     * комплексы, дороги) — их часть повторяется или вырезается, как у дома по блокам.
     */
    private static boolean copyMode() {
        return kind == Kind.BLOCKS || kind == Kind.KNOWN && !PartEdit.supported(request);
    }

    /** Кубик над домом: тот же дом с новым seed на том же месте. */
    private static void regenerate(Minecraft mc) {
        BuildRequest next = request.withOption("seed", SeedCode.format(SeedCode.random(ThreadLocalRandom.current())));
        mc.player.connection.sendCommand(next.text() + " at=" + placement.text() + " replace=" + houseId);
        request = next;
        awaitingRebuild = true;
        mc.player.sendOverlayMessage(dev.anti.lang.Lang.lit("Перестраивается с новым seed: " + describe(next)));
    }

    /** V: машины на выделенной дороге или перекрёстке включаются и выключаются. */
    static void toggleTraffic(Minecraft mc) {
        if (!on || mc.player == null) {
            return;
        }
        if (!junction() && !road()) {
            mc.player.sendOverlayMessage(dev.anti.lang.Lang.lit("Выделите дорогу или перекрёсток (ЛКМ в инструменте «Дом»)"));
            return;
        }
        setTraffic(mc, !infra().traffic());
    }

    /**
     * Блок «машины» («+» и «−» в одном блоке) и клавиша V: «+» ставит машины на дорогу, а если они уже есть — раскладывает
     * заново с новым seed; «−» убирает машины. Дорога перестраивается тем же видом. Новая дорога от перекрёстка («+») берёт
     * настройку выделенного объекта.
     */
    private static void setTraffic(Minecraft mc, boolean add) {
        boolean had = infra().traffic();
        if (!add && !had) {
            mc.player.sendOverlayMessage(dev.anti.lang.Lang.lit("Машин на дороге нет"));
            return;
        }
        BuildRequest next = request.withOption("traffic", String.valueOf(add));
        if (add && had) {
            next = next.withOption("seed", SeedCode.format(SeedCode.random(ThreadLocalRandom.current())));
        }
        mc.player.connection.sendCommand(next.text() + " at=" + placement.text() + " replace=" + houseId);
        request = next;
        awaitingRebuild = true;
        mc.player.sendOverlayMessage(dev.anti.lang.Lang.lit(!add ? "Машины на дороге: убраны" : had ? "Машины на дороге: новая раскладка" : "Машины на дороге: добавлены"));
    }

    static void clear(Minecraft mc) {
        if (!on || mc.player == null) {
            return;
        }
        kind = Kind.NONE;
        dragging = null;
        ghost = null;
        partA = partB = null;
        mc.player.sendOverlayMessage(dev.anti.lang.Lang.lit("Выделение сброшено"));
    }

    /** Каждый тик: наведение на стрелки и знаки, нажатия мыши, перетаскивание. */
    static void tick(Minecraft mc) {
        if (!on || mc.player == null || mc.level == null || mc.gui.screen() != null) {
            attackWas = useWas = false;
            return;
        }
        boolean attack = mc.options.keyAttack.isDown();
        boolean use = mc.options.keyUse.isDown();
        Vec3 eye = mc.player.getEyePosition();
        Vec3 look = mc.player.getViewVector(1f);
        if (dragging != null) {
            if (attack) {
                drag(mc, eye, look);
            } else {
                commit(mc);
            }
        } else {
            hovered = pick(eye, look);
            hoveredSign = hovered == null ? pickSign(eye, look) : null;
            if (attack && !attackWas) {
                press(mc, eye, look);
            }
            if (use && !useWas && tool == Tool.PART && kind != Kind.NONE) {
                aimedBlock(mc).ifPresent(p -> {
                    partB = p;
                    if (partA == null) {
                        partA = p;
                    }
                    mc.player.sendOverlayMessage(dev.anti.lang.Lang.lit("Второй угол части: " + p.x() + " " + p.y() + " " + p.z() + ". Тяните стрелки на части"));
                });
            }
        }
        attackWas = attack;
        useWas = use;
    }

    /** Нажатие ЛКМ: стрелка — начать тянуть, знак у перекрёстка — дорога, иначе — по инструменту. */
    private static void press(Minecraft mc, Vec3 eye, Vec3 look) {
        if (hovered != null) {
            dragging = hovered;
            dragStart = along(dragging, eye, look);
            delta = 0;
            ghost = null;
            return;
        }
        if (hoveredSign != null) {
            sign(mc, hoveredSign);
            return;
        }
        switch (tool) {
            case PART -> {
                Optional<Pos> at = aimedBlock(mc);
                if (at.isPresent() && kind != Kind.NONE && insideHouse(at.get())) {
                    partA = at.get();
                    partB = null;
                    mc.player.sendOverlayMessage(dev.anti.lang.Lang.lit("Первый угол части: " + at.get().x() + " " + at.get().y() + " "
                            + at.get().z() + ". ПКМ — второй угол"));
                } else {
                    selectHouse(mc);
                }
            }
            default -> selectHouse(mc);
        }
    }

    private static boolean insideHouse(Pos p) {
        Pos[] b = houseBox();
        return b != null && p.x() >= b[0].x() - 1 && p.x() <= b[1].x() + 1 && p.y() >= b[0].y() - 1 && p.y() <= b[1].y() + 1
                && p.z() >= b[0].z() - 1 && p.z() <= b[1].z() + 1;
    }

    /** Насколько ручка утянута вдоль своей оси: ближайшая к лучу взгляда точка оси. NaN — смотрим вдоль оси. */
    private static double along(Handle h, Vec3 eye, Vec3 look) {
        Vec3 a = h.axis();
        Vec3 w0 = h.base().subtract(eye);
        double b = a.dot(look);
        double denom = 1 - b * b;
        if (denom < 0.02) {
            return Double.NaN;
        }
        return (b * look.dot(w0) - a.dot(w0)) / denom;
    }

    private static void drag(Minecraft mc, Vec3 eye, Vec3 look) {
        double s = along(dragging, eye, look);
        if (Double.isNaN(s) || Double.isNaN(dragStart)) {
            if (Double.isNaN(dragStart)) {
                dragStart = s;
            }
            return;
        }
        int next = (int) Math.round(s - dragStart);
        if (next == delta) {
            return;
        }
        delta = next;
        if (tool == Tool.MOVE) {
            previewMove(mc);
        } else if (kind == Kind.KNOWN && !(dragging.part() && copyMode())) {
            if (dragging.part()) {
                previewPart(mc);
            } else {
                previewHouse(mc);
            }
        } else {
            int len = blocksPartLength(dragging.dir());
            int times = Math.round(delta / (float) len);
            mc.player.sendOverlayMessage(dev.anti.lang.Lang.lit(times > 0 ? "Повторить часть ×" + times + " (" + len * times + " блоков)"
                    : times < 0 ? "Вырезать часть (" + len + " блоков)" : "Тяните наружу — повторить часть, внутрь — вырезать"));
        }
    }

    /** Новые размеры дома по ручке: ширина и глубина — в блоках, высота — в этажах. */
    private static BuildRequest resized(Stretch.Dir d, int blocks) {
        if (road() && d.axis != 1) {
            // поперёк дороги ширина складывается из полос: стрелка сбоку растит или сужает тротуар со своей стороны
            int[] v = placement.toLocalVector(d.axis == 0 ? d.sign : 0, d.axis == 2 ? d.sign : 0);
            if (v[0] != 0) {
                InfraOptions io = request.spec().map(BuildingSpec::infra).orElse(InfraOptions.DEFAULT);
                boolean left = v[0] < 0;
                int walk = Math.max(0, Math.min(InfraOptions.MAX_WALK, (left ? io.walkLeft() : io.walkRight()) + blocks));
                InfraOptions nio = left ? io.withWalkLeft(walk) : io.withWalkRight(walk);
                return request.withOption(left ? "walkleft" : "walkright", String.valueOf(walk))
                        .withSize(nio.totalWidth(), request.depth(), request.floors());
            }
        }
        int w = request.width();
        int dep = request.depth();
        int f = request.floors();
        boolean swaps = placement.rotation().swapsAxes();
        if (d.axis == 1) {
            f = Math.max(1, f + Math.round(blocks / (float) Math.max(1, planned.spec().floorHeight())));
        } else if ((d.axis == 0) != swaps) {
            w = Math.max(1, w + blocks);
        } else {
            dep = Math.max(1, dep + blocks);
        }
        return request.withSize(w, dep, f);
    }

    /** Место нового дома: сторона напротив ручки стоит, где стояла; по высоте дом растёт от земли. */
    private static Placement placed(Stretch.Dir d, BuildingPlan oldPlan, BuildingPlan newPlan) {
        Pos oldOrigin = placement.origin(oldPlan);
        Pos newOrigin = placement.origin(newPlan);
        int x = oldOrigin.x();
        int z = oldOrigin.z();
        if (d == Stretch.Dir.WEST) {
            x = oldOrigin.x() + placement.sizeX(oldPlan) - placement.sizeX(newPlan);
        }
        if (d == Stretch.Dir.NORTH) {
            z = oldOrigin.z() + placement.sizeZ(oldPlan) - placement.sizeZ(newPlan);
        }
        if (d.axis == 1) {
            return placement;
        }
        return placement.moved(x - newOrigin.x(), 0, z - newOrigin.z());
    }

    private static void previewHouse(Minecraft mc) {
        Stretch.Dir d = dragging.dir();
        BuildRequest next = resized(d, delta);
        if (next.equals(request)) {
            clearGhost();
            mc.player.sendOverlayMessage(dev.anti.lang.Lang.lit(describe(request) + " — тяните дальше"));
            return;
        }
        Optional<BuildRequest.Planned> p = next.plan(available(mc));
        if (p.isEmpty() || p.get().plan() == null) {
            clearGhost();
            String why = p.map(x -> x.validation().issues().isEmpty() ? "" : ": " + x.validation().issues().get(0).message()).orElse("");
            mc.player.sendOverlayMessage(dev.anti.lang.Lang.lit("Так дом не строится" + why));
            return;
        }
        showGhost(mc, next, p.get(), placed(d, planned.plan(), p.get().plan()));
        // поправки проверки (предел этажей, ширины) видны сразу, иначе кажется, что дом «не тянется»
        String note = p.get().validation().issues().isEmpty() ? "" : " (" + p.get().validation().issues().get(0).message() + ")";
        mc.player.sendOverlayMessage(dev.anti.lang.Lang.lit(describe(request) + " → " + describe(next) + note + ". Отпустите — перестроить"));
    }

    /** Движение: тот же план на сдвинутом месте; голограмма садится на рельеф там, куда дом переедет. */
    private static void previewMove(Minecraft mc) {
        if (delta == 0) {
            clearGhost();
            mc.player.sendOverlayMessage(dev.anti.lang.Lang.lit("Тяните стрелку — дом переедет"));
            return;
        }
        Stretch.Dir d = dragging.dir();
        int step = d.sign * delta;
        Placement where = placement.moved(d.axis == 0 ? step : 0, d.axis == 1 ? step : 0, d.axis == 2 ? step : 0);
        int bottom = where.origin(planned.plan()).y();
        if (bottom < mc.level.getMinY() || bottom + planned.plan().sizeY() > mc.level.getMaxY() + 1) {
            clearGhost();
            mc.player.sendOverlayMessage(dev.anti.lang.Lang.lit("Дальше дом выходит за высоту мира"));
            return;
        }
        showGhost(mc, request, planned, where);
        mc.player.sendOverlayMessage(dev.anti.lang.Lang.lit("Сдвиг: " + Math.abs(step) + " блок(а) " + way(d.axis, Integer.signum(step))
                + ". Отпустите — перенести"));
    }

    /** Куда сдвиг по оси: ось и знак — в стороны света, вверх или вниз. */
    private static String way(int axis, int sign) {
        return switch (axis) {
            case 0 -> sign > 0 ? "на восток" : "на запад";
            case 1 -> sign > 0 ? "вверх" : "вниз";
            default -> sign > 0 ? "на юг" : "на север";
        };
    }

    private static void previewPart(Minecraft mc) {
        Optional<PartEdit.Part> part = knownPart();
        if (part.isEmpty() || delta == 0) {
            clearGhost();
            return;
        }
        PartEdit.Result r = PartEdit.stretch(request, placement, planned, part.get(), dragging.dir(), delta, available(mc));
        if (!r.ok()) {
            clearGhost();
            mc.player.sendOverlayMessage(dev.anti.lang.Lang.lit(r.error()));
            return;
        }
        showGhost(mc, r.request(), r.planned(), r.placement());
        mc.player.sendOverlayMessage(dev.anti.lang.Lang.lit((delta > 0 ? "Часть растёт на " : "Часть срезается на ") + Math.abs(delta)
                + " блок(а). Отпустите — перестроить"));
    }

    private static void showGhost(Minecraft mc, BuildRequest next, BuildRequest.Planned p, Placement where) {
        ghost = new Hologram(next.text(), p.plan(), p.spec().terrain(), where);
        ghost.rebuild(mc.level);
        ghostRequest = next;
    }

    private static void clearGhost() {
        ghost = null;
        ghostRequest = null;
    }

    private static int available(Minecraft mc) {
        return mc.level.getMaxY() + 1 - placement.groundY();
    }

    private static void commit(Minecraft mc) {
        Handle h = dragging;
        dragging = null;
        if (h != null && h.part() && copyMode()) {
            stretchBlocks(mc, h.dir());
            // дом больше не совпадает с планом генератора: дальше его правят как дом по блокам
            kind = Kind.BLOCKS;
            clearGhost();
            return;
        }
        if (kind == Kind.KNOWN) {
            if (ghost != null && ghostRequest != null) {
                mc.player.connection.sendCommand(ghostRequest.text() + " at=" + ghost.placement().text() + " replace=" + houseId);
                // пока сервер строит, выделение — новый дом; запись реестра с новым id придёт, когда стройка кончится
                request = ghostRequest;
                placement = ghost.placement();
                Optional<BuildRequest.Planned> p = request.plan(available(mc));
                p.ifPresent(x -> planned = x);
                awaitingRebuild = true;
                partA = partB = null;
            }
            clearGhost();
        }
    }

    // ---------------------------------------------------------------- дороги: «+», «−» и кубик

    private static boolean junction() {
        return kind == Kind.KNOWN && request.type() == BuildingType.INFRASTRUCTURE && request.hasOption("junction");
    }

    private static boolean road() {
        return kind == Kind.KNOWN && request.type() == BuildingType.INFRASTRUCTURE && !request.hasOption("junction");
    }

    /** Застройка дороги или перекрёстка в мире: {x0, x1, z0, z1}; они симметричны, поэтому это участок плана без отступов. */
    private static int[] roadSolid() {
        Pos[] b = houseBox();
        int m = planned.plan().margin();
        return new int[] {b[0].x() + m, b[1].x() - m, b[0].z() + m, b[1].z() - m};
    }

    /**
     * Дорога с тротуарами поперёк неё в мире: {первый столбец, ширина}. У дороги из меню с концом (end=cross, тупик) план шире
     * на рукава её перекрёстка, поэтому край берётся по плану, а не по габариту застройки: иначе пристроенный перекрёсток
     * сдвигается на длину рукава.
     */
    private static int[] roadBand() {
        BuildingPlan plan = planned.plan();
        int m = plan.margin();
        int left = m + infra().armLeftLength();
        int w = request.width();
        Pos o = placement.origin(plan);
        Pos a = placement.rotation().toWorld(o, new Pos(left, 0, m), plan.sizeX(), plan.sizeZ());
        Pos b = placement.rotation().toWorld(o, new Pos(left + w - 1, 0, m), plan.sizeX(), plan.sizeZ());
        return new int[] {roadAlongX() ? Math.min(a.z(), b.z()) : Math.min(a.x(), b.x()), w};
    }

    /** Дорога вдоль X (повёрнута на четверть), иначе вдоль Z. */
    private static boolean roadAlongX() {
        return placement.rotation().swapsAxes();
    }

    /**
     * Знаки в инструменте «Дом»: у перекрёстка — «+» и «−» с четырёх сторон и кубик посередине, у дороги — «+» и «−»
     * у обоих концов и кубик посередине, у дома — кубик над крышей. Знаки — в 4 блоках за краем, «+» и «−» по разные
     * стороны от оси дороги.
     */
    private static List<Sign> signs() {
        List<Sign> out = new ArrayList<>();
        if (tool != Tool.HOUSE || kind != Kind.KNOWN || planned == null || planned.plan() == null) {
            return out;
        }
        if (!junction() && !road()) {
            // кубик над серединой дома, выше стрелки «вверх»: перестроить с новым seed
            Pos[] b = houseBox();
            double top = b[1].y() + 1 + SHAFT + HEAD + 2.0;
            out.add(new Sign(null, '?', new Vec3((b[0].x() + b[1].x() + 1) / 2.0, top, (b[0].z() + b[1].z() + 1) / 2.0)));
            return out;
        }
        int[] s = roadSolid();
        double cx = (s[0] + s[1] + 1) / 2.0, cz = (s[2] + s[3] + 1) / 2.0;
        if (road()) {
            // знаки — по оси самой дороги, а не застройки с рукавами её перекрёстка (Т, поворот)
            int[] band = roadBand();
            if (roadAlongX()) {
                cz = band[0] + band[1] / 2.0;
            } else {
                cx = band[0] + band[1] / 2.0;
            }
        }
        double y = placement.target().y() + 3.5;
        List<Stretch.Dir> sides = junction()
                ? List.of(Stretch.Dir.NORTH, Stretch.Dir.SOUTH, Stretch.Dir.EAST, Stretch.Dir.WEST)
                : roadAlongX() ? List.of(Stretch.Dir.EAST, Stretch.Dir.WEST) : List.of(Stretch.Dir.NORTH, Stretch.Dir.SOUTH);
        for (Stretch.Dir d : sides) {
            if (junction() && !approach(d)) {
                continue; // с этой стороны у перекрёстка нет въезда (Т-образный, поворот, тупик)
            }
            double ex = d == Stretch.Dir.EAST ? s[1] + 5 : d == Stretch.Dir.WEST ? s[0] - 4 : cx;
            double ez = d == Stretch.Dir.SOUTH ? s[3] + 5 : d == Stretch.Dir.NORTH ? s[2] - 4 : cz;
            double ax = d.axis == 2 ? 2.5 : 0, az = d.axis == 0 ? 2.5 : 0;
            out.add(new Sign(d, '+', new Vec3(ex - ax, y, ez - az)));
            out.add(new Sign(d, '-', new Vec3(ex + ax, y, ez + az)));
        }
        // кубик посередине: у перекрёстка — новые светофор и знаки, у дороги — новый seed
        out.add(new Sign(null, '?', new Vec3(cx, y + 1, cz)));
        // машины: один блок рядом с кубиком, левая половина «+» (добавить), правая «−» (убрать)
        out.add(new Sign(null, 'C', new Vec3(cx + CARS_X - CARS_HALF / 2, y + 1, cz)));
        out.add(new Sign(null, 'c', new Vec3(cx + CARS_X + CARS_HALF / 2, y + 1, cz)));
        return out;
    }

    private static InfraOptions infra() {
        return request.spec().map(BuildingSpec::infra).orElse(InfraOptions.DEFAULT);
    }

    /** Есть ли у перекрёстка въезд со стороны d: юг — всегда (дорога, по которой подъезжают), север, запад, восток — по виду. */
    private static boolean approach(Stretch.Dir d) {
        int[] v = placement.toLocalVector(d.axis == 0 ? d.sign : 0, d.axis == 2 ? d.sign : 0);
        InfraOptions io = infra();
        InfraOptions.End e = io.effectiveEnd();
        if (v[1] > 0) {
            return true;
        }
        if (v[1] < 0) {
            return io.northStub() > 0;
        }
        return v[0] < 0 ? e.armLeft() : e.armRight();
    }

    /** Виды перекрёстка, из которых выбирает кубик. */
    private static final InfraOptions.End[] JUNCTION_KINDS = {InfraOptions.End.CROSS, InfraOptions.End.T,
            InfraOptions.End.TURN_LEFT, InfraOptions.End.TURN_RIGHT, InfraOptions.End.ROUNDABOUT, InfraOptions.End.DEAD_END,
            InfraOptions.End.DEAD_END_PARKING};

    private static Sign pickSign(Vec3 eye, Vec3 look) {
        Vec3 to = eye.add(look.scale(REACH));
        Sign best = null;
        double bestDist = Double.MAX_VALUE;
        for (Sign s : signs()) {
            Vec3 c = s.center();
            boolean cars = s.what() == 'C' || s.what() == 'c';
            Optional<Vec3> hit = (cars ? new AABB(c.x - CARS_HALF / 2, c.y - 1.1, c.z - 1.1, c.x + CARS_HALF / 2, c.y + 1.1, c.z + 1.1)
                    : new AABB(c.x - 1.6, c.y - 1.6, c.z - 1.6, c.x + 1.6, c.y + 1.6, c.z + 1.6)).clip(eye, to);
            if (hit.isPresent() && hit.get().distanceTo(eye) < bestDist) {
                bestDist = hit.get().distanceTo(eye);
                best = s;
            }
        }
        return best;
    }

    /**
     * «+» у перекрёстка — дорога от конца рукава наружу, «+» у дороги — перекрёсток на её конце (те же полосы, покрытие и
     * фонари); «−» — снос того, что примыкает с этой стороны; кубик — перекрёсток заново: другой seed, светофор и знак;
     * у дома и дороги кубик — тот же дом с новым seed.
     */
    private static void sign(Minecraft mc, Sign s) {
        if (s.what() == 'C' || s.what() == 'c') {
            setTraffic(mc, s.what() == 'C');
            return;
        }
        if (s.what() == '?' && !junction()) {
            regenerate(mc);
            return;
        }
        int[] j = roadSolid();
        int y = placement.target().y();
        if (s.what() == '?') {
            // другой вид (не тот же, что сейчас), seed, светофор и знак
            var rnd = ThreadLocalRandom.current();
            InfraOptions.End now = infra().effectiveEnd();
            InfraOptions.End kindNext;
            do {
                kindNext = JUNCTION_KINDS[rnd.nextInt(JUNCTION_KINDS.length)];
            } while (kindNext == now);
            BuildRequest next = request.withOption("seed", SeedCode.format(SeedCode.random(rnd)))
                    .withOption("end", kindNext.name().toLowerCase(java.util.Locale.ROOT))
                    .withOption("light", String.valueOf(rnd.nextInt(InfraOptions.LIGHTS + 1)))
                    .withOption("sign", String.valueOf(rnd.nextInt(InfraOptions.SIGNS + 1)));
            mc.player.connection.sendCommand(next.text() + " at=" + placement.text() + " replace=" + houseId);
            request = next;
            awaitingRebuild = true;
            mc.player.sendOverlayMessage(dev.anti.lang.Lang.lit("Перекрёсток перестраивается: " + dev.anti.menu.MenuLabels.of(kindNext)));
            return;
        }
        // середина конца со стороны знака: по ней ищем, что примыкает, и к ней пристраиваем
        // у перекрёстка дорога начинается за рукавом (или уширением тупика) слева, поперечная — за северным въездом
        int[] band = junction() ? null : roadBand();
        int wr = junction() ? infra().totalWidth() : band[1];
        int crossX = junction() ? j[0] + infra().armLeftLength() : roadAlongX() ? j[0] : band[0];
        int crossZ = junction() ? j[2] + infra().northStub() : roadAlongX() ? band[0] : j[2];
        if (s.what() == '-') {
            int x = s.side() == Stretch.Dir.EAST ? j[1] + 2 : s.side() == Stretch.Dir.WEST ? j[0] - 2 : crossX + wr / 2;
            int z = s.side() == Stretch.Dir.SOUTH ? j[3] + 2 : s.side() == Stretch.Dir.NORTH ? j[2] - 2 : crossZ + wr / 2;
            mc.player.connection.sendCommand("anti demolish " + x + " " + (y - 1) + " " + z);
            return;
        }
        if (junction()) {
            // конец перекрёстка (кольцо, Т, поворот, тупик) у новой дороги не наследуется: иначе она получила бы свои рукава и кольцо
            // на дальнем конце, стала бы шире на два рукава и села со сдвигом
            BuildRequest road = joined(request.withoutOption("junction").withoutOption("end").withDepth(NEW_ROAD));
            Optional<BuildRequest.Planned> p = road.plan(available(mc));
            if (p.isEmpty() || p.get().plan() == null) {
                mc.player.sendOverlayMessage(dev.anti.lang.Lang.lit("Дорога с такими параметрами не строится"));
                return;
            }
            BuildingPlan plan = p.get().plan();
            int m = plan.margin();
            int len = plan.sizeZ() - 2 * m;
            // ближний конец новой дороги (точка привязки) — у стыка, на высоте полотна здесь
            int jy = jointY(mc, s.side());
            Placement at = switch (s.side()) {
                case SOUTH -> Placement.withOrigin(crossX - m, j[3] + 1 - m, jy, Facing.SOUTH, plan);
                case NORTH -> Placement.withOrigin(crossX - m, j[2] - len - m, jy, Facing.NORTH, plan);
                case EAST -> Placement.withOrigin(j[1] + 1 - m, crossZ - m, jy, Facing.EAST, plan);
                default -> Placement.withOrigin(j[0] - len - m, crossZ - m, jy, Facing.WEST, plan);
            };
            mc.player.connection.sendCommand(road.text() + " at=" + at.text());
            mc.player.sendOverlayMessage(dev.anti.lang.Lang.lit("Дорога строится: " + len + " блоков. Выделите её ЛКМ, чтобы тянуть"));
            return;
        }
        // у дороги «+» — перекрёсток: его рукав продолжает дорогу. Всегда крестовой: конец дороги из меню (end=dead_end, t)
        // дал бы перекрёсток без рукава слева или без северного въезда, и он сел бы со сдвигом
        BuildRequest cross = joined(request.withoutOption("end").withOption("junction", "true").withDepth(InfraOptions.ARM));
        Optional<BuildRequest.Planned> p = cross.plan(available(mc));
        if (p.isEmpty() || p.get().plan() == null) {
            mc.player.sendOverlayMessage(dev.anti.lang.Lang.lit("Перекрёсток с такими параметрами не строится"));
            return;
        }
        BuildingPlan plan = p.get().plan();
        int m = plan.margin();
        int arm = InfraOptions.ARM;
        int wj = wr + 2 * arm;
        // крестовой перекрёсток квадратный и симметричный: поворачиваем так, чтобы его ближний рукав (точка привязки) был у стыка
        int jy = jointY(mc, s.side());
        Placement at = switch (s.side()) {
            case SOUTH -> Placement.withOrigin(crossX - arm - m, j[3] + 1 - m, jy, Facing.SOUTH, plan);
            case NORTH -> Placement.withOrigin(crossX - arm - m, j[2] - wj - m, jy, Facing.NORTH, plan);
            case EAST -> Placement.withOrigin(j[1] + 1 - m, crossZ - arm - m, jy, Facing.EAST, plan);
            default -> Placement.withOrigin(j[0] - wj - m, crossZ - arm - m, jy, Facing.WEST, plan);
        };
        mc.player.connection.sendCommand(cross.text() + " at=" + at.text());
        mc.player.sendOverlayMessage(dev.anti.lang.Lang.lit("Перекрёсток строится. Выделите его ЛКМ: у него свои «+» и «−»"));
    }

    /** Пристройка «+» на рельефе встаёт от стыка (ближний конец вровень с этой дорогой); «как есть» так и остаётся. */
    private static BuildRequest joined(BuildRequest r) {
        return r.spec().map(BuildingSpec::terrain).orElse(Terrain.FIT).fits() ? r.withOption("terrain", "join") : r;
    }

    /**
     * Высота стыка со стороны side: уровень ног (как у точки привязки) для пристройки, чтобы её полотно продолжило полотно
     * этой дороги или перекрёстка. На рельефе конец дороги лежит не на высоте точки привязки, а по профилю: сдвиг меряется
     * по миру — в каждом столбце крайнего ряда верх построенного сравнивается с верхом плана без посадки, берётся самый
     * частый сдвиг (машины и фонари стоят в плане тоже, полублочные плиты профиля не считаются).
     */
    private static int jointY(Minecraft mc, Stretch.Dir side) {
        int y = placement.target().y();
        if (mc.level == null || !planned.spec().terrain().fits()) {
            return y;
        }
        int[] j = roadSolid();
        java.util.Map<Long, Integer> top = new java.util.HashMap<>();
        for (BlockOp op : placement.ops(planned.plan(), null)) {
            Pos p = op.pos();
            boolean edge = switch (side) {
                case SOUTH -> p.z() == j[3];
                case NORTH -> p.z() == j[2];
                case EAST -> p.x() == j[1];
                default -> p.x() == j[0];
            };
            if (edge && op.role() != Role.AIR) {
                top.merge(((long) p.x() << 32) | (p.z() & 0xffffffffL), p.y(), Math::max);
            }
        }
        dev.anti.build.TerrainFit.Probe probe = dev.anti.build.TerrainFit.of(mc.level);
        java.util.Map<Integer, Integer> votes = new java.util.HashMap<>();
        for (var e : top.entrySet()) {
            int x = (int) (e.getKey() >> 32), z = e.getKey().intValue(), expected = e.getValue();
            for (int h = expected + 40; h >= expected - 40; h--) {
                if (probe.ground(x, h, z)) {
                    var state = mc.level.getBlockState(new BlockPos(x, h, z));
                    boolean halfStep = state.getBlock() instanceof net.minecraft.world.level.block.SlabBlock
                            && state.getValue(net.minecraft.world.level.block.SlabBlock.TYPE)
                            == net.minecraft.world.level.block.state.properties.SlabType.BOTTOM;
                    votes.merge(h - expected - (halfStep ? 1 : 0), 1, Integer::sum);
                    break;
                }
            }
        }
        return y + votes.entrySet().stream().max(java.util.Map.Entry.comparingByValue()).map(java.util.Map.Entry::getKey).orElse(0);
    }

    // ---------------------------------------------------------------- дом по блокам: часть копированием

    /** Дом по блокам: часть повторяется (тянули наружу) или вырезается (внутрь) командой /anti stretch. */
    private static void stretchBlocks(Minecraft mc, Stretch.Dir d) {
        Pos[] box = blocksPart(d);
        if (box == null) {
            return;
        }
        int len = blocksPartLength(d);
        int times = Math.round(delta / (float) len);
        if (times == 0) {
            return;
        }
        int ax = d.axis;
        int end = d.sign > 0 ? coords(boxMax)[ax] : coords(boxMin)[ax];
        String head = "anti stretch " + box[0].x() + " " + box[0].y() + " " + box[0].z() + " " + box[1].x() + " " + box[1].y() + " "
                + box[1].z() + " " + d.letter;
        int grown;
        if (times > 0) {
            for (int i = 0; i < times; i++) {
                mc.player.connection.sendCommand(head + " grow " + (end + d.sign * len * i));
            }
            grown = len * times;
        } else {
            mc.player.connection.sendCommand(head + " shrink " + end);
            grown = -len;
        }
        int[] lo = coords(boxMin);
        int[] hi = coords(boxMax);
        if (d.sign > 0) {
            hi[ax] += grown;
        } else {
            lo[ax] -= grown;
        }
        boxMin = new Pos(lo[0], lo[1], lo[2]);
        boxMax = new Pos(hi[0], hi[1], hi[2]);
    }

    /** Часть дома по блокам для направления d: вдоль оси — от начала до конца части, поперёк — весь дом. */
    private static Pos[] blocksPart(Stretch.Dir d) {
        Pos a = partA != null ? partA : partB;
        Pos b = partB != null ? partB : partA;
        if (a == null || boxMin == null) {
            return null;
        }
        int[] lo = coords(boxMin);
        int[] hi = coords(boxMax);
        lo[d.axis] = Math.min(coords(a)[d.axis], coords(b)[d.axis]);
        hi[d.axis] = Math.max(coords(a)[d.axis], coords(b)[d.axis]);
        return new Pos[] {new Pos(lo[0], lo[1], lo[2]), new Pos(hi[0], hi[1], hi[2])};
    }

    private static int blocksPartLength(Stretch.Dir d) {
        Pos[] b = blocksPart(d);
        return b == null ? 1 : coords(b[1])[d.axis] - coords(b[0])[d.axis] + 1;
    }

    // ---------------------------------------------------------------- рамки и ручки

    private static Optional<PartEdit.Part> knownPart() {
        Pos a = partA != null ? partA : partB;
        Pos b = partB != null ? partB : partA;
        if (a == null || kind != Kind.KNOWN) {
            return Optional.empty();
        }
        return PartEdit.part(request, placement, planned, a, b);
    }

    /** Рамка выделенного дома: участок плана (дом из реестра) или найденные блоки. */
    private static Pos[] houseBox() {
        if (kind == Kind.KNOWN && planned != null && planned.plan() != null) {
            Pos o = placement.origin(planned.plan());
            BuildingPlan plan = planned.plan();
            return new Pos[] {o, new Pos(o.x() + placement.sizeX(plan) - 1, o.y() + plan.sizeY() - 1, o.z() + placement.sizeZ(plan) - 1)};
        }
        if (kind == Kind.BLOCKS) {
            return new Pos[] {boxMin, boxMax};
        }
        return null;
    }

    /**
     * Ручки инструмента: «Дом» — на гранях дома из реестра, «Часть» — на гранях части (у любого выделенного дома),
     * «Движение» — на боковых гранях и у угла дома вверх и вниз (у любой постройки из реестра, и у дороги, и у перекрёстка).
     */
    static List<Handle> handles() {
        List<Handle> out = new ArrayList<>();
        if (tool == Tool.MOVE && kind == Kind.KNOWN) {
            Pos[] b = houseBox();
            for (Stretch.Dir d : Stretch.Dir.values()) {
                out.add(new Handle(d, d.axis == 1 ? cornerBase(b[0], b[1]) : faceCenter(b[0], b[1], d), false));
            }
        } else if (tool == Tool.HOUSE && kind == Kind.KNOWN) {
            Pos[] b = houseBox();
            for (Stretch.Dir d : Stretch.Dir.values()) {
                if (d == Stretch.Dir.DOWN || d == Stretch.Dir.UP && request.type() == BuildingType.INFRASTRUCTURE || junction()) {
                    continue; // у перекрёстка вместо стрелок — «+», «−» и кубик
                }
                out.add(new Handle(d, faceCenter(b[0], b[1], d), false));
            }
        } else if (tool == Tool.PART && kind == Kind.KNOWN && PartEdit.supported(request)) {
            Optional<PartEdit.Part> part = knownPart();
            if (part.isPresent()) {
                Pos[] b = PartEdit.world(request, placement, planned, part.get());
                for (Stretch.Dir d : Stretch.Dir.values()) {
                    out.add(new Handle(d, partBase(b[0], b[1], d), true));
                }
            }
        } else if (tool == Tool.PART && copyMode()) {
            for (Stretch.Dir d : Stretch.Dir.values()) {
                Pos[] b = blocksPart(d);
                if (b != null) {
                    out.add(new Handle(d, partBase(b[0], b[1], d), true));
                }
            }
        }
        return out;
    }

    private static Handle pick(Vec3 eye, Vec3 look) {
        Vec3 to = eye.add(look.scale(REACH));
        Handle best = null;
        double bestDist = Double.MAX_VALUE;
        for (Handle h : handles()) {
            Vec3 c = h.head(0);
            double r = HEAD / 2 + 0.15;
            Optional<Vec3> hit = new AABB(c.x - r, c.y - r, c.z - r, c.x + r, c.y + r, c.z + r).clip(eye, to);
            if (hit.isEmpty()) {
                Vec3 a = h.base();
                Vec3 b = h.head(-HEAD / 2);
                hit = new AABB(Math.min(a.x, b.x) - 0.2, Math.min(a.y, b.y) - 0.2, Math.min(a.z, b.z) - 0.2,
                        Math.max(a.x, b.x) + 0.2, Math.max(a.y, b.y) + 0.2, Math.max(a.z, b.z) + 0.2).clip(eye, to);
            }
            if (hit.isPresent() && hit.get().distanceTo(eye) < bestDist) {
                bestDist = hit.get().distanceTo(eye);
                best = h;
            }
        }
        return best;
    }

    /**
     * Откуда растёт стрелка части. Боковые — из середины грани (она на фасаде). Вертикальные — снаружи дома: середина верха
     * или низа части обычно внутри здания, и стрелку там не видно, поэтому она стоит в полутора блоках за стеной части,
     * обращённой к игроку, на высоте верха (вверх) или низа (вниз) части.
     */
    private static Vec3 partBase(Pos min, Pos max, Stretch.Dir d) {
        Vec3 c = faceCenter(min, max, d);
        if (d.axis != 1 || Minecraft.getInstance().player == null) {
            return c;
        }
        Vec3 eye = Minecraft.getInstance().player.getEyePosition();
        double ex = eye.x - c.x, ez = eye.z - c.z;
        if (Math.abs(ex) >= Math.abs(ez)) {
            return new Vec3(ex > 0 ? max.x() + 1 + 1.5 : min.x() - 1.5, c.y, c.z);
        }
        return new Vec3(c.x, c.y, ez > 0 ? max.z() + 1 + 1.5 : min.z() - 1.5);
    }

    /**
     * Откуда растут стрелки «вверх» и «вниз» в движении: в блоке за углом дома, ближним к игроку, на середине высоты. Так они
     * видны (не на крыше и не под землёй) и не сливаются со стрелками на гранях.
     */
    private static Vec3 cornerBase(Pos min, Pos max) {
        double cx = (min.x() + max.x() + 1) / 2.0, cy = (min.y() + max.y() + 1) / 2.0, cz = (min.z() + max.z() + 1) / 2.0;
        if (Minecraft.getInstance().player == null) {
            return new Vec3(cx, cy, cz);
        }
        Vec3 eye = Minecraft.getInstance().player.getEyePosition();
        return new Vec3(eye.x > cx ? max.x() + 2 : min.x() - 1, cy, eye.z > cz ? max.z() + 2 : min.z() - 1);
    }

    private static Vec3 faceCenter(Pos min, Pos max, Stretch.Dir d) {
        double[] c = {(min.x() + max.x() + 1) / 2.0, (min.y() + max.y() + 1) / 2.0, (min.z() + max.z() + 1) / 2.0};
        int[] lo = coords(min);
        int[] hi = coords(max);
        c[d.axis] = d.sign > 0 ? hi[d.axis] + 1 : lo[d.axis];
        return new Vec3(c[0], c[1], c[2]);
    }

    /** Рамка дома, часть, превью перестройки (голограмма), стрелки и знаки перекрёстка. */
    static void render(LevelRenderContext ctx) {
        if (!on || kind == Kind.NONE) {
            return;
        }
        Vec3 cam = ctx.levelState().cameraRenderState.pos;
        Pos[] house = houseBox();
        if (house != null) {
            box(ctx, cam, house[0], house[1], 0, BOX_LINE, 0.03f);
        }
        if (ghost != null && ghost.mesh() != null) {
            Holograms.drawMesh(ctx, cam, ghost.mesh(), Holograms.GHOST_FACE, Holograms.GHOST_LINE);
        }
        if (tool == Tool.PART) {
            Pos[] part = null;
            if (kind == Kind.KNOWN && !copyMode()) {
                part = knownPart().map(q -> PartEdit.world(request, placement, planned, q)).orElse(null);
            } else if (copyMode()) {
                part = blocksPart(dragging != null ? dragging.dir() : Stretch.Dir.EAST);
            }
            if (part != null) {
                box(ctx, cam, part[0], part[1], PART_FACE, PART_LINE, 0.05f);
            }
        }
        for (Handle h : handles()) {
            boolean hot = h.equals(hovered) && dragging == null || dragging != null && h.dir() == dragging.dir();
            int color = hot ? HOT_COLOR : h.dir().axis == 0 ? X_COLOR : h.dir().axis == 1 ? Y_COLOR : Z_COLOR;
            arrow(ctx, cam, h, dragging != null && h.dir() == dragging.dir() ? delta : 0, color);
        }
        for (Sign s : signs()) {
            boolean hot = s.equals(hoveredSign);
            int color = s.what() == 'C' ? (hot ? GREEN_HOT : GREEN) : s.what() == 'c' ? (hot ? RED_HOT : RED) : hot ? GOLD_HOT : GOLD;
            glyph(ctx, cam, s, color);
        }
    }

    /** Золотой «+» или «−» (брус поперёк дороги и у «+» вертикальный) или кубик с точками. */
    private static void glyph(LevelRenderContext ctx, Vec3 cam, Sign s, int color) {
        Vec3 c = s.center();
        if (s.what() == '?') {
            double r = 1.1;
            solid(ctx, cam, c.x - r, c.y - r, c.z - r, c.x + r, c.y + r, c.z + r, color);
            // точки «пятёрки» на верхней грани
            double p = 0.18, o = 0.6;
            for (double[] q : new double[][] {{0, 0}, {-o, -o}, {o, o}, {-o, o}, {o, -o}}) {
                solid(ctx, cam, c.x + q[0] - p, c.y + r, c.z + q[1] - p, c.x + q[0] + p, c.y + r + 0.06, c.z + q[1] + p, 0xFF402000);
            }
            return;
        }
        if (s.what() == 'C' || s.what() == 'c') {
            boolean plus = s.what() == 'C';
            double hx = CARS_HALF / 2, r = 1.1;
            solid(ctx, cam, c.x - hx, c.y - r, c.z - r, c.x + hx, c.y + r, c.z + r, color);
            // знак на верхней грани: полоса «−» и у «+» поперечная
            double t = 0.14, l = 0.4;
            solid(ctx, cam, c.x - l, c.y + r, c.z - t, c.x + l, c.y + r + 0.06, c.z + t, 0xFF203020);
            if (plus) {
                solid(ctx, cam, c.x - t, c.y + r, c.z - l, c.x + t, c.y + r + 0.06, c.z + l, 0xFF203020);
            }
            return;
        }
        boolean alongX = s.side().axis == 2; // у северной и южной стороны знак стоит в плоскости x-y
        double t = 0.45, l = 1.5;
        solid(ctx, cam, c.x - (alongX ? l : t), c.y - t, c.z - (alongX ? t : l), c.x + (alongX ? l : t), c.y + t, c.z + (alongX ? t : l), color);
        if (s.what() == '+') {
            solid(ctx, cam, c.x - t, c.y - l, c.z - t, c.x + t, c.y + l, c.z + t, color);
        }
    }

    private static void solid(LevelRenderContext ctx, Vec3 cam, double x0, double y0, double z0, double x1, double y1, double z1, int color) {
        PoseStack poses = ctx.poseStack();
        poses.pushPose();
        poses.translate(x0 - cam.x, y0 - cam.y, z0 - cam.z);
        float w = (float) (x1 - x0), h = (float) (y1 - y0), l = (float) (z1 - z0);
        int fill = (color & 0x00FFFFFF) | 0xE0000000;
        ctx.submitNodeCollector().submitCustomGeometry(poses, RenderTypes.debugQuads(), (pose, out) -> faces(pose, out, w, h, l, fill));
        ctx.submitNodeCollector().submitCustomGeometry(poses, RenderTypes.linesTranslucent(), (pose, out) -> edges(pose, out, w, h, l, 0xFF805000));
        poses.popPose();
    }

    /** Стрелка: древко линией и головка кубом; shift — насколько её утянули. */
    private static void arrow(LevelRenderContext ctx, Vec3 cam, Handle h, double shift, int color) {
        Vec3 a = h.base();
        Vec3 c = h.head(shift);
        PoseStack poses = ctx.poseStack();
        poses.pushPose();
        poses.translate(a.x - cam.x, a.y - cam.y, a.z - cam.z);
        float ex = (float) (c.x - a.x), ey = (float) (c.y - a.y), ez = (float) (c.z - a.z);
        ctx.submitNodeCollector().submitCustomGeometry(poses, RenderTypes.lines(), (pose, out) -> {
            out.addVertex(pose, 0, 0, 0).setColor(color).setNormal(pose, ex, ey, ez).setLineWidth(4f);
            out.addVertex(pose, ex, ey, ez).setColor(color).setNormal(pose, ex, ey, ez).setLineWidth(4f);
        });
        poses.popPose();
        float r = (float) (HEAD / 2);
        poses.pushPose();
        poses.translate(c.x - r - cam.x, c.y - r - cam.y, c.z - r - cam.z);
        int fill = (color & 0x00FFFFFF) | 0xC0000000;
        ctx.submitNodeCollector().submitCustomGeometry(poses, RenderTypes.debugQuads(), (pose, out) -> faces(pose, out, 2 * r, 2 * r, 2 * r, fill));
        ctx.submitNodeCollector().submitCustomGeometry(poses, RenderTypes.linesTranslucent(), (pose, out) -> edges(pose, out, 2 * r, 2 * r, 2 * r, color));
        poses.popPose();
    }

    /** Коробка от min до max включительно, чуть шире блоков (pad), чтобы не сливалась с ними. */
    private static void box(LevelRenderContext ctx, Vec3 cam, Pos min, Pos max, int face, int line, float pad) {
        PoseStack poses = ctx.poseStack();
        poses.pushPose();
        poses.translate(min.x() - pad - cam.x, min.y() - pad - cam.y, min.z() - pad - cam.z);
        float w = max.x() - min.x() + 1 + 2 * pad;
        float h = max.y() - min.y() + 1 + 2 * pad;
        float l = max.z() - min.z() + 1 + 2 * pad;
        if ((face >>> 24) != 0) {
            ctx.submitNodeCollector().submitCustomGeometry(poses, RenderTypes.debugQuads(), (pose, out) -> faces(pose, out, w, h, l, face));
        }
        ctx.submitNodeCollector().submitCustomGeometry(poses, RenderTypes.linesTranslucent(), (pose, out) -> edges(pose, out, w, h, l, line));
        poses.popPose();
    }

    private static void faces(PoseStack.Pose pose, VertexConsumer out, float w, float h, float l, int c) {
        float[][] q = {
                {0, 0, 0, w, 0, 0, w, 0, l, 0, 0, l}, {0, h, 0, 0, h, l, w, h, l, w, h, 0},
                {0, 0, 0, 0, h, 0, w, h, 0, w, 0, 0}, {0, 0, l, w, 0, l, w, h, l, 0, h, l},
                {0, 0, 0, 0, 0, l, 0, h, l, 0, h, 0}, {w, 0, 0, w, h, 0, w, h, l, w, 0, l}};
        for (float[] f : q) {
            for (int i = 0; i < 12; i += 3) {
                out.addVertex(pose, f[i], f[i + 1], f[i + 2]).setColor(c);
            }
        }
    }

    private static void edges(PoseStack.Pose pose, VertexConsumer out, float w, float h, float l, int c) {
        float[][] e = {
                {0, 0, 0, w, 0, 0}, {0, 0, l, w, 0, l}, {0, h, 0, w, h, 0}, {0, h, l, w, h, l},
                {0, 0, 0, 0, h, 0}, {w, 0, 0, w, h, 0}, {0, 0, l, 0, h, l}, {w, 0, l, w, h, l},
                {0, 0, 0, 0, 0, l}, {w, 0, 0, w, 0, l}, {0, h, 0, 0, h, l}, {w, h, 0, w, h, l}};
        for (float[] s : e) {
            float nx = s[3] - s[0], ny = s[4] - s[1], nz = s[5] - s[2];
            out.addVertex(pose, s[0], s[1], s[2]).setColor(c).setNormal(pose, nx, ny, nz).setLineWidth(2f);
            out.addVertex(pose, s[3], s[4], s[5]).setColor(c).setNormal(pose, nx, ny, nz).setLineWidth(2f);
        }
    }

    /** Панель инструментов вверху экрана: активный — подсвечен; под ней — клавиши. */
    static void hud(GuiGraphicsExtractor ctx, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (!on || mc.player == null || mc.gui.screen() != null) {
            return;
        }
        var font = mc.font;
        int pad = 6, gap = 4;
        int total = -gap;
        for (Tool t : Tool.values()) {
            total += font.width(dev.anti.lang.Lang.tr(t.label)) + 2 * pad + gap;
        }
        String keys = "R — инструмент · V — машины на дороге · Delete — сброс · F8 — выход";
        int x = (ctx.guiWidth() - total) / 2;
        int y = 6;
        for (Tool t : Tool.values()) {
            int w = font.width(dev.anti.lang.Lang.tr(t.label)) + 2 * pad;
            boolean active = t == tool;
            ctx.fill(x, y, x + w, y + 16, active ? 0xE0C08020 : 0xA0202020);
            if (active) {
                ctx.fill(x, y + 15, x + w, y + 16, 0xFFFFE080);
            }
            ctx.text(font, dev.anti.lang.Lang.tr(t.label), x + pad, y + 4, active ? 0xFF000000 : 0xFFE0E0E0, false);
            x += w + gap;
        }
        ctx.text(font, dev.anti.lang.Lang.tr(keys), (ctx.guiWidth() - font.width(dev.anti.lang.Lang.tr(keys))) / 2, y + 20, 0xFFB0B0B0, true);
        crosshair(ctx, mc);
    }

    /**
     * Прицел редактора в духе чертежа: рамка из четырёх уголков (как контур участка на плане), засечки по осям и точка
     * в центре. В покое рамка неподвижна и светится сиреневым цветом мода; когда прицел на ручке или знаке, уголки
     * сжимаются и белеют, а при перетаскивании становятся золотыми.
     */
    private static void crosshair(GuiGraphicsExtractor ctx, Minecraft mc) {
        int cx = ctx.guiWidth() / 2;
        int cy = ctx.guiHeight() / 2;
        boolean grabbing = dragging != null;
        boolean aimed = hovered != null || hoveredSign != null;
        int color = grabbing ? 0xFFFFD060 : aimed ? 0xFFFFFFFF : Theme.ACCENT_LIGHT;
        int tick = grabbing ? 0xFFFFD060 : Theme.ACCENT;
        int r = grabbing ? 5 : aimed ? 6 : 9;
        int arm = 4;
        // [x0, y0, x1, y1, цвет]: сначала всё получает тёмную обводку, потом цвет — иначе обводка перекрывает соседние части
        int[][] parts = {
                {cx, cy, cx + 1, cy + 1, color},
                {cx - 2, cy, cx - 1, cy + 1, tick}, {cx + 2, cy, cx + 3, cy + 1, tick},
                {cx, cy - 2, cx + 1, cy - 1, tick}, {cx, cy + 2, cx + 1, cy + 3, tick},
                {cx - r - 3, cy, cx - r - 1, cy + 1, tick}, {cx + r + 2, cy, cx + r + 4, cy + 1, tick},
                {cx, cy - r - 3, cx + 1, cy - r - 1, tick}, {cx, cy + r + 2, cx + 1, cy + r + 4, tick},
                // уголки: верхний левый, верхний правый, нижний левый, нижний правый (каждый — две полоски)
                {cx - r, cy - r, cx - r + arm, cy - r + 1, color}, {cx - r, cy - r, cx - r + 1, cy - r + arm, color},
                {cx + r + 1 - arm, cy - r, cx + r + 1, cy - r + 1, color}, {cx + r, cy - r, cx + r + 1, cy - r + arm, color},
                {cx - r, cy + r, cx - r + arm, cy + r + 1, color}, {cx - r, cy + r + 1 - arm, cx - r + 1, cy + r + 1, color},
                {cx + r + 1 - arm, cy + r, cx + r + 1, cy + r + 1, color}, {cx + r, cy + r + 1 - arm, cx + r + 1, cy + r + 1, color},
        };
        for (int[] part : parts) {
            ctx.fill(part[0] - 1, part[1] - 1, part[2] + 1, part[3] + 1, 0xC0140A26);
        }
        for (int[] part : parts) {
            ctx.fill(part[0], part[1], part[2], part[3], part[4]);
        }
    }

    private static String describe(BuildRequest r) {
        return r.type() == BuildingType.INFRASTRUCTURE
                ? (r.hasOption("junction") ? "перекрёсток" : "дорога " + r.width() + "×" + r.depth()
                        + r.spec().map(s -> ", тротуары " + s.infra().walkLeft() + " и " + s.infra().walkRight()).orElse(""))
                : r.width() + "×" + r.depth() + ", этажей " + r.floors();
    }

    private static int[] coords(Pos p) {
        return new int[] {p.x(), p.y(), p.z()};
    }

    private static String size(Pos min, Pos max) {
        return (max.x() - min.x() + 1) + "×" + (max.z() - min.z() + 1) + "×" + (max.y() - min.y() + 1);
    }

    /** Мир сменился: выделение прежнего мира не переносится. */
    static void reset() {
        on = false;
        modeBefore = null;
        kind = Kind.NONE;
        dragging = null;
        hovered = null;
        hoveredSign = null;
        ghost = null;
        partA = partB = null;
        pendingSelect = awaitingRebuild = false;
    }
}
