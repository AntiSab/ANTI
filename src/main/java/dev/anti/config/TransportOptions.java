package dev.anti.config;

import dev.anti.transport.TrainComposer;
import dev.anti.transport.TransportKind;
import dev.anti.transport.VehicleScheme;

/**
 * Настройки транспорта (тип TRANSPORT): подкатегория, образец машины, перекраска и правка составов.
 *
 * @param kind    подкатегория: водный, колёсный, спецтехника, воздушный, ЖД
 * @param vehicle номер образца («w14»); пусто — образец подкатегории выбирается по seed
 * @param tone    тон материалов: как в образце, тёмный или светлый
 * @param dye     цвет кузова вместо яркого цвета образца («red», «light_blue»); пусто — как в образце
 * @param wagons  у составов («Поезд 1», 9, 10): число вагонов от 1; 0 — как в образце
 * @param cabs    у составов: кабин машиниста, 1 (с одной стороны) или 2 (с двух); 0 — как в образце
 * @param mix     у составов: вагоны вперемешку из всех вагонов, а не копии вагона образца
 */
public record TransportOptions(TransportKind kind, String vehicle, VehicleScheme.Tone tone, String dye, int wagons, int cabs, boolean mix) {
    public static final TransportOptions DEFAULT = new TransportOptions(TransportKind.WHEELED, "", VehicleScheme.Tone.ORIGINAL, "");

    public TransportOptions {
        kind = kind == null ? TransportKind.WHEELED : kind;
        vehicle = vehicle == null ? "" : vehicle;
        tone = tone == null ? VehicleScheme.Tone.ORIGINAL : tone;
        dye = dye == null ? "" : dye;
        wagons = Math.max(0, Math.min(TrainComposer.MAX_WAGONS, wagons));
        cabs = Math.max(0, Math.min(2, cabs));
    }

    public TransportOptions(TransportKind kind, String vehicle, VehicleScheme.Tone tone, String dye) {
        this(kind, vehicle, tone, dye, 0, 0, false);
    }

    public TransportOptions withKind(TransportKind v) {
        return new TransportOptions(v, "", tone, dye); // образец другой подкатегории не подходит
    }

    /** Другой образец: правки состава (вагоны, кабины, перемешивание) относились к прежнему и сбрасываются. */
    public TransportOptions withVehicle(String v) {
        return new TransportOptions(kind, v, tone, dye);
    }

    public TransportOptions withTone(VehicleScheme.Tone v) {
        return new TransportOptions(kind, vehicle, v, dye, wagons, cabs, mix);
    }

    public TransportOptions withDye(String v) {
        return new TransportOptions(kind, vehicle, tone, v, wagons, cabs, mix);
    }

    public TransportOptions withWagons(int v) {
        return new TransportOptions(kind, vehicle, tone, dye, v, cabs, mix);
    }

    public TransportOptions withCabs(int v) {
        return new TransportOptions(kind, vehicle, tone, dye, wagons, v, mix);
    }

    public TransportOptions withMix(boolean v) {
        return new TransportOptions(kind, vehicle, tone, dye, wagons, cabs, v);
    }

    /** Перекраска машины по настройкам. */
    public VehicleScheme scheme() {
        return new VehicleScheme(tone, dye.isEmpty() ? null : dye);
    }
}
