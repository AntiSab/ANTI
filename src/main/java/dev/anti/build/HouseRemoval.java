package dev.anti.build;

import dev.anti.core.BlockOp;
import dev.anti.core.BuildingPlan;
import dev.anti.core.Facing;
import dev.anti.core.Pos;
import dev.anti.core.Role;
import dev.anti.core.Variant;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.decoration.Cushion;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Снос дома из реестра перед перестройкой (редактор F8 тянет дом — сервер строит его заново с новыми размерами).
 * Клетки дома берутся из его плана, пересчитанного по команде из реестра; если дом построен в этой сессии, известны и
 * исходные блоки мира — они возвращаются (трава, земля). Иначе над землёй ставится воздух, а в земле — земля с травой
 * сверху. Снос — отдельная запись в стеке /anti undo: отмена перестройки возвращает старый дом.
 */
public final class HouseRemoval {
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS
            | Block.UPDATE_SKIP_BLOCK_ENTITY_SIDEEFFECTS;

    private HouseRemoval() {}

    /**
     * Сносит дом; пусто — план дома по команде из реестра не восстанавливается. Снос не переводится в задачу
     * по тикам: перестройка (replace=) сразу после него читает мир — проверяет место и убирает чужие клетки,
     * — так что мир должен быть приведён в порядок до возвращения из метода.
     */
    public static Optional<LastBuild> remove(ServerLevel level, BuiltHouses.Entry house) {
        Optional<Placement> placement = Placement.parse(house.at());
        Optional<BuildRequest.Planned> planned = BuildRequest.parse(house.command())
                .flatMap(r -> r.plan(placement.map(p -> level.getMaxY() + 1 - p.groundY()).orElse(level.getHeight())));
        if (placement.isEmpty() || planned.isEmpty() || planned.get().plan() == null) {
            return Optional.empty();
        }
        Map<Pos, BlockState> before = new HashMap<>();
        LastBuild session = BuildManager.sessionBuild(house.id());
        Set<Pos> cells = new LinkedHashSet<>();
        if (session != null) {
            for (int i = 0; i < session.ops().size(); i++) {
                Pos p = session.ops().get(i).pos();
                cells.add(p);
                if (session.original()[i] != null) {
                    before.putIfAbsent(p, session.original()[i]);
                }
            }
        }
        BuildingPlan plan = planned.get().plan();
        if (planned.get().spec().lighting() && planned.get().spec().type() != dev.anti.config.BuildingType.INFRASTRUCTURE) {
            plan = dev.anti.architecture.Lighting.apply(plan); // свет, поставленный при постройке, сносится вместе с домом
        }
        for (BlockOp op : placement.get().ops(plan, null)) {
            if (op.role() != Role.AIR) {
                cells.add(op.pos());
            }
        }
        int ground = placement.get().groundY();
        String dimension = level.dimension().identifier().toString();
        List<BlockOp> ops = new ArrayList<>();
        List<BlockState> placed = new ArrayList<>();
        List<BlockState> original = new ArrayList<>();
        long lastChunkKey = Long.MIN_VALUE;
        boolean chunkLoaded = false;
        for (Pos p : cells) {
            BlockPos pos = new BlockPos(p.x(), p.y(), p.z());
            // чанк ищем только при смене чанка: клетки идут подряд, а мир посреди сноса не меняется
            int cx = p.x() >> 4, cz = p.z() >> 4;
            long chunk = ChunkPos.pack(cx, cz);
            if (chunk != lastChunkKey) {
                lastChunkKey = chunk;
                chunkLoaded = level.hasChunk(cx, cz);
            }
            if (!chunkLoaded || BuiltHouses.foreign(dimension, house.id(), house.min(), house.max(), p)) {
                continue; // чужое: например, угол участка, куда заходит план перекрёстка
            }
            BlockState now = level.getBlockState(pos);
            BlockState next = before.getOrDefault(p, p.y() > ground ? Blocks.AIR.defaultBlockState()
                    : p.y() == ground ? Blocks.GRASS_BLOCK.defaultBlockState() : Blocks.DIRT.defaultBlockState());
            if (now.equals(next) || session == null && PlacementCheck.overwritable(now)) {
                continue; // природное без записи сессии не трогаем: это не дом
            }
            ops.add(new BlockOp(p, Role.STRUCTURE, Facing.NORTH, Variant.NONE));
            placed.add(next);
            original.add(now);
        }
        for (Cushion c : level.getEntitiesOfClass(Cushion.class, new AABB(house.min().x(), house.min().y(), house.min().z(),
                house.max().x() + 1, house.max().y() + 2, house.max().z() + 1))) {
            c.discard();
        }
        for (int i = 0; i < ops.size(); i++) {
            Pos p = ops.get(i).pos();
            level.setBlock(new BlockPos(p.x(), p.y(), p.z()), placed.get(i), FLAGS);
        }
        BuiltHouses.remove(house.id());
        return Optional.of(new LastBuild(level, ops, placed.toArray(BlockState[]::new), original.toArray(BlockState[]::new), 0, "",
                List.of(), true, null, house));
    }

    /** Возвращает снесённый дом (новый не встал: место занято), запись реестра — тоже. */
    public static void revert(LastBuild removal) {
        for (int i = 0; i < removal.ops().size(); i++) {
            Pos p = removal.ops().get(i).pos();
            removal.world().setBlock(new BlockPos(p.x(), p.y(), p.z()), removal.original()[i], FLAGS);
        }
        if (removal.removed() != null) {
            BuiltHouses.add(removal.removed());
        }
    }
}
