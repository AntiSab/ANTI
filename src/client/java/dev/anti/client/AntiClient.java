package dev.anti.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.client.KeyMapping;
import dev.anti.net.HouseInfoPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionResult;
import com.mojang.blaze3d.platform.InputConstants;

/**
 * Клиентская часть: клавиша K открывает меню строителя, стрелки и остальные клавиши управляют голограммой;
 * F8 включает редактор готовых построек: клик выделяет дом, его тянут мышью за стрелки-ручки.
 */
public final class AntiClient implements ClientModInitializer {
    /** Категория в списке управления;регистрируется ровно один раз. */
    private static final KeyMapping.Category CATEGORY =
            KeyMapping.Category.register(Identifier.fromNamespaceAndPath("anti", "category"));
    @Override
    public void onInitializeClient() {
        KeyMapping openMenu = key("menu", InputConstants.KEY_K);
        KeyMapping forward = key("hologram.forward", InputConstants.KEY_UP);
        KeyMapping back = key("hologram.back", InputConstants.KEY_DOWN);
        KeyMapping left = key("hologram.left", InputConstants.KEY_LEFT);
        KeyMapping right = key("hologram.right", InputConstants.KEY_RIGHT);
        KeyMapping up = key("hologram.up", InputConstants.KEY_PAGEUP);
        KeyMapping down = key("hologram.down", InputConstants.KEY_PAGEDOWN);
        KeyMapping turn = key("hologram.rotate", InputConstants.KEY_R);
        KeyMapping build = key("hologram.build", InputConstants.KEY_RETURN);
        KeyMapping remove = key("hologram.remove", InputConstants.KEY_DELETE);
        KeyMapping next = key("hologram.next", InputConstants.KEY_N);
        KeyMapping snap = key("hologram.snap", InputConstants.KEY_G);
        KeyMapping editor = key("edit", InputConstants.KEY_F8);
        KeyMapping house = key("edit.house", InputConstants.KEY_H);
        KeyMapping regen = key("hologram.regen", InputConstants.KEY_J);
        KeyMapping traffic = key("edit.traffic", InputConstants.KEY_V);
        KeyMapping detail = key("hologram.detail", InputConstants.KEY_B);
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            dev.anti.lang.Lang.setGameLanguage(client.getLanguageManager().getSelected());
            while (openMenu.consumeClick()) {
                if (client.screen == null && client.player != null) {
                    client.setScreen(new BuilderScreen());
                }
            }
            while (editor.consumeClick()) {
                EditMode.toggle(client);
            }
            while (house.consumeClick()) {
                EditMode.selectHouse(client);
            }
            while (detail.consumeClick()) {
                Holograms.cycleDetail(client); // и в редакторе: превью перестройки — такая же голограмма
            }
            while (traffic.consumeClick()) {
                EditMode.toggleTraffic(client); // вне редактора V ничего не делает
            }
            if (EditMode.on()) {
                // в редакторе дом тянут мышью за стрелки, клавиши голограмм ждут
                EditMode.tick(client);
                while (remove.consumeClick()) {
                    EditMode.clear(client);
                }
                while (turn.consumeClick()) {
                    EditMode.nextTool(client); // R в редакторе — следующий инструмент
                }
                for (KeyMapping idle : new KeyMapping[] {forward, back, left, right, up, down, next, snap, build, regen}) {
                    while (idle.consumeClick()) {
                        // нажатия голограмм в редакторе не копятся до его выключения
                    }
                }
                return;
            }
            boolean fast = client.options.keySprint.isDown();
            // Shift — весь квартал активной части (у схемы вне квартала Shift+Enter/Delete — все схемы);
            // Alt не годится: Alt+стрелки перехватывают сочетания Windows
            while (forward.consumeClick()) {
                Holograms.move(client, 1, 0, 0, fast);
            }
            while (back.consumeClick()) {
                Holograms.move(client, -1, 0, 0, fast);
            }
            while (right.consumeClick()) {
                Holograms.move(client, 0, 1, 0, fast);
            }
            while (left.consumeClick()) {
                Holograms.move(client, 0, -1, 0, fast);
            }
            while (up.consumeClick()) {
                Holograms.move(client, 0, 0, 1, fast);
            }
            while (down.consumeClick()) {
                Holograms.move(client, 0, 0, -1, fast);
            }
            while (turn.consumeClick()) {
                Holograms.turn(client);
            }
            while (regen.consumeClick()) {
                Holograms.regenerate(client);
            }
            while (next.consumeClick()) {
                if (!Holograms.pick(client)) {
                    Holograms.cycle(client);
                }
            }
            while (snap.consumeClick()) {
                Holograms.toggleSnap(client);
            }
            while (build.consumeClick()) {
                Holograms.build(client, client.hasShiftDown());
            }
            while (remove.consumeClick()) {
                Holograms.remove(client, client.hasShiftDown());
            }
        });
        WorldRenderEvents.AFTER_ENTITIES.register(Holograms::render);
        WorldRenderEvents.AFTER_ENTITIES.register(EditMode::render);
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("anti", "editor_tools"), (graphics, tick) -> EditMode.hud(graphics));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            Holograms.clear();
            EditMode.reset();
        });
        // в редакторе ЛКМ и ПКМ по блоку отмечают углы, а не ломают и не ставят (на стороне клиента: пакет не уходит)
        AttackBlockCallback.EVENT.register((player, level, hand, pos, direction) ->
                level.isClientSide() && EditMode.on() ? EditMode.click() : InteractionResult.PASS);
        UseBlockCallback.EVENT.register((player, level, hand, hit) ->
                level.isClientSide() && EditMode.on() ? EditMode.click() : InteractionResult.PASS);
        // сервер отвечает, какой дом выделен (и сообщает о перестроенном)
        ClientPlayNetworking.registerGlobalReceiver(HouseInfoPayload.TYPE,
                (payload, context) -> context.client().execute(() -> EditMode.onHouse(context.client(), payload)));
        // клиент сообщает серверу про движки и по его команде ставит блоки через Axiom
        AxiomBridge.register();
        // в ANTI тип мира «Город» ведёт на страницу мода в Telegram
    }

    private static KeyMapping key(String name, int code) {
        return KeyBindingHelper.registerKeyBinding(new KeyMapping("key.anti." + name, code, CATEGORY));
    }
}
