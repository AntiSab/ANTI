package dev.anti.net;

import java.util.ArrayList;
import java.util.List;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * Сервер — клиенту: очередная пачка клеток постройки, которые должен поставить Axiom игрока
 * (см. {@code AxiomEngine}). {@code cells} — абсолютные координаты, тройки (x, y, z) подряд;
 * состояние i-й клетки — {@code palette[states[i]]}, состояние в строке {@code BlockStateParser.serialize}
 * (та же запись, что в схемах). Состояния в палитре не повторяются: у здания их десятки, поэтому
 * пакет остаётся маленьким даже на большую постройку.
 *
 * @param job id задачи ANTIs, от имени которой идут пакеты
 * @param seq номер пакета в задаче, начиная с нуля; по нему клиент отвечает подтверждением
 * @param total сколько клеток этой задачи отправлено всего, включая этот пакет
 */
public record AxiomBatchPayload(long job, int seq, int total, List<String> palette, int[] cells, int[] states)
        implements CustomPacketPayload {
    /** Больше этого числа блоков в один пакет не кладём: больше — смысла нет, а клиенту удобнее частями. */
    public static final int MAX_BLOCKS = 16_384;
    /** Больше этого числа состояний в пачку не берём: палитра тоже должна оставаться небольшой. */
    public static final int MAX_STATES = 4_096;

    public static final Type<AxiomBatchPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath("anti", "axiom_batch"));
    public static final StreamCodec<RegistryFriendlyByteBuf, AxiomBatchPayload> CODEC =
            CustomPacketPayload.codec(AxiomBatchPayload::write, AxiomBatchPayload::read);

    /** Число клеток в пакете. */
    public int blocks() {
        return cells.length / 3;
    }

    /** Регистрация типа пакета; вызывается один раз из общего инициализатора мода (он же на клиенте). */
    public static void register() {
        PayloadTypeRegistry.clientboundPlay().register(TYPE, CODEC);
    }

    private void write(RegistryFriendlyByteBuf buf) {
        buf.writeLong(job);
        buf.writeVarInt(seq);
        buf.writeVarInt(total);
        buf.writeVarInt(palette.size());
        for (String state : palette) {
            buf.writeUtf(state);
        }
        buf.writeVarIntArray(cells);
        buf.writeVarIntArray(states);
    }

    private static AxiomBatchPayload read(RegistryFriendlyByteBuf buf) {
        long job = buf.readLong();
        int seq = buf.readVarInt();
        int total = buf.readVarInt();
        int n = buf.readVarInt();
        List<String> palette = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            palette.add(buf.readUtf());
        }
        return new AxiomBatchPayload(job, seq, total, List.copyOf(palette), buf.readVarIntArray(), buf.readVarIntArray());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
