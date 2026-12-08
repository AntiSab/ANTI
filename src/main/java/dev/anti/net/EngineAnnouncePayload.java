package dev.anti.net;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * Клиент — серверу: какие движки массовой постановки блоков у этого клиента (сообщается при входе в игру).
 * Значения: {@link #AXIOM} — мод стоит и игра одиночная/локальная, {@link #AXIOM_MP} — мод стоит, но игра
 * сетевая, {@link #NONE} — мода нет. Без сообщения сервер не знает, можно ли отдавать постановку Axiom
 * (см. {@code PlacementEngines#announce}).
 */
public record EngineAnnouncePayload(String engine) implements CustomPacketPayload {
    public static final String AXIOM = "axiom";
    public static final String AXIOM_MP = "axiom-mp";
    public static final String NONE = "none";

    public static final Type<EngineAnnouncePayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath("anti", "engine_announce"));
    public static final StreamCodec<RegistryFriendlyByteBuf, EngineAnnouncePayload> CODEC =
            CustomPacketPayload.codec(EngineAnnouncePayload::write, EngineAnnouncePayload::read);

    /** Регистрация типа пакета; вызывается один раз из общего инициализатора мода (он же на клиенте). */
    public static void register() {
        PayloadTypeRegistry.serverboundPlay().register(TYPE, CODEC);
    }

    private void write(RegistryFriendlyByteBuf buf) {
        buf.writeUtf(engine);
    }

    private static EngineAnnouncePayload read(RegistryFriendlyByteBuf buf) {
        return new EngineAnnouncePayload(buf.readUtf());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
