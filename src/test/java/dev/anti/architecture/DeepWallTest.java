package dev.anti.architecture;

import dev.anti.config.BuildingSpec;
import dev.anti.config.BuildingType;
import dev.anti.config.RoofShape;
import dev.anti.config.SpecValidator;
import dev.anti.core.BlockOp;
import dev.anti.core.BuildingPlan;
import dev.anti.core.Role;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Глубокие стены (толщина 2–3): окна утоплены, снаружи остаётся ниша с откосами. */
class DeepWallTest {
    private static BuildingStrategy strategy(BuildingType type) {
        return switch (type) {
            case PRIVATE_HOUSE -> new PrivateHouseStrategy();
            case PANEL_BLOCK -> new PanelBlockStrategy();
            case MODERN_TOWER -> new ModernTowerStrategy();
            case COMPLEX -> new ComplexStrategy();
            case INFRASTRUCTURE -> new InfrastructureStrategy();
            case TRANSPORT -> new TransportStrategy();
        };
    }

    @Test
    void balconyDoorsSitInTheNicheAndDepthThreeMakesClosedLoggias() {
        for (BuildingType type : new BuildingType[] {BuildingType.PRIVATE_HOUSE, BuildingType.PANEL_BLOCK}) {
            for (int wall = 2; wall <= 3; wall++) {
                BuildingSpec s = BuildingSpec.defaultsFor(type).toBuilder().wallThickness(wall)
                        .balconies(dev.anti.config.BalconyPattern.ALL).balconyChance(100).floors(3)
                        .roofShape(RoofShape.GABLE).build();
                s = SpecValidator.validate(s, 1000).spec();
                BuildingPlan p = strategy(type).plan(s);
                int m = p.margin();
                long doors = 0, floors = 0;
                for (BlockOp o : p.ops()) {
                    int bx = o.pos().x() - m, bz = o.pos().z() - m;
                    boolean onBody = bx >= 0 && bx < s.width() && bz >= 0 && bz < s.depth();
                    boolean outerFace = onBody && (bx == 0 || bx == s.width() - 1 || bz == 0 || bz == s.depth() - 1);
                    if (o.role() == Role.BALCONY_DOOR) {
                        doors++;
                        assertFalse(outerFace, type + " wall " + wall + ": балконная дверь на внешней грани " + o.pos());
                    }
                    if (o.role() == Role.BALCONY_FLOOR && o.pos().y() > s.foundationDepth() + s.floorHeight()) {
                        floors++;
                    }
                }
                assertTrue(doors > 0, type + " wall " + wall + ": нет балконных дверей");
                if (wall == 3) {
                    assertEquals(0, floors, type + ": при глубине 3 вместо балконов должны быть закрытые лоджии");
                } else {
                    assertTrue(floors > 0, type + ": при глубине 2 балконы остаются выносными");
                }
            }
        }
    }

    @Test
    void windowsSitAtTheInnerFaceOfThickWalls() {
        for (BuildingType type : BuildingType.values()) {
            if (type == BuildingType.COMPLEX || type == BuildingType.INFRASTRUCTURE || type == BuildingType.TRANSPORT) {
                continue; // у комплексов стены в один блок, у дорог и машин стен нет
            }
            for (int wall = 2; wall <= 3; wall++) {
                BuildingSpec s = BuildingSpec.defaultsFor(type).toBuilder().wallThickness(wall)
                        .balconies(dev.anti.config.BalconyPattern.NONE)
                        .roofShape(type == BuildingType.MODERN_TOWER ? RoofShape.FLAT : RoofShape.GABLE).build();
                s = SpecValidator.validate(s, 1000).spec();
                BuildingPlan p = strategy(type).plan(s);
                int m = p.margin();
                int top = s.foundationDepth() + s.floors() * s.floorHeight();
                long windows = 0;
                long outer = 0;
                long trim = 0;
                long proud = 0;
                for (BlockOp o : p.ops()) {
                    int bx = o.pos().x() - m, bz = o.pos().z() - m;
                    boolean onBody = bx >= 0 && bx < s.width() && bz >= 0 && bz < s.depth();
                    boolean face = onBody && (bx == 0 || bx == s.width() - 1 || bz == 0 || bz == s.depth() - 1);
                    if (o.role() == Role.WINDOW && o.pos().y() <= top && onBody) {
                        windows++;
                        if (face) {
                            outer++;
                        }
                    }
                    if (o.role() == Role.FACADE_SECONDARY && onBody) {
                        trim++;
                    }
                    if (o.role() == Role.FACADE_SECONDARY && !onBody && o.pos().y() <= top) {
                        proud++;
                    }
                }
                assertTrue(windows > 0, type + " wall " + wall + ": нет окон");
                assertEquals(0, outer, type + " wall " + wall + ": стекло стоит на внешней грани, ниши нет");
                if (type != BuildingType.MODERN_TOWER) {
                    assertTrue(trim > 0, type + " wall " + wall + ": нет откосов ниши");
                    assertEquals(0, proud, type + " wall " + wall + ": рельеф не должен выходить за наружную плоскость углов");
                }
            }
        }
    }
}
