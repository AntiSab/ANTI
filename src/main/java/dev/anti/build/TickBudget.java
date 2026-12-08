package dev.anti.build;

import java.util.UUID;
import java.util.function.LongSupplier;

/**
 * Бюджет одного серверного тика на постановку блоков: раньше было жёстких 1000 блоков за тик,
 * из-за чего дом в 200 000 блоков стоял минутy, хотя тик простаивает. Теперь ограничение по времени
 * ({@code limitNanos} на тик) и только как верхняя страховка — число блоков.
 *
 * <p>Часы подаются извне, чтобы класс можно было проверить без Minecraft.</p>
 */
public final class TickBudget {
    /** Через сколько блоков смотреть на часы: {@code nanoTime()} на каждый блок дороже самой записи. */
    static final int CLOCK_CHECK_EVERY = 64;

    private final long limitNanos;
    private final int maxBlocks;
    private final LongSupplier clock;

    private long startedNanos;
    private int placedThisTick;

    public TickBudget(long limitNanos, int maxBlocks, LongSupplier clock) {
        this.limitNanos = limitNanos;
        this.maxBlocks = maxBlocks;
        this.clock = clock;
        this.startedNanos = clock.getAsLong();
    }

    /** Новый тик: счётчики обнуляются, лимит тот же. */
    public void nextTick() {
        startedNanos = clock.getAsLong();
        placedThisTick = 0;
    }

    /** Сколько блоков ещё можно поставить в этом тике (по часам — верхняя граница, точнее скажет {@link #expired()}). */
    public int remaining() {
        return Math.max(0, maxBlocks - placedThisTick);
    }

    /** Отмечает поставленный блок и отвечает, исчерпан ли бюджет. Часы смотрятся не на каждом блоке. */
    public boolean spentOne() {
        placedThisTick++;
        if (placedThisTick >= maxBlocks) {
            return true;
        }
        return placedThisTick % CLOCK_CHECK_EVERY == 0 && clock.getAsLong() - startedNanos >= limitNanos;
    }

    public int placedThisTick() {
        return placedThisTick;
    }
}
