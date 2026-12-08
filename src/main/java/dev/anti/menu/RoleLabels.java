package dev.anti.menu;

import java.util.ArrayList;
import java.util.List;

import dev.anti.core.Role;

/** Русские названия ролей блоков для редактора палитр. */
public final class RoleLabels {
    private RoleLabels() {}

    public static String of(Role role) {
        return dev.anti.lang.Lang.tr(russian(role));
    }

    private static String russian(Role role) {
        return switch (role) {
            case FOUNDATION -> "Фундамент и цоколь";
            case STRUCTURE -> "Угловые столбцы";
            case FACADE_PRIMARY -> "Стены (основные)";
            case FACADE_SECONDARY -> "Стены (акцент, пояса)";
            case MURAL_SUN -> "Роспись: солнце (жёлтый блок)";
            case MURAL_RAY -> "Роспись: лучи солнца (оранжевый блок)";
            case MURAL_DARK -> "Роспись: тёмные детали и контуры";
            case MURAL_CREEPER -> "Роспись: голова крипера (лаймовый блок)";
            case MURAL_ZOMBIE -> "Роспись: лицо зомби (зелёный блок)";
            case MURAL_BLUE -> "Роспись: синяя плитка (синий блок)";
            case MURAL_RED -> "Роспись: красный";
            case MURAL_PINK -> "Роспись: розовый";
            case MURAL_PURPLE -> "Роспись: фиолетовый";
            case MURAL_BROWN -> "Роспись: коричневый";
            case MURAL_WHITE -> "Роспись: белый";
            case MURAL_CYAN -> "Роспись: бирюзовый";
            case MURAL_GRAY -> "Роспись: тёмно-серый";
            case MURAL_LBLUE -> "Роспись: голубой";
            case YARD_GRASS -> "Двор: трава (основание)";
            case YARD_LEAVES -> "Двор: листва (кусты и кроны)";
            case YARD_MOSS -> "Двор: мох (кроны, плети)";
            case YARD_LOG -> "Двор: брёвна (стволы)";
            case YARD_FENCE -> "Двор: заборчик (стволы, ограды)";
            case WINDOW_PANE -> "Стеклянные панели входных групп (по умолчанию в цвет окна)";
            case WALL_POST -> "Тонкие столбы входных групп (по умолчанию из материала фундамента)";
            case PORCH_STAIRS -> "Ступени каменного крыльца (по умолчанию из материала фундамента)";
            case MODERN_STAIRS -> "Ступени современной входной группы (по умолчанию из основной облицовки)";
            case BRICK_WALL -> "Кирпичные вставки кирпичного дома (вид кирпича по умолчанию подбирается под основную облицовку)";
            case STAIR_SNOW -> "Лестница: рыхлый снег в центре винтовой на 1 этаже";
            case STAIR_CARPET -> "Лестница: ковёр над рыхлым снегом (1 раз)";
            case LADDER -> "Лестница: вертикальная скоба в маленьком доме (по умолчанию обычная лестница)";
            case FLOOR -> "Полы и потолки";
            case WINDOW -> "Окна (стекло)";
            case DOOR -> "Входная дверь";
            case STAIRS -> "Лестница внутри";
            case ROOF_STAIRS -> "Крыша: скаты";
            case ROOF_BLOCK -> "Крыша: конёк, плоская";
            case ROOF_TRIM -> "Крыша: парапет";
            case BALCONY_FLOOR -> "Балкон: плиты пола";
            case BALCONY_RAILING -> "Балкон: прутья (любые прутья становятся вощёными медными, стадия — по цвету облицовки)";
            case BALCONY_DOOR -> "Балкон: дверь";
            case AC_UNIT -> "Кондиционер: блок";
            case AC_VENT -> "Кондиционер: люк";
            case SHUTTER -> "Люки на фасаде: ставни, рамки окон, ламели (по умолчанию из дерева двери)";
            case FRAME_SHELF -> "Рамки окон доходного дома: боковины из полок (по умолчанию из дерева двери)";
            case FRAME_STAIRS -> "Рамки окон доходного дома: ступени арок и подоконников";
            case FRAME_SLAB -> "Рамки окон доходного дома: плиты замков и фронтончиков";
            case BALCONY_GATE -> "Балкон: калитка в ограждении (по умолчанию из дерева двери)";
            case SILL -> "Подоконники, перемычки";
            case INTERIOR_RAILING -> "Перила у лестницы";
            case AWNING -> "Комплексы: навес, полоса 1";
            case AWNING_ALT -> "Комплексы: навес, полоса 2";
            case WATER -> "Комплексы: вода фонтанов и бассейнов";
            case LAMP -> "Комплексы: фонарь";
            case PATH -> "Комплексы: дорожки парка";
            case PLANT -> "Комплексы: цветы клумб (мак по умолчанию — смесь цветов)";
            case GATE_PANEL -> "Комплексы: ворота гаражей и складов (люки)";
            case BENCH_BUTTON -> "Лавочки: кнопки на сиденье (по умолчанию из дерева двери)";
            case CUSHION -> "Лавочки: подушки (сущности-подушки разных цветов, палитра не меняет)";
            case CAMPFIRE_SEAT -> "Лавочки: костёр-сиденье (не горит)";
            case BED -> "Интерьер: кровати (белая по умолчанию — разные цвета)";
            case FURNITURE -> "Интерьер: мебель по образцам комнат (блоки образца, палитра не меняет)";
            case INTERIOR_DOOR -> "Интерьер: межкомнатные двери (по умолчанию из дерева входной двери)";
            case CHAIR -> "Интерьер: стулья и диваны (ступени из дерева двери)";
            case TABLE -> "Интерьер: столы (плиты из дерева двери)";
            case CABINET -> "Интерьер: шкафы и полки (полки из дерева двери)";
            case TV -> "Интерьер: телевизор";
            case TOY -> "Интерьер: игрушки (шерсть разных цветов)";
            case BOOKSHELF -> "Интерьер: книжные полки";
            case STOVE -> "Интерьер: плита (коптильня)";
            case SINK -> "Интерьер: мойка и ванна (котёл с водой)";
            case APPLIANCE -> "Интерьер: холодильник, стиральная машина";
            case RUG -> "Интерьер: ковры (красный по умолчанию — разные цвета)";
            case POT_PLANT -> "Интерьер: цветы в горшках";
            case COUNTER -> "Интерьер: кухонная столешница";
            case TERRAIN_FILL -> "Подсыпка под газоном при посадке на рельеф";
            case TRASH_BIN -> "Урна у лавочки (котёл)";
            case INSULATOR -> "Изоляторы трансформаторов (громоотвод)";
            case TREE_TRUNK -> "Деревья: стволы (порода — по образцу дерева, палитра не меняет)";
            case TREE_CROWN -> "Деревья: кроны (порода — по образцу дерева, палитра не меняет)";
            case AIR -> "Воздух";
        };
    }

    /** Роли, которые можно настраивать в палитре (все, кроме воздуха). */
    public static List<Role> editable() {
        List<Role> roles = new ArrayList<>();
        for (Role r : Role.values()) {
            if (r != Role.AIR) {
                roles.add(r);
            }
        }
        return roles;
    }

    /** Роли, показываемые значками в списке палитр: что видно на готовом доме в первую очередь. */
    public static List<Role> keyRoles() {
        return List.of(Role.FACADE_PRIMARY, Role.FACADE_SECONDARY, Role.FOUNDATION, Role.ROOF_STAIRS,
                Role.FLOOR, Role.WINDOW, Role.DOOR, Role.BALCONY_RAILING, Role.AC_UNIT);
    }
}
