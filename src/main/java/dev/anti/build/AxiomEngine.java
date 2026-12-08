package dev.anti.build;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

import dev.anti.net.AxiomBatchPayload;
import dev.anti.net.EngineAnnouncePayload;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Постановка через Axiom игрока (главный приоритет, ADR-0003): ANTIs только отправляет клетки постройки
 * пакетами {@link AxiomBatchPayload}, а в мир их пишет Axiom на клиенте игрока — своими алгоритмами и со
 * своей историей отмены. Поэтому запись отложенная: {@link PlacementWriter#settled()} станет истиной,
 * только когда клиент подтвердит все пакеты.
 *
 * <p>Сам класс не ссылается на Axiom и не грузит его классов: связь идёт пакетами, а клиентскую половину
 * моста ({@code AxiomBridge}) грузит клиент, и только когда мод найден.</p>
 */
public final class AxiomEngine implements PlacementEngine {
    /** Сколько пачек можно держать в полёте без подтверждения: больше — гнать бессмысленно, клиент не успевает. */
    private static final int MAX_IN_FLIGHT = 8;

    /** Открытые записи по id задачи: на них приходят подтверждения с клиента (оба конца — на потоке сервера). */
    private static final Map<Long, Writer> OPEN = new ConcurrentHashMap<>();
    private static final AtomicLong NEXT_JOB = new AtomicLong();

    @Override
    public String id() {
        return "axiom";
    }

    @Override
    public int priority() {
        return 0;
    }

    @Override
    public String unavailable(ServerLevel world, UUID owner) {
        String announced = PlacementEngines.announced(owner);
        if (announced == null) {
            return "клиент ANTIs ещё не сообщил про свои движки";
        }
        return switch (announced) {
            case EngineAnnouncePayload.AXIOM -> null;
            // Axiom пишет в тот мир, что открыт у клиента: сервер об этом не узнает, и миры разойдутся
            case EngineAnnouncePayload.AXIOM_MP -> "у клиента сетевая игра: Axiom поставил бы блоки только в свой "
                    + "клиентский мир, и он разошёлся бы с сервером";
            default -> "у клиента нет Axiom (клиент сообщил: " + announced + ")";
        };
    }

    @Override
    public PlacementWriter open(ServerLevel world, UUID owner) {
        Writer writer = new Writer(world, owner, NEXT_JOB.incrementAndGet());
        OPEN.put(writer.job, writer);
        return writer;
    }

    /** Подтверждение пакета от клиента; подтверждения по закрытой или повторной задаче игнорируются. */
    public static void onAck(long job, int seq, boolean ok, String error) {
        Writer writer = OPEN.get(job);
        if (writer != null) {
            writer.ack(seq, ok, error);
        }
    }

    /** Клиент игрока отключился: его незакрытые задачи через Axiom уже ничего не доставят. */
    public static void onDisconnect(UUID owner) {
        for (Writer writer : OPEN.values()) {
            if (writer.owner.equals(owner)) {
                writer.fail("клиент игрока отключился и не подтвердил постановку блоков через Axiom");
            }
        }
    }

    /**
     * Один способ поставить задачу через Axiom: копим клетки в пачку (состояния в палитре пачки не
     * повторяются), по лимиту или в конце тика отправляем пакет и ждём подтверждения. Ошибкой считается
     * отказ клиента или его отключение.
     */
    private static final class Writer implements PlacementWriter {
        private final ServerLevel world;
        private final UUID owner;
        private final long job;
        /** Состояния текущего пакета и их номера; {@code stateIndex} — то же по строке состояния. */
        private final List<String> palette = new ArrayList<>();
        private final Map<String, Integer> stateIndex = new HashMap<>();
        /**
         * Тот же номер по самому объекту состояния: состояния блоков в Minecraft интернированы, поэтому
         * {@code IdentityHashMap} промахивается только на новом состоянии палитры — то есть строку состояния
         * с её хешем сериализуем один раз на состояние, а не на клетку.
         */
        private final Map<BlockState, Integer> stateByIdentity = new IdentityHashMap<>();
        /** Клетки текущего пакета: тройки x, y, z; {@code size} — сколько чисел занято, {@code blocks} — клеток. */
        private int[] cells = new int[3 * 1024];
        private int[] states = new int[1024];
        private int size;
        private int blocks;
        /** Сколько клеток задачи уже ушло клиенту; неподтверждённые пакеты — в {@link #waiting}. */
        private int written;
        private int sent;
        private int nextSeq;
        /** Номера отправленных и ещё не подтверждённых пакетов. */
        private final Set<Integer> waiting = new HashSet<>();
        private String failure;

        Writer(ServerLevel world, UUID owner, long job) {
            this.world = world;
            this.owner = owner;
            this.job = job;
        }

        @Override
        public void write(BlockPos pos, BlockState next) {
            if (failure != null) {
                return; // причина уже есть: пакеты гнать поздно, задача всё равно упадёт
            }
            if (blocks >= AxiomBatchPayload.MAX_BLOCKS || palette.size() >= AxiomBatchPayload.MAX_STATES) {
                send(); // палитру тоже нужно держать небольшой: состояния в длинной постройке повторяются
            }
            Integer index = stateByIdentity.get(next);
            if (index == null) {
                String text = BlockStateParser.serialize(next); // сериализация только для нового состояния палитры
                index = stateIndex.get(text);
                if (index == null) {
                    index = palette.size();
                    stateIndex.put(text, index);
                    palette.add(text);
                }
                // равное уже известному, но не то же самое состояние берёт номер из строки: палитра не дробится
                stateByIdentity.put(next, index);
            }
            grow();
            cells[size++] = pos.getX();
            cells[size++] = pos.getY();
            cells[size++] = pos.getZ();
            states[blocks++] = index;
            written++;
        }

        @Override
        public BlockState read(BlockPos pos) {
            return world.getBlockState(pos); // Axiom пишет в тот же мир, но по своей очереди
        }

        @Override
        public void flush() {
            send();
        }

        @Override
        public boolean saturated() {
            return waiting.size() >= MAX_IN_FLIGHT;
        }

        @Override
        public boolean settled() {
            // всё написанное ушло клиенту и всё им подтверждено; пустая задача подтверждена, не отправив ни пакета
            return failure == null && blocks == 0 && written == sent && waiting.isEmpty();
        }

        @Override
        public String failure() {
            return failure;
        }

        @Override
        public void close() {
            OPEN.remove(job, this);
            clearPalette();
            waiting.clear();
            size = 0;
            blocks = 0;
        }

        private void ack(int seq, boolean ok, String error) {
            if (!waiting.remove(seq)) {
                return;
            }
            if (!ok) {
                fail(error == null || error.isBlank() ? "клиент не поставил блоки через Axiom" : error);
            }
        }

        /** Отправка накопленной пачки; пустая пачка — ничего не делаем. */
        private void send() {
            if (blocks == 0) {
                return;
            }
            ServerPlayer player = world.getServer().getPlayerList().getPlayer(owner);
            if (player == null) {
                discard("клиент игрока не в игре: Axiom не может поставить блоки");
                return;
            }
            if (!ServerPlayNetworking.canSend(player, AxiomBatchPayload.TYPE)) {
                discard("клиент не принимает пакеты постановки (нужен мод ANTIs на клиенте)");
                return;
            }
            ServerPlayNetworking.send(player, new AxiomBatchPayload(job, nextSeq, sent + blocks,
                    List.copyOf(palette), Arrays.copyOf(cells, size), Arrays.copyOf(states, blocks)));
            waiting.add(nextSeq);
            nextSeq++;
            sent += blocks;
            clearPalette();
            size = 0;
            blocks = 0;
        }

        /** Пакеты дальше слать бессмысленно: причина уже есть, задача упадёт как FAILED. */
        private void discard(String why) {
            fail(why);
            clearPalette();
            size = 0;
            blocks = 0;
        }

        private void fail(String why) {
            if (failure == null) {
                failure = why;
            }
        }

        /** Палитра относится к одному пакету: в следующем состояния нумеруются заново, поэтому сбрасываются все три индекса. */
        private void clearPalette() {
            palette.clear();
            stateIndex.clear();
            stateByIdentity.clear();
        }

        private void grow() {
            if (size + 3 > cells.length) {
                int target = Math.min(Math.max(size + 3, cells.length * 2), AxiomBatchPayload.MAX_BLOCKS * 3);
                cells = Arrays.copyOf(cells, target);
                states = Arrays.copyOf(states, target / 3);
            }
        }
    }
}
