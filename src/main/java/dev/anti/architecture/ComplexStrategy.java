package dev.anti.architecture;

import dev.anti.config.BuildingSpec;
import dev.anti.config.BuildingType;
import dev.anti.core.BuildingPlan;

/**
 * Комплексы: нежилые постройки на участке — баня, склад, магазин, ларьки, парк, пожарная часть, полиция, больница,
 * торговый центр, торговые ряды, рынок, гаражи, АЗС, школа, кафе, стоянка (и двухъярусная), двор, детская площадка,
 * спортплощадка, сквер, стройплощадка, озеро. Подкатегория берётся из spec.complexKind().
 */
public final class ComplexStrategy implements BuildingStrategy {
    @Override
    public BuildingType type() {
        return BuildingType.COMPLEX;
    }

    @Override
    public BuildingPlan plan(BuildingSpec spec) {
        if (spec.type() != BuildingType.COMPLEX) {
            throw new IllegalArgumentException("Не тот тип здания: " + spec.type());
        }
        BuildingSpec checked = CheckedSpec.require(spec);
        ComplexSite c = new ComplexSite(checked);
        switch (checked.complexKind()) {
            case BATHHOUSE -> ComplexBuildings.bathhouse(c);
            case WAREHOUSE -> ComplexBuildings.warehouse(c);
            case SHOP -> ComplexBuildings.shop(c);
            case KIOSK -> ComplexBuildings.kiosks(c);
            case PARK -> ComplexOpen.park(c);
            case FIRE_STATION -> ComplexCivic.fireStation(c);
            case POLICE_STATION -> ComplexCivic.policeStation(c);
            case HOSPITAL -> ComplexCivic.hospital(c);
            case MALL -> ComplexPublic.mall(c);
            case MARKET_ROWS -> ComplexPublic.marketRows(c);
            case MARKET -> ComplexOpen.market(c);
            case GARAGES -> ComplexBuildings.garages(c);
            case GAS_STATION -> ComplexCivic.gasStation(c);
            case SCHOOL -> ComplexPublic.school(c);
            case CAFE -> ComplexBuildings.cafe(c);
            case POWER_PLANT -> ComplexIndustry.powerPlant(c);
            case TRANSFORMER -> ComplexIndustry.transformer(c);
            case PARKING -> ComplexYards.parking(c);
            case COURTYARD -> ComplexYards.courtyard(c);
            case YARD -> ComplexYards.yard(c);
            case DRIVEWAY -> ComplexYards.driveway(c);
            case PARKING_DECK -> ComplexYards.parkingDeck(c);
            case PLAYGROUND -> ComplexYards.playgroundLot(c);
            case SPORTS_GROUND -> ComplexYards.sportsGround(c);
            case GARDEN -> ComplexYards.square(c);
            case CONSTRUCTION -> ComplexConstruction.site(c);
            case LAKE -> ComplexLake.lake(c);
        }
        c.applyShape();
        return Glazing.apply(c.finish(), checked);
    }
}
