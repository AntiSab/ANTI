package dev.anti.client;

import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.ServiceLoader;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.moulberry.axiomclientapi.regions.BlockRegion;
import com.moulberry.axiomclientapi.service.RegionProvider;
import com.moulberry.axiomclientapi.service.ToolService;
import dev.anti.AntiMod;
import dev.anti.net.AxiomAckPayload;
import dev.anti.net.AxiomBatchPayload;
import dev.anti.net.EngineAnnouncePayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Клиентская половина моста к Axiom: сообщает серверу, какие движки тут есть, и по его команде ставит
 * пачки блоков средствами Axiom ({@code ToolService.pushBlockRegionChange}) — то есть в мир пишет Axiom,
 * а ANTIs только получает клетки и подтверждает доставку.
 *
 * <p>Ссылки на классы Axiom спрятаны во вложенном {@link Api}: он грузится лишь после того, как мод найден,
 * поэтому без Axiom классы API не загрузятся никогда.</p>
 */
public final class AxiomBridge {
    private static final boolean AXIOM_LOADED = FabricLoader.getInstance().isModLoaded("axiom");

    private AxiomBridge() {}

    /** Регистрация приёмника пачек и объявления о движках при входе в игру. */
    public static void register() {
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) ->
                ClientPlayNetworking.send(new EngineAnnouncePayload(announce())));
        ClientPlayNetworking.registerGlobalReceiver(AxiomBatchPayload.TYPE,
                (payload, context) -> context.client().execute(() -> push(context.client(), payload)));
    }

    /** Что сообщить серверу про движки этого клиента. */
    public static String announce() {
        if (!AXIOM_LOADED) {
            return EngineAnnouncePayload.NONE;
        }
        // Axiom пишет в тот мир, что открыт у клиента: в сетевой игре такая постановка разойдётся с сервером
        return Minecraft.getInstance().getSingleplayerServer() != null
                ? EngineAnnouncePayload.AXIOM
                : EngineAnnouncePayload.AXIOM_MP;
    }

    /** Ставит пачку блоков Axiom и отвечает серверу подтверждением (или отказом с причиной). */
    private static void push(Minecraft client, AxiomBatchPayload batch) {
        try {
            Api.push(client, batch);
            ClientPlayNetworking.send(AxiomAckPayload.delivered(batch.job(), batch.seq()));
        } catch (Throwable e) {
            String why = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            AntiMod.LOGGER.warn("Axiom не поставил блоки ANTIs (задача {}, пакет {})", batch.job(), batch.seq(), e);
            ClientPlayNetworking.send(AxiomAckPayload.refused(batch.job(), batch.seq(), why));
        }
    }

    /** Единственное место ANTIs, ссылающееся на классы Axiom; сервисы мод публикует через META-INF/services. */
    private static final class Api {
        private static final ToolService TOOLS = service(ToolService.class);
        private static final RegionProvider REGIONS = service(RegionProvider.class);

        /** Пачка клеток в мире: регион уходит в конвейер записи Axiom и в историю отмены игрока. */
        static void push(Minecraft client, AxiomBatchPayload batch) {
            if (client.level == null) {
                throw new IllegalStateException("клиентский мир не загружен");
            }
            List<String> palette = batch.palette();
            int[] cells = batch.cells();
            int[] states = batch.states();
            if (states.length * 3 != cells.length || palette.isEmpty()) {
                throw new IllegalArgumentException("пакет побит: состояний " + palette.size()
                        + ", координат " + cells.length + ", ссылок " + states.length);
            }
            BlockRegion region = REGIONS.createBlock();
            BlockState[] parsed = new BlockState[palette.size()]; // одно состояние за пакет парсится один раз
            for (int i = 0, n = states.length; i < n; i++) {
                int which = states[i];
                BlockState state = which < parsed.length ? parsed[which] : null;
                if (state == null) {
                    if (which < 0 || which >= parsed.length) {
                        throw new IllegalArgumentException("пакет побит: номер состояния " + which
                                + " вне палитры " + parsed.length);
                    }
                    state = parse(palette.get(which));
                    parsed[which] = state;
                }
                int base = 3 * i;
                region.addBlock(cells[base], cells[base + 1], cells[base + 2], state);
            }
            TOOLS.pushBlockRegionChange(region);
        }

        private static BlockState parse(String text) {
            try {
                return BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK, text, false).blockState();
            } catch (CommandSyntaxException e) {
                throw new IllegalArgumentException("состояние «" + text + "» не разобрано: " + e.getMessage(), e);
            }
        }

        private static <T> T service(Class<T> type) {
            Iterator<T> found = ServiceLoader.load(type, type.getClassLoader()).iterator();
            if (!found.hasNext()) {
                throw new IllegalStateException("Axiom не опубликовал сервис " + type.getSimpleName());
            }
            return found.next();
        }
    }
}
