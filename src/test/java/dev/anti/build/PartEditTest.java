package dev.anti.build;

import dev.anti.core.BlockOp;
import dev.anti.core.BuildingPlan;
import dev.anti.core.Facing;
import dev.anti.core.Pos;
import dev.anti.core.Role;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Часть дома тянется генератором: дом растёт только с той стороны, куда тянули, остальное стоит на месте. */
class PartEditTest {
    private static final BuildRequest PANEL = BuildRequest.parse("anti build panel 30 12 5 seed=1").orElseThrow();

    /** Застройка в мире {x0, x1, z0, z1, ymax}. */
    private static int[] solid(Placement p, BuildingPlan plan) {
        int[] s = {Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        for (BlockOp op : p.ops(plan, null)) {
            if (op.role() == Role.AIR) {
                continue;
            }
            s[0] = Math.min(s[0], op.pos().x());
            s[1] = Math.max(s[1], op.pos().x());
            s[2] = Math.min(s[2], op.pos().z());
            s[3] = Math.max(s[3], op.pos().z());
            s[4] = Math.max(s[4], op.pos().y());
        }
        return s;
    }

    @Test
    void stretchingAnEndGrowsOnlyThatSideInEveryRotation() {
        BuildRequest.Planned planned = PANEL.plan(300).orElseThrow();
        for (Facing f : Facing.values()) {
            Placement p = Placement.withOrigin(100, -40, 64, f, planned.plan());
            int[] before = solid(p, planned.plan());
            for (Stretch.Dir dir : new Stretch.Dir[] {Stretch.Dir.EAST, Stretch.Dir.WEST, Stretch.Dir.NORTH, Stretch.Dir.SOUTH}) {
                // часть — вся сторона дома, куда тянем: её угловые клетки на фасаде
                Pos[] corners = faceCorners(before, dir, 64);
                PartEdit.Part part = PartEdit.part(PANEL, p, planned, corners[0], corners[1]).orElseThrow();
                PartEdit.Result r = PartEdit.stretch(PANEL, p, planned, part, dir, 6, 300);
                assertTrue(r.ok(), f + " " + dir + ": " + r.error());
                int[] after = solid(r.placement(), r.planned().plan());
                String what = f + " " + dir;
                switch (dir) {
                    case EAST -> { assertEquals(before[0], after[0], what); assertEquals(before[1] + 6, after[1], what); }
                    case WEST -> { assertEquals(before[1], after[1], what); assertEquals(before[0] - 6, after[0], what); }
                    case SOUTH -> { assertEquals(before[2], after[2], what); assertEquals(before[3] + 6, after[3], what); }
                    default -> { assertEquals(before[3], after[3], what); assertEquals(before[2] - 6, after[2], what); }
                }
            }
        }
    }

    /** Две клетки на краю застройки со стороны dir, через всю сторону, на уровне первого этажа. */
    private static Pos[] faceCorners(int[] s, Stretch.Dir dir, int y) {
        return switch (dir) {
            case EAST -> new Pos[] {new Pos(s[1] - 1, y, s[2] + 1), new Pos(s[1] - 1, y + 30, s[3] - 1)};
            case WEST -> new Pos[] {new Pos(s[0] + 1, y, s[2] + 1), new Pos(s[0] + 1, y + 30, s[3] - 1)};
            case SOUTH -> new Pos[] {new Pos(s[0] + 1, y, s[3] - 1), new Pos(s[1] - 1, y + 30, s[3] - 1)};
            default -> new Pos[] {new Pos(s[0] + 1, y, s[2] + 1), new Pos(s[1] - 1, y + 30, s[2] + 1)};
        };
    }

    @Test
    void partRoundTripsThroughTheWorld() {
        BuildRequest.Planned planned = PANEL.plan(300).orElseThrow();
        Placement p = Placement.withOrigin(0, 0, 64, Facing.EAST, planned.plan());
        PartEdit.Part part = new PartEdit.Part(3, 2, 9, 7, 1, 3);
        Pos[] w = PartEdit.world(PANEL, p, planned, part);
        assertEquals(part, PartEdit.part(PANEL, p, planned, w[0], w[1]).orElseThrow());
    }

    @Test
    void pullingUpAddsFloorsOverThePart() {
        BuildRequest.Planned planned = PANEL.plan(300).orElseThrow();
        Placement p = Placement.withOrigin(0, 0, 64, Facing.NORTH, planned.plan());
        PartEdit.Part left = new PartEdit.Part(0, 0, 9, 11, 0, 5);
        int fh = planned.spec().floorHeight();
        PartEdit.Result r = PartEdit.stretch(PANEL, p, planned, left, Stretch.Dir.UP, 2 * fh, 300);
        assertTrue(r.ok(), r.error());
        // у вылепленного дома генератор кладёт плоскую крышу вместо скатной, поэтому сравниваем этажи, а не верх
        assertEquals(7, r.planned().spec().floors(), "над частью два этажа");
        assertTrue(r.planned().plan().sizeY() > planned.plan().sizeY());
    }

    @Test
    void pullingDownInwardCutsTheLowerFloorsOfThePartAndOutwardStopsAtTheGround() {
        BuildRequest.Planned planned = PANEL.plan(300).orElseThrow();
        Placement p = Placement.withOrigin(0, 0, 64, Facing.NORTH, planned.plan());
        int fh = planned.spec().floorHeight();
        // часть — правое крыло на этажах 1–4: стрелка вниз внутрь срезает её нижний этаж (под ней — проём)
        PartEdit.Part wing = new PartEdit.Part(20, 0, 29, 11, 1, 5);
        PartEdit.Result cut = PartEdit.stretch(PANEL, p, planned, wing, Stretch.Dir.DOWN, -fh, 300);
        assertTrue(cut.ok(), cut.error());
        assertTrue(cut.request().text().contains("sculpt="), "срез записан в лепку: " + cut.request().text());
        assertNotEquals(planned.plan().ops().size(), cut.planned().plan().ops().size(), "дом изменился");
        // часть на земле ниже не тянется
        PartEdit.Part ground = new PartEdit.Part(0, 0, 9, 11, 0, 2);
        assertFalse(PartEdit.stretch(PANEL, p, planned, ground, Stretch.Dir.DOWN, fh, 300).ok());
    }

    @Test
    void privateHousesAreStretchedWhole() {
        BuildRequest house = BuildRequest.parse("anti build house 12 10 2 seed=1").orElseThrow();
        BuildRequest.Planned planned = house.plan(300).orElseThrow();
        Placement p = Placement.withOrigin(0, 0, 64, Facing.NORTH, planned.plan());
        assertFalse(PartEdit.stretch(house, p, planned, new PartEdit.Part(0, 0, 3, 3, 0, 1), Stretch.Dir.EAST, 3, 300).ok());
    }
}
