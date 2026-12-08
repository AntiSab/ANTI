package dev.anti;

import dev.anti.build.BuildManager;
import dev.anti.build.BuiltHouses;
import dev.anti.build.AxiomBridgeHooks;
import dev.anti.net.HouseInfoPayload;
import dev.anti.build.PaletteStore;
import dev.anti.registry.AntiCommands;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class AntiMod implements ModInitializer {
    public static final String MOD_ID = "anti";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    @Override
    public void onInitialize() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
            AntiCommands.register(dispatcher);
        });
        ServerTickEvents.END_SERVER_TICK.register(BuildManager::tick);
        HouseInfoPayload.register();
        // мост к Axiom игрока: типы пакетов массовой постановки и ответы клиента на них
        AxiomBridgeHooks.register();
        // реестр построенных домов живёт в папке мира
        ServerLifecycleEvents.SERVER_STARTED.register(server -> BuiltHouses.load(server.getWorldPath(LevelResource.ROOT)));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> BuiltHouses.unload());
        try {
            PaletteStore.reload();
        } catch (RuntimeException e) {
            LOGGER.error("Не удалось загрузить палитры", e);
        }
        LOGGER.info("ANTI загружен");
    }
}
