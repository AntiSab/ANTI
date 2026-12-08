package dev.anti.net;

import dev.anti.build.BuiltHouses;
import dev.anti.core.Pos;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;

/**
 * Сервер — клиенту: дом из реестра для редактора F8 (ответ на /anti house x y z и сообщение о готовой постройке).
 * id ≤ 0 — в клетке нет дома из реестра (построен до реестра или не модом).
 */
public record HouseInfoPayload(int id, String command, String at, Pos min, Pos max) implements CustomPacketPayload {
    // createType сам дописывает пространство имён minecraft:, поэтому id мода задаётся полностью
    public static final Type<HouseInfoPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath("anti", "house_info"));
    public static final StreamCodec<RegistryFriendlyByteBuf, HouseInfoPayload> CODEC = CustomPacketPayload.codec(HouseInfoPayload::write, HouseInfoPayload::read);

    public static HouseInfoPayload none(Pos at) {
        return new HouseInfoPayload(0, "", "", at, at);
    }

    public static HouseInfoPayload of(BuiltHouses.Entry e) {
        return new HouseInfoPayload(e.id(), e.command(), e.at(), e.min(), e.max());
    }

    /** Регистрация типа пакета; вызывается один раз из общего инициализатора мода. */
    public static void register() {
        PayloadTypeRegistry.clientboundPlay().register(TYPE, CODEC);
    }

    public static void send(ServerPlayer player, BuiltHouses.Entry e) {
        send(player, of(e));
    }

    public static void send(ServerPlayer player, HouseInfoPayload payload) {
        if (ServerPlayNetworking.canSend(player, TYPE)) {
            ServerPlayNetworking.send(player, payload);
        }
    }

    private void write(RegistryFriendlyByteBuf buf) {
        buf.writeVarInt(id);
        buf.writeUtf(command);
        buf.writeUtf(at);
        writePos(buf, min);
        writePos(buf, max);
    }

    private static HouseInfoPayload read(RegistryFriendlyByteBuf buf) {
        return new HouseInfoPayload(buf.readVarInt(), buf.readUtf(), buf.readUtf(), readPos(buf), readPos(buf));
    }

    private static void writePos(RegistryFriendlyByteBuf buf, Pos p) {
        buf.writeVarInt(p.x());
        buf.writeVarInt(p.y());
        buf.writeVarInt(p.z());
    }

    private static Pos readPos(RegistryFriendlyByteBuf buf) {
        return new Pos(buf.readVarInt(), buf.readVarInt(), buf.readVarInt());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
