package dev.anti.build;

import dev.anti.net.HouseInfoPayload;
import dev.anti.AntiMod;
import dev.anti.core.BlockOp;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Активные операции (по одной на игрока), очередь следующих построек (голограммы квартала строятся по одной)
 * и последние постройки каждого игрока.
 */
public final class BuildManager {
    private static final Map<UUID, BuildJob> JOBS = new LinkedHashMap<>();
    /** Постройки, ждущие окончания текущей: место проверено при команде, блоки ставятся по очереди. */
    private static final Map<UUID, ArrayDeque<BuildJob>> QUEUE = new HashMap<>();
    /** Сколько построек каждого игрока можно отменить по очереди. */
    public static final int UNDO_DEPTH = 64; // квартал — это десятки построек, отменять их надо по одной
    private static final Map<UUID, ArrayDeque<LastBuild>> LAST = new HashMap<>();

    /** Откаты (undo, отмена постройки): тот же бюджет тика, что у постановки; ключ — чей откат идёт сейчас. */
    private static final Map<UUID, RevertJob> REVERTS = new LinkedHashMap<>();
    /** Откаты, ждущие своей очереди: постройки игрока надо откатывать строго в порядке, обратном постройке. */
    private static final Map<UUID, ArrayDeque<RevertJob>> REVERT_QUEUE = new HashMap<>();
    /**
     * Откат не больше этого числа операций идёт одним тиком: асинхронный нужен только против просадки на больших
     * домах. Команда по этому числу знает, назвала ли она окончательное число блоков (меньше — назвала, больше —
     * итог объявит откат, когда дойдёт).
     */
    public static final int UNDO_SYNC_OPS = 4096;

    /** Живые группы построек (кварталы): ключ — игрок и номер группы; по ним печатается один отчёт на квартал. */
    private static final Map<String, BuildGroup.Progress> GROUPS = new LinkedHashMap<>();
    /** Больше этого числа групп не держим: брошенный квартал не должен вечно занимать счётчик. */
    private static final int GROUP_CAP = 32;

    private BuildManager() {}

    /** Счётчик группы построек; создаётся при первом обращении — по нему команда печатает начало квартала. */
    public static BuildGroup.Progress group(UUID player, BuildGroup group) {
        String key = key(player, group);
        BuildGroup.Progress progress = GROUPS.get(key);
        if (progress == null) {
            while (GROUPS.size() >= GROUP_CAP) {
                GROUPS.remove(GROUPS.keySet().iterator().next());
            }
            progress = new BuildGroup.Progress(group);
            GROUPS.put(key, progress);
        }
        return progress;
    }

    /** Живой счётчик группы или null, если группа уже закрыта. */
    private static BuildGroup.Progress openGroup(UUID player, BuildGroup group) {
        return GROUPS.get(key(player, group));
    }

    private static void closeGroup(UUID player, BuildGroup group) {
        GROUPS.remove(key(player, group));
        GroupClaims.release(player, group);
    }

    /** Все группы игрока долой: ошибка остановки снимает и очередь, и отчёт по кварталу. */
    private static void closeGroups(UUID player) {
        String prefix = player + ":";
        GROUPS.keySet().removeIf(k -> k.startsWith(prefix));
        GroupClaims.releaseAll(player);
    }

    private static String key(UUID player, BuildGroup group) {
        return player + ":" + group.id();
    }

    /** Итог квартала: одна строка на все части. */
    private static MutableComponent quarterLine(BuildGroup.Progress progress) {
        MutableComponent line = Chat.done("Квартал построен: построек ").append(Chat.num(progress.built()))
                .append(Chat.hint(", блоков ")).append(Chat.num(progress.blocks()));
        if (progress.spoiled() > 0) {
            line.append(Chat.warn(" · не построено " + progress.spoiled()));
        }
        return line.append(Chat.hint(" · ")).append(Chat.cmd("/anti undo", "вернуть"))
                .append(Chat.hint(" · ")).append(Chat.type("/anti repaint <палитра>", "сменить палитру"));
    }

    public static boolean hasJob(UUID player) {
        return JOBS.containsKey(player);
    }

    public static void start(BuildJob job) {
        if (hasRevert(job.owner())) {
            // мир после отката ещё дописывается: постройка встанет, когда откат закончится
            QUEUE.computeIfAbsent(job.owner(), k -> new ArrayDeque<>()).addFirst(job);
            return;
        }
        JOBS.put(job.owner(), job);
    }

    /** Постройка сразу или в очередь за текущей; возвращает, сколько построек перед ней (0 — началась сейчас). */
    public static int enqueue(BuildJob job) {
        if (!JOBS.containsKey(job.owner()) && !hasRevert(job.owner())) {
            start(job);
            return 0;
        }
        ArrayDeque<BuildJob> queue = QUEUE.computeIfAbsent(job.owner(), k -> new ArrayDeque<>());
        queue.addLast(job);
        return queue.size();
    }

    public static int queued(UUID player) {
        ArrayDeque<BuildJob> queue = QUEUE.get(player);
        return queue == null ? 0 : queue.size();
    }

    public static LastBuild lastBuild(UUID player) {
        ArrayDeque<LastBuild> stack = LAST.get(player);
        return stack == null ? null : stack.peekLast();
    }

    /**
     * Отменяет последнюю из сохранённых построек (до UNDO_DEPTH по очереди), не перезаписывая блоки, изменённые
     * игроком после неё. Запись сразу уходит из стека и из реестра: иначе повторная команда откатит постройку
     * дважды, а `/anti build replace=<id>` увидит дом, который уже отменён. Блоки возвращает откат (см. RevertJob).
     */
    public static int undoLast(UUID player) {
        ArrayDeque<LastBuild> stack = LAST.get(player);
        LastBuild last = stack == null ? null : stack.pollLast();
        if (last == null) return -1;
        if (last.added() != null) {
            BuiltHouses.remove(last.added().id());
        }
        if (last.removed() != null) {
            BuiltHouses.add(last.removed());
        }
        if (stack.isEmpty()) {
            LAST.remove(player);
        }
        // подушки по области убираются только у постройки: в области правки они остались от самого дома
        RevertJob revert = new RevertJob(player, last.world(), last.ops(), last.placed(), last.original(),
                last.edit() ? null : last.entities(), last.edit() ? null : last.ops(), true, true);
        if (last.ops().size() <= UNDO_SYNC_OPS) {
            // маленький дом — как раньше, целиком в этом тике: команда сразу печатает точное число блоков
            while (!revert.done()) {
                revert.tick();
            }
            return revert.restored();
        }
        // большой — по бюджету тика. Точного числа восстановленных блоков здесь не взять: чтобы его назвать,
        // надо обойти весь дом, то есть сделать ровно ту работу, которую мы и убираем из тика команды.
        // Поэтому команда получает объём работы, а итог игрок читает, когда откат кончится.
        startRevert(revert);
        return last.ops().size();
    }

    /** Последняя запись сессии (любого игрока), которая внесла дом houseId в реестр; null — дом не из этой сессии. */
    public static LastBuild sessionBuild(int houseId) {
        LastBuild found = null;
        for (ArrayDeque<LastBuild> stack : LAST.values()) {
            for (LastBuild b : stack) {
                if (b.added() != null && b.added().id() == houseId) {
                    found = b;
                }
            }
        }
        return found;
    }

    /** Сколько построек игрока ещё можно отменить. */
    public static int undoable(UUID player) {
        ArrayDeque<LastBuild> stack = LAST.get(player);
        return stack == null ? 0 : stack.size();
    }

    /**
     * Запоминает завершённую операцию для undo: постройка ложится наверх стека (самая старая сверх UNDO_DEPTH
     * забывается), перекраска заменяет верхнюю постройку — она та же, только в новых блоках.
     */
    private static void remember(BuildJob job) {
        ArrayDeque<LastBuild> stack = LAST.computeIfAbsent(job.owner(), k -> new ArrayDeque<>());
        if (job.isRepaint() && !stack.isEmpty()) {
            stack.pollLast();
        }
        remember(job.owner(), job.toLastBuild());
    }

    /**
     * Готовый дом — в реестр (перекраска — новая палитра в его команде); игрок получает запись, чтобы редактор F8
     * мог сразу выделить перестроенный дом.
     */
    private static void register(BuildJob job, ServerPlayer player) {
        BuiltHouses.Entry house = job.house();
        if (house == null) {
            return;
        }
        if (job.isRepaint()) {
            house = BuildRequest.parse(house.command())
                    .map(r -> job.house().withCommand(r.withOption("palette", job.paletteId()).text()))
                    .orElse(house);
        }
        BuiltHouses.Entry stored = BuiltHouses.add(house);
        job.house(stored);
        if (player != null && !job.isRepaint()) {
            HouseInfoPayload.send(player, stored);
        }
    }

    /** Кладёт операцию (постройку или правку редактора) наверх стека отмены. */
    public static void remember(UUID owner, LastBuild record) {
        ArrayDeque<LastBuild> stack = LAST.computeIfAbsent(owner, k -> new ArrayDeque<>());
        stack.addLast(record);
        while (stack.size() > UNDO_DEPTH) {
            stack.pollFirst();
        }
    }

    /** Останавливает текущую постройку; очередь за ней тоже снимается. */
    public static boolean cancel(UUID player) {
        QUEUE.remove(player);
        BuildJob job = JOBS.get(player);
        if (job == null) {
            return false;
        }
        job.cancel();
        return true;
    }

    /** Запускает откат или ставит его в очередь за текущей операцией игрока. */
    private static void startRevert(RevertJob revert) {
        UUID owner = revert.owner();
        if (JOBS.containsKey(owner) || hasRevert(owner)) {
            REVERT_QUEUE.computeIfAbsent(owner, k -> new ArrayDeque<>()).addLast(revert);
            return;
        }
        REVERTS.put(owner, revert);
    }

    /**
     * Идёт или ждёт ли откат: постройки игрока должны подождать, мир ещё приводит себя в порядок. Спрашивать
     * сразу после {@link #undoLast} — true значит, что откат большой и растянут по тикам.
     */
    public static boolean hasRevert(UUID owner) {
        return REVERTS.containsKey(owner) || REVERT_QUEUE.containsKey(owner);
    }

    /** Чем игрок продолжает работу после завершившейся операции: сначала откат, потом постройки из очереди. */
    private static void pump(UUID owner) {
        if (JOBS.containsKey(owner) || REVERTS.containsKey(owner)) {
            return;
        }
        ArrayDeque<RevertJob> pending = REVERT_QUEUE.get(owner);
        if (pending != null) {
            RevertJob revert = pending.pollFirst();
            if (pending.isEmpty()) {
                REVERT_QUEUE.remove(owner);
            }
            REVERTS.put(owner, revert);
            return;
        }
        ArrayDeque<BuildJob> queue = QUEUE.get(owner);
        BuildJob next = queue == null ? null : queue.pollFirst();
        if (queue != null && queue.isEmpty()) {
            QUEUE.remove(owner);
        }
        if (next != null) {
            start(next);
        }
    }

    public static void tick(MinecraftServer server) {
        BuiltHouses.tickSave();
        if (JOBS.isEmpty() && REVERTS.isEmpty()) {
            return; // ни стройки, ни отката: список завершённых и обход заводятся только ради них
        }
        List<UUID> finished = new ArrayList<>();
        Iterator<Map.Entry<UUID, BuildJob>> it = JOBS.entrySet().iterator();
        while (it.hasNext()) {
            BuildJob job = it.next().getValue();
            ServerPlayer player = server.getPlayerList().getPlayer(job.owner());
            BuildJob.Status status;
            try {
                status = job.tick();
            } catch (RuntimeException e) {
                it.remove();
                QUEUE.remove(job.owner());
                closeGroups(job.owner());
                if (player != null) {
                    player.sendSystemMessage(Chat.error("Операция остановлена: " + e), false);
                }
                throw e;
            }
            switch (status) {
                case RUNNING -> {
                    if (player != null && server.getTickCount() % 10 == 0) {
                        int waiting = queued(job.owner());
                        BuildGroup.Progress progress = job.group() == null ? null : openGroup(job.owner(), job.group());
                        MutableComponent line = Chat.hint("");
                        if (progress != null) {
                            if (job.isCancelled()) {
                                line.append(Chat.hint("Квартал: отмена части ")).append(Chat.num(progress.running()))
                                        .append(Chat.hint(" из " + progress.group().parts() + "…"));
                            } else {
                                line.append(Chat.hint("Квартал: часть ")).append(Chat.num(progress.running()))
                                        .append(Chat.hint(" из " + progress.group().parts() + " · "))
                                        .append(Chat.num(job.percent())).append(Chat.hint("% · "))
                                        .append(Chat.num(job.placed())).append(Chat.hint(" из " + job.total()));
                                if (waiting > 0) {
                                    line.append(Chat.hint(" · впереди частей ")).append(Chat.num(waiting));
                                }
                            }
                        } else if (job.isCancelled()) {
                            line.append(Chat.hint("Отмена: ждём, пока движок допишет отправленное…"));
                        } else {
                            line.append(Chat.hint(job.isRepaint() ? "Перекраска: " : "Строительство: "))
                                    .append(Chat.num(job.percent())).append(Chat.hint("% · "))
                                    .append(Chat.num(job.placed())).append(Chat.hint(" из " + job.total()));
                            if (waiting > 0) {
                                line.append(Chat.hint(" · в очереди ещё ")).append(Chat.num(waiting));
                            }
                        }
                        line.append(Chat.hint(" · ")).append(Chat.cmd("/anti cancel", "отменить"));
                        player.sendSystemMessage(line, true);
                    }
                }
                case DONE -> {
                    it.remove();
                    finished.add(job.owner());
                    register(job, player);
                    remember(job);
                    // Скорость постановки в логе: движки различаются в разы, и по этой строке видно, какой тормозит.
                    // Пропуски видны рядом: замер в уже отстроенной области измеряет бездействие.
                    AntiMod.LOGGER.info("Постройка движком {}: {} операций ({} поставлено, {} пропущено) за {} тиков ({} блоков/с)",
                            job.engineId(), job.total(), job.changed(), job.skipped(), job.ticks(),
                            job.ticks() == 0 ? 0 : (long) job.changed() * 20 / job.ticks());
                    if (job.group() == null) {
                        if (player != null) {
                            MutableComponent done = job.isRepaint()
                                    ? Chat.done("Перекраска завершена: изменено ").append(Chat.num(job.changed()))
                                            .append(Chat.hint(" блоков"))
                                    : Chat.done("Строительство завершено: ").append(Chat.num(job.total()))
                                            .append(Chat.hint(" блоков"));
                            if (job.skipped() > 0) {
                                done.append(Chat.warn(" · пропущено " + job.skipped()
                                        + " (вы их изменили или они изменились сами)"));
                            }
                            if (!job.isRepaint()) {
                                done.append(Chat.hint(" · ")).append(Chat.type("/anti repaint <палитра>", "сменить палитру"));
                            }
                            player.sendSystemMessage(done, false);
                        }
                    } else {
                        BuildGroup.Progress progress = openGroup(job.owner(), job.group());
                        if (progress != null) {
                            if (job.isCancelled()) {
                                // отмена сняла и очередь: остальных частей не будет, итог пишем сразу
                                closeGroup(job.owner(), job.group());
                                if (player != null) {
                                    player.sendSystemMessage(Chat.warn("Квартал остановлен: построек "
                                                    + progress.built() + " из " + progress.group().parts()
                                                    + ", остальное отменено")
                                            .append(Chat.hint(" · ")).append(Chat.cmd("/anti undo", "вернуть")), false);
                                }
                            } else {
                                progress.built(job.changed());
                                if (progress.complete()) {
                                    closeGroup(job.owner(), job.group());
                                    if (player != null) {
                                        player.sendSystemMessage(quarterLine(progress), false);
                                    }
                                }
                            }
                        }
                    }
                }
                case FAILED -> {
                    it.remove();
                    finished.add(job.owner());
                    RevertJob revert = job.isCancelled() ? job.cancelRevert() : null;
                    if (revert != null) {
                        // откат частично поставленных блоков — та же бюджетная машина: очередь построек за ним
                        // не стартует, пока мир после отмены не дописан
                        startRevert(revert);
                    }
                    AntiMod.LOGGER.info("Операция движком {} остановлена на {} из {}: {}", job.engineId(),
                            job.placed(), job.total(), job.failure());
                    BuildGroup.Progress progress = job.group() == null ? null : openGroup(job.owner(), job.group());
                    if (player != null) {
                        player.sendSystemMessage(progress == null
                                ? Chat.warn(job.failure())
                                : Chat.warn("Часть квартала " + progress.running() + " из " + progress.group().parts()
                                        + " не построена: " + job.failure()), false);
                    }
                    if (progress != null) {
                        progress.markSpoiled();
                        if (progress.complete()) {
                            closeGroup(job.owner(), job.group());
                            if (player != null) {
                                player.sendSystemMessage(quarterLine(progress), false);
                            }
                        }
                    }
                }
            }
        }
        // откаты: их карта к JOBS отношения не имеет, но свою очередь запускаем уже после обхода
        Iterator<Map.Entry<UUID, RevertJob>> reverts = REVERTS.entrySet().iterator();
        while (reverts.hasNext()) {
            RevertJob revert = reverts.next().getValue();
            try {
                revert.tick();
            } catch (RuntimeException e) {
                // откат теперь идёт в тике: исключение отсюда уронило бы сервер, а раньше оно доставалось только команде
                reverts.remove();
                AntiMod.LOGGER.error("Откат постройки остановлен", e);
                ServerPlayer broken = server.getPlayerList().getPlayer(revert.owner());
                if (broken != null) {
                    broken.sendSystemMessage(Chat.error("Откат остановлен: " + e), false);
                }
                continue;
            }
            if (!revert.done()) {
                continue;
            }
            reverts.remove();
            ServerPlayer player = server.getPlayerList().getPlayer(revert.owner());
            if (player != null && revert.announces()) {
                MutableComponent undone = Chat.done("Отмена завершена: восстановлено ")
                        .append(Chat.num(revert.restored())).append(Chat.hint(" блоков"));
                if (revert.skipped() > 0) {
                    undone.append(Chat.warn(" · пропущено " + revert.skipped()
                            + " (вы их изменили или они изменились сами)"));
                }
                player.sendSystemMessage(undone, false);
            }
            finished.add(revert.owner()); // следующая операция игрока — ниже: REVERTS нельзя менять во время обхода
        }
        // и следующая постройка: JOBS тоже нельзя менять, пока по нему идёт итератор
        for (UUID owner : finished) {
            pump(owner);
        }
    }

    /**
     * Откат постройки порциями в пределах бюджета тика. Раньше и `/anti undo`, и откат отменённой постройки шли
     * одним циклом в тике: дом в сто тысяч операций — это сто тысяч getBlockState+setBlock на одном тике и
     * просадка на секунды. Обход обратный (какие блоки уходили последними, теми мир и возвращается) и трогает
     * только те блоки, что всё ещё совпали с поставленными модом.
     */
    static final class RevertJob {
        private final UUID owner;
        private final ServerLevel world;
        private final List<BlockOp> ops;
        private final BlockState[] placed;
        private final BlockState[] original;
        /** Подушки постройки; null — убирать нечего (правка редактора их не ставила). */
        private final List<UUID> entities;
        /** Область, по которой ищутся подушки, найденные не по UUID. */
        private final List<BlockOp> area;
        /** false — блоки не возвращают (отменённая перекраска меняла состояния, а не состав дома). */
        private final boolean restoreBlocks;
        private final boolean announce;
        private final TickBudget budget = new TickBudget(BuildJob.TICK_NANOS, BuildJob.BLOCK_CEILING_PER_TICK,
                System::nanoTime);
        private int index;
        private int restored;
        private int skipped;
        private boolean ended;

        RevertJob(UUID owner, ServerLevel world, List<BlockOp> ops, BlockState[] placed, BlockState[] original,
                  List<UUID> entities, List<BlockOp> area, boolean restoreBlocks, boolean announce) {
            this.owner = owner;
            this.world = world;
            this.ops = ops;
            this.placed = placed;
            this.original = original;
            this.entities = entities;
            this.area = area;
            this.restoreBlocks = restoreBlocks;
            this.announce = announce;
        }

        UUID owner() {
            return owner;
        }

        boolean done() {
            return ended;
        }

        boolean announces() {
            return announce;
        }

        int restored() {
            return restored;
        }

        int skipped() {
            return skipped;
        }

        /** Один тик: возвращает миру исходные состояния в пределах бюджета; обошёл всё — убирает сущности постройки. */
        void tick() {
            budget.nextTick();
            int total = ops.size();
            if (restoreBlocks) {
                boolean spent = false;
                // чанк спрашивается только при смене: операции идут столбцами, и в пределах чанка hasChunk —
                // третий поиск чанка на каждый блок
                long lastChunk = Long.MIN_VALUE;
                boolean chunkReady = false;
                while (index < total && !spent) {
                    int i = total - 1 - index++;
                    BlockOp op = ops.get(i);
                    int x = op.pos().x(), z = op.pos().z();
                    long chunk = ChunkPos.pack(x >> 4, z >> 4);
                    if (chunk != lastChunk) {
                        lastChunk = chunk;
                        chunkReady = world.hasChunk(x >> 4, z >> 4);
                    }
                    if (!chunkReady) {
                        skipped++;
                    } else {
                        BlockPos pos = new BlockPos(x, op.pos().y(), z);
                        BlockState expected = placed[i];
                        BlockState before = original[i];
                        if (expected != null && before != null
                                && PlacedStateMatcher.matches(world.getBlockState(pos), expected)) {
                            world.setBlock(pos, before, Block.UPDATE_CLIENTS);
                            restored++;
                        } else {
                            skipped++; // блок изменён игроком (или сменился сам): не трогаем
                        }
                    }
                    spent = budget.spentOne();
                }
            } else {
                index = total;
            }
            if (index < total) {
                return;
            }
            if (entities != null) {
                BuildJob.discard(world, entities, area);
            }
            ended = true;
        }
    }
}
