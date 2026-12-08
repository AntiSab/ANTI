package dev.anti.build;

import dev.anti.core.BlockOp;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.server.level.ServerLevel;

import java.util.List;
import java.util.UUID;

/**
 * Последняя постройка: блоки, поставленные модом, и исходные состояния мира для безопасного undo;
 * entities — сущности, поставленные модом (подушки лавочек), undo их убирает. edit — правка редактора F8
 * (вытянуть, сжать, снос дома под замену): её тоже можно отменить, но перекрашивать нечего — роли блоков у неё не настоящие.
 * added — дом, который операция внесла в реестр (undo его вычеркнет), removed — дом, который она из реестра убрала
 * (undo вернёт запись).
 */
public record LastBuild(ServerLevel world, List<BlockOp> ops, BlockState[] placed, BlockState[] original, int seed, String paletteId,
                        List<UUID> entities, boolean edit, BuiltHouses.Entry added, BuiltHouses.Entry removed) {}
