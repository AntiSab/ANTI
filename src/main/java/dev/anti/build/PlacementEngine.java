package dev.anti.build;

import java.util.UUID;

import net.minecraft.server.level.ServerLevel;

/**
 * Движок постановки блоков: ANTIs умеет ставить постройку сам, а если рядом Axiom или WorldEdit —
 * отдаёт массовую запись им (см. {@link PlacementEngines} и ADR-0003).
 *
 * <p>Классы самого движка должны грузиться лениво: сам движок-адаптер существует всегда и обязан
 * отвечать «недоступен», когда чужого мода нет в классе загрузчика.</p>
 */
public interface PlacementEngine {
    /** Имя для команды {@code /anti engine} и для сообщений в чат. */
    String id();

    /** Меньше — выше приоритет (Axiom главный). */
    int priority();

    /**
     * Почему движок не годится для этой постройки, или null, если годится.
     * Проверка не должна грузить классы чужого мода.
     */
    String unavailable(ServerLevel world, UUID owner);

    /** Открывает запись для задачи; вызывается на серверном потоке один раз на задачу. */
    PlacementWriter open(ServerLevel world, UUID owner);
}
