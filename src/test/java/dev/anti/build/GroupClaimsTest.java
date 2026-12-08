package dev.anti.build;

import dev.anti.core.BlockOp;
import dev.anti.core.Facing;
import dev.anti.core.Pos;
import dev.anti.core.Role;
import dev.anti.core.Variant;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Части квартала: земляные работы одной части не ложатся в столбцы блоков другой. */
class GroupClaimsTest {
    private static BlockOp at(int x, int y, int z, Role role) {
        return new BlockOp(new Pos(x, y, z), role, Facing.NORTH, Variant.NONE);
    }

    @Test
    void worksOfOnePartAreForeignInAnotherPartsColumns() {
        UUID player = UUID.randomUUID();
        BuildGroup group = new BuildGroup(7, 2);
        GroupClaims.received(player, group);
        assertFalse(GroupClaims.complete(player, group), "пришла одна команда из двух");
        // перекрёсток: плита x 0..4, откос на x = 5 (земляные работы)
        BlockOp slope = at(5, 64, 0, Role.YARD_GRASS);
        int junction = GroupClaims.claim(player, group,
                List.of(at(0, 63, 0, Role.FURNITURE), at(4, 63, 0, Role.FURNITURE), slope), Set.of(slope.pos()));
        GroupClaims.received(player, group);
        // дорога: полотно x 5..9
        int road = GroupClaims.claim(player, group, List.of(at(5, 62, 0, Role.FURNITURE), at(9, 62, 0, Role.FURNITURE)), Set.of());
        assertTrue(GroupClaims.complete(player, group));
        assertTrue(GroupClaims.foreign(player, group, junction, 5, 0), "откос перекрёстка лёг бы на дорогу");
        assertFalse(GroupClaims.foreign(player, group, road, 5, 0), "в своих столбцах дорога работает");
        assertFalse(GroupClaims.foreign(player, group, junction, 20, 0), "за кварталом откос ставится");
        GroupClaims.release(player, group);
        assertFalse(GroupClaims.foreign(player, group, junction, 5, 0));
    }

    @Test
    void terrainFitReportsItsEarthworks() {
        TerrainFit.Probe low = new TerrainFit.Probe() {
            public boolean hollow(int x, int y, int z) { return y > 60; }
            public boolean natural(int x, int y, int z) { return y <= 60; }
            public boolean ground(int x, int y, int z) { return y <= 60; }
            public boolean isOutsideBuildHeight(int y) { return y < -64 || y > 319; }
        };
        List<BlockOp> plate = List.of(at(0, 64, 0, Role.FURNITURE), at(1, 64, 0, Role.FURNITURE));
        // у плиты есть вход (как у дома): она стоит на своём уровне, а не идёт за землёй, как дорога
        TerrainFit.Fitted fitted = TerrainFit.apply(low, plate, List.of(), 64, new Pos(0, 65, -1), Facing.NORTH, false);
        assertTrue(fitted.works().contains(new Pos(0, 63, 0)), "подсыпка под плитой — земляные работы");
        assertFalse(fitted.works().contains(new Pos(0, 64, 0)), "сама плита — не земляные работы");
    }
}
