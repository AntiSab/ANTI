package dev.anti.net;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Тип пакета создаётся при загрузке мода: неверный id роняет игру ещё в лаунчере. */
class HouseInfoPayloadTest {
    @Test
    void typeIdIsInTheModNamespace() {
        assertEquals("anti:house_info", HouseInfoPayload.TYPE.id().toString());
    }
}
