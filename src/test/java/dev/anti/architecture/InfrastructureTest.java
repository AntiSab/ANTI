package dev.anti.architecture;

import dev.anti.config.BuildingSpec;
import dev.anti.config.BuildingType;
import dev.anti.config.InfraOptions;
import dev.anti.config.InfraOptions.Center;
import dev.anti.config.InfraOptions.Fence;
import dev.anti.config.SpecOptions;
import dev.anti.config.SpecValidator;
import dev.anti.core.BlockOp;
import dev.anti.core.BuildingPlan;
import dev.anti.core.Role;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Дороги: ширина из полос, длина шагом в 3 блока, разметка, тротуары, ограда и фонари по образцам игрока. */
class InfrastructureTest {
    private static BuildingSpec spec(InfraOptions o, int length) {
        return SpecValidator.validate(BuildingSpec.defaultsFor(BuildingType.INFRASTRUCTURE).toBuilder().infra(o).depth(length)
                .seed(7).build(), 1000).spec();
    }

    private static BuildingPlan plan(InfraOptions o, int length) {
        return new InfrastructureStrategy().plan(spec(o, length));
    }

    private static long literal(BuildingPlan p, String start) {
        return p.ops().stream().filter(o -> o.role() == Role.FURNITURE && o.variantKey() > 0)
                .filter(o -> RoomTemplates.state(o.variantKey()).startsWith(start)).count();
    }

    /** Машины на дороге: появляются только по выключателю, детерминированы по seed и не заходят на автобусную полосу и тротуар. */
    @Test
    void trafficFillsLanesOnlyWhenEnabledAndLeavesBusLaneAndSidewalksFree() {
        InfraOptions base = InfraOptions.DEFAULT.withLanes(2).withBus(true).withLamps(false);
        BuildingPlan quiet = plan(base, 120);
        BuildingPlan busy = plan(base.withTraffic(true), 120);
        assertTrue(busy.ops().size() > quiet.ops().size() + 100, "машин нет: " + quiet.ops().size() + " → " + busy.ops().size());
        assertEquals(busy.ops(), plan(base.withTraffic(true), 120).ops(), "раскладка зависит от seed");
        int m = busy.margin();
        int busX0 = m + base.walkLeft() + base.laneGroupWidth() + base.centerWidth() + InfraOptions.LANE + 1;
        for (BlockOp op : busy.ops()) {
            if (op.pos().y() > m + 4 && op.role() == Role.FURNITURE && op.variantKey() > 0 && !quiet.ops().contains(op)) {
                int x = op.pos().x();
                assertTrue(x >= m + base.walkLeft() && x < m + base.walkLeft() + base.roadWidth(), "машина на тротуаре: " + op.pos());
                assertTrue(x < busX0 - 1 || x > busX0 + InfraOptions.LANE, "машина в автобусной полосе: " + op.pos());
            }
        }
    }

    @Test
    void widthIsLanesPlusMarkingsCenterAndSidewalks() {
        InfraOptions o = InfraOptions.DEFAULT.withLanes(2).withWalkLeft(2).withWalkRight(4).withPaving(1).withCenter(Center.GRASS).withLamps(false);
        // 4 полосы по 3, две белые линии между полосами одного направления, разделитель в 1 и тротуары 2 + 4
        assertEquals(12 + 2 + 1 + 6, o.totalWidth());
        assertEquals(o.totalWidth(), spec(o, 30).width());
        assertEquals(InfraOptions.DEFAULT.totalWidth(), BuildingSpec.defaultsFor(BuildingType.INFRASTRUCTURE).width());
    }

    @Test
    void lengthSnapsToWholeThreeBlockSteps() {
        assertEquals(30, spec(InfraOptions.DEFAULT, 31).depth());
        assertEquals(33, spec(InfraOptions.DEFAULT, 32).depth());
        assertEquals(3, spec(InfraOptions.DEFAULT, 1).depth());
    }

    @Test
    void defaultRoadHasBlackAsphaltDashedYellowCentreAndSidewalks() {
        BuildingPlan p = plan(InfraOptions.DEFAULT, 30);
        assertTrue(literal(p, "minecraft:black_concrete") > 30 * 6, "асфальт");
        long yellow = literal(p, "minecraft:yellow_concrete");
        assertEquals(20, yellow, "пунктир «жёлтый·асфальт·жёлтый» на тридцати блоках: два из трёх");
        assertTrue(literal(p, "minecraft:dirt") > 0, "основа тротуара");
    }

    @Test
    void everyCentreKindBuildsAndTreesStandOnTheAvenue() {
        for (Center c : Center.values()) {
            BuildingPlan p = plan(InfraOptions.DEFAULT.withCenter(c), 30);
            assertTrue(p.ops().size() > 300, c.name());
            assertEquals(spec(InfraOptions.DEFAULT.withCenter(c), 30).width(), InfraOptions.DEFAULT.withCenter(c).totalWidth());
        }
        BuildingPlan trees = plan(InfraOptions.DEFAULT.withCenter(Center.TREES), 30);
        assertTrue(trees.ops().stream().anyMatch(o -> o.role() == Role.TREE_TRUNK), "на месте алмазного блока образца — дерево");
    }

    @Test
    void sidewalkWidthIsFreeAndZeroMeansNone() {
        BuildingPlan none = plan(InfraOptions.DEFAULT.withWalkLeft(0).withWalkRight(0), 30);
        assertEquals(0, literal(none, "minecraft:dirt"));
        BuildingPlan wide = plan(InfraOptions.DEFAULT.withWalkLeft(8).withWalkRight(1), 30);
        assertEquals(9L * 30, literal(wide, "minecraft:dirt"));
    }

    @Test
    void lowLampsStandEveryFifteenBlocksAndTheTallMastEveryThirtyOne() {
        long low = lampPosts(plan(InfraOptions.DEFAULT.withLamp(1), 93), 1);
        long tall = lampPosts(plan(InfraOptions.DEFAULT.withLamp(InfraOptions.TALL_LAMP), 93), InfraOptions.TALL_LAMP);
        assertEquals(2 * 6, low, "обе стороны: 6 фонарей на 93 блоках с шагом 15");
        assertEquals(2 * 3, tall, "обе стороны: 3 мачты на 93 блоках с шагом 31");
    }

    /** Основания стоек (нижний блок образца в нуле) в плане: считаем по клеткам, где образец ставит стойку на тротуар. */
    private static long lampPosts(BuildingPlan p, int number) {
        InfraSamples.Lamp lamp = InfraSamples.lamp(number);
        String base = lamp.cells().stream().filter(c -> c.dx() == 0 && c.dz() == 0 && c.y() == 0).findFirst().orElseThrow().state();
        var states = new java.util.HashSet<>(List.of(InfraSamples.turn(base, 3), InfraSamples.turn(base, 1))); // слева и справа стрела повёрнута по-разному
        return p.ops().stream().filter(o -> o.role() == Role.FURNITURE && o.variantKey() > 0
                && o.pos().y() == 1 + 2 && states.contains(RoomTemplates.state(o.variantKey()))).count();
    }

    @Test
    void lampsCanBeSwitchedOff() {
        BuildingPlan on = plan(InfraOptions.DEFAULT.withLamp(3), 60);
        BuildingPlan off = plan(InfraOptions.DEFAULT.withLamp(3).withLamps(false), 60);
        assertTrue(on.ops().size() > off.ops().size());
        assertEquals(0, off.ops().stream().filter(o -> o.role() == Role.FURNITURE && o.variantKey() > 0
                && RoomTemplates.state(o.variantKey()).contains("sea_lantern")).count());
    }

    @Test
    void lampsKeepTheirTrapdoorsExactlyAsInTheSamples() {
        BuildingPlan p = plan(InfraOptions.DEFAULT.withLamp(3), 30);
        long trapdoors = p.ops().stream().filter(o -> o.role() == Role.FURNITURE && o.variantKey() > 0)
                .filter(o -> RoomTemplates.state(o.variantKey()).startsWith("minecraft:mangrove_trapdoor")).count();
        long perLamp = InfraSamples.lamp(3).cells().stream().filter(c -> c.state().startsWith("minecraft:mangrove_trapdoor")).count();
        assertEquals(perLamp * 4, trapdoors, "на 30 блоках по два фонаря на тротуар, люки не заменяются");
    }

    @Test
    void fencesStandOnTheOuterEdgeOfEachSidewalk() {
        for (Fence f : Fence.values()) {
            if (f == Fence.NONE) continue;
            BuildingPlan p = plan(InfraOptions.DEFAULT.withFence(f).withLamps(false), 30);
            BuildingPlan bare = plan(InfraOptions.DEFAULT.withLamps(false), 30);
            assertEquals((f == Fence.HEDGE_TALL ? 4 : 2) * 30, p.ops().size() - bare.ops().size(), f.name());
        }
    }

    @Test
    void allSevenLampsAndEighteenPavingsAreLoadedFromTheSamples() {
        assertEquals(InfraOptions.LAMPS, InfraSamples.lampCount());
        assertEquals(InfraOptions.PAVINGS, InfraSamples.pavingCount());
        for (int i = 1; i <= InfraOptions.LAMPS; i++) {
            assertTrue(InfraSamples.lamp(i).cells().size() >= 5, "фонарь " + i);
        }
        assertEquals(8, InfraSamples.lamp(InfraOptions.TALL_LAMP).height());
    }

    @Test
    void turningRotatesFencesTrapdoorsAndAxes() {
        assertEquals("minecraft:mangrove_trapdoor[facing=east,half=bottom,open=true]",
                InfraSamples.turn("minecraft:mangrove_trapdoor[facing=north,half=bottom,open=true]", 1));
        String fence = InfraSamples.turn("minecraft:oak_fence[east=true,north=false,south=false,waterlogged=false,west=false]", 1);
        assertTrue(fence.contains("south=true") && fence.contains("east=false") && fence.contains("north=false"), fence);
        assertEquals("minecraft:oak_log[axis=z]", InfraSamples.turn("minecraft:oak_log[axis=x]", 1));
        assertEquals("minecraft:stone", InfraSamples.turn("minecraft:stone", 3));
    }

    @Test
    void commandOptionsSetTheRoad() {
        BuildingSpec base = BuildingSpec.defaultsFor(BuildingType.INFRASTRUCTURE);
        var r = SpecOptions.apply(base, "lanes=3 walkleft=0 walkright=5 paving=4 center=trees fence=wall lamps=false lamp=7 end=roundabout lights=false light=2 signs=false sign=1 oneway=true arrows=true bus=true drains=true crosswalks=true junction=true lampgap=20 laneline=solid stop=3 stopmat=2 busboth=true traffic=true");
        assertTrue(r.ok(), r.errors().toString());
        assertEquals(new InfraOptions(3, 0, 5, 4, Center.TREES, Fence.WALL, false, 7, InfraOptions.End.ROUNDABOUT, false, 2, false, 1, true, true, true, true, true, true, 20, InfraOptions.LaneLine.SOLID, 3, 2, true, true), r.spec().infra());
        assertTrue(SpecOptions.apply(base, "lamps=maybe").errors().size() == 1);
    }

    @Test
    void roadsBuildAtEveryLaneCountWithoutIssues() {
        for (int lanes = 1; lanes <= InfraOptions.MAX_LANES; lanes++) {
            List<BlockOp> ops = plan(InfraOptions.DEFAULT.withLanes(lanes), 45).ops();
            assertTrue(ops.size() > 45 * lanes * 6, "полос " + lanes);
        }
    }

    private static BuildingPlan junction(InfraOptions.End end, boolean lights, boolean signs) {
        return plan(InfraOptions.DEFAULT.withEnd(end).withLights(lights).withSigns(signs).withLamps(false), 30);
    }

    @Test
    void everyJunctionExtendsThePlanByTheCrossRoadAndItsArms() {
        InfraOptions o = InfraOptions.DEFAULT;
        int margin = 4;
        for (InfraOptions.End e : InfraOptions.End.values()) {
            BuildingPlan p = junction(e, true, true);
            int junction = o.withEnd(e).junctionDepth();
            assertEquals(30 + junction + 2 * margin, p.sizeZ(), e.name());
            int arms = o.withEnd(e).armLeftLength() + o.withEnd(e).armRightLength();
            assertEquals(o.totalWidth() + arms + 2 * margin, p.sizeX(), e.name());
        }
    }

    @Test
    void trafficLightsAndSignsAreOptionalAndKeepTheirExactBlocks() {
        BuildingPlan both = junction(InfraOptions.End.CROSS, true, true);
        assertTrue(literal(both, "minecraft:lime_concrete") > 0, "светофоры");
        BuildingPlan bare = junction(InfraOptions.End.CROSS, false, false);
        assertEquals(0, literal(bare, "minecraft:lime_concrete"));
        assertEquals(0, literal(bare, "minecraft:magenta_glazed_terracotta"));
        BuildingPlan signs = plan(InfraOptions.DEFAULT.withEnd(InfraOptions.End.CROSS).withLights(false).withSign(2).withLamps(false), 30);
        assertEquals(0, literal(signs, "minecraft:lime_concrete"));
        assertTrue(literal(signs, "minecraft:magenta_glazed_terracotta") > 0, "знаки");
        assertTrue(literal(signs, "minecraft:dark_oak_trapdoor") > 0, "люки знака");
    }

    @Test
    void roundaboutHasAnIslandWithATreeAndNoTrafficLights() {
        BuildingPlan p = junction(InfraOptions.End.ROUNDABOUT, true, true);
        assertEquals(0, literal(p, "minecraft:lime_concrete"), "на кольце светофоров нет");
        assertTrue(p.ops().stream().anyMatch(o -> o.role() == Role.TREE_TRUNK) || literal(p, "minecraft:oak_log") > 0, "дерево на островке");
        assertTrue(literal(p, "minecraft:grass_block") > 0, "островок");
    }

    @Test
    void zebrasMarkTheApproachToEveryJunction() {
        long none = literal(junction(InfraOptions.End.NONE, false, false), "minecraft:white_concrete");
        long cross = literal(junction(InfraOptions.End.CROSS, false, false), "minecraft:white_concrete");
        assertTrue(cross > none + 20, "зебры: " + none + " → " + cross);
    }

    @Test
    void turnsAreRoundedOnTheOutsideAndFilletedOnTheInside() {
        InfraOptions o = InfraOptions.DEFAULT.withEnd(InfraOptions.End.TURN_LEFT).withLamps(false);
        int zo = o.junctionDepth(), margin = 4;
        BuildingPlan p = plan(o, 30);
        int x0 = o.walkLeft(), x1 = x0 + o.roadWidth(), zs = x0 + o.roadWidth() - zo, xo = InfraOptions.ARM;
        // внешний угол (северо-восток ядра): не асфальт, а тротуар
        BlockOp outer = p.ops().stream().filter(b -> b.pos().x() == margin + xo + x1 - 1 && b.pos().y() == 1
                && b.pos().z() == margin + (x0 - zo) + zo).findFirst().orElseThrow();
        assertEquals("minecraft:dirt", RoomTemplates.state(outer.variantKey()));
        // внутренний угол (юго-запад ядра): асфальт заходит в тротуар
        BlockOp inner = p.ops().stream().filter(b -> b.pos().x() == margin + xo + x0 - 1 && b.pos().y() == 1
                && b.pos().z() == margin + zs + zo).findFirst().orElseThrow();
        assertEquals(Role.FURNITURE, inner.role());
        assertEquals("minecraft:black_concrete", RoomTemplates.state(inner.variantKey()));
        // у поворота без скругления (рукав в обе стороны) наружный угол ядра остаётся асфальтом
        BuildingPlan t = plan(InfraOptions.DEFAULT.withEnd(InfraOptions.End.T).withLamps(false), 30);
        BlockOp corner = t.ops().stream().filter(b -> b.pos().x() == margin + xo + x1 - 1 && b.pos().y() == 1
                && b.pos().z() == margin + (x0 - zo) + zo).findFirst().orElseThrow();
        assertEquals(Role.FURNITURE, corner.role());
    }

    @Test
    void roadMaterialsDoNotDependOnBuildingPalettes() {
        BuildingSpec withPalette = BuildingSpec.defaultsFor(BuildingType.INFRASTRUCTURE).toBuilder().paletteId("brick_classic").build();
        BuildingSpec checked = SpecValidator.validate(withPalette, 1000).spec();
        assertEquals("default", checked.paletteId(), "палитра зданий на дорогу не действует");
        BuildingPlan p = new InfrastructureStrategy().plan(checked);
        java.util.Set<Role> roles = new java.util.HashSet<>();
        p.ops().forEach(o -> roles.add(o.role()));
        roles.removeAll(java.util.Set.of(Role.FURNITURE, Role.TREE_TRUNK, Role.TREE_CROWN, Role.AIR));
        assertTrue(roles.isEmpty(), "роли палитры в дороге: " + roles);
    }

    @Test
    void previewDrawsEveryExactBlockOfARoadAsItself() {
        var renderer = dev.anti.menu.VoxelRenderer.of(plan(InfraOptions.DEFAULT.withEnd(InfraOptions.End.CROSS), 30));
        assertTrue(renderer.literals().contains("minecraft:black_concrete"), renderer.literals().toString());
        assertTrue(renderer.literals().contains("minecraft:yellow_concrete"));
        assertTrue(renderer.literals().contains("minecraft:lime_concrete"), "светофор");
        assertTrue(dev.anti.menu.VoxelRenderer.literalColor("minecraft:black_concrete") != dev.anti.menu.VoxelRenderer.literalColor("minecraft:yellow_concrete"));
    }

    @Test
    void fenceStandsAtTheRoadSideOfTheSidewalkNotAtItsOuterEdge() {
        InfraOptions o = InfraOptions.DEFAULT.withFence(Fence.WALL).withLamps(false);
        BuildingPlan p = plan(o, 30);
        int w = o.totalWidth(), margin = 4;
        var xs = p.ops().stream().filter(b -> b.role() == Role.FURNITURE && b.variantKey() > 0 && b.pos().y() == 3
                && RoomTemplates.state(b.variantKey()).startsWith("minecraft:stone_brick_wall")).map(b -> b.pos().x()).collect(java.util.stream.Collectors.toSet());
        assertEquals(java.util.Set.of(margin + o.walkLeft() - 1, margin + w - o.walkRight()), xs, "ограда у проезжей части");
    }

    @Test
    void lampsStandBehindTheFenceWhenTheSidewalkIsWideEnough() {
        BuildingPlan p = plan(InfraOptions.DEFAULT.withFence(Fence.WALL).withLamp(1), 30);
        InfraSamples.Lamp lamp = InfraSamples.lamp(1);
        String base = lamp.cells().stream().filter(c -> c.dx() == 0 && c.dz() == 0 && c.y() == 0).findFirst().orElseThrow().state();
        var bases = new java.util.HashSet<>(List.of(InfraSamples.turn(base, 3), InfraSamples.turn(base, 1)));
        var xs = p.ops().stream().filter(b -> b.role() == Role.FURNITURE && b.variantKey() > 0 && b.pos().y() == 3
                && bases.contains(RoomTemplates.state(b.variantKey()))).map(b -> b.pos().x()).collect(java.util.stream.Collectors.toSet());
        assertEquals(java.util.Set.of(4 + 3 - 2, 4 + 13 - 3 + 1), xs, "фонарь за оградой, на втором от дороги столбце тротуара");
    }

    @Test
    void oneWayRoadOfASingleLaneIsThreeBlocksWide() {
        InfraOptions o = InfraOptions.DEFAULT.withOneWay(true).withLanes(1);
        assertEquals(3, o.roadWidth());
        assertEquals(9, spec(o, 30).width());
        assertEquals(0, literal(plan(o, 30), "minecraft:yellow_concrete"), "встречных потоков нет — разделителя тоже");
        assertEquals(2 * 3 + 1, InfraOptions.DEFAULT.withOneWay(true).withLanes(2).roadWidth(), "две полосы по три и белая линия");
    }

    @Test
    void arrowsFollowTheDirectionOfTravel() {
        long plain = literal(plan(InfraOptions.DEFAULT, 40), "minecraft:white_concrete");
        long arrows = literal(plan(InfraOptions.DEFAULT.withArrows(true), 40), "minecraft:white_concrete");
        assertTrue(arrows > plain + 8 * 2, "на каждой из двух полос стрелки через 12 блоков: " + plain + " → " + arrows);
    }

    @Test
    void drainsAreWaterCauldronsUnderStairsAndSlabsAndAreOptional() {
        assertEquals(0, literal(plan(InfraOptions.DEFAULT, 60), "minecraft:water_cauldron"));
        BuildingPlan p = plan(InfraOptions.DEFAULT.withDrains(true), 60);
        assertTrue(literal(p, "minecraft:water_cauldron") >= 6, "ливнёвки по обе стороны");
        assertTrue(literal(p, "minecraft:stone_slab") + literal(p, "minecraft:stone_brick_slab") + literal(p, "minecraft:mud_brick_slab") + literal(p, "minecraft:prismarine_slab") + literal(p, "minecraft:dark_prismarine_slab") + literal(p, "minecraft:tuff_brick_slab") + literal(p, "minecraft:resin_brick_slab") > 0, "плита сверху");
        assertTrue(literal(p, "minecraft:stone_stairs") + literal(p, "minecraft:stone_brick_stairs") + literal(p, "minecraft:mud_brick_stairs") + literal(p, "minecraft:prismarine_stairs") + literal(p, "minecraft:dark_prismarine_stairs") + literal(p, "minecraft:tuff_brick_stairs") + literal(p, "minecraft:resin_brick_stairs") > 0, "ступени");
    }

    @Test
    void busSignsAreBlueBoardsOnPosts() {
        assertEquals(0, literal(plan(InfraOptions.DEFAULT, 60), "minecraft:blue_concrete"));
        assertTrue(literal(plan(InfraOptions.DEFAULT.withBus(true), 60), "minecraft:blue_concrete") >= 3, "щит знака");
    }

    @Test
    void lampsKeepAwayFromTheTrafficLightsAndSignsOfAJunction() {
        BuildingPlan p = plan(InfraOptions.DEFAULT.withEnd(InfraOptions.End.CROSS).withLamp(1), 60);
        int zo = InfraOptions.DEFAULT.withEnd(InfraOptions.End.CROSS).junctionDepth();
        long near = p.ops().stream().filter(b -> b.role() == Role.FURNITURE && b.variantKey() > 0
                && RoomTemplates.state(b.variantKey()).startsWith("minecraft:lantern") && b.pos().z() < 4 + zo + 9).count();
        assertEquals(0, near, "фонари начинаются за светофорами и знаками");
    }

    @Test
    void theTallMastIsRareWhenTheLampIsChosenBySeed() {
        int masts = 0;
        for (int seed = 1; seed <= 200; seed++) {
            BuildingSpec s = SpecValidator.validate(BuildingSpec.defaultsFor(BuildingType.INFRASTRUCTURE).toBuilder().depth(30).seed(seed).build(), 1000).spec();
            BuildingPlan p = new InfrastructureStrategy().plan(s);
            if (literal(p, "minecraft:end_rod") > 0) {
                masts++;
            }
        }
        assertTrue(masts >= 8 && masts <= 50, "высокая мачта в " + masts + " из 200 дорог (ждём около 12%)");
    }

    @Test
    void stopLinesCoverOnlyTheLanesGoingToTheJunction() {
        InfraOptions o = InfraOptions.DEFAULT.withEnd(InfraOptions.End.CROSS).withLamps(false).withLights(false).withSigns(false);
        BuildingPlan p = plan(o, 30);
        int zo = o.junctionDepth(), margin = 4, xo = InfraOptions.ARM, x0 = o.walkLeft();
        int z = margin + zo - o.walkRight() + 5;
        java.util.function.IntFunction<String> at = x -> p.ops().stream().filter(b -> b.pos().x() == x && b.pos().z() == z && b.pos().y() == 1)
                .map(b -> RoomTemplates.state(b.variantKey())).findFirst().orElse("");
        assertEquals("minecraft:white_concrete", at.apply(margin + xo + x0 + o.incomingFrom() + 1), "правая половина — стоп-линия");
        assertEquals("minecraft:black_concrete", at.apply(margin + xo + x0 + 1), "встречные полосы без линии");
    }

    @Test
    void roundaboutIsWiderWithATwoLaneRing() {
        InfraOptions o = InfraOptions.DEFAULT.withEnd(InfraOptions.End.ROUNDABOUT);
        assertEquals(o.walkLeft() + o.roadWidth() + 2 * InfraOptions.ROUND_EXTRA + o.walkRight(), o.junctionDepth());
        assertTrue(o.junctionDepth() > o.withEnd(InfraOptions.End.CROSS).junctionDepth());
        assertEquals(6, InfraOptions.RING);
    }

    @Test
    void crosswalksCrossTheCarriagewayEveryThirtyBlocksAndAreOptional() {
        InfraOptions off = InfraOptions.DEFAULT.withLamps(false).withLights(false);
        long plain = literal(plan(off, 90), "minecraft:white_concrete");
        long crossings = literal(plan(off.withCrosswalks(true), 90), "minecraft:white_concrete");
        // три перехода (15, 45, 75) по три ряда зебры: белая клетка через одну на шести столбцах (разделитель не затирается)
        assertEquals(3 * 3 * 2, crossings - plain, "зебры: " + plain + " → " + crossings);
    }

    @Test
    void crosswalksGetPedestrianSignalsWhenLightsAreOn() {
        InfraOptions on = InfraOptions.DEFAULT.withLamps(false).withCrosswalks(true);
        long with = literal(plan(on, 60), "minecraft:lime_concrete");
        long without = literal(plan(on.withLights(false), 60), "minecraft:lime_concrete");
        assertEquals(0, without);
        assertTrue(with > 0, "пешеходные светофоры у бордюра");
    }

    @Test
    void standaloneJunctionIsAShortCrossWithFourApproaches() {
        InfraOptions o = InfraOptions.DEFAULT.withStandalone(true).withLamps(false);
        assertEquals(InfraOptions.End.CROSS, o.effectiveEnd(), "без выбранного конца — крестовой");
        BuildingSpec s = spec(o, 90);
        assertEquals(InfraOptions.ARM, s.depth(), "длинной дороги нет: въезд по одному рукаву");
        BuildingPlan p = new InfrastructureStrategy().plan(s);
        int zo = o.junctionDepth();
        assertEquals(InfraOptions.ARM + zo + 8, p.sizeZ());
        assertEquals(o.totalWidth() + 2 * InfraOptions.ARM + 8, p.sizeX());
        for (InfraOptions.End e : new InfraOptions.End[] {InfraOptions.End.T, InfraOptions.End.TURN_LEFT, InfraOptions.End.ROUNDABOUT}) {
            assertEquals(e, o.withEnd(e).effectiveEnd());
            assertTrue(plan(o.withEnd(e), 90).ops().size() > 300, e.name());
        }
    }

    @Test
    void drainsAreMadeOfTheSameStoneAsThePaving() {
        InfraOptions mud = InfraOptions.DEFAULT.withDrains(true).withPaving(15).withLamps(false);
        BuildingPlan p = plan(mud, 60);
        assertTrue(literal(p, "minecraft:mud_brick_slab") > 0, "грязевое покрытие — ливнёвка из грязевого кирпича");
        assertEquals(0, literal(p, "minecraft:stone_slab"));
        BuildingPlan stone = plan(InfraOptions.DEFAULT.withDrains(true).withPaving(16).withLamps(false), 60);
        assertTrue(literal(stone, "minecraft:stone_slab") > 0, "каменное покрытие — каменная ливнёвка");
        BuildingPlan prism = plan(InfraOptions.DEFAULT.withDrains(true).withPaving(12).withLamps(false), 60);
        assertTrue(literal(prism, "minecraft:prismarine_slab") > 0, "призмарин");
    }

    @Test
    void lampSpacingIsFreelyAdjustable() {
        assertEquals(15, InfraOptions.DEFAULT.lampSpacing(1));
        assertEquals(31, InfraOptions.DEFAULT.lampSpacing(InfraOptions.TALL_LAMP));
        assertEquals(10, InfraOptions.DEFAULT.withLampGap(10).lampSpacing(InfraOptions.TALL_LAMP), "заданный шаг важнее вида фонаря");
        assertEquals(InfraOptions.MIN_LAMP_GAP, InfraOptions.DEFAULT.withLampGap(2).clamped().lampGap());
        assertEquals(InfraOptions.MAX_LAMP_GAP, InfraOptions.DEFAULT.withLampGap(500).clamped().lampGap());
        long every10 = lampPosts(plan(InfraOptions.DEFAULT.withLamp(1).withLampGap(10), 93), 1);
        // 93 блока, первый на 5, затем каждые 10: 5, 15, ..., 85 — девять на сторону
        assertEquals(2 * 9, every10);
    }

    @Test
    void theFenceRunsOnAboveTheDrains() {
        InfraOptions o = InfraOptions.DEFAULT.withFence(Fence.WALL).withDrains(true).withLamps(false);
        BuildingPlan p = plan(o, 60);
        long fence = p.ops().stream().filter(b -> b.role() == Role.FURNITURE && b.variantKey() > 0 && b.pos().y() == 3
                && RoomTemplates.state(b.variantKey()).startsWith("minecraft:stone_brick_wall")).count();
        assertEquals(2 * 60, fence, "ограда без проёмов над ливнёвками");
        assertTrue(literal(p, "minecraft:water_cauldron") > 0);
    }

    @Test
    void zebraAndStopLineAreSeparatedByBlackAsphalt() {
        InfraOptions o = InfraOptions.DEFAULT.withEnd(InfraOptions.End.CROSS).withLamps(false).withLights(false).withSigns(false);
        BuildingPlan p = plan(o, 30);
        int zo = o.junctionDepth(), margin = 4, x = margin + InfraOptions.ARM + o.walkLeft() + o.incomingFrom() + 1;
        for (int dz = 3; dz <= 4; dz++) {
            int z = margin + zo - o.walkRight() + dz;
            String state = p.ops().stream().filter(b -> b.pos().x() == x && b.pos().z() == z && b.pos().y() == 1)
                    .map(b -> RoomTemplates.state(b.variantKey())).findFirst().orElse("");
            assertEquals("minecraft:black_concrete", state, "между зеброй и стоп-линией асфальт, ряд " + dz);
        }
    }

    @Test
    void fencesDoNotBlockCrosswalksOrJunctionApproaches() {
        InfraOptions o = InfraOptions.DEFAULT.withFence(Fence.WALL).withCrosswalks(true).withLamps(false).withLights(false);
        BuildingPlan p = plan(o, 60);
        long fence = p.ops().stream().filter(b -> b.role() == Role.FURNITURE && b.variantKey() > 0 && b.pos().y() == 3
                && RoomTemplates.state(b.variantKey()).startsWith("minecraft:stone_brick_wall")).count();
        // переходы на 15 и 45: в обе стороны по шесть блоков без забора на каждом тротуаре
        assertEquals(2 * (60 - 2 * 6), fence);
        long junction = plan(InfraOptions.DEFAULT.withFence(Fence.WALL).withEnd(InfraOptions.End.CROSS).withLamps(false).withLights(false).withSigns(false), 30).ops().stream()
                .filter(b -> b.role() == Role.FURNITURE && b.variantKey() > 0 && b.pos().y() == 3
                        && RoomTemplates.state(b.variantKey()).startsWith("minecraft:stone_brick_wall")).count();
        assertEquals(2 * (30 - 7), junction, "у перекрёстка забор начинается за зеброй");
    }

    @Test
    void laneLinesCanBeDashedSolidOrSolidPlusDashed() {
        InfraOptions two = InfraOptions.DEFAULT.withLanes(2).withLamps(false);
        long dashed = literal(plan(two, 30), "minecraft:white_concrete");
        long solid = literal(plan(two.withLaneLine(InfraOptions.LaneLine.SOLID), 30), "minecraft:white_concrete");
        assertEquals(2 * 20, dashed, "пунктир: две клетки из трёх на каждой из двух линий");
        assertEquals(2 * 30, solid);
        InfraOptions combo = InfraOptions.DEFAULT.withCenter(Center.SOLID_DASHED_YELLOW).withLamps(false);
        assertEquals(3, combo.center().width);
        assertEquals(30 + 20, literal(plan(combo, 30), "minecraft:yellow_concrete"), "сплошная плюс пунктир");
    }

    @Test
    void sidewalksCanBeUpToTwentyBlocksWide() {
        InfraOptions o = InfraOptions.DEFAULT.withWalkLeft(40).withWalkRight(20).clamped();
        assertEquals(20, o.walkLeft());
        assertEquals(20, o.walkRight());
        assertEquals(20 + 7 + 20, spec(o, 30).width());
    }

    @Test
    void busButtonMakesTheRightmostLaneABusLaneWithLetters() {
        InfraOptions o = InfraOptions.DEFAULT.withLamps(false);
        long plain = literal(plan(o, 60), "minecraft:white_concrete");
        long bus = literal(plan(o.withBus(true), 60), "minecraft:white_concrete");
        assertTrue(bus > plain, "буквы «А» на крайней правой полосе");
        // буква А: 11 белых клеток из 15, 3 буквы на 60 блоках (z = 6, 21, 36, 51)
        assertTrue(bus - plain >= 9, bus - plain + " белых клеток на букву А и шахматную разметку у остановки");
    }

    @Test
    void busStopsStandEverySeventyBlocksWithBenchCushionsAndASignNearby() {
        InfraOptions o = InfraOptions.DEFAULT.withBus(true).withWalkRight(6).withStop(1).withLamps(false);
        BuildingPlan p = plan(o, 120);
        assertEquals(2 * 3, p.entities().size(), "две остановки на 120 блоках (35 и 105) по три подушки на скамье");
        assertTrue(literal(p, "minecraft:black_stained_glass_pane") > 0, "стеклянные стенки образца");
        assertTrue(literal(p, "minecraft:white_concrete_slab") > 0, "крыша образца");
        assertTrue(literal(p, "minecraft:blue_concrete") >= 2 * 3, "знак у каждой остановки");
    }

    @Test
    void everyStopStyleFitsAndTheSovietOneNeedsAWiderSidewalk() {
        for (int style = 1; style <= InfraOptions.STOPS; style++) {
            BuildingPlan p = plan(InfraOptions.DEFAULT.withBus(true).withWalkRight(6).withStop(style).withLamps(false), 60);
            assertTrue(p.entities().size() >= 1, "остановка " + style);
        }
        // советская (3) глубиной 5 не помещается в тротуар шириной 3 — остановок нет
        BuildingPlan narrow = plan(InfraOptions.DEFAULT.withBus(true).withWalkRight(3).withStop(3).withLamps(false), 60);
        assertEquals(0, narrow.entities().size());
        assertEquals(5, dev.anti.architecture.InfraCatalog.stopDepth(3));
    }

    @Test
    void stopMaterialsSwapBlocksButKeepStates() {
        InfraOptions o = InfraOptions.DEFAULT.withBus(true).withWalkRight(6).withStop(1).withLamps(false);
        assertEquals(0, literal(plan(o, 60), "minecraft:blue_stained_glass_pane"));
        BuildingPlan blue = plan(o.withStopMaterial(3), 60);
        assertTrue(literal(blue, "minecraft:blue_stained_glass_pane") > 0, "синее стекло");
        assertTrue(literal(blue, "minecraft:blue_concrete_slab") > 0, "синяя крыша");
        assertEquals(0, literal(blue, "minecraft:black_stained_glass_pane"));
        assertEquals("minecraft:birch_slab[type=bottom,waterlogged=false]", StopMaterials.apply(1, "minecraft:oak_slab[type=bottom,waterlogged=false]"));
        assertEquals("minecraft:stone", StopMaterials.apply(2, "minecraft:stone"));
        assertEquals("minecraft:oak_slab", StopMaterials.apply(0, "minecraft:oak_slab"));
    }

    @Test
    void lampsStayAwayFromBusStops() {
        InfraOptions o = InfraOptions.DEFAULT.withBus(true).withWalkRight(6).withStop(1).withLamp(1).withLampGap(7);
        BuildingPlan p = plan(o, 80);
        InfraSamples.Lamp lamp = InfraSamples.lamp(1);
        String base = lamp.cells().stream().filter(c -> c.dx() == 0 && c.dz() == 0 && c.y() == 0).findFirst().orElseThrow().state();
        var bases = new java.util.HashSet<>(List.of(InfraSamples.turn(base, 3), InfraSamples.turn(base, 1)));
        int w = o.totalWidth();
        long nearStop = p.ops().stream().filter(b -> b.role() == Role.FURNITURE && b.variantKey() > 0 && b.pos().y() == 3
                && b.pos().x() == 4 + w - o.walkRight() && bases.contains(RoomTemplates.state(b.variantKey()))
                && Math.abs(b.pos().z() - (4 + 35)) <= 7).count();
        assertEquals(0, nearStop, "у остановки фонарей нет");
    }

    @Test
    void zebrasLeaveTheCentreDividerIntact() {
        for (Center c : new Center[] {Center.SOLID_YELLOW, Center.SOLID_WHITE, Center.DOUBLE_YELLOW, Center.GRASS}) {
            InfraOptions o = InfraOptions.DEFAULT.withCenter(c).withEnd(InfraOptions.End.CROSS).withCrosswalks(true).withLamps(false)
                    .withLights(false).withSigns(false);
            BuildingPlan p = plan(o, 60);
            int zo = o.junctionDepth(), margin = 4, x = margin + InfraOptions.ARM + o.walkLeft() + o.laneGroupWidth();
            int a0 = -o.walkRight(); // зебра южного въезда — у самого ядра
            for (int z : new int[] {a0, a0 + 1, a0 + 2, 15, 16, 17}) {
                final int zz = margin + zo + z;
                String state = p.ops().stream().filter(b -> b.pos().x() == x && b.pos().z() == zz && b.pos().y() == 1)
                        .map(b -> b.variantKey() > 0 ? RoomTemplates.state(b.variantKey()) : b.role().name()).findFirst().orElse("");
                String expected = switch (c) {
                    case SOLID_YELLOW, DOUBLE_YELLOW -> "minecraft:yellow_concrete";
                    case SOLID_WHITE -> "minecraft:white_concrete";
                    default -> "minecraft:grass_block[snowy=false]";
                };
                assertEquals(expected, state, c + ": разделитель на ряду " + z + " не затёрт зеброй");
            }
        }
    }

    @Test
    void standaloneCrossHasTheSameApproachOnTheNorthSide() {
        InfraOptions o = InfraOptions.DEFAULT.withStandalone(true).withLamps(false).withLights(false).withSigns(false);
        assertEquals(InfraOptions.ARM, o.northStub());
        assertEquals(0, o.withStandalone(false).withEnd(InfraOptions.End.CROSS).northStub(), "у обычного перекрёстка северного въезда нет");
        assertEquals(0, o.withEnd(InfraOptions.End.T).northStub());
        BuildingPlan p = plan(o, 30);
        int margin = 4, xo = InfraOptions.ARM, x0 = o.walkLeft(), tFar = o.northStub() + o.walkLeft();
        java.util.function.BiFunction<Integer, Integer, String> at = (x, zLocalFromTop) -> p.ops().stream()
                .filter(b -> b.pos().x() == x && b.pos().z() == margin + zLocalFromTop && b.pos().y() == 1)
                .map(b -> RoomTemplates.state(b.variantKey())).findFirst().orElse("");
        // зебра на трёх рядах у ядра (в плане от северного края: tFar - 1, -2, -3) на чётных абсолютных столбцах
        assertEquals("minecraft:white_concrete", at.apply(margin + xo + x0 + 1, tFar - 2), "зебра на северном въезде");
        // стоп-линия на западной половине, на восточной её нет
        assertEquals("minecraft:white_concrete", at.apply(margin + xo + x0 + 1, tFar - 6));
        assertEquals("minecraft:black_concrete", at.apply(margin + xo + x0 + o.incomingFrom() + 1, tFar - 6));
    }

    @Test
    void standaloneCrossIsACrossWithoutCornerPads() {
        InfraOptions o = InfraOptions.DEFAULT.withStandalone(true).withLamps(false);
        BuildingPlan p = plan(o, 30);
        int margin = 4, arm = InfraOptions.ARM, w = o.totalWidth();
        int[] corners = new int[4];
        for (BlockOp b : p.ops()) {
            int x = b.pos().x() - margin, z = b.pos().z() - margin;
            boolean west = x < arm, east = x >= arm + w, north = z < arm, south = z >= arm + w;
            if ((west || east) && (north || south)) {
                corners[(north ? 0 : 2) + (west ? 0 : 1)]++;
            }
        }
        assertEquals("[0, 0, 0, 0]", java.util.Arrays.toString(corners), "между въездами пусто — перекрёсток крестом");
        assertEquals(p.sizeX(), p.sizeZ(), "четыре въезда одной длины");
    }

    @Test
    void zebrasOnAllFourApproachesAreTheSameDistanceFromTheCore() {
        InfraOptions o = InfraOptions.DEFAULT.withStandalone(true).withLamps(false).withLights(false).withSigns(false);
        BuildingPlan p = plan(o, 30);
        int margin = 4, arm = InfraOptions.ARM, wl = o.walkLeft(), rw = o.roadWidth();
        // ядро — проезжая часть обеих дорог: x и z в [arm + wl, arm + wl + rw) от края плана без отступа
        int lo = margin + arm + wl, hi = lo + rw - 1;
        java.util.function.BiFunction<Integer, Integer, String> at = (x, z) -> p.ops().stream()
                .filter(b -> b.pos().x() == x && b.pos().z() == z && b.pos().y() == 1)
                .map(b -> RoomTemplates.state(b.variantKey())).findFirst().orElse("");
        int lane = lo + 1 + (lo + 1) % 2; // чётный столбец полосы — белая клетка зебры
        for (int d = 1; d <= 3; d++) {
            assertEquals("minecraft:white_concrete", at.apply(lane, lo - d), "север, " + d);
            assertEquals("minecraft:white_concrete", at.apply(lane, hi + d), "юг, " + d);
        }
        assertTrue(!at.apply(lane, lo - 4).equals("minecraft:white_concrete") && !at.apply(lane, hi + 4).equals("minecraft:white_concrete"),
                "зебра в три ряда с обеих сторон");
    }

    @Test
    void roadsAreLaidWithoutStepsToAnEntrance() {
        assertTrue(!plan(InfraOptions.DEFAULT, 30).steps(), "у дороги нет входа и ступеней к нему");
        assertTrue(!plan(InfraOptions.DEFAULT.withStandalone(true), 30).steps());
    }

    @Test
    void deadEndHasARoundTurningAreaWiderThanTheRoad() {
        InfraOptions o = InfraOptions.DEFAULT.withEnd(InfraOptions.End.DEAD_END).withLamps(false);
        BuildingPlan p = plan(o, 30);
        int margin = 4, xo = o.armLeftLength(), zo = o.junctionDepth();
        assertEquals(o.totalWidth() + 2 * InfraOptions.ROUND_EXTRA, zo);
        // посреди круга асфальт шире дороги: в ряду через середину асфальт выходит за проезжую часть
        int midZ = margin + zo / 2;
        long asphalt = p.ops().stream().filter(b -> b.pos().z() == midZ && b.pos().y() == 1 && b.variantKey() > 0
                && RoomTemplates.state(b.variantKey()).equals("minecraft:black_concrete")).count();
        assertTrue(asphalt > o.roadWidth(), "круг для разворота шире дороги: " + asphalt);
        assertEquals(0, literal(p, "minecraft:lime_concrete"), "у тупика светофоров нет");
        assertTrue(literal(plan(o.withStandalone(true), 30), "minecraft:black_concrete") > 0, "отдельный тупик строится");
        assertTrue(o.withStandalone(true).northStub() == 0 && xo == InfraOptions.ROUND_EXTRA);
    }

    @Test
    void deadEndParkingHasStallsOnBothRowsAndNoJunctionFixtures() {
        InfraOptions o = InfraOptions.DEFAULT.withEnd(InfraOptions.End.DEAD_END_PARKING).withLamps(false);
        BuildingPlan p = plan(o, 30);
        assertEquals(o.totalWidth() + 2 * InfraOptions.PARKING_EXTRA + 8, p.sizeX());
        int margin = 4, zo = o.junctionDepth();
        java.util.function.IntPredicate stallsAt = z -> p.ops().stream().anyMatch(b -> b.pos().z() == margin + z && b.pos().y() == 1
                && b.variantKey() > 0 && RoomTemplates.state(b.variantKey()).equals("minecraft:white_concrete"));
        assertTrue(stallsAt.test(2), "места у дальнего края");
        assertTrue(stallsAt.test(zo - 3), "места у въезда");
        assertEquals(0, literal(p, "minecraft:lime_concrete"));
    }

    @Test
    void busStopsOnBothSidesFaceTheirOwnCurb() {
        InfraOptions both = InfraOptions.DEFAULT.withBus(true).withBusBoth(true).withWalkLeft(6).withWalkRight(6).withStop(1).withLamps(false);
        BuildingPlan p = plan(both, 120);
        assertEquals(2 * 2 * 3, p.entities().size(), "две остановки с каждой стороны по три подушки");
        BuildingPlan one = plan(both.withBusBoth(false), 120);
        assertEquals(2 * 3, one.entities().size());
        // подушки спинкой наружу: справа на восток, слева на запад (поворот образца)
        long east = p.entities().stream().filter(e -> e.facing() == dev.anti.core.Facing.EAST).count();
        long west = p.entities().stream().filter(e -> e.facing() == dev.anti.core.Facing.WEST).count();
        assertEquals(6, east);
        assertEquals(6, west);
        assertTrue(both.busLeft());
        assertTrue(!both.withOneWay(true).busLeft(), "у односторонней дороги остановки только справа");
    }

    @Test
    void theWoodenStopRoofHasNoGapBetweenItsRidgeAndTheEdges() {
        InfraSamples.Stop wooden = InfraSamples.stop(5);
        boolean planksUnderRidge = wooden.cells().stream().anyMatch(c -> c.y() == 3 && c.state().startsWith("minecraft:oak_planks"));
        boolean ridge = wooden.cells().stream().anyMatch(c -> c.y() == 4 && c.state().startsWith("minecraft:oak_slab"));
        assertTrue(planksUnderRidge && ridge, "гребень стоит на целых досках, а не висит над плитой");
    }

    @Test
    void trafficLightsAndSignsAreAtLeastFiveBlocksApart() {
        InfraOptions o = InfraOptions.DEFAULT.withEnd(InfraOptions.End.CROSS).withLamps(false);
        BuildingPlan p = plan(o, 60);
        int margin = 4, x = margin + InfraOptions.ARM + o.walkLeft() + o.roadWidth();
        var zs = p.ops().stream().filter(b -> b.role() == Role.FURNITURE && b.variantKey() > 0 && b.pos().y() == 3 && b.pos().x() == x
                && RoomTemplates.state(b.variantKey()).startsWith("minecraft:blackstone_wall")).map(b -> b.pos().z()).sorted().toList();
        assertTrue(zs.size() >= 2, "светофор и знак у правого бордюра: " + zs);
        for (int i = 1; i < zs.size(); i++) {
            assertTrue(zs.get(i) - zs.get(i - 1) >= 5, "светофор и знак слишком близко: " + zs);
        }
    }
}
