package dev.anti.net;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * Клиент — серверу: подтверждение по пакету {@link AxiomBatchPayload}. {@code ok=false} означает,
 * что Axiom не поставил блоки, и {@code error} объясняет почему — задача на этом движке падает.
 *
 * @param job id задачи ANTIs
 * @param seq номер подтверждённого пакета (тот же, что в {@link AxiomBatchPayload#seq()})
 */
public record AxiomAckPayload(long job, int seq, boolean ok, String error) implements CustomPacketPayload {
    public static final Type<AxiomAckPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath("anti", "axiom_ack"));
    public static final StreamCodec<RegistryFriendlyByteBuf, AxiomAckPayload> CODEC =
            CustomPacketPayload.codec(AxiomAckPayload::write, AxiomAckPayload::read);

    public static AxiomAckPayload delivered(long job, int seq) {
        return new AxiomAckPayload(job, seq, true, "");
    }

    public static AxiomAckPayload refused(long job, int seq, String error) {
        return new AxiomAckPayload(job, seq, false, error == null ? "" : error);
    }

    /** Регистрация типа пакета; вызывается один раз из общего инициализатора мода (он же на клиенте). */
    public static void register() {
        PayloadTypeRegistry.serverboundPlay().register(TYPE, CODEC);
    }

    private void write(RegistryFriendlyByteBuf buf) {
        buf.writeLong(job);
        buf.writeVarInt(seq);
        buf.writeBoolean(ok);
        buf.writeUtf(error);
    }

    private static AxiomAckPayload read(RegistryFriendlyByteBuf buf) {
        return new AxiomAckPayload(buf.readLong(), buf.readVarInt(), buf.readBoolean(), buf.readUtf());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
