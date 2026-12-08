package dev.anti.materials;

import dev.anti.core.Role;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BrickFamiliesTest {
    @Test
    void brickVariantFollowsTheFacadeColor() {
        assertEquals("minecraft:bricks", BlockFamilies.brickFor("minecraft:orange_terracotta"));
        assertEquals("minecraft:quartz_bricks", BlockFamilies.brickFor("minecraft:white_concrete"));
        assertEquals("minecraft:polished_blackstone_bricks", BlockFamilies.brickFor("minecraft:black_concrete"));
        assertEquals("minecraft:red_nether_bricks", BlockFamilies.brickFor("minecraft:crimson_planks"));
        assertEquals("minecraft:mud_bricks", BlockFamilies.brickFor("minecraft:dark_oak_planks"));
        assertEquals("minecraft:stone_bricks", BlockFamilies.brickFor("minecraft:light_gray_concrete"));
    }

    @Test
    void paletteDerivesBrickWallFromTheFacadeUnlessSet() {
        Palette p = new Palette("x", Map.of(Role.FACADE_PRIMARY, "minecraft:white_concrete"));
        assertEquals("minecraft:quartz_bricks", p.blockFor(Role.BRICK_WALL));
        Palette q = new Palette("y", Map.of(Role.FACADE_PRIMARY, "minecraft:white_concrete", Role.BRICK_WALL, "minecraft:mud_bricks"));
        assertEquals("minecraft:mud_bricks", q.blockFor(Role.BRICK_WALL));
    }
}
