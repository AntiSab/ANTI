package dev.anti.config;

/** Архитектурный язык частного дома: материал стен, обрамление окон, крыльцо и характер силуэта. */
public enum HouseStyle {
    /** Сайдинг и наличники: светлые стены, окна в рамках. */
    SIDING,
    /** Скандинавский: тёмная вертикальная доска, высокие окна, широкий свес. */
    SCANDINAVIAN,
    /** Кирпич с белыми откосами и угловой перевязкой. */
    BRICK,
    /** Изба: бревенчатый сруб, резные наличники, высокое крыльцо. */
    IZBA,
    /** Модерн-куб: штукатурка и дерево, ленточное остекление, плоская кровля с козырьком. */
    MODERN_CUBE,
    /** Ранчо: низкий и длинный дом с верандой по фасаду. */
    RANCH,
    /** Японский: рейки, помост-энгава, большой свес кровли. */
    JAPANESE,
    /** Средиземноморская вилла: белая штукатурка, ставни, каменный цоколь. */
    MEDITERRANEAN;

    /** Типичная для стиля форма крыши: подставляется в меню при смене стиля. */
    public RoofShape preferredRoof() {
        return switch (this) {
            case SIDING, SCANDINAVIAN, IZBA -> RoofShape.GABLE;
            case BRICK, JAPANESE, MEDITERRANEAN -> RoofShape.HIP;
            case MODERN_CUBE -> RoofShape.FLAT;
            case RANCH -> RoofShape.HALF_HIP_GABLE;
        };
    }

    /** Типичный свес крыши для стиля, блоков. */
    public int preferredOverhang() {
        return switch (this) {
            case JAPANESE, SCANDINAVIAN -> 2;
            case MODERN_CUBE -> 0;
            default -> 1;
        };
    }
}
