package dev.anti.core;

/**
 * Одна операция размещения.
 * facing: для лестниц — направление подъёма (свойство facing лестницы Minecraft);
 * для двери — свойство facing двери (направление «внутрь» здания, как при установке игроком снаружи);
 * для люка — сторона, куда он смотрит.
 * mask: для ограждений — биты соединений по сторонам N=1, E=2, S=4, W=8 (порядок Facing).
 * variantKey: если не 0, блок из вариантов палитры выбирается по этому ключу, а не по позиции,
 * поэтому все блоки одного элемента (например, одного балкона) получают один материал.
 * section: номер секции здания (у таунхауса — подъезда); у каждой секции может быть своя палитра.
 */
public record BlockOp(Pos pos, Role role, Facing facing, Variant variant, int mask, int variantKey, int section) {
    public BlockOp(Pos pos, Role role, Facing facing, Variant variant) {
        this(pos, role, facing, variant, 0, 0, 0);
    }

    public BlockOp(Pos pos, Role role, Facing facing, Variant variant, int mask) {
        this(pos, role, facing, variant, mask, 0, 0);
    }

    public BlockOp(Pos pos, Role role, Facing facing, Variant variant, int mask, int variantKey) {
        this(pos, role, facing, variant, mask, variantKey, 0);
    }

    public BlockOp withMask(int newMask) {
        return new BlockOp(pos, role, facing, variant, newMask, variantKey, section);
    }

    public BlockOp withKey(int key) {
        return new BlockOp(pos, role, facing, variant, mask, key, section);
    }

    public BlockOp withSection(int newSection) {
        return new BlockOp(pos, role, facing, variant, mask, variantKey, newSection);
    }

    public boolean connects(Facing side) {
        return (mask & (1 << side.ordinal())) != 0;
    }

    /** Поворот маски соединений вместе со зданием. */
    public static int rotateMask(int mask, Rotation rotation) {
        int result = 0;
        for (int i = 0; i < 4; i++) {
            if ((mask & (1 << i)) != 0) {
                result |= 1 << ((i + rotation.quarterTurns()) & 3);
            }
        }
        return result;
    }
}
