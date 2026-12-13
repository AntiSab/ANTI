package dev.anti.registry;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.commands.arguments.StringArgument;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import dev.anti.AntiMod;
import dev.anti.architecture.BuildingStrategy;
import dev.anti.architecture.Strategies;
import dev.anti.build.BlockResolver;
import dev.anti.build.BuildGroup;
import dev.anti.build.BuildJob;
import dev.anti.build.BuildRequest;
import dev.anti.build.BuiltHouses;
import dev.anti.build.Chat;
import dev.anti.build.GroupClaims;
import dev.anti.build.HouseRemoval;
import dev.anti.net.HouseInfoPayload;
import dev.anti.build.LastBuild;
import dev.anti.build.PlayerPalettes;
import dev.anti.build.BuildManager;
import dev.anti.build.PaletteStore;
import dev.anti.build.Placement;
import dev.anti.build.PlacementCheck;
import dev.anti.build.PlacementEngine;
import dev.anti.build.PlacementEngines;
import dev.anti.build.SchematicExport;
import dev.anti.build.TerrainFit;
import dev.anti.config.BuildArgs;
import dev.anti.config.BuildingSpec;
import dev.anti.config.BuildingType;
import dev.anti.config.HouseStyle;
import dev.anti.config.Issue;
import dev.anti.config.OptionCompletion;
import dev.anti.config.SpecOptions;
import dev.anti.config.SpecValidator;
import dev.anti.config.Terrain;
import dev.anti.config.ValidationResult;
import dev.anti.core.BlockOp;
import dev.anti.core.BuildingPlan;
import dev.anti.core.Facing;
import dev.anti.core.Pos;
import dev.anti.core.Role;
import dev.anti.core.Rotation;
import dev.anti.core.SeedCode;
import dev.anti.materials.Palette;
import dev.anti.materials.SectionPalettes;
import dev.anti.materials.WoodenPalette;
import dev.anti.menu.MenuLabels;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.commands.suggestions.SuggestionProviders;
import net.minecraft.commands.Commands;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Команды мода (Фаза 3):
 *   /anti check <тип> <ширина> <глубина> <этажи> [seed]  — проверка параметров, мир не меняется
 *   /anti export <тип> <ширина> <глубина> <этажи> [ключ=значение ...]  — сохранить здание в файл схемы (папка schematics)
 *   /anti build <тип> <ширина> <глубина> <этажи> [seed] [ключ=значение ...]  — построить здание перед игроком
 *       например: /anti build house 16 14 3 palette=brick_classic balconies=checker seed=35AFCE (Tab подсказывает)
 *       типы: house, panel, tower, complex (подкатегория комплекса — complex=park, hospital, garages и т.д.), transport (машина:
 *       transport=wheeled|special|…, vehicle=w14, tone=dark|light, dye=red; размеры берутся у образца), infra (дорога:
 *       lanes, walkleft, walkright, paving, center, fence, lamps, lamp; длина — глубина, кратна трём)
 *   /anti palette [id]                                   — палитра по умолчанию для ваших построек
 *   /anti repaint [id]                                   — перекрасить последний построенный дом
 *   /anti cancel                                         — остановить текущую операцию с откатом частичной постройки
 *   /anti undo                                           — отменить текущую постройку или убрать последнюю завершённую (до 64 по очереди)
 *   /anti stretch x1 y1 z1 x2 y2 z2 <сторона> grow|shrink [конец]  — вытянуть или сжать готовый дом копированием (редактор F8)
 *   /anti house x y z                                    — дом из реестра в этой клетке (ответ клиенту редактора F8)
 *   /anti demolish x y z                                 — снести постройку из реестра в этой клетке (отмена — /anti undo)
 *   /anti build ... at=x,y,z,сторона replace=<id>        — перестроить дом из реестра с новыми параметрами
 *   /anti palettes [reload]                              — список палитр из config/anti/palettes (и перечитать файлы)
 * Вход здания обращён к игроку; точка у входа ставится в 2 блоках перед игроком, земля — под ногами.
 */
public final class AntiCommands {
    private static final Map<String, BuildingType> TYPES = BuildRequest.TYPES;

    private AntiCommands() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("anti")
                .requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                .then(Commands.literal("check").then(params(ctx -> run(ctx, Mode.CHECK))))
                .then(Commands.literal("build").then(params(ctx -> run(ctx, Mode.BUILD))))
                .then(Commands.literal("export").then(params(ctx -> run(ctx, Mode.EXPORT))))
                .then(Commands.literal("cancel").executes(AntiCommands::cancel))
                .then(Commands.literal("undo").executes(AntiCommands::undo))
                .then(Commands.literal("house").then(Commands.argument("x", IntegerArgument.integer())
                        .then(Commands.argument("y", IntegerArgument.integer()).then(Commands.argument("z", IntegerArgument.integer())
                                .executes(AntiCommands::house)))))
                .then(Commands.literal("demolish").then(Commands.argument("x", IntegerArgument.integer())
                        .then(Commands.argument("y", IntegerArgument.integer()).then(Commands.argument("z", IntegerArgument.integer())
                                .executes(AntiCommands::demolish)))))
                .then(Commands.literal("stretch").then(Commands.argument("args", StringArgument.greedyString())
                        .executes(ctx -> StretchCommand.run(ctx.getSource(), StringArgument.getString(ctx, "args")))))
                .then(Commands.literal("palettes")
                        .executes(ctx -> palettes(ctx, false))
                        .then(Commands.literal("reload").executes(ctx -> palettes(ctx, true))))
                .then(Commands.literal("palette")
                        .executes(ctx -> currentPalette(ctx))
                        .then(Commands.argument("id", StringArgument.word())
                                .suggests(SuggestionProviders.serverOnly((server, ctx, builder) -> SuggestionContext.suggest(paletteIds(), builder)))
                                .executes(ctx -> setPalette(ctx, StringArgument.getString(ctx, "id")))))
                .then(Commands.literal("engine")
                        .executes(ctx -> engine(ctx, null))
                        .then(Commands.argument("id", StringArgument.word())
                                .suggests(SuggestionProviders.serverOnly((server, ctx, builder) -> SuggestionContext.suggest(engineIds(), builder)))
                                .executes(ctx -> engine(ctx, StringArgument.getString(ctx, "id")))))
                .then(Commands.literal("repaint")
                        .executes(ctx -> repaint(ctx, null))
                        // greedyString: список палитр секций пишется через запятую («brick,sand,graphite»)
                        .then(Commands.argument("id", StringArgument.greedyString())
                                .suggests(SuggestionProviders.serverOnly((server, ctx, builder) -> SuggestionContext.suggest(paletteIds(), builder)))
                                .executes(ctx -> repaint(ctx, StringArgument.getString(ctx, "id"))))));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> params(Command<CommandSourceStack> run) {
        return Commands.argument("type", StringArgument.word())
                .suggests(SuggestionProviders.serverOnly((server, ctx, builder) -> SuggestionContext.suggest(TYPES.keySet(), builder)))
                .then(Commands.argument("width", IntegerArgument.integer(1, 512))
                        .then(Commands.argument("depth", IntegerArgument.integer(1, 512))
                                .then(Commands.argument("floors", IntegerArgument.integer(1, 200))
                                        .executes(run)
                                        .then(Commands.argument("args", StringArgument.greedyString())
                                                .suggests(SuggestionProviders.serverOnly((server, ctx, builder) -> {
                                                    OptionCompletion.Result r =
                                                            OptionCompletion.suggest(builder.getRemaining(), paletteIds());
                                                    SuggestionsBuilder shifted = builder.createOffset(builder.getStart() + r.replaceFrom());
                                                    for (String item : r.items()) {
                                                        shifted.suggest(item);
                                                    }
                                                    return shifted.buildFuture();
                                                }))
                                                .executes(run)))));
    }

    private static List<String> paletteIds() {
        return PaletteStore.all().stream().map(Palette::id).toList();
    }

    private static int cancel(CommandContext<CommandSourceStack> ctx) {
        ServerPlayer player = ctx.getSource().getPlayer();
        if (player == null) {
            ctx.getSource().sendFailure(Component.literal("Команда только для игрока."));
            return 0;
        }
        if (!BuildManager.cancel(player.getUUID())) {
            ctx.getSource().sendFailure(Component.literal("Активной постройки нет."));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Chat.mid("Отмена: стройка встанет в ближайший тик, очередь снята"), false);
        return 1;
    }

    private static int undo(CommandContext<CommandSourceStack> ctx) {
        ServerPlayer player = ctx.getSource().getPlayer();
        if (player == null) {
            ctx.getSource().sendFailure(Component.literal("Команда только для игрока."));
            return 0;
        }
        if (BuildManager.hasJob(player.getUUID())) {
            BuildManager.cancel(player.getUUID());
            ctx.getSource().sendSuccess(() -> Chat.mid("Отмена: уже поставленные блоки вернутся на место"), false);
            return 1;
        }
        int restored = BuildManager.undoLast(player.getUUID());
        if (restored < 0) {
            ctx.getSource().sendFailure(Component.literal("Отменять нечего: в этой сессии не строили."));
            return 0;
        }
        final int count = restored;
        final int left = BuildManager.undoable(player.getUUID());
        // большой дом катится по бюджету тика: команда не знает окончательного числа, его объявит откат
        final boolean later = count > BuildManager.UNDO_SYNC_OPS;
        ctx.getSource().sendSuccess(() -> (later
                        ? Chat.mid("Отмена: откат блоков пошёл, в работе ").append(Chat.num(count)).append(" блоков")
                        : Chat.done("Отменено: восстановлено ").append(Chat.num(count)).append(" блоков"))
                .append(Chat.hint(" (правки вручную не тронуты)"))
                .append(Chat.hint(" · можно отменить ещё ")).append(Chat.num(left))
                .append(Chat.hint(" из " + BuildManager.UNDO_DEPTH)), false);
        return 1;
    }

    private static int palettes(CommandContext<CommandSourceStack> ctx, boolean reload) {
        CommandSourceStack src = ctx.getSource();
        if (reload) {
            PaletteStore.reload();
        }
        MutableComponent list = Chat.hint("Палитры (" + PaletteStore.directory() + "):");
        for (Palette p : PaletteStore.all()) {
            list.append("\n  ").append(Chat.name(p.id())).append(Chat.hint(" — " + p.name()));
        }
        feedback(src, list);
        List<String> notes = PaletteStore.messages();
        for (int i = 0; i < Math.min(notes.size(), 10); i++) {
            feedback(src, Chat.warn(notes.get(i)));
        }
        if (notes.size() > 10) {
            feedback(src, Chat.warn("… и ещё " + (notes.size() - 10) + "; всё в логе игры"));
        }
        feedback(src, Chat.hint("Брать: ").append(Chat.type("/anti build house palette=<id>")));
        return 1;
    }

    private static String optionalArgs(CommandContext<CommandSourceStack> ctx) {
        try {
            return StringArgument.getString(ctx, "args");
        } catch (IllegalArgumentException e) {
            return null; // хвост команды не указан
        }
    }

    private static int currentPalette(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack src = ctx.getSource();
        ServerPlayer player = src.getPlayer();
        String current = player == null ? PlayerPalettes.FALLBACK : PlayerPalettes.get(player.getUUID());
        feedback(src, Chat.hint("Палитра по умолчанию: ").append(Chat.name(current))
                .append(Chat.hint(" · сменить: ")).append(Chat.type("/anti palette <id>")));
        return 1;
    }

    private static int setPalette(CommandContext<CommandSourceStack> ctx, String id) {
        CommandSourceStack src = ctx.getSource();
        ServerPlayer player = src.getPlayer();
        if (player == null) {
            src.sendFailure(Component.literal("Команда только для игрока."));
            return 0;
        }
        Optional<Palette> palette = PaletteStore.get(id);
        if (palette.isEmpty()) {
            src.sendFailure(Component.literal("Палитра «" + id + "» не найдена")
                    .append(Chat.hint(" · доступно: " + String.join(", ", paletteIds()))));
            return 0;
        }
        PlayerPalettes.set(player.getUUID(), id);
        feedback(src, Chat.done("Палитра по умолчанию: ").append(Chat.name(id))
                .append(Chat.hint(" (" + palette.get().name() + ") — для следующих построек"))
                .append(Chat.hint(" · перекрасить дом: ")).append(Chat.type("/anti repaint <id>")));
        return 1;
    }

    /** Перекраска последней постройки игрока другой палитрой; геометрия не меняется. */
    private static int repaint(CommandContext<CommandSourceStack> ctx, String idArg) {
        CommandSourceStack src = ctx.getSource();
        ServerPlayer player = src.getPlayer();
        if (player == null) {
            src.sendFailure(Component.literal("Команда только для игрока."));
            return 0;
        }
        LastBuild last = BuildManager.lastBuild(player.getUUID());
        if (last == null) {
            src.sendFailure(Component.literal("В этой сессии не строили — перекрасить нечего")
                    .append(Chat.hint(" · сначала ")).append(Chat.type("/anti build house ")));
            return 0;
        }
        if (last.edit()) {
            src.sendFailure(Component.literal("Последней была правка редактора — её не перекрасить."));
            return 0;
        }
        if (BuildManager.hasJob(player.getUUID())) {
            src.sendFailure(Component.literal("Предыдущая операция ещё идёт")
                    .append(Chat.hint(" · отменить: ")).append(Chat.cmd("/anti cancel")));
            return 0;
        }
        String id = idArg != null ? idArg : PlayerPalettes.get(player.getUUID());
        List<Palette> palettes = new ArrayList<>();
        for (String one : SectionPalettes.parse(id)) {
            Optional<Palette> found = PaletteStore.get(one);
            if (found.isEmpty()) {
                src.sendFailure(Component.literal("Палитра «" + one + "» не найдена")
                        .append(Chat.hint(" · доступно: " + String.join(", ", paletteIds()))));
                return 0;
            }
            palettes.add(found.get());
        }
        if (palettes.isEmpty()) {
            src.sendFailure(dev.anti.lang.Lang.lit("Не указана палитра."));
            return 0;
        }
        int yMin = 0;
        int yMax = 0;
        boolean firstOp = true;
        for (BlockOp op : last.ops()) {
            int y = op.pos().y();
            if (firstOp) {
                yMin = y;
                yMax = y;
                firstOp = false;
            } else if (y < yMin) {
                yMin = y;
            } else if (y > yMax) {
                yMax = y;
            }
        }
        BlockResolver resolver = new BlockResolver(palettes, last.seed()).withYRange(yMin, yMax);
        for (String warning : resolver.warnings()) {
            feedback(src, Chat.warn(warning));
        }
        PlacementEngine engine = pickEngine(src, player);
        if (engine == null) {
            return 0;
        }
        BuildManager.start(BuildJob.repaint(player.getUUID(), last, resolver, id, engine));
        feedback(src, Chat.done("Перекраска палитрой ").append(Chat.name(id))
                .append(Chat.hint(" · движок " + engine.id() + " · блоки, поставленные вручную, не тронем"))
                .append(Chat.hint(" · ")).append(Chat.cmd("/anti cancel", "остановить")));
        return 1;
    }

    /** Движок постановки игрока; null — назначенный вручную движок недоступен, причина уже в чате. */
    private static PlacementEngine pickEngine(CommandSourceStack src, ServerPlayer player) {
        try {
            return PlacementEngines.pick(src.getLevel(), player.getUUID());
        } catch (PlacementEngines.EngineUnavailable e) {
            src.sendFailure(dev.anti.lang.Lang.lit(e.getMessage()));
            return null;
        }
    }

    private static List<String> engineIds() {
        List<String> ids = new ArrayList<>();
        ids.add("auto");
        for (PlacementEngine engine : PlacementEngines.all()) {
            ids.add(engine.id());
        }
        return ids;
    }

    /** Какие движки постановки блоков есть сейчас и какой выбран; `/anti engine <id>` назначает вручную. */
    private static int engine(CommandContext<CommandSourceStack> ctx, String id) {
        CommandSourceStack src = ctx.getSource();
        ServerPlayer player = src.getPlayer();
        if (player == null) {
            src.sendFailure(Component.literal("Команда только для игрока."));
            return 0;
        }
        if (id != null) {
            PlacementEngines.override(player.getUUID(), id);
        }
        MutableComponent head = Chat.hint("Движок: ");
        try {
            head.append(Chat.name(PlacementEngines.pick(src.getLevel(), player.getUUID()).id()));
        } catch (PlacementEngines.EngineUnavailable e) {
            head.append(Chat.warn("не выбран — " + e.getMessage()));
        }
        head.append(Chat.hint(" · назначено вручную: " + PlacementEngines.override(player.getUUID())));
        MutableComponent list = Chat.hint("Движки:");
        for (PlacementEngine engine : PlacementEngines.all()) {
            String why = engine.unavailable(src.getLevel(), player.getUUID());
            list.append("\n  ").append(Chat.name(engine.id())).append(Chat.hint(why == null ? " — готов" : " — " + why));
        }
        feedback(src, head);
        feedback(src, list);
        feedback(src, Chat.hint("Выбрать: ").append(Chat.type("/anti engine <id>"))
                .append(Chat.hint(" · автомат: ")).append(Chat.cmd("/anti engine auto", "auto")));
        return 1;
    }

    /**
     * Сохраняет здание с теми же параметрами, палитрой и seed в файл схемы (.schem) в папку schematics игры — её
     * открывает Litematica; файл можно переслать. Мир не меняется.
     */
    private static int export(CommandSourceStack src, BuildingType type, BuildingSpec spec, List<Palette> palettes, String command) {
        Optional<BuildingStrategy> strategy = Strategies.forType(type);
        if (strategy.isEmpty()) {
            src.sendFailure(Component.literal("Генератор для этого типа ещё не готов."));
            return 0;
        }
        BuildingPlan plan = strategy.get().plan(spec);
        boolean siding = spec.type() == BuildingType.PRIVATE_HOUSE && spec.houseStyle() == HouseStyle.SIDING;
        List<BlockOp> ops = plan.placed(Pos.ORIGIN, Rotation.R0);
        int yMin = 0;
        int yMax = 0;
        if (!siding) {
            // min и max за один проход: операций десятки тысяч, гонять по ним стрим дважды дорого
            boolean firstOp = true;
            for (BlockOp op : ops) {
                int y = op.pos().y();
                if (firstOp) {
                    yMin = y;
                    yMax = y;
                    firstOp = false;
                } else if (y < yMin) {
                    yMin = y;
                } else if (y > yMax) {
                    yMax = y;
                }
            }
        }
        BlockResolver resolver = new BlockResolver(palettes, spec.seed()).withYRange(yMin, yMax);
        String name = String.format("anti_%s_%dx%dx%d_%s", type.name().toLowerCase(), spec.width(), spec.depth(), spec.floors(),
                spec.seedCode());
        Map<String, String> meta = new LinkedHashMap<>();
        meta.put("Name", name);
        meta.put("Author", "ANTI");
        meta.put("AntiCommand", "/" + command.replaceFirst("^anti export", "anti build"));
        meta.put("AntiSpec", String.format("%s %dx%d, этажей %d, высота этажа %d, seed %s, палитра %s", spec.type(), spec.width(),
                spec.depth(), spec.floors(), spec.floorHeight(), spec.seedCode(), spec.paletteId()));
        try {
            java.nio.file.Path file = SchematicExport.write(plan, resolver,
                    net.fabricmc.loader.api.FabricLoader.getInstance().getGameDir().resolve("schematics"), name, meta);
            feedback(src, Chat.done("Файл .schem сохранён: ").append(Chat.hint(file.toAbsolutePath().toString()))
                    .append(Chat.hint(" · " + plan.sizeX() + "×" + plan.sizeZ() + "×" + plan.sizeY()
                            + " · открывают Litematica и WorldEdit, файл можно переслать")));
            return 1;
        } catch (java.io.IOException | RuntimeException e) {
            src.sendFailure(Component.literal("Файл .schem не сохранён: " + e.getMessage()));
            return 0;
        }
    }

    private static void feedback(CommandSourceStack src, String message) {
        src.sendSuccess(() -> dev.anti.lang.Lang.lit(message), false);
    }

    private static void feedback(CommandSourceStack src, Component message) {
        src.sendSuccess(() -> message, false);
    }

    /** Операции без клеток, лежащих на чужих постройках реестра (см. BuiltHouses#foreign). */
    private static List<BlockOp> withoutForeign(String dimension, int selfId, List<BlockOp> ops) {
        Pos[] b = bounds(ops);
        List<BlockOp> out = new ArrayList<>(ops.size());
        for (BlockOp op : ops) {
            if (!BuiltHouses.foreign(dimension, selfId, b[0], b[1], op.pos())) {
                out.add(op);
            }
        }
        return out;
    }

    /** Рамка всех блоков, кроме воздуха. */
    private static Pos[] bounds(List<BlockOp> ops) {
        int x0 = Integer.MAX_VALUE, y0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE;
        int x1 = Integer.MIN_VALUE, y1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
        for (BlockOp op : ops) {
            if (op.role() != Role.AIR) {
                x0 = Math.min(x0, op.pos().x());
                y0 = Math.min(y0, op.pos().y());
                z0 = Math.min(z0, op.pos().z());
                x1 = Math.max(x1, op.pos().x());
                y1 = Math.max(y1, op.pos().y());
                z1 = Math.max(z1, op.pos().z());
            }
        }
        return new Pos[] {new Pos(x0, y0, z0), new Pos(x1, y1, z1)};
    }

    /**
     * Запись реестра для постройки: команда с заданными размерами, seed и палитрой (чтобы перестройка дала тот же дом),
     * место и рамка всех блоков.
     */
    private static BuiltHouses.Entry houseEntry(ServerLevel level, String typeName, BuildingType type,
                                                CommandContext<CommandSourceStack> ctx, BuildArgs args, BuildingSpec spec,
                                                String paletteIds, Placement placement, List<BlockOp> ops) {
        BuildRequest request = new BuildRequest(typeName, type, IntegerArgument.getInteger(ctx, "width"),
                IntegerArgument.getInteger(ctx, "depth"), IntegerArgument.getInteger(ctx, "floors"), args.options())
                .withOption("seed", spec.seedCode());
        if (!request.hasOption("palette")) {
            request = request.withOption("palette", paletteIds);
        }
        int x0 = Integer.MAX_VALUE, y0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE;
        int x1 = Integer.MIN_VALUE, y1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
        for (BlockOp op : ops) {
            if (op.role() == Role.AIR) {
                continue;
            }
            x0 = Math.min(x0, op.pos().x());
            y0 = Math.min(y0, op.pos().y());
            z0 = Math.min(z0, op.pos().z());
            x1 = Math.max(x1, op.pos().x());
            y1 = Math.max(y1, op.pos().y());
            z1 = Math.max(z1, op.pos().z());
        }
        return new BuiltHouses.Entry(0, level.dimension().identifier().toString(), request.text(), placement.text(),
                new Pos(x0, y0, z0), new Pos(x1, y1, z1));
    }

    /** /anti demolish x y z — снос постройки из реестра (например, дороги у перекрёстка по «−» в редакторе F8). */
    private static int demolish(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack src = ctx.getSource();
        ServerPlayer player = src.getPlayer();
        if (player == null) {
            return 0;
        }
        Pos p = new Pos(IntegerArgument.getInteger(ctx, "x"), IntegerArgument.getInteger(ctx, "y"), IntegerArgument.getInteger(ctx, "z"));
        Optional<BuiltHouses.Entry> found = BuiltHouses.at(src.getLevel().dimension().identifier().toString(), p);
        if (found.isEmpty()) {
            src.sendFailure(Component.literal("Здесь нет постройки из реестра")
                    .append(Chat.hint(" · клетка должна быть внутри дома")));
            return 0;
        }
        Optional<LastBuild> removal = HouseRemoval.remove(src.getLevel(), found.get());
        if (removal.isEmpty()) {
            src.sendFailure(Component.literal("План постройки " + found.get().id() + " не восстановился из реестра"));
            return 0;
        }
        BuildManager.remember(player.getUUID(), removal.get());
        feedback(src, Chat.done("Снесено: ").append(Chat.num(removal.get().ops().size())).append(" блоков")
                .append(Chat.hint(" · ")).append(Chat.cmd("/anti undo", "вернуть")));
        return 1;
    }

    /** /anti house x y z — клиенту редактора уходит дом из реестра в этой клетке (или «нет дома»). */
    private static int house(CommandContext<CommandSourceStack> ctx) {
        ServerPlayer player = ctx.getSource().getPlayer();
        if (player == null) {
            return 0;
        }
        Pos p = new Pos(IntegerArgument.getInteger(ctx, "x"), IntegerArgument.getInteger(ctx, "y"), IntegerArgument.getInteger(ctx, "z"));
        Optional<BuiltHouses.Entry> found = BuiltHouses.at(ctx.getSource().getLevel().dimension().identifier().toString(), p);
        HouseInfoPayload.send(player, found.map(HouseInfoPayload::of).orElse(HouseInfoPayload.none(p)));
        return 1;
    }

    /** Что сделать с параметрами: только проверить, построить перед игроком или сохранить в файл схемы. */
    private enum Mode { CHECK, BUILD, EXPORT }

    private static int run(CommandContext<CommandSourceStack> ctx, Mode mode) {
        CommandSourceStack src = ctx.getSource();
        String typeName = StringArgument.getString(ctx, "type").toLowerCase();
        BuildingType type = TYPES.get(typeName);
        if (type == null) {
            src.sendFailure(Component.literal("Неизвестный тип «" + typeName + "»")
                    .append(Chat.hint(" · доступно: " + String.join(", ", TYPES.keySet()))));
            return 0;
        }

        BuildArgs args = BuildArgs.parse(optionalArgs(ctx));
        // часть квартала (group=<номер>/<частей>): отчёт по группе, а не сообщение на каждую постройку
        BuildGroup group = BuildGroup.parse(args.group()).orElse(null);
        if (group != null && mode == Mode.BUILD && src.getPlayer() != null) {
            GroupClaims.received(src.getPlayer().getUUID(), group); // до проверок: по счёту видно, что квартал пришёл целиком
        }
        if (!args.errors().isEmpty()) {
            for (String error : args.errors()) {
                src.sendFailure(dev.anti.lang.Lang.lit(error));
            }
            return 0;
        }
        Placement at = null;
        if (args.at() != null) {
            Optional<Placement> parsedAt = Placement.parse(args.at());
            if (parsedAt.isEmpty()) {
                src.sendFailure(Component.literal("Место: at=x,y,z,сторона, сторона — n/e/s/w; получено: " + args.at()));
                return 0;
            }
            at = parsedAt.get();
        }
        BuiltHouses.Entry replaced = null;
        if (args.replace() != null) {
            try {
                replaced = BuiltHouses.get(Integer.parseInt(args.replace())).orElse(null);
            } catch (NumberFormatException e) {
                replaced = null;
            }
            if (replaced == null) {
                src.sendFailure(Component.literal("Дом «" + args.replace() + "» не в реестре — выделите его заново."));
                return 0;
            }
        }
        int seed;
        if (args.randomSeed()) {
            seed = SeedCode.random(ThreadLocalRandom.current());
        } else {
            Optional<Integer> parsed = SeedCode.parse(args.seedText());
            if (parsed.isEmpty()) {
                src.sendFailure(Component.literal("Seed — 1–6 hex-цифр (0–9, A–F); получено: " + args.seedText()));
                return 0;
            }
            seed = parsed.get();
        }
        ServerPlayer owner = src.getPlayer();
        String defaultPalette = owner == null ? PlayerPalettes.FALLBACK : PlayerPalettes.get(owner.getUUID());

        BuildingSpec withSize = BuildingSpec.defaultsFor(type).toBuilder()
                .width(IntegerArgument.getInteger(ctx, "width"))
                .depth(IntegerArgument.getInteger(ctx, "depth"))
                .floors(IntegerArgument.getInteger(ctx, "floors"))
                .seed(seed)
                .paletteId(defaultPalette)
                .build();
        SpecOptions.Result parsedOptions = SpecOptions.apply(withSize, args.options());
        if (!parsedOptions.ok()) {
            for (String error : parsedOptions.errors()) {
                src.sendFailure(dev.anti.lang.Lang.lit(error));
            }
            return 0;
        }
        BuildingSpec requested = parsedOptions.spec();

        // Земля: пол первого этажа заменяет верхний блок земли под ногами игрока (или под точкой голограммы).
        int feetY = at != null ? at.target().y() : BlockPos.containing(src.getPosition()).getY();
        int originY = feetY - 1 - requested.foundationDepth();
        int availableHeight = (src.getLevel().getMaxY() + 1) - originY;
        ValidationResult result = SpecValidator.validate(requested, availableHeight);
        for (Issue issue : result.issues()) {
            MutableComponent note = switch (issue.severity()) {
                case ADJUSTED -> Chat.adjusted(issue.message());
                case WARNING -> Chat.warn(issue.message());
                case ERROR -> Chat.error(issue.message());
            };
            if (group != null && issue.severity() != Issue.Severity.ERROR) {
                // у квартала правки и предупреждения каждой части в чат не идут: их видно в логе сервера
                AntiMod.LOGGER.info("Квартал {}: {}", group.text(), note.getString());
            } else {
                feedback(src, note);
            }
        }
        BuildingSpec spec = result.spec();
        List<Palette> palettes = new ArrayList<>();
        for (String id : SectionPalettes.parse(spec.paletteId())) {
            Optional<Palette> found = PaletteStore.get(id);
            if (found.isEmpty()) {
                List<String> ids = PaletteStore.all().stream().map(Palette::id).toList();
                src.sendFailure(Component.literal("Палитра «" + id + "» не найдена")
                        .append(Chat.hint(" · доступно: " + String.join(", ", ids) + " · "))
                        .append(Chat.cmd("/anti palettes", "список")));
                return 0;
            }
            palettes.add(spec.type() == dev.anti.config.BuildingType.PRIVATE_HOUSE && spec.houseStyle() == HouseStyle.IZBA
                    ? WoodenPalette.of(found.get()) : found.get());
        }
        MutableComponent summary = Chat.name(MenuLabels.of(spec.type()))
                .append(Chat.hint(": " + spec.width() + "×" + spec.depth() + ", этажей " + spec.floors()
                        + ", высота корпуса " + spec.bodyHeight() + ", seed " + spec.seedCode()));
        if (result.hasErrors()) {
            src.sendFailure(summary.copy().append(Component.literal(" — строить нельзя")));
            return 0;
        }
        if (mode == Mode.CHECK) {
            feedback(src, summary);
            return 1;
        }
        if (mode == Mode.EXPORT) {
            return export(src, type, spec, palettes, ctx.getInput());
        }

        ServerPlayer player = src.getPlayer();
        if (player == null) {
            src.sendFailure(Component.literal("Строить может только игрок — здание ставится перед ним."));
            return 0;
        }
        PlacementEngine engine = pickEngine(src, player);
        if (engine == null) {
            return 0;
        }
        Optional<BuildingStrategy> strategy = Strategies.forType(type);
        if (strategy.isEmpty()) {
            src.sendFailure(Component.literal("Генератор для типа «" + typeName + "» ещё не готов")
                    .append(Chat.hint(" · доступен: house")));
            return 0;
        }

        BuildingPlan plan = strategy.get().plan(spec);
        if (spec.lighting() && type != BuildingType.INFRASTRUCTURE) {
            plan = dev.anti.architecture.Lighting.apply(plan); // свет только в мире: предпросмотр и голограммы без него
        }

        // Вход обращён к игроку: игрок смотрит в сторону Facing, значит поворот = номер стороны (N=0, E=1, S=2, W=3).
        // С at= место и поворот берутся из голограммы, расчёт тот же.
        BlockPos feet = BlockPos.containing(src.getPosition());
        Placement placement = at != null ? at
                : Placement.inFront(new Pos(feet.getX(), feet.getY(), feet.getZ()), Facing.valueOf(player.getDirection().name()));
        if (at == null && spec.terrain() == Terrain.FIT) {
            placement = placement.settled(plan, TerrainFit.of(src.getLevel())); // без голограммы дом садится по склону, а не по ногам
        }
        Pos origin = placement.origin(plan);

        if (origin.y() + plan.sizeY() > src.getLevel().getMaxY() + 1) {
            src.sendFailure(Component.literal("Здание с крышей (" + plan.sizeY() + " блоков) не влезает по высоте мира")
                    .append(Chat.hint(" · меньше этажей или ниже стройка")));
            return 0;
        }

        // перестройка: старый дом сносится до посадки и проверки места, иначе он сам себе мешает
        LastBuild removal = null;
        if (replaced != null) {
            removal = HouseRemoval.remove(src.getLevel(), replaced).orElse(null);
            if (removal == null) {
                src.sendFailure(Component.literal("План дома " + replaced.id() + " не восстановился из реестра — дом не тронут"));
                return 0;
            }
        }
        // посадка на рельеф: земля постройки — блок под ногами игрока (под точкой голограммы)
        TerrainFit.Fitted fitted = placement.fitted(plan, spec.terrain().fits() ? TerrainFit.of(src.getLevel()) : null,
                spec.terrain() == Terrain.JOIN, spec.terrain() == Terrain.LEVEL ? spec.ramp() : null);
        List<BlockOp> worldOps = fitted.ops();
        if (replaced != null) {
            // перестройка не залезает на соседние постройки реестра (углы участков у перекрёстка), если они не охватывают её
            worldOps = withoutForeign(src.getLevel().dimension().identifier().toString(), replaced.id(), worldOps);
        }
        PlacementCheck.Result check;
        if (replaced != null) {
            // при перестройке плитка своего благоустройства — не препятствие
            String dim = src.getLevel().dimension().identifier().toString();
            Pos[] own = bounds(worldOps);
            int self = replaced.id();
            check = PlacementCheck.run(src.getLevel(), worldOps, p -> BuiltHouses.hosting(dim, self, own[0], own[1], p));
        } else {
            check = PlacementCheck.run(src.getLevel(), worldOps);
        }
        if (!check.ok() && removal != null) {
            HouseRemoval.revert(removal);
        }
        if (!check.ok()) {
            MutableComponent why = Component.literal("Мир не изменён — строить нельзя");
            if (check.unloaded() > 0) {
                why = why.append(Chat.hint(" · часть области в незагруженных чанках (")).append(Chat.num(check.unloaded()))
                        .append(Chat.hint(" блоков) — подойдите ближе"));
            }
            if (check.outOfWorld() > 0) {
                why = why.append(Chat.hint(" · часть здания вне высоты мира (")).append(Chat.num(check.outOfWorld()))
                        .append(Chat.hint(" блоков)"));
            }
            src.sendFailure(why);
            return 0;
        }
        if (check.collisions() > 0) {
            // запрета на застройку нет: дом сносит, что мешает (кроме соседних домов реестра), undo всё вернёт
            String knocked = "Постройка снесёт " + check.collisions() + " блоков на своём месте (например "
                    + String.join("; ", check.samples()) + ")";
            if (group == null) {
                feedback(src, Chat.warn(knocked).append(Chat.hint(" · ")).append(Chat.cmd("/anti undo", "вернуть")));
            } else {
                AntiMod.LOGGER.info("Квартал {}: [внимание] {}", group.text(), knocked);
            }
        }

        boolean siding = spec.type() == BuildingType.PRIVATE_HOUSE && spec.houseStyle() == HouseStyle.SIDING;
        int yMin = 0;
        int yMax = 0;
        if (!siding) {
            // min и max за один проход: worldOps — десятки тысяч операций, гонять по ним стрим дважды дорого
            boolean firstOp = true;
            for (BlockOp op : worldOps) {
                int y = op.pos().y();
                if (firstOp) {
                    yMin = y;
                    yMax = y;
                    firstOp = false;
                } else if (y < yMin) {
                    yMin = y;
                } else if (y > yMax) {
                    yMax = y;
                }
            }
        }
        BlockResolver resolver = new BlockResolver(palettes, spec.seed()).withYRange(yMin, yMax);
        for (String warning : resolver.warnings()) {
            if (group == null) {
                feedback(src, Chat.warn(warning));
            } else {
                AntiMod.LOGGER.info("Квартал {}: [внимание] {}", group.text(), warning);
            }
        }
        String paletteIds = SectionPalettes.join(palettes.stream().map(Palette::id).toList());
        if (removal != null) {
            BuildManager.remember(player.getUUID(), removal); // undo: сначала новый дом, потом вернётся старый
        }
        // часть квартала отмечает столбцы своих блоков: земляные работы соседей туда не лягут (и её — к соседям)
        int part = group == null ? 0 : GroupClaims.claim(player.getUUID(), group, worldOps, fitted.works());
        // место проверено сейчас, а блоки встанут, когда закончатся постройки перед этой (голограммы квартала)
        int ahead = BuildManager.enqueue(BuildJob.build(player.getUUID(), src.getLevel(), worldOps, fitted.entities(), resolver, spec.seed(), paletteIds, engine)
                .withHouse(houseEntry(src.getLevel(), typeName, type, ctx, args, spec, paletteIds, placement, worldOps))
                .withGroup(group).withWorks(fitted.works(), part));
        if (group != null) {
            // один раз на квартал, остальное — общий прогресс в строке над хотбаром
            if (BuildManager.group(player.getUUID(), group).opened()) {
                feedback(src, Chat.done("Квартал: построек ").append(Chat.num(group.parts()))
                        .append(Chat.hint(" · движок " + engine.id() + " · ")).append(Chat.cmd("/anti cancel", "остановить")));
            }
            return 1;
        }
        if (ahead > 0) {
            feedback(src, Chat.hint("В очереди: перед этой постройкой ещё ").append(Chat.num(ahead)));
        }
        feedback(src, summary
                .append(Chat.hint(", палитр" + (palettes.size() > 1 ? "ы " : "а ") + paletteIds
                        + " · с крышей " + plan.sizeX() + "×" + plan.sizeZ() + "×" + plan.sizeY()))
                .append(Chat.hint(" · операций ")).append(Chat.num(worldOps.size()))
                .append(Chat.hint(" (блоков ")).append(Chat.num(plan.solidCount())).append(Chat.hint(")"))
                .append(Chat.hint(" · движок " + engine.id() + " · ")).append(Chat.cmd("/anti cancel", "остановить")));
        return 1;
    }
}
