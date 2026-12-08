package dev.anti.menu;

import dev.anti.core.Role;

/** Приблизительные цвета ролей для схематичного предпросмотра (не зависят от палитры). */
public final class RoleColors {
    private RoleColors() {}

    public static int argb(Role role) {
        return switch (role) {
            case FOUNDATION -> 0xFF7A7468;
            case STRUCTURE -> 0xFFB8B8B8;
            case FACADE_PRIMARY -> 0xFFEDEDED;
            case FACADE_SECONDARY -> 0xFF8C8C8C;
            case MURAL_SUN -> 0xFFFFD52A;
            case MURAL_RAY -> 0xFFFF8C24;
            case MURAL_DARK -> 0xFF171717;
            case MURAL_CREEPER -> 0xFF78C850;
            case MURAL_ZOMBIE -> 0xFF4F9B48;
            case MURAL_BLUE -> 0xFF2D4F9C;
            case MURAL_RED -> 0xFFB02E26;
            case MURAL_PINK -> 0xFFD5658F;
            case MURAL_PURPLE -> 0xFF641F9C;
            case MURAL_BROWN -> 0xFF60402A;
            case MURAL_WHITE -> 0xFFE0E0E0;
            case MURAL_CYAN -> 0xFF157788;
            case MURAL_GRAY -> 0xFF36393D;
            case MURAL_LBLUE -> 0xFF2389C6;
            case YARD_GRASS -> 0xFF5E9E3F;
            case YARD_LEAVES -> 0xFF3F7F2F;
            case YARD_MOSS -> 0xFF5A8F3C;
            case YARD_LOG -> 0xFF6B4F2A;
            case YARD_FENCE -> 0xFF8A6A3A;
            case WINDOW_PANE -> 0xFFA8D8EA;
            case WALL_POST -> 0xFF8A8A8A;
            case PORCH_STAIRS -> 0xFF7A7A7A;
            case MODERN_STAIRS -> 0xFFDADADA;
            case BRICK_WALL -> 0xFFA0522D;
            case STAIR_SNOW -> 0xFFF2F6F8;
            case STAIR_CARPET -> 0xFFE8E8E8;
            case LADDER -> 0xFF8B6B3E;
            case FLOOR -> 0xFFC9C9C9;
            case WINDOW -> 0xFF8FC4E8;
            case DOOR, BALCONY_DOOR -> 0xFF7A4B26;
            case STAIRS -> 0xFFB5844A;
            case ROOF_STAIRS, ROOF_BLOCK -> 0xFF4A4F63;
            case ROOF_TRIM -> 0xFF5E6378;
            case BALCONY_FLOOR -> 0xFFA9A9A9;
            case BALCONY_RAILING -> 0xFF333333;
            case AC_UNIT -> 0xFFD6D9DD;
            case AC_VENT -> 0xFF9DA3AA;
            case SHUTTER -> 0xFF6B4F33;
            case FRAME_SHELF -> 0xFFA0522D;
            case FRAME_STAIRS -> 0xFFB5651D;
            case FRAME_SLAB -> 0xFFC68642;
            case BALCONY_GATE -> 0xFF8B5A2B;
            case SILL -> 0xFFB0A89A;
            case INTERIOR_RAILING -> 0xFF8A6A3A;
            case AWNING -> 0xFFB02E26;
            case AWNING_ALT -> 0xFFF0F0F0;
            case WATER -> 0xFF3F76E4;
            case LAMP -> 0xFFF5C451;
            case PATH -> 0xFF94793E;
            case PLANT -> 0xFFE0473C;
            case GATE_PANEL -> 0xFFB4B4B4;
            case BENCH_BUTTON -> 0xFFB8945F;
            case CUSHION -> 0xFFC0392B;
            case CAMPFIRE_SEAT -> 0xFF6B5034;
            case BED -> 0xFFE9ECEC;
            case FURNITURE -> 0xFFA77B4F;
            case INTERIOR_DOOR -> 0xFF8A5A33;
            case CHAIR -> 0xFFB5844A;
            case TABLE -> 0xFFC2955A;
            case CABINET -> 0xFF8F6436;
            case TV -> 0xFF151515;
            case TOY -> 0xFFE0473C;
            case BOOKSHELF -> 0xFF9C7A4C;
            case STOVE -> 0xFF5B5B5B;
            case SINK -> 0xFF3F76E4;
            case APPLIANCE -> 0xFFDCDCDC;
            case RUG -> 0xFFA02722;
            case POT_PLANT -> 0xFF5C8A3A;
            case COUNTER -> 0xFFEDE8E0;
            case TERRAIN_FILL -> 0xFF866043;
            case TRASH_BIN -> 0xFF4A4A4A;
            case INSULATOR -> 0xFFC87533;
            case TREE_TRUNK -> 0xFF6E5332;
            case TREE_CROWN -> 0xFF4E8A3A;
            case AIR -> 0x00000000;
        };
    }
}
