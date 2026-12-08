package dev.anti.build;

import java.util.UUID;

import dev.anti.net.EngineAnnouncePayload;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Выбор движка постановки: Axiom главный, но только когда клиент сказал, что он есть и что это не
 * сетевая игра (ADR-0003).
 */
class PlacementEnginesTest {
    /** У каждого теста свой игрок: реестр движков общий и переписать его чужим игроком нельзя. */
    private static UUID player() {
        return UUID.randomUUID();
    }

    @Test
    void axiomIsChosenWhenTheClientHasIt() {
        UUID owner = player();
        PlacementEngines.announce(owner, EngineAnnouncePayload.AXIOM);
        assertEquals("axiom", PlacementEngines.pick(null, owner).id());
    }

    @Test
    void axiomIsNotChosenWithoutTheClientAnnounce() {
        UUID owner = player();
        PlacementEngines.override(owner, "axiom");
        PlacementEngines.EngineUnavailable e =
                assertThrows(PlacementEngines.EngineUnavailable.class, () -> PlacementEngines.pick(null, owner));
        assertTrue(e.getMessage().contains("не сообщил"), e.getMessage());
    }

    /** Axiom пишет в клиентский мир: в сетевой игре он разошёлся бы с сервером, и постройка бы поехала. */
    @Test
    void axiomInMultiplayerIsRefused() {
        UUID owner = player();
        PlacementEngines.announce(owner, EngineAnnouncePayload.AXIOM_MP);
        PlacementEngines.override(owner, "axiom");
        PlacementEngines.EngineUnavailable e =
                assertThrows(PlacementEngines.EngineUnavailable.class, () -> PlacementEngines.pick(null, owner));
        assertTrue(e.getMessage().contains("разошёлся"), e.getMessage());
    }

    @Test
    void withoutAxiomTheClientsChoiceIsVanilla() {
        UUID owner = player();
        PlacementEngines.announce(owner, EngineAnnouncePayload.NONE);
        // WorldEdit на тестовом сервере не стоит, поэтому остаётся свой путь
        assertEquals("vanilla", PlacementEngines.pick(null, owner).id());
    }

    /** Назначение руками действует, пока оно есть, и снимается автомату. */
    @Test
    void manualChoiceOverridesPriorityAndAutoReturnsIt() {
        UUID owner = player();
        PlacementEngines.announce(owner, EngineAnnouncePayload.AXIOM);
        PlacementEngines.override(owner, "Vanilla");
        assertEquals("vanilla", PlacementEngines.pick(null, owner).id());
        assertEquals("vanilla", PlacementEngines.override(owner));
        PlacementEngines.override(owner, "auto");
        assertEquals("auto", PlacementEngines.override(owner));
        assertEquals("axiom", PlacementEngines.pick(null, owner).id());
    }

    /** Отключение клиента стирает и его объявление, и его назначение: чужой движок новому игроку не наследуется. */
    @Test
    void forgetClearsBothChoiceAndAnnounce() {
        UUID owner = player();
        PlacementEngines.announce(owner, EngineAnnouncePayload.AXIOM);
        PlacementEngines.override(owner, "axiom");
        PlacementEngines.forget(owner);
        assertNull(PlacementEngines.announced(owner));
        assertEquals("auto", PlacementEngines.override(owner));
    }
}
