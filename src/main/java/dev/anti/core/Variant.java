package dev.anti.core;

/** Дополнительное уточнение для составных блоков. */
public enum Variant {
    NONE, DOOR_LOWER, DOOR_UPPER, SLAB_BOTTOM, SLAB_TOP, TRAPDOOR_BOTTOM, TRAPDOOR_TOP, /** Ступени вверх ногами. */ STAIRS_TOP,
    /** Открытый люк: стоит вертикально у грани клетки, противоположной facing (ставень, ламель, перегородка). */
    TRAPDOOR_OPEN,
    /** Бревно лёжа вдоль x или вдоль z (по умолчанию стоит вертикально). */
    AXIS_X, AXIS_Z,
    /** Кровать: изголовье и изножье (facing — от изножья к изголовью). */
    BED_HEAD, BED_FOOT
}
