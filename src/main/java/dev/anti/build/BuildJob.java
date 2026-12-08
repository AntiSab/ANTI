package dev.anti.build;

import dev.anti.core.BlockOp;
import dev.anti.core.EntityOp;
import dev.anti.core.Facing;
import dev.anti.core.Pos;
import dev.anti.core.Role;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.BlockPos;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.Cushion;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

/**
 * Длительная операция: ставит блоки порциями на основном серверном потоке.
 * Режимы: постройка здания и перекраска ранее построенного (меняются только нетронутые блоки).
 * Незагруженные чанки не загружаются принудительно: задача ждёт, а при долгом простое прерывается.
 */
public final class BuildJob {
    public enum Status { RUNNING, DONE, FAILED }

    private static final int STALL_LIMIT_TICKS = 20 * 30;
    /** Верхняя страховка: больше этого числа блоков за тик не ставит ни один движок. */
    static final int BLOCK_CEILING_PER_TICK = 50_000;
    /** Сколько наносекунд серверного тика может занимать постройка; остальной тик — игра. */
    static final long TICK_NANOS = 4_000_000L;
    /** Сколько тиков ждём подтверждения от движка с отложенной доставкой (Axiom). */
    private static final int SETTLE_LIMIT_TICKS = 20 * 60;
    /** Сколько тиков на то же ждёт отмена: отмена не имеет права вешать задачу на десятки минут. */
    private static final int CANCEL_SETTLE_LIMIT_TICKS = 200;

    /** Движок постановки (Axiom, WorldEdit или свой путь) и его запись для этой задачи. */
    private final PlacementEngine engine;
    private PlacementWriter writer;
    /** Бюджет тика: ограничение по времени, а не жёсткое число блоков. */
    private final TickBudget budget;
    /** Подушки лавочек роли CUSHION: сущностям нужны готовые блоки, поэтому они ставятся после доставки. */
    private final List<BlockOp> cushions = new ArrayList<>();
    private int settleStalled;
    /** Сколько серверных тиков задача ставила блоки: по ней в лог пишется скорость постановки. */
    private int ticks;
    private final UUID owner;
    private final ServerLevel world;
    private final List<BlockOp> ops;
    private final BlockResolver resolver;
    private final int seed;
    private final String paletteId;
    private final BlockState[] placed;
    private final BlockState[] original;
    private final boolean repaint;
    private final List<UUID> entities = new ArrayList<>();
    /** Рамки соседних домов реестра (см. BuiltHouses#neighbours); считаются при первом шаге постройки. */
    private List<BuiltHouses.Entry> neighbours;

    private boolean neighbour(Pos p) {
        if (neighbours == null) {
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
            neighbours = x0 > x1 ? List.of() : BuiltHouses.neighbours(world.dimension().identifier().toString(),
                    house != null ? house.id() : 0, new Pos(x0, y0, z0), new Pos(x1, y1, z1));
        }
        for (BuiltHouses.Entry e : neighbours) {
            if (e.contains(p)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Клетки, где эта постройка уже поставила блок: свой воздух их может вырезать (проёмы, интерьер).
     * Свой набор, а не множество boxed-ключей: автобоксинг — две аллокации на каждый блок.
     */
    private final LongSet mine;
    /** Чанк последней поставленной клетки: операции отсортированы по Y, поэтому чанк меняется редко. */
    private long lastChunkKey = Long.MIN_VALUE;
    private int next;
    private int stalledTicks;
    private int changed;
    private int skipped;
    private boolean cancelled;
    /** Отменена, но движок с отложенной доставкой не подтвердил пачки: свои блоки откатывает история Axiom, а не мы. */
    private boolean revertSkipped;
    private String failure;

    private BuildJob(UUID owner, ServerLevel world, List<BlockOp> ops, BlockResolver resolver, int seed,
                     String paletteId, BlockState[] placed, BlockState[] original, boolean repaint,
                     PlacementEngine engine) {
        this.owner = owner;
        this.world = world;
        this.ops = ops;
        this.resolver = resolver;
        this.seed = seed;
        this.paletteId = paletteId;
        this.placed = placed;
        this.original = original;
        this.repaint = repaint;
        this.engine = engine;
        this.budget = new TickBudget(TICK_NANOS, BLOCK_CEILING_PER_TICK, System::nanoTime);
        // перекраска множества клеток не смотрит вовсе, поэтому ей хватит минимальной таблицы
        mine = new LongSet(repaint ? 0 : ops.size());
    }

    /** Постройка с сущностями (подушки, картины) в мировых координатах: они ставятся после всех блоков. */
    public static BuildJob build(UUID owner, ServerLevel world, List<BlockOp> ops, List<EntityOp> planned,
                                 BlockResolver resolver, int seed, String paletteId, PlacementEngine engine) {
        BuildJob job = new BuildJob(owner, world, ops, resolver, seed, paletteId, new BlockState[ops.size()],
                new BlockState[ops.size()], false, engine);
        job.planned.addAll(planned);
        return job;
    }

    private final List<EntityOp> planned = new ArrayList<>();

    /** Перекраска: placed — состояния, поставленные при постройке; меняются только совпавшие с ними блоки. */
    public static BuildJob repaint(UUID owner, LastBuild last, BlockResolver resolver, String paletteId,
                                   PlacementEngine engine) {
        BuildJob job = new BuildJob(owner, last.world(), last.ops(), resolver, last.seed(), paletteId,
                last.placed().clone(), last.original().clone(), true, engine);
        job.entities.addAll(last.entities()); // подушки перекраска не трогает, но undo после неё должен их убрать
        job.house = last.added();
        return job;
    }

    /** Дом для реестра: записывается, когда постройка закончена (id выдаёт реестр). */
    private BuiltHouses.Entry house;

    public BuildJob withHouse(BuiltHouses.Entry entry) {
        house = entry;
        return this;
    }

    public BuiltHouses.Entry house() {
        return house;
    }

    /** Запись реестра после регистрации (с id) — её помнит undo. */
    void house(BuiltHouses.Entry stored) {
        house = stored;
    }

    /** Квартал, частью которого эта постройка (null — постройка сама по себе): отчёт по группе, а не по частям. */
    private BuildGroup group;

    public BuildJob withGroup(BuildGroup group) {
        this.group = group;
        return this;
    }

    public BuildGroup group() {
        return group;
    }

    /** Земляные работы постройки и её номер в квартале (0 — не часть квартала), см. {@link GroupClaims}. */
    private java.util.Set<Pos> works = java.util.Set.of();
    private int part;
    /** Сколько тиков часть квартала ждала, пока придут команды остальных частей. */
    private int waitedForGroup;
    /** Дольше этого не ждём: отклонённая команда или потерянный пакет не должны держать квартал. */
    private static final int GROUP_WAIT_TICKS = 100;

    /**
     * Часть квартала: её земляные работы не ставятся в столбцы, занятые блоками других частей того же квартала (откос
     * перекрёстка не ложится на дорогу, подход к двери не режет плитку участка).
     */
    public BuildJob withWorks(java.util.Set<Pos> works, int part) {
        this.works = works;
        this.part = part;
        return this;
    }

    public String paletteId() {
        return paletteId;
    }

    public UUID owner() {
        return owner;
    }

    public boolean isRepaint() {
        return repaint;
    }

    /** Отмена запрошена, но откат ещё не сделан: движок с отложенной доставкой дослуживает пачки. */
    public boolean isCancelled() {
        return cancelled;
    }

    public int total() {
        return ops.size();
    }

    public int placed() {
        return next;
    }

    public int changed() {
        return changed;
    }

    public int skipped() {
        return skipped;
    }

    public int percent() {
        return ops.isEmpty() ? 100 : (int) ((long) next * 100 / ops.size());
    }

    /** Движок, каким пойдёт эта постройка; нужен для сообщений и лога. */
    public String engineId() {
        return engine.id();
    }

    /** Сколько тиков задача ставила блоки; нужно для скорости постановки в логе. */
    public int ticks() {
        return ticks;
    }

    public String failure() {
        return failure;
    }

    public void cancel() {
        cancelled = true;
    }

    public LastBuild toLastBuild() {
        return new LastBuild(world, ops, placed, original, seed, paletteId, List.copyOf(entities), false, house, null);
    }

    /** Цвета подушек лавочек: у каждой лавочки свой (по ключу лавочки). */
    private static final DyeColor[] CUSHION_COLORS = {DyeColor.WHITE, DyeColor.RED, DyeColor.BLUE, DyeColor.GREEN, DyeColor.YELLOW,
            DyeColor.ORANGE, DyeColor.LIGHT_BLUE, DyeColor.PURPLE, DyeColor.LIME, DyeColor.PINK, DyeColor.CYAN, DyeColor.MAGENTA};

    /**
     * Подушка лавочки роли CUSHION (сущность minecraft:cushion, как в образцах игрока): отметка стоит в клетке
     * над сиденьем, подушка — в клетке сиденья на высоте mask/16, повёрнута по спинке (facing), цвет — по ключу
     * лавочки. Ставится не сразу: у движка с отложенной доставкой (Axiom) сиденья в мире ещё нет.
     */
    private void deferCushion(BlockOp op) {
        cushions.add(op);
    }

    /** Через сколько тиков после подтверждения будится вода: Axiom мог ещё дописывать последние клетки в мир сервера. */
    private static final int FLUID_WAKE_DELAY_TICKS = 40;

    /**
     * Будит воду постройки: Axiom кладёт блоки в чанк без тика жидкости, и источник на колонне фонтана
     * остаётся висеть кубом, не растекаясь. Отложенный тик жидкости запускает обычную физику воды;
     * у воды в чаше, зажатой камнем, она ничего не меняет, а повторный тик для движков, что будят воду сами, безвреден.
     */
    private void wakeFluids() {
        for (BlockOp op : ops) {
            if (op.role() == Role.WATER) {
                world.scheduleTick(new BlockPos(op.pos().x(), op.pos().y(), op.pos().z()), Fluids.WATER,
                        FLUID_WAKE_DELAY_TICKS);
            }
        }
    }

    /** Подушки роли CUSHION: после того, как все блоки постройки легли в мир. */
    private void spawnCushions() {
        for (BlockOp op : cushions) {
            cushion(op.pos().x() + 0.5, op.pos().y() - 1 + (op.mask() & 15) / 16.0, op.pos().z() + 0.5,
                    op.facing(), op.variantKey(), "");
        }
        cushions.clear();
    }

    private static float yaw(Facing f) {
        return switch (f) {
            case SOUTH -> 0f;
            case WEST -> 90f;
            case NORTH -> 180f;
            case EAST -> 270f;
        };
    }

    /** Подушка в точке (x, y, z); цвет — заданный краситель или по ключу. */
    private void cushion(double x, double y, double z, Facing facing, int key, String color) {
        Identifier id = Identifier.tryParse("minecraft:cushion");
        EntityType<?> type = id == null ? null : BuiltInRegistries.ENTITY_TYPE.get(id).map(h -> h.value()).orElse(null);
        if (type == null) {
            return; // версия игры без подушек
        }
        Entity e = type.create(world, EntitySpawnReason.STRUCTURE);
        if (e == null) {
            return;
        }
        if (e instanceof Cushion c) {
            DyeColor dye = color.isEmpty() ? null : DyeColor.byName(color, null);
            c.setColor(dye != null ? dye : CUSHION_COLORS[Math.floorMod(key * 0x9E3779B1 ^ seed, CUSHION_COLORS.length)]);
        }
        e.snapTo(x, y, z, yaw(facing), 0f);
        if (world.addFreshEntity(e)) {
            entities.add(e.getUUID());
        }
    }

    /** Картина варианта data на клетке cell лицом в сторону facing; не держится на стене — не ставится. */
    private void painting(Pos cell, Facing facing, String data) {
        Identifier id = Identifier.tryParse(data);
        if (id == null) {
            return;
        }
        var variant = world.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.PAINTING_VARIANT)
                .get(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.PAINTING_VARIANT, id));
        if (variant.isEmpty()) {
            return;
        }
        var p = new net.minecraft.world.entity.decoration.painting.Painting(world, new BlockPos(cell.x(), cell.y(), cell.z()),
                net.minecraft.core.Direction.valueOf(facing.name()), variant.get());
        if (p.survives() && world.addFreshEntity(p)) {
            entities.add(p.getUUID());
        }
    }

    /** Сущности плана (подушки, картины) ставятся после всех блоков: им нужны опоры и стены. */
    private void spawnPlanned() {
        for (EntityOp e : planned) {
            if (!world.hasChunk(e.cell().x() >> 4, e.cell().z() >> 4)) {
                continue;
            }
            switch (e.type()) {
                case "cushion" -> cushion(e.cell().x() + e.fx(), e.cell().y() + e.fy(), e.cell().z() + e.fz(), e.facing(), e.key(), e.data());
                case "painting" -> painting(e.cell(), e.facing(), e.data());
                default -> { }
            }
        }
    }

    /** Убирает сущности, поставленные постройкой (отмена, undo). */
    static void discard(ServerLevel world, List<UUID> ids) {
        for (UUID id : ids) {
            Entity e = world.getEntity(id);
            if (e != null) {
                e.discard();
            }
        }
    }

    /**
     * Убирает сущности постройки при undo: по сохранённым UUID, а подушки, которых по UUID не нашли (чанк сущностей выгружен
     * или id сменился), — ещё и по области постройки.
     */
    static void discard(ServerLevel world, List<UUID> ids, List<BlockOp> ops) {
        discard(world, ids);
        if (ops.isEmpty()) {
            return;
        }
        int x0 = Integer.MAX_VALUE, y0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, y1 = Integer.MIN_VALUE,
                z1 = Integer.MIN_VALUE;
        for (BlockOp op : ops) {
            x0 = Math.min(x0, op.pos().x());
            x1 = Math.max(x1, op.pos().x());
            y0 = Math.min(y0, op.pos().y());
            y1 = Math.max(y1, op.pos().y());
            z0 = Math.min(z0, op.pos().z());
            z1 = Math.max(z1, op.pos().z());
        }
        AABB box = new AABB(x0, y0, z0, x1 + 1, y1 + 2, z1 + 1);
        for (Cushion c : world.getEntitiesOfClass(Cushion.class, box)) {
            c.discard();
        }
    }

    /**
     * Что откатывать после отмены: блоки, поставленные до отмены, и сущности задачи. Пусто, если отмена пришла
     * на неподтверждённые пачки движка с отложенной доставкой (их убирает история Axiom). Перекраска блоки
     * не откатывает (она меняла состояния, а не состав дома), подушки убираются в обоих случаях.
     */
    BuildManager.RevertJob cancelRevert() {
        if (revertSkipped) {
            return null;
        }
        List<BlockOp> done = ops.subList(0, next);
        return new BuildManager.RevertJob(owner, world, done, placed, original, entities, done, !repaint, false);
    }

    /** Запись движка закрывается один раз: буферы должны уйти в мир до того, как задача считается готовой. */
    private void closeWriter() {
        if (writer != null) {
            writer.flush();
            writer.close();
            writer = null;
        }
    }

    /** Ставит операции в пределах бюджета тика. Вызывается только из серверного тика. */
    public Status tick() {
        if (cancelled) {
            if (writer != null && !writer.settled()) {
                // Движок с отложенной доставкой (Axiom) ещё везёт пачки: если откатать сейчас, они
                // приедут уже после отката и останутся сиротами. Сначала досылаем накопленное (без
                // этого подтверждений ждать не от чего), потом ждём. Отмене на это отпущена десятка
                // секунд, а не двадцать минут, как обычной достройке.
                writer.flush();
                if (++settleStalled > CANCEL_SETTLE_LIMIT_TICKS) {
                    closeWriter();
                    revertSkipped = true;
                    failure = "Отмена: движок " + engine.id() + " не подтвердил доставку; часть постройки "
                            + "могла остаться в мире — уберите её историей Axiom (Ctrl+Z).";
                    return Status.FAILED;
                }
                return Status.RUNNING;
            }
            // Сначала закрываем запись: у движка с буфером (WorldEdit) откат должен увидеть то, что уже
            // поставлено, и не может писать мир раньше, чем буфер уйдёт в него.
            closeWriter();
            // Откат частично поставленных блоков — отдельной задачей через тот же бюджет тика, что и постановка:
            // одним циклом это десятки тысяч getBlockState+setBlock, и тик стоит секунды. Порядок обхода и проверка
            // «возвращаем только то, что всё ещё совпало с поставленным модом» — в BuildManager.RevertJob.
            failure = "Операция отменена; частично поставленные блоки восстанавливаются (" + next + " из " + ops.size() + ").";
            return Status.FAILED;
        }
        if (part != 0 && next == 0 && !GroupClaims.complete(owner, group) && waitedForGroup++ < GROUP_WAIT_TICKS) {
            return Status.RUNNING; // команды остальных частей квартала ещё в пути: без их столбцов откосы лягут на соседей
        }
        ticks++;
        if (writer == null) {
            writer = engine.open(world, owner);
        }
        budget.nextTick();
        int startedAt = next; // по нему видно, принял ли движок в этом тике хоть что-то
        boolean spent = false;
        while (next < ops.size() && !spent) {
            if (writer.saturated()) {
                break; // движок с отложенной доставкой (Axiom) ждёт подтверждений: тик на этом закончен
            }
            BlockOp op = ops.get(next);
            int x = op.pos().x();
            int z = op.pos().z();
            // чанк проверяется только при смене: в пределах одного чанка (а операции идут по Y) проверка
            // hasChunk — третий поиск чанка на каждый блок. При провале кэш снимается, чтобы счётчик срыва
            // работал ровно как раньше.
            long chunk = ChunkPos.pack(x >> 4, z >> 4);
            if (chunk != lastChunkKey) {
                if (!world.hasChunk(x >> 4, z >> 4)) {
                    lastChunkKey = Long.MIN_VALUE;
                    writer.flush();
                    if (++stalledTicks > STALL_LIMIT_TICKS) {
                        closeWriter();
                        failure = "Чанк с координатами " + x + " " + z + " не загружен слишком долго, операция прервана на "
                                + next + " из " + ops.size() + " блоков.";
                        return Status.FAILED;
                    }
                    return Status.RUNNING;
                }
                lastChunkKey = chunk;
            }
            stalledTicks = 0;
            if (part != 0 && !repaint && works.contains(op.pos()) && GroupClaims.foreign(owner, group, part, x, z)) {
                next++; // земляные работы в столбце соседней части квартала: там её блоки, а не склон
                spent = budget.spentOne();
                continue;
            }
            BlockPos pos = new BlockPos(x, op.pos().y(), z);
            if (!repaint) {
                BlockState before = writer.read(pos);
                if (!mine.contains(pos.asLong()) && neighbour(op.pos()) && !PlacementCheck.overwritable(before)) {
                    // запрета на застройку нет — постройка сносит, что мешает, — но не соседний дом реестра: участки домов
                    // квартала заходят друг на друга, а сосед мог встать раньше этой постройки
                    next++;
                    spent = budget.spentOne();
                    continue;
                }
                original[next] = before; // клетку читают один раз: мир между проверкой и постановкой не меняется
                BlockState state = resolver.resolve(op);
                if (op.role() != Role.AIR) {
                    mine.add(pos.asLong());
                }
                writer.write(pos, state);
                placed[next] = state;
                changed++;
                if (op.role() == Role.CUSHION) {
                    deferCushion(op);
                }
            } else if (op.role() != Role.AIR && op.role() != Role.CUSHION) {
                if (writer.read(pos) == placed[next]) {
                    BlockState state = resolver.resolve(op);
                    writer.write(pos, state);
                    placed[next] = state;
                    changed++;
                } else {
                    skipped++; // блок изменён вручную (или сменился сам): не трогаем
                }
            }
            next++;
            spent = budget.spentOne();
        }
        writer.flush();
        if (next > startedAt) {
            settleStalled = 0;
        } else if (writer.saturated() && ++settleStalled > SETTLE_LIMIT_TICKS) {
            closeWriter();
            failure = "Движок " + engine.id() + " не принимает блоки и не подтверждает доставленное; операция "
                    + "прервана на " + next + " из " + ops.size() + " блоков.";
            return Status.FAILED;
        }
        if (next >= ops.size()) {
            String engineFailure = writer.failure();
            if (engineFailure != null) {
                closeWriter();
                failure = "[" + engine.id() + "] " + engineFailure;
                return Status.FAILED;
            }
            if (!writer.settled()) {
                // движок с отложенной доставкой (Axiom) ещё подтверждает блоки: ждём, но не вечно
                if (++settleStalled > SETTLE_LIMIT_TICKS) {
                    closeWriter();
                    failure = "Движок " + engine.id() + " не подтвердил постановку блоков; операция прервана на "
                            + next + " из " + ops.size() + " блоков.";
                    return Status.FAILED;
                }
                return Status.RUNNING;
            }
            closeWriter();
            if (!repaint) {
                spawnCushions();
                spawnPlanned();
                wakeFluids();
            }
            return Status.DONE;
        }
        return Status.RUNNING;
    }

    /**
     * Множество клеток постройки (ключ — {@code BlockPos.asLong()}). Открытая адресация с линейными прогобами;
     * ключ 0 — настоящая клетка (0,0,0), поэтому он хранится отдельным флагом, а пустая ячейка остаётся нулём.
     */
    private static final class LongSet {
        /** Доля занятых ячеек, после которой таблица удваивается: за ней пробои начинают стоить дороже роста. */
        private static final int LOAD_PERCENT = 75;
        /** Потолок таблицы: дальше удвоение дороже, чем терять немного времени на пробои. */
        private static final int MAX_CAPACITY = 1 << 22;

        private long[] table;
        private int mask;
        private int size;
        private boolean hasZero;

        LongSet(int expected) {
            int capacity = 16;
            while (capacity * 3L < expected * 4L && capacity < (1 << 20)) {
                capacity <<= 1;
            }
            table = new long[capacity];
            mask = capacity - 1;
        }

        boolean contains(long key) {
            if (key == 0) {
                return hasZero;
            }
            long[] t = table;
            for (int i = hash(key) & mask; ; i = (i + 1) & mask) {
                long at = t[i];
                if (at == key) {
                    return true;
                }
                if (at == 0) {
                    return false;
                }
            }
        }

        boolean add(long key) {
            if (key == 0) {
                if (hasZero) {
                    return false;
                }
                hasZero = true;
                size++;
                return true;
            }
            long[] t = table;
            for (int i = hash(key) & mask; ; i = (i + 1) & mask) {
                long at = t[i];
                if (at == key) {
                    return false;
                }
                if (at == 0) {
                    t[i] = key;
                    if (++size * 100 > t.length * LOAD_PERCENT) {
                        grow();
                    }
                    return true;
                }
            }
        }

        private void grow() {
            long[] old = table;
            if (old.length >= MAX_CAPACITY) {
                return;
            }
            table = new long[old.length << 1];
            mask = table.length - 1;
            for (long key : old) {
                if (key != 0) {
                    insert(key);
                }
            }
        }

        /** Вставка заведомо нового ключа — в первую свободную ячейку. */
        private void insert(long key) {
            for (int i = hash(key) & mask; ; i = (i + 1) & mask) {
                if (table[i] == 0) {
                    table[i] = key;
                    return;
                }
            }
        }

        /** Младшие биты asLong() — это координата x: без перемешивания соседние по x клетки липли бы к одной ячейке. */
        private static int hash(long key) {
            long h = key * 0x9E3779B97F4A7C15L;
            return (int) (h ^ (h >>> 32));
        }
    }
}
