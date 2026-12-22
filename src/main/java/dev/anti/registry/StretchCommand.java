package dev.anti.registry;

import dev.anti.build.BuildManager;
import dev.anti.build.Chat;
import dev.anti.build.LastBuild;
import dev.anti.build.PlacementCheck;
import dev.anti.build.Stretch;
import dev.anti.core.BlockOp;
import dev.anti.core.Facing;
import dev.anti.core.Pos;
import dev.anti.core.Role;
import dev.anti.core.Variant;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * /anti stretch x1 y1 z1 x2 y2 z2 сторона grow|shrink [конец] — вытянуть или сжать готовый дом (редактор F8, см. {@link Stretch}).
 * Блоки переставляются сразу, без соседних обновлений (ограды и двери сохраняют свои соединения), правка ложится
 * в стек /anti undo. Подушки лавочек в хвосте переезжают вместе с ним, в вырезанной части — убираются.
 */
final class StretchCommand {
    /** Ставим состояния как есть: без обновления соседей и формы, без выпадения предметов. */
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS
            | Block.UPDATE_SKIP_BLOCK_ENTITY_SIDEEFFECTS;

    // String.split("\s+") компилирует регулярку на каждый вызов — одной статической достаточно
    private static final Pattern WS = Pattern.compile("\\s+");

    private StretchCommand() {}

    static int run(CommandSourceStack src, String text) {
        ServerPlayer player = src.getPlayer();
        if (player == null) {
            src.sendFailure(Component.literal("Команда только для игрока."));
            return 0;
        }
        String[] a = WS.split(text.trim());
        if (a.length < 8 || a.length > 9) {
            src.sendFailure(dev.anti.lang.Lang.lit("Нужно: /anti stretch x1 y1 z1 x2 y2 z2 сторона grow|shrink [конец]"));
            return 0;
        }
        int[] n = new int[a.length == 9 ? 7 : 6];
        try {
            for (int i = 0; i < 6; i++) {
                n[i] = Integer.parseInt(a[i]);
            }
            if (a.length == 9) {
                n[6] = Integer.parseInt(a[8]);
            }
        } catch (NumberFormatException e) {
            src.sendFailure(dev.anti.lang.Lang.lit("Координаты — целые числа: " + text));
            return 0;
        }
        Optional<Stretch.Dir> dir = Stretch.Dir.parse(a[6]);
        if (dir.isEmpty() || !(a[7].equals("grow") || a[7].equals("shrink"))) {
            src.sendFailure(dev.anti.lang.Lang.lit("Сторона — n, e, s, w, u или d; действие — grow (вытянуть) или shrink (сжать)."));
            return 0;
        }
        if (BuildManager.hasJob(player.getUUID())) {
            src.sendFailure(Component.literal("Идёт постройка — дождитесь окончания")
                    .append(Chat.hint(" · отменить: ")).append(Chat.cmd("/anti cancel")));
            return 0;
        }
        boolean grow = a[7].equals("grow");
        ServerLevel level = src.getLevel();
        Pos min = new Pos(n[0], n[1], n[2]);
        Pos max = new Pos(n[3], n[4], n[5]);
        Stretch.Result<BlockState> result = Stretch.apply(new Stretch.World<>() {
            @Override
            public BlockState get(int x, int y, int z) {
                return level.getBlockState(new BlockPos(x, y, z));
            }

            @Override
            public boolean building(BlockState state) {
                return !PlacementCheck.overwritable(state);
            }

            @Override
            public boolean free(BlockState state) {
                return PlacementCheck.overwritable(state);
            }

            @Override
            public BlockState air() {
                return Blocks.AIR.defaultBlockState();
            }
        }, min, max, dir.get(), grow, a.length == 9 ? n[6] : null);
        if (!result.ok()) {
            src.sendFailure(dev.anti.lang.Lang.lit(result.error()));
            return 0;
        }
        for (Pos p : result.changes().keySet()) {
            if (!level.hasChunk(p.x() >> 4, p.z() >> 4) || level.isOutsideBuildHeight(p.y())) {
                src.sendFailure(Component.literal("Часть правки вне загруженного мира")
                        .append(Chat.hint(" · клетка " + p.x() + " " + p.y() + " " + p.z() + " — подойдите ближе")));
                return 0;
            }
        }

        Stretch.Dir d = dir.get();
        List<BlockOp> ops = new ArrayList<>(result.changes().size());
        BlockState[] placed = new BlockState[result.changes().size()];
        BlockState[] original = new BlockState[result.changes().size()];
        int i = 0;
        for (Map.Entry<Pos, BlockState> e : result.changes().entrySet()) {
            Pos p = e.getKey();
            BlockPos pos = new BlockPos(p.x(), p.y(), p.z());
            original[i] = level.getBlockState(pos);
            level.setBlock(pos, e.getValue(), FLAGS);
            placed[i] = e.getValue();
            ops.add(new BlockOp(p, Role.STRUCTURE, Facing.NORTH, Variant.NONE)); // для undo важна только клетка
            i++;
        }
        BuildManager.remember(player.getUUID(), new LastBuild(level, ops, placed, original, 0, "", List.of(), true, null, null));
        int len = Math.abs(result.shift());
        MutableComponent done = Chat.done(grow ? "Дом вытянут на " : "Дом сжат на ")
                .append(Chat.num(len)).append(Chat.hint(" блок(а) — " + side(d) + " · изменено " + placed.length + " блоков"))
                .append(Chat.hint(" · ")).append(Chat.cmd("/anti undo", "отменить"));
        src.sendSuccess(() -> done, false);
        return 1;
    }

    private static String side(Stretch.Dir d) {
        return switch (d) {
            case NORTH -> "на север";
            case SOUTH -> "на юг";
            case EAST -> "на восток";
            case WEST -> "на запад";
            case UP -> "вверх";
            case DOWN -> "вниз";
        };
    }
}
