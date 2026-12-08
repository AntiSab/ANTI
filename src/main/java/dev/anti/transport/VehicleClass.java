package dev.anti.transport;

/**
 * Класс машины по габаритам. У колёсных образцы подобраны по длине отсека витрины (10, 11, 13, 17–18, 23 блока при ширине
 * 5: кузов в 3 блока и шины по бокам), у спецтехники — по названию, которое дал игрок: грузовик (фура, лесовоз, камаз), прицеп, машина, кран, оборудование.
 */
public enum VehicleClass {
    MICRO(TransportKind.WHEELED), COMPACT(TransportKind.WHEELED), STANDARD(TransportKind.WHEELED),
    ARTICULATED(TransportKind.WHEELED), BUS(TransportKind.WHEELED),
    /** Пожарные машины: стоят в залах пожарных частей. */
    FIRE(TransportKind.WHEELED),
    POLICE(TransportKind.WHEELED),
    /** Самолёты и вертолёты: размах крыльев задаёт ширину образца, нос — на +x. */
    PLANE(TransportKind.AIR),
    /** Лодки, катера и суда водного транспорта. */
    SHIP(TransportKind.WATER),
    /** Поезд целиком (десятки блоков в длину) и отдельный вагон или локомотив (15 блоков). */
    TRAIN(TransportKind.RAIL), RAILCAR(TransportKind.RAIL),
    /** Части разобранных составов (см. {@link TrainComposer}): локомотив или кабина по краю состава и вагон для середины. */
    LOCOMOTIVE(TransportKind.RAIL), WAGON(TransportKind.RAIL),
    TRUCK(TransportKind.SPECIAL), TRAILER(TransportKind.SPECIAL), MACHINE(TransportKind.SPECIAL), CRANE(TransportKind.SPECIAL),
    /** Оборудование стройки: тачки, ящики, бочки, водонапорная башня, платформы. */
    EQUIPMENT(TransportKind.SPECIAL),
    /** Что это за машина, пока не разобрано: подпись «(?)». */
    UNKNOWN(null);

    private final TransportKind kind;

    VehicleClass(TransportKind kind) {
        this.kind = kind;
    }

    /** Подпись класса для интерфейса: у неразобранных — «(?)». */
    public String label() {
        return this == UNKNOWN ? "(?)" : name();
    }

    /** Подкатегория класса; у {@link #UNKNOWN} — null, неразобранные образцы живут в своей подкатегории. */
    public TransportKind kind() {
        return kind;
    }
}
