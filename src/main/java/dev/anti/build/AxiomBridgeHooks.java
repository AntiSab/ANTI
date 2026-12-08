package dev.anti.build;

import dev.anti.net.AxiomAckPayload;
import dev.anti.net.AxiomBatchPayload;
import dev.anti.net.EngineAnnouncePayload;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;

/**
 * Серверная половина моста к Axiom игрока: типы пакетов постановки, приём того, какие движки есть у клиента
 * (это учитывает выбор движка), и подтверждений доставки. Отключение клиента закрывает его задачи через Axiom.
 */
public final class AxiomBridgeHooks {
    private AxiomBridgeHooks() {}

    /** Регистрация типов пакетов и приёмников; вызывается один раз из {@code AntiMod}. */
    public static void register() {
        EngineAnnouncePayload.register();
        AxiomAckPayload.register();
        AxiomBatchPayload.register();

        ServerPlayNetworking.registerGlobalReceiver(EngineAnnouncePayload.TYPE,
                (payload, context) -> PlacementEngines.announce(context.player().getUUID(), payload.engine()));
        ServerPlayNetworking.registerGlobalReceiver(AxiomAckPayload.TYPE,
                (payload, context) -> AxiomEngine.onAck(payload.job(), payload.seq(), payload.ok(), payload.error()));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            ServerPlayer player = handler.getPlayer();
            if (player == null) {
                return;
            }
            // клиент ушёл: его задачи через Axiom уже не доставятся, а движок недоступен, пока он не сообщит заново
            AxiomEngine.onDisconnect(player.getUUID());
            PlacementEngines.forget(player.getUUID());
        });
    }
}
