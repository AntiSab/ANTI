package dev.anti.build;

import dev.anti.architecture.PrivateHouseStrategy;
import dev.anti.config.BuildingSpec;
import dev.anti.config.BuildingType;
import dev.anti.config.SpecValidator;
import dev.anti.core.BlockOp;
import dev.anti.core.BuildingPlan;
import dev.anti.core.Facing;
import dev.anti.core.Pos;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.function.IntUnaryOperator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** «Магнит» дома к рельефу: уровень земли выбирается по склону под домом, а не по ногам игрока. */
class TerrainSettleTest {
    /** Рельеф: высота земли по x, всё ниже — грунт. */
    private static TerrainFit.Probe slope(IntUnaryOperator height) {
        return new TerrainFit.Probe() {
            public boolean hollow(int x, int y, int z) { return y > height.applyAsInt(x); }
            public boolean natural(int x, int y, int z) { return y <= height.applyAsInt(x); }
            public boolean ground(int x, int y, int z) { return y <= height.applyAsInt(x); }
            public boolean isOutsideBuildHeight(int y) { return y < -64 || y > 319; }
        };
    }

    private static BuildingPlan house() {
        BuildingSpec s = SpecValidator.validate(BuildingSpec.defaultsFor(BuildingType.PRIVATE_HOUSE).toBuilder().seed(3).build(), 1000).spec();
        return new PrivateHouseStrategy().plan(s);
    }

    private static int lowestGround(List<BlockOp> ops, int ground) {
        return ops.stream().filter(o -> o.pos().y() < ground).mapToInt(o -> o.pos().y()).min().orElse(ground);
    }

    @Test
    void flatGroundKeepsTheLevelUnderThePlayersFeet() {
        BuildingPlan p = house();
        Placement feet = new Placement(new Pos(0, 71, 0), Facing.NORTH);
        assertEquals(feet, feet.settled(p, slope(x -> 70)));
    }

    @Test
    void levelDoesNotDependOnWhereThePlayerStood() {
        BuildingPlan p = house();
        TerrainFit.Probe hill = slope(x -> 60 + Math.floorDiv(x, 2)); // два блока вдоль — блок вверх
        Placement a = new Placement(new Pos(5, 75, 0), Facing.NORTH).settled(p, hill);
        Placement b = new Placement(new Pos(5, 62, 0), Facing.NORTH).settled(p, hill);
        assertEquals(a, b);
        assertEquals(a, a.settled(p, hill), "повторный расчёт даёт тот же уровень");
    }

    @Test
    void aHouseOnASlopeSinksIntoItInsteadOfStandingOnLongColumns() {
        BuildingPlan p = house();
        TerrainFit.Probe hill = slope(x -> 40 + x); // крутой склон: на ширину дома — десятки блоков перепада
        Placement feet = new Placement(new Pos(10, 71, 0), Facing.NORTH);
        Placement settled = feet.settled(p, hill);
        int fillOld = feet.groundY() - lowestGround(feet.fitted(p, hill, false).ops(), feet.groundY());
        int fillNew = settled.groundY() - lowestGround(settled.fitted(p, hill, false).ops(), settled.groundY());
        assertTrue(fillNew < fillOld, "подсыпка под нижним краем: было " + fillOld + ", стало " + fillNew);
        assertTrue(fillNew <= TerrainFit.MAX_PLINTH + 2, "столбы под домом: " + fillNew);
    }

    @Test
    void roadsAreLeftToTheirOwnProfile() {
        BuildingSpec s = SpecValidator.validate(BuildingSpec.defaultsFor(BuildingType.INFRASTRUCTURE).toBuilder().depth(48).seed(3).build(), 1000).spec();
        BuildingPlan road = new dev.anti.architecture.InfrastructureStrategy().plan(s);
        Placement at = new Placement(new Pos(0, 71, 0), Facing.NORTH);
        assertEquals(at, at.settled(road, slope(x -> 40 + x)));
    }
}
