package dev.anti.build;

import java.util.Arrays;
import java.util.UUID;

import com.sk89q.worldedit.EditSession;
import com.sk89q.worldedit.WorldEdit;
import com.sk89q.worldedit.fabric.FabricAdapter;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.util.SideEffect;
import com.sk89q.worldedit.util.SideEffectSet;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Постановка постройки средствами WorldEdit: {@code smartSetBlock} кладёт клетки в буфер сессии, а
 * {@code ChunkBatchingExtent} отдаёт их в мир собранными по чанкам пачками. Пачка должна быть крупной:
 * каждый сброс буфера проходит по всей цепочке оболочек сессии, поэтому мелкие пачки выходят дороже
 * обычной постановки. Замер на MC 26.3, выделенный сервер, 64 000 блоков в неисписанной области,
 * бюджет тика 4 мс: {@link VanillaEngine} 8 500–14 400 блоков/с, пачки 16 384 — 17 300–23 300,
 * 32 768 — 23 700, 65 536 — 31 200; сброс одной пачкой в конце задачи (131 072) — 24 200 и один
 * длинный тик. Медленнее своего пути этот движок не был нигде, но в мире, где чанки области уже
 * сохранялись, разница схлопывается к нулю — там решает сохранение чанков, а не запись блока (ADR-0003).
 * Доступен, когда WorldEdit стоит на сервере; выбор движка — в {@link PlacementEngines}.
 *
 * <p>Пока пачка не сброшена, её клетки видит только сессия: {@link #read} читает через неё, чтобы
 * задача не поставила саму себя дважды. Отмена постройки сначала сбрасывает буфер — иначе откат
 * не увидел бы то, что уже поставлено.</p>
 *
 * <p>Класс намеренно не ссылается на классы WorldEdit в полях и сигнатурах метода {@code unavailable}:
 * они должны грузиться только после того, как мод найден.</p>
 */
public final class WorldEditEngine implements PlacementEngine {
    /**
     * Сколько клеток копится в буфере сессии, прежде чем уйти в мир. Мелкие пачки выходят дороже
     * обычной постановки: каждый сброс проходит по всей цепочке оболочек сессии (замер — в javadoc
     * класса). 0 — сбрасывать только в конце задачи.
     */
    private static final int FLUSH_BLOCKS = 32_768;

    @Override
    public String id() {
        return "worldedit";
    }

    @Override
    public int priority() {
        return 10;
    }

    @Override
    public String unavailable(ServerLevel world, UUID owner) {
        return FabricLoader.getInstance().isModLoaded("worldedit") ? null : "WorldEdit не установлен на сервере";
    }

    @Override
    public PlacementWriter open(ServerLevel world, UUID owner) {
        return new Session(world, owner, FLUSH_BLOCKS);
    }

    /** Одна сессия WorldEdit на задачу: буфер копится пачками, сессия закрывается вместе с задачей. */
    private static final class Session implements PlacementWriter {
        private final ServerLevel level;
        private final FabricAdapter adapter = FabricAdapter.get();
        private final EditSession edit;
        private final int flushBlocks;
        /** Что мы сами поставили и ещё не сбросили в мир: по этому же читает {@link #read}. */
        private final PendingCells pendingWrites = new PendingCells();
        private int pending;

        Session(ServerLevel level, UUID owner, int flushBlocks) {
            this.level = level;
            this.flushBlocks = flushBlocks;
            ServerPlayer player = level.getServer().getPlayerList().getPlayer(owner);
            // лимита на число блоков нет: очередь построек и бюджет тика считаются в BuildManager и BuildJob;
            // соседи и onPlace не вызываются (как в UPDATE_CLIENTS), но свет, сети и POI — как обычно
            this.edit = WorldEdit.getInstance().newEditSessionBuilder()
                    .world(adapter.fromNativeWorld(level))
                    .actor(player == null ? null : adapter.fromNativePlayer(player))
                    .maxBlocks(-1)
                    .build();
            this.edit.setBlockChangeLimit(-1);
            this.edit.setSideEffectApplier(SideEffectSet.defaults()
                    .with(SideEffect.NEIGHBORS, SideEffect.State.OFF)
                    .with(SideEffect.UPDATE, SideEffect.State.OFF));
        }

        @Override
        public void write(BlockPos pos, BlockState next) {
            // позицию не переиспользуем: BlockVector3 неизменяемый (поля final), а оболочки сессии помнят
            // последнюю позицию и сверяют её по equals (LastAccessExtentCache) — один изменяемый экземпляр
            // на все клетки отдал бы читателю чужой блок, поэтому на каждую клетку он свой
            edit.smartSetBlock(BlockVector3.at(pos.getX(), pos.getY(), pos.getZ()),
                    adapter.fromNativeBlockState(next));
            pendingWrites.put(pos.asLong(), next);
            pending++;
            if (flushBlocks > 0 && pending >= flushBlocks) {
                flush();
            }
        }

        @Override
        public BlockState read(BlockPos pos) {
            BlockState buffered = pendingWrites.get(pos.asLong());
            // своё из буфера дешевле помнить: обход цепочки оболочек сессии стоит дороже, чем сама запись
            if (buffered != null) {
                return buffered;
            }
            return level.getBlockState(pos);
        }

        @Override
        public void flush() {
            if (pending > 0) {
                edit.flushSession();
                pending = 0;
                pendingWrites.clear(); // всё уже в мире
            }
        }

        @Override
        public void close() {
            flush();
            edit.close();
        }

        /**
         * Клетки пачки по ключу {@code pos.asLong()}: {@code HashMap<Long, BlockState>} боксит ключ и на
         * запись, и на чтение, а это заметная доля мусора плана, поэтому открытая адресация без аллокаций на
         * клетку. Пустая ячейка — {@code states[i] == null}; удалений здесь нет, после сброса пачки таблица
         * очищается целиком и переиспользуется под следующую.
         */
        private static final class PendingCells {
            private long[] keys = new long[16]; // степень две: маска вместо деления; пачка дорастает удвоением
            private BlockState[] states = new BlockState[16];
            private int used;

            BlockState get(long key) {
                BlockState[] table = states;
                int mask = table.length - 1;
                for (int i = hash(key) & mask; table[i] != null; i = (i + 1) & mask) {
                    if (keys[i] == key) {
                        return table[i];
                    }
                }
                return null;
            }

            void put(long key, BlockState state) {
                if (state == null) {
                    return; // пустой клетки в буфере не бывает, а null — признак свободной ячейки
                }
                if (used * 4 >= states.length * 3) {
                    grow();
                }
                BlockState[] table = states;
                int mask = table.length - 1;
                for (int i = hash(key) & mask;; i = (i + 1) & mask) {
                    if (table[i] == null) {
                        keys[i] = key;
                        table[i] = state;
                        used++;
                        return;
                    }
                    if (keys[i] == key) {
                        table[i] = state; // клетка поставлена дважды до сброса пачки
                        return;
                    }
                }
            }

            void clear() {
                Arrays.fill(states, null);
                used = 0;
            }

            private void grow() {
                long[] oldKeys = keys;
                BlockState[] oldStates = states;
                keys = new long[oldKeys.length << 1];
                states = new BlockState[oldKeys.length << 1];
                used = 0;
                for (int i = 0; i < oldStates.length; i++) {
                    if (oldStates[i] != null) {
                        put(oldKeys[i], oldStates[i]);
                    }
                }
            }

            /** Младшие биты {@code asLong()} — координата x, поэтому ключ сначала перемешивается множителем. */
            private static int hash(long key) {
                long h = key * 0x9E3779B97F4A7C15L;
                return (int) (h ^ (h >>> 32));
            }
        }
    }
}
