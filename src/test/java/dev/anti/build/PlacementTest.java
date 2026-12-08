package dev.anti.build;

import dev.anti.core.BlockOp;
import dev.anti.core.BuildingPlan;
import dev.anti.core.Facing;
import dev.anti.core.Pos;
import dev.anti.core.Role;
import dev.anti.core.Variant;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Место голограммы и постройки: один расчёт на клиенте и на сервере. */
class PlacementTest {
    /** Дом 5×3×4, вход посередине южной стороны, точка привязки — клетка перед ним. */
    private static BuildingPlan plan() {
        List<BlockOp> ops = List.of(
                new BlockOp(new Pos(0, 0, 0), Role.STRUCTURE, Facing.SOUTH, Variant.NONE),
                new BlockOp(new Pos(4, 2, 3), Role.STRUCTURE, Facing.SOUTH, Variant.NONE));
        return new BuildingPlan(5, 3, 4, ops, new Pos(2, 0, 4), Facing.SOUTH, 0);
    }

    @Test
    void textRoundTripsThroughTheCommandOption() {
        Placement p = new Placement(new Pos(-120, 64, 3005), Facing.WEST);
        assertEquals("-120,64,3005,w", p.text());
        assertEquals(p, Placement.parse(p.text()).orElseThrow());
        assertEquals(p, Placement.parse("-120, 64, 3005, west").orElseThrow());
    }

    @Test
    void malformedTextIsRejected() {
        assertTrue(Placement.parse("1,2,3").isEmpty());
        assertTrue(Placement.parse("1,2,x,n").isEmpty());
        assertTrue(Placement.parse("1,2,3,up").isEmpty());
    }

    @Test
    void inFrontIsTwoBlocksAlongTheLook() {
        Pos feet = new Pos(10, 70, -4);
        assertEquals(new Pos(10, 70, -6), Placement.inFront(feet, Facing.NORTH).target());
        assertEquals(new Pos(12, 70, -4), Placement.inFront(feet, Facing.EAST).target());
        assertEquals(new Pos(10, 70, -2), Placement.inFront(feet, Facing.SOUTH).target());
        assertEquals(new Pos(8, 70, -4), Placement.inFront(feet, Facing.WEST).target());
    }

    @Test
    void entranceLandsOnTheTargetInEveryRotation() {
        BuildingPlan plan = plan();
        for (Facing f : Facing.values()) {
            Placement p = new Placement(new Pos(100, 64, -50), f);
            Pos origin = p.origin(plan);
            assertEquals(p.target(), plan.entranceWorld(origin, p.rotation()), f.name());
        }
    }

    @Test
    void turningFourTimesComesBack() {
        Placement p = new Placement(new Pos(0, 64, 0), Facing.NORTH);
        Placement q = p;
        for (int i = 0; i < 4; i++) {
            q = q.turned(true);
            assertEquals(p.target(), q.target());
        }
        assertEquals(p, q);
        assertEquals(Facing.WEST, p.turned(false).facing());
        assertEquals(new Pos(1, 63, -2), p.moved(1, -1, -2).target());
    }

    @Test
    void chunkSnapPutsTheLotCornerOnTheNearestChunkCorner() {
        BuildingPlan plan = plan();
        for (Facing f : Facing.values()) {
            for (Pos t : List.of(new Pos(3, 64, 3), new Pos(-21, 70, 45), new Pos(1000, 64, -1000))) {
                Placement p = new Placement(t, f).snappedToChunks(plan);
                Pos origin = p.origin(plan);
                assertEquals(0, Math.floorMod(origin.x(), 16), f + " " + t);
                assertEquals(0, Math.floorMod(origin.z(), 16), f + " " + t);
                assertEquals(t.y(), p.target().y());
                assertTrue(Math.abs(p.target().x() - t.x()) <= 8 && Math.abs(p.target().z() - t.z()) <= 8, "ближайший угол, а не любой");
                assertEquals(p, p.snappedToChunks(plan), "повторная привязка ничего не меняет");
            }
        }
    }

    @Test
    void lotSizeSwapsWithQuarterTurns() {
        BuildingPlan plan = plan();
        Placement north = new Placement(Pos.ORIGIN, Facing.NORTH);
        assertEquals(5, north.sizeX(plan));
        assertEquals(4, north.sizeZ(plan));
        assertEquals(4, north.turned(true).sizeX(plan));
        assertEquals(5, north.turned(true).sizeZ(plan));
    }

    @Test
    void turningAboutAPointRotatesEveryBlockAroundIt() {
        BuildingPlan plan = plan();
        Placement p = new Placement(new Pos(13, 64, -7), Facing.NORTH);
        int px = 4, pz = 9;
        Placement q = p.turnedAbout(px, pz);
        java.util.Set<Pos> expected = new java.util.HashSet<>();
        for (BlockOp op : p.ops(plan, null)) {
            Pos c = op.pos();
            expected.add(new Pos(px + pz - c.z() - 1, c.y(), pz - px + c.x()));
        }
        java.util.Set<Pos> actual = new java.util.HashSet<>();
        for (BlockOp op : q.ops(plan, null)) {
            actual.add(op.pos());
        }
        assertEquals(expected, actual);
        assertEquals(Facing.EAST, q.facing());
    }

    @Test
    void withOriginPutsTheLotCornerThere() {
        BuildingPlan plan = plan();
        for (Facing f : Facing.values()) {
            Placement p = Placement.withOrigin(40, -16, 70, f, plan);
            assertEquals(new Pos(40, p.origin(plan).y(), -16), p.origin(plan));
            assertEquals(70, p.target().y());
        }
    }

    @Test
    void opsWithoutTerrainArePlanBlocksAtTheOrigin() {
        BuildingPlan plan = plan();
        Placement p = new Placement(new Pos(100, 64, -50), Facing.EAST);
        assertEquals(plan.placed(p.origin(plan), p.rotation()), p.ops(plan, null));
    }
}
