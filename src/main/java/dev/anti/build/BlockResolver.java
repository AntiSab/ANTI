package dev.anti.build;

import dev.anti.architecture.TreeLibrary;
import dev.anti.core.BlockKind;
import dev.anti.core.BlockOp;
import dev.anti.core.Facing;
import dev.anti.core.Role;
import dev.anti.core.Variant;
import dev.anti.materials.Palette;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.CrossCollisionBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.resources.Identifier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.EmptyBlockGetter;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Превращает роль из плана в конкретное состояние блока по палитре.
 * До постройки проверяет все блоки палитры: существование в реестре и совместимость с ролью;
 * при проблеме подставляет запасной блок роли и запоминает предупреждение (без повторов).
 * Блок для клетки выбирается из вариантов по весу детерминированно (seed + позиция).
 */
public final class BlockResolver {
    private final List<Palette> palettes;
    private final int seed;
    private final List<Map<Role, Map<String, BlockState>>> resolved = new ArrayList<>();
    private final Set<String> warnings = new LinkedHashSet<>();
    private int minY, maxY;           // высотный диапазон постройки для градиентов палитр (maxY == minY — градиента нет)

    public BlockResolver(Palette palette, int seed) {
        this(List.of(palette), seed);
    }

    /** Несколько палитр: операция секции i берёт палитру i по кругу (подъезды таунхауса разного цвета). */
    public BlockResolver(List<Palette> palettes, int seed) {
        if (palettes.isEmpty()) {
            throw new IllegalArgumentException("Нужна хотя бы одна палитра");
        }
        this.palettes = List.copyOf(palettes);
        this.seed = seed;
        for (Palette palette : this.palettes) {
            Map<Role, Map<String, BlockState>> perRole = new EnumMap<>(Role.class);
            for (Role role : Role.values()) {
                Map<String, BlockState> byId = new HashMap<>();
                if (role == Role.AIR) {
                    byId.put(role.defaultBlockId(), Blocks.AIR.defaultBlockState());
                } else {
                    for (String id : palette.candidateBlocks(role)) {
                        byId.put(id, resolveOne(role, id));
                    }
                }
                perRole.put(role, byId);
            }
            fixWindowContrast(palette, perRole);
            matchRoofBlockToStairs(palette, perRole);
            resolved.add(perRole);
        }
    }

    /** Диапазон высот постройки в тех же координатах, что и позиции операций: нужен роли-градиенту палитры. */
    public BlockResolver withYRange(int minY, int maxY) {
        this.minY = minY;
        this.maxY = maxY;
        return this;
    }

    /** Цвета кроватей и ковров в квартирах. */
    private static final String[] DYES = {"white", "red", "blue", "green", "yellow", "orange", "light_blue", "purple", "lime",
            "pink", "cyan", "gray", "light_gray", "brown", "magenta"};

    /** Цветы клумб, если палитра не задала свои. */
    private static final String[] FLOWERS = {"minecraft:poppy", "minecraft:dandelion", "minecraft:cornflower",
            "minecraft:oxeye_daisy", "minecraft:allium", "minecraft:azure_bluet", "minecraft:pink_tulip"};

    private static final String[] WINDOW_ALTERNATIVES = {"minecraft:glass", "minecraft:light_blue_stained_glass",
            "minecraft:white_stained_glass", "minecraft:black_stained_glass", "minecraft:gray_stained_glass"};

    /** Яркость блока по цвету на карте (0–255); у прозрачных блоков цвета нет — считаем их средними. */
    private static double luminance(BlockState state) {
        int rgb = state.getBlock().defaultMapColor().col;
        if (rgb == 0) {
            return 150;
        }
        return 0.299 * ((rgb >> 16) & 255) + 0.587 * ((rgb >> 8) & 255) + 0.114 * (rgb & 255);
    }

    /**
     * Стекло не должно сливаться с фасадом: если яркость окна и основной облицовки почти совпадает (чёрное стекло
     * в чёрной стене, белое в белой), окно заменяется на то из запасных стёкол, что сильнее всего отличается по яркости.
     */
    private void fixWindowContrast(Palette palette, Map<Role, Map<String, BlockState>> perRole) {
        Map<String, BlockState> facade = perRole.get(Role.FACADE_PRIMARY);
        Map<String, BlockState> windows = perRole.get(Role.WINDOW);
        if (facade == null || windows == null || facade.isEmpty()) {
            return;
        }
        double fl = 0;
        for (BlockState s : facade.values()) {
            fl += luminance(s);
        }
        fl /= facade.size();
        for (Map.Entry<String, BlockState> e : windows.entrySet()) {
            if (Math.abs(luminance(e.getValue()) - fl) >= 45) {
                continue;
            }
            BlockState best = null;
            String bestId = null;
            double bestDiff = -1;
            for (String alt : WINDOW_ALTERNATIVES) {
                BlockState st = lookup(alt);
                if (st != null && Math.abs(luminance(st) - fl) > bestDiff) {
                    bestDiff = Math.abs(luminance(st) - fl);
                    best = st;
                    bestId = alt;
                }
            }
            if (best != null && bestDiff >= 45) {
                warnings.add("Палитра «" + palette.id() + "»: окно «" + e.getKey() + "» сливалось с облицовкой, заменено на " + bestId + ".");
                e.setValue(best);
            }
        }
    }

    /**
     * Скат строится ступенями и полными блоками вперемешку; если у палитры они из разных материалов
     * (серый камень рядом с тёмно-красными ступенями), кровля идёт полосами. Полный блок берём из того же
     * материала, что и ступени (X_stairs → X, Xs, X_planks), когда такой блок существует.
     */
    private void matchRoofBlockToStairs(Palette palette, Map<Role, Map<String, BlockState>> perRole) {
        if (palette.variants().containsKey(Role.ROOF_BLOCK) || palette.variants().containsKey(Role.ROOF_STAIRS)) {
            return;
        }
        String stairs = palette.blockFor(Role.ROOF_STAIRS);
        if (stairs == null || !stairs.endsWith("_stairs")) {
            return;
        }
        String stem = stairs.substring(0, stairs.length() - "_stairs".length());
        for (String candidate : new String[] {stem, stem + "s", stem + "_planks", stem + "_block"}) {
            BlockState state = lookup(candidate);
            if (state != null && isCompatible(Role.ROOF_BLOCK, state)) {
                Map<String, BlockState> blocks = perRole.get(Role.ROOF_BLOCK);
                for (Map.Entry<String, BlockState> e : blocks.entrySet()) {
                    e.setValue(state);
                }
                return;
            }
        }
    }

    public List<String> warnings() {
        return new ArrayList<>(warnings);
    }

    private BlockState resolveOne(Role role, String id) {
        BlockState state = lookup(id);
        if (state == null) {
            warnings.add("Блок «" + id + "» (роль " + role.jsonName() + ") не найден, использован " + role.defaultBlockId() + ".");
            state = lookup(role.defaultBlockId());
        } else if (!compatible(role, state)) {
            warnings.add("Блок «" + id + "» несовместим с ролью " + role.jsonName() + ", использован " + role.defaultBlockId() + ".");
            state = lookup(role.defaultBlockId());
        }
        if (state == null) {
            throw new IllegalStateException("Не найден стандартный блок " + role.defaultBlockId());
        }
        return state;
    }

    private static BlockState lookup(String id) {
        Identifier identifier = Identifier.tryParse(id);
        if (identifier == null) {
            return null;
        }
        return BuiltInRegistries.BLOCK.get(identifier).map(holder -> holder.value().defaultBlockState()).orElse(null);
    }

    /** Подходит ли блок для роли (ступени для лестницы, дверь для двери, полный блок для стен и т.д.). */
    public static boolean isCompatible(Role role, BlockState state) {
        try {
            return compatible(role, state);
        } catch (RuntimeException e) {
            return false; // блок с нестандартной формой, не отвечающий на запрос без мира
        }
    }

    private static boolean compatible(Role role, BlockState state) {
        Block block = state.getBlock();
        if (role == Role.STAIR_SNOW || role == Role.STAIR_CARPET) {
            return true; // рыхлый снег и ковёр центра винтовой лестницы — не полные блоки, но ставятся как есть
        }
        if (role == Role.WATER || role == Role.LAMP || role == Role.PATH || role == Role.PLANT || role == Role.CUSHION
                || role == Role.SINK || role == Role.RUG || role == Role.POT_PLANT
                || role == Role.TRASH_BIN || role == Role.INSULATOR) {
            return true; // вода, фонарь, дорожка и цветы комплексов — не полные блоки, но ставятся как есть
        }
        return switch (role.kind()) {
            case STAIRS -> block instanceof StairBlock;
            case DOOR -> block instanceof DoorBlock;
            case SLAB -> block instanceof SlabBlock;
            case TRAPDOOR -> block instanceof TrapDoorBlock;
            // решётка: блок, соединяющийся с соседями по осям (забор, панели, iron bars — все они
            // CrossCollisionBlock; PipeBlock/FenceBlock по отдельности решёток и панелей не покрывают),
            // либо цельный блок (например, медная решётка)
            case CONNECTING -> block instanceof CrossCollisionBlock || block instanceof net.minecraft.world.level.block.WallBlock
                    || isPlainFullBlock(state);
            case FULL_BLOCK -> isPlainFullBlock(state);
            case FACING -> state.hasProperty(BlockStateProperties.HORIZONTAL_FACING) && !(block instanceof StairBlock)
                    && !(block instanceof DoorBlock) && !(block instanceof TrapDoorBlock);
            case AIR -> true;
        };
    }

    private static boolean isPlainFullBlock(BlockState state) {
        return state.isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE, BlockPos.ZERO)
                && !state.hasBlockEntity() && !(state.getBlock() instanceof FallingBlock);
    }

    private final Map<String, BlockState> treeStates = new HashMap<>();

    /** Блок дерева из библиотеки образцов (не из палитры): ось лежащего бревна, листва не опадает. */
    private BlockState treeState(BlockOp op) {
        String id = TreeLibrary.blockId(op.variantKey());
        BlockState state = id == null ? null : treeStates.get(id);
        if (state == null && id != null && !treeStates.containsKey(id)) {
            state = lookup(id);
            treeStates.put(id, state);
            if (state == null) {
                warnings.add("Блок дерева «" + id + "» не найден, использован " + op.role().defaultBlockId() + ".");
            }
        }
        if (state == null) {
            state = lookup(op.role().defaultBlockId());
        }
        if (state.hasProperty(BlockStateProperties.AXIS)) {
            state = state.setValue(BlockStateProperties.AXIS, op.variant() == Variant.AXIS_X ? Direction.Axis.X
                    : op.variant() == Variant.AXIS_Z ? Direction.Axis.Z : Direction.Axis.Y);
        }
        if (state.hasProperty(BlockStateProperties.PERSISTENT)) {
            state = state.setValue(BlockStateProperties.PERSISTENT, true);
        }
        return state;
    }

    private final Map<String, BlockState> furnitureStates = new HashMap<>();

    /**
     * Мебель по образцам комнат: состояние из образца (RoomTemplates.state по ключу), повёрнутое на facing четвертей
     * по часовой стрелке; кровати — цвета квартиры (маска − 1 — номер цвета).
     */
    private BlockState furnitureState(BlockOp op) {
        String text = dev.anti.architecture.RoomTemplates.state(op.variantKey());
        if (text == null) {
            return lookup(Role.FURNITURE.defaultBlockId());
        }
        int dye = op.mask() - 1;
        if (dye >= 0 && text.startsWith("minecraft:red_bed")) {
            text = "minecraft:" + DYES[Math.floorMod(dye, DYES.length)] + "_bed" + text.substring("minecraft:red_bed".length());
        }
        BlockState state = furnitureStates.get(text);
        if (state == null && !furnitureStates.containsKey(text)) {
            try {
                state = net.minecraft.commands.arguments.blocks.BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK, text, false).blockState();
            } catch (com.mojang.brigadier.exceptions.CommandSyntaxException | RuntimeException e) {
                warnings.add("Мебель «" + text + "» не разобрана: " + e.getMessage());
                state = null;
            }
            furnitureStates.put(text, state);
        }
        if (state == null) {
            return lookup(Role.FURNITURE.defaultBlockId());
        }
        net.minecraft.world.level.block.Rotation[] turns = {net.minecraft.world.level.block.Rotation.NONE,
                net.minecraft.world.level.block.Rotation.CLOCKWISE_90, net.minecraft.world.level.block.Rotation.CLOCKWISE_180,
                net.minecraft.world.level.block.Rotation.COUNTERCLOCKWISE_90};
        return state.rotate(turns[op.facing().ordinal()]);
    }

    /** Состояние блока для операции с учётом направления, половины двери, типа плиты и соединений. */
    public BlockState resolve(BlockOp op) {
        Role role = op.role();
        if (role == Role.AIR || role == Role.CUSHION) {
            return Blocks.AIR.defaultBlockState(); // подушка — сущность, её ставит BuildJob; клетка над сиденьем пустая
        }
        if (role == Role.TREE_TRUNK || role == Role.TREE_CROWN) {
            return treeState(op);
        }
        if (role == Role.FURNITURE) {
            return furnitureState(op);
        }
        // стекло у всего дома одного цвета: из первой палитры и один вариант на здание, даже у секций с разными палитрами
        boolean glass = role == Role.WINDOW || role == Role.WINDOW_PANE;
        int index = glass ? 0 : Math.floorMod(op.section(), palettes.size());
        Palette palette = palettes.get(index);
        String id;
        if (glass) {
            id = palette.pickByKey(role, seed, 1);
        } else if (op.variantKey() != 0) {
            id = palette.pickByKey(role, seed, op.variantKey());
        } else if (maxY > minY && palette.gradient().contains(role)) {
            double t = (op.pos().y() - minY) / (double) (maxY - minY);
            id = palette.pickGradient(role, seed, op.pos(), Math.max(0, Math.min(1, t)));
        } else {
            id = palette.pick(role, seed, op.pos());
        }
        BlockState state = resolved.get(index).get(role).get(id);
        if (role == Role.PLANT && id.equals(Role.PLANT.defaultBlockId())) {
            // клумба без своих цветов в палитре: смесь цветов по позиции
            int h = op.pos().x() * 73856093 ^ op.pos().z() * 19349663 ^ seed;
            BlockState flower = lookup(FLOWERS[Math.floorMod(h, FLOWERS.length)]);
            if (flower != null) {
                state = flower;
            }
        }
        if ((role == Role.BED || role == Role.RUG) && id.equals(role.defaultBlockId()) && op.variantKey() != 0) {
            // кровати и ковры без своего цвета в палитре: цвет по ключу (у каждой квартиры свой)
            String color = DYES[Math.floorMod(op.variantKey() * 0x9E3779B1 ^ seed, DYES.length)];
            BlockState colored = lookup("minecraft:" + color + (role == Role.BED ? "_bed" : "_carpet"));
            if (colored != null) {
                state = colored;
            }
        }
        if (role == Role.TOY && id.equals(role.defaultBlockId())) {
            // игрушки — шерсть разных цветов (по клетке)
            BlockState wool = lookup("minecraft:" + DYES[Math.floorMod(op.pos().hashCode() ^ seed, DYES.length)] + "_wool");
            if (wool != null) {
                state = wool;
            }
        }
        return composed(state, role.kind(), op);
    }

    /** Направление Minecraft по номеру {@link Facing}: имена сторон совпадают, {@code Direction.valueOf} на каждый блок не нужен. */
    private static final Direction[] MC_FACING = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};

    /**
     * Итоговые состояния составных блоков: вид роли → базовое состояние из палитры → ячейки по направлению,
     * варианту и маске соединений. Каждый {@code setValue} пересобирает состояние и его хеш, а комбинаций у
     * постройки мало: стена из тысячи ступеней даёт восемь состояний. Живой поток один — постановка идёт на
     * треде сервера ({@link BuildJob}), — поэтому таблица наполняется лениво и без синхронизации.
     */
    private final Map<BlockKind, Map<BlockState, BlockState[]>> stateTables = new EnumMap<>(BlockKind.class);

    /** Состояние клетки с учётом направления, половины и соединений; считается один раз на комбинацию. */
    private BlockState composed(BlockState state, BlockKind kind, BlockOp op) {
        Map<BlockState, BlockState[]> byState = stateTables.get(kind);
        if (byState == null) {
            byState = new HashMap<>();
            stateTables.put(kind, byState);
        }
        BlockState[] cells = byState.get(state);
        if (cells == null) {
            cells = new BlockState[slots(kind)];
            byState.put(state, cells);
        }
        int slot = slot(kind, op);
        BlockState next = cells[slot];
        if (next == null) {
            next = compose(state, kind, op);
            cells[slot] = next;
        }
        return next;
    }

    /** Номер ячейки таблицы: в него умещаются все зависимости итогового состояния от операции. */
    private static int slot(BlockKind kind, BlockOp op) {
        int facing = op.facing().ordinal();
        Variant variant = op.variant();
        return switch (kind) {
            case STAIRS -> facing * 2 + (variant == Variant.STAIRS_TOP ? 1 : 0);
            case SLAB -> variant == Variant.SLAB_TOP ? 1 : 0;
            case DOOR -> facing * 4 + (variant == Variant.DOOR_UPPER ? 2 : 0) + ((op.mask() & 1) == 1 ? 1 : 0);
            case TRAPDOOR -> facing * 4 + (variant == Variant.TRAPDOOR_TOP ? 2 : 0)
                    + (variant == Variant.TRAPDOOR_OPEN ? 1 : 0);
            case CONNECTING -> op.mask() & 15; // биты соединений по номерам Facing: N=1, E=2, S=4, W=8
            case FACING -> facing * 2 + (variant == Variant.BED_HEAD ? 1 : 0); // у кровати часть состояния — изголовье
            case FULL_BLOCK, AIR -> 0;
        };
    }

    /** Сколько ячеек нужно виду роли: максимум по номерам {@link #slot}. */
    private static int slots(BlockKind kind) {
        return switch (kind) {
            case STAIRS, FACING -> 8;
            case SLAB -> 2;
            case DOOR, TRAPDOOR, CONNECTING -> 16;
            case FULL_BLOCK, AIR -> 1;
        };
    }

    /** Свойства состояния по виду роли; вызывается один раз на комбинацию, дальше состояние берётся из таблицы. */
    private static BlockState compose(BlockState state, BlockKind kind, BlockOp op) {
        Direction direction = MC_FACING[op.facing().ordinal()];
        return switch (kind) {
            case STAIRS -> state.setValue(BlockStateProperties.HORIZONTAL_FACING, direction)
                    .setValue(BlockStateProperties.HALF, op.variant() == Variant.STAIRS_TOP ? Half.TOP : Half.BOTTOM);
            case DOOR -> state.setValue(BlockStateProperties.HORIZONTAL_FACING, direction)
                    .setValue(BlockStateProperties.DOUBLE_BLOCK_HALF,
                            op.variant() == Variant.DOOR_UPPER ? DoubleBlockHalf.UPPER : DoubleBlockHalf.LOWER)
                    .setValue(BlockStateProperties.DOOR_HINGE, (op.mask() & 1) == 1
                            ? net.minecraft.world.level.block.state.properties.DoorHingeSide.RIGHT
                            : net.minecraft.world.level.block.state.properties.DoorHingeSide.LEFT);
            case SLAB -> state.setValue(BlockStateProperties.SLAB_TYPE,
                    op.variant() == Variant.SLAB_TOP ? SlabType.TOP : SlabType.BOTTOM);
            case TRAPDOOR -> state.setValue(BlockStateProperties.HORIZONTAL_FACING, direction)
                    .setValue(BlockStateProperties.HALF, op.variant() == Variant.TRAPDOOR_TOP ? Half.TOP : Half.BOTTOM)
                    .setValue(BlockStateProperties.OPEN, op.variant() == Variant.TRAPDOOR_OPEN);
            case CONNECTING -> state.hasProperty(BlockStateProperties.NORTH)
                    ? state.setValue(BlockStateProperties.NORTH, op.connects(Facing.NORTH))
                          .setValue(BlockStateProperties.EAST, op.connects(Facing.EAST))
                          .setValue(BlockStateProperties.SOUTH, op.connects(Facing.SOUTH))
                          .setValue(BlockStateProperties.WEST, op.connects(Facing.WEST))
                    : state; // цельный блок без соединений
            case FACING -> {
                BlockState st = state.setValue(BlockStateProperties.HORIZONTAL_FACING, direction);
                // кнопки лавочек лежат на сиденье, костёр-сиденье не горит
                if (st.hasProperty(BlockStateProperties.ATTACH_FACE)) {
                    st = st.setValue(BlockStateProperties.ATTACH_FACE, net.minecraft.world.level.block.state.properties.AttachFace.FLOOR);
                }
                if (st.hasProperty(BlockStateProperties.LIT)) {
                    st = st.setValue(BlockStateProperties.LIT, false);
                }
                if (st.hasProperty(BlockStateProperties.BED_PART)) {
                    st = st.setValue(BlockStateProperties.BED_PART, op.variant() == Variant.BED_HEAD
                            ? net.minecraft.world.level.block.state.properties.BedPart.HEAD
                            : net.minecraft.world.level.block.state.properties.BedPart.FOOT);
                }
                yield st;
            }
            // листва не должна опадать: у блоков с флагом persistent выставляем его
            case FULL_BLOCK, AIR -> state.hasProperty(BlockStateProperties.PERSISTENT)
                    ? state.setValue(BlockStateProperties.PERSISTENT, true) : state;
        };
    }
}
