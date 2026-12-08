package dev.anti.build;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Один способ поставить клетки постройки в мир. Выбирается на всю задачу ({@link BuildJob});
 * свойства движков разные, поэтому у движка спрашивают только «запиши клетку» и «всё ли доставлено».
 *
 * <p>Пишут движки всегда на серверном потоке ({@link BuildJob#tick}); асинхронность допускается
 * внутри (Axiom доставляет батчи на клиент), но тогда {@link #settled()} остаётся ложью, пока
 * доставка не закончится.</p>
 */
public interface PlacementWriter extends AutoCloseable {
    /** Ставит состояние в клетку. Прежние состояния задачи не интересуют: их снимает {@link BuildJob}. */
    void write(BlockPos pos, BlockState next);

    /**
     * Состояние клетки так, как его видит этот движок: у движков с буфером ({@link WorldEditEngine})
     * только что поставленная клетка в мире появляется не сразу, а задача обязана видеть то, что
     * поставила, — иначе она поставит клетку дважды и снимет не то состояние.
     */
    BlockState read(BlockPos pos);

    /** Конец тика: сбросить буферы так, чтобы написанное стало видно в мире. */
    default void flush() {}

    /** true, когда движок просит паузу: он не успевает принимать клетки (ждёт подтверждений, буферы полны). */
    default boolean saturated() {
        return false;
    }

    /** true, когда всё записанное уже лежит в мире. Ложь у движков с отложенной доставкой (Axiom). */
    default boolean settled() {
        return true;
    }

    /** Почему движок не смог поставить блоки, или null, если ошибки нет. Прерывает задачу как FAILED. */
    default String failure() {
        return null;
    }

    @Override
    default void close() {}
}
