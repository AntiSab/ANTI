package dev.anti.build;

import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Свой путь постановки: обычная {@link ServerLevel#setBlock} с {@link #FLAGS} — соседи блок не
 * пересчитывают, но клиент получает изменение. Используется, когда рядом нет ни Axiom, ни WorldEdit,
 * и всегда для отмены постройки.
 */
public final class VanillaEngine implements PlacementEngine {
    /**
     * Дроп и сайд-эффекты block-сущностей подавлены — тот же набор, что при сносе дома
     * ({@link HouseRemoval}): постройка ставит и снимает клетки пачками, а откат не должен будить
     * раздатчики и рассыпать содержимое сундуков по всему зданию.
     */
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_SUPPRESS_DROPS
            | Block.UPDATE_SKIP_BLOCK_ENTITY_SIDEEFFECTS;

    @Override
    public String id() {
        return "vanilla";
    }

    @Override
    public int priority() {
        return 100;
    }

    @Override
    public String unavailable(ServerLevel world, UUID owner) {
        return null; // доступен всегда
    }

    @Override
    public PlacementWriter open(ServerLevel world, UUID owner) {
        return new PlacementWriter() {
            @Override
            public void write(BlockPos pos, BlockState next) {
                world.setBlock(pos, next, FLAGS);
            }

            @Override
            public BlockState read(BlockPos pos) {
                return world.getBlockState(pos);
            }
        };
    }
}
