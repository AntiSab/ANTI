package dev.anti.architecture;

import dev.anti.config.BuildingSpec;
import dev.anti.config.BuildingType;
import dev.anti.config.TransportOptions;
import dev.anti.core.BuildingPlan;
import dev.anti.transport.TrainComposer;
import dev.anti.transport.VehicleLibrary;
import dev.anti.transport.VehicleModel;
import dev.anti.transport.VehiclePlans;

/**
 * Транспорт: машина по образцу игрока (см. {@link dev.anti.transport}). Размеры, этажи и палитра здания на неё не действуют:
 * габариты задаёт образец, цвет — перекраска {@link TransportOptions}.
 */
public final class TransportStrategy implements BuildingStrategy {
    @Override
    public BuildingType type() {
        return BuildingType.TRANSPORT;
    }

    /** Образец по настройкам: выбранный или, если не выбран, подобранный по seed в подкатегории; null — образцов нет. */
    public static VehicleModel model(BuildingSpec spec) {
        TransportOptions t = spec.transport();
        VehicleModel chosen = VehicleLibrary.get(t.vehicle()).filter(m -> m.kind() == t.kind()).orElse(null);
        VehicleModel model = chosen != null ? chosen : VehicleLibrary.pick(t.kind(), spec.seed());
        // у составов вагоны, кабины и перемешивание правятся игроком
        return TrainComposer.compose(model, t.wagons(), t.cabs(), t.mix(), spec.seed());
    }

    @Override
    public BuildingPlan plan(BuildingSpec spec) {
        if (spec.type() != BuildingType.TRANSPORT) {
            throw new IllegalArgumentException("Не транспорт: " + spec.type());
        }
        VehicleModel model = model(spec);
        if (model == null) {
            throw new IllegalArgumentException("Для подкатегории " + spec.transport().kind() + " пока нет образцов");
        }
        return VehiclePlans.plan(model, spec.transport().scheme());
    }
}
