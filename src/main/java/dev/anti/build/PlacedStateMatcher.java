package dev.anti.build;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Сравнивает поставленный блок с тем, что сейчас стоит в мире, не обращая внимания на свойства, которые Minecraft сам
 * пересчитывает по соседям после постановки: соединения заборов, прутьев, панелей и стен (стороны и «столбик» up), угол
 * ступеней, расстояние листвы до ствола (distance) и её постоянство, питание ламп и датчиков, вложенность калитки в стену.
 * Иначе откат (/undo) пропускал бы такие блоки и они оставались в мире: листва деревьев, стойки фонарей, знаки, ступени.
 */
public final class PlacedStateMatcher {
    private PlacedStateMatcher() {}

    /** Свойства, которые мир меняет сам, у любых блоков. */
    private static final Set<String> NEIGHBOUR_DRIVEN = Set.of("distance", "persistent", "power", "powered", "lit", "in_wall",
            "waterlogged");

    /** Какие свойства блока надо сравнивать: они заданы блоком, поэтому считаются один раз на блок. */
    private record Plan(Property<?>[] compare) {}

    /** Живой поток один (серверный тред: постановка, откат, команда), поэтому таблица без синхронизации. */
    private static final Map<Block, Plan> PLANS = new HashMap<>();

    public static boolean matches(BlockState current, BlockState expected) {
        if (current == null || expected == null || current.getBlock() != expected.getBlock()) return false;
        if (current == expected) {
            return true; // состояния интернированы игрой: тот же объект — тот же блок и те же свойства, сравнивать нечего
        }
        Block block = expected.getBlock();
        Plan plan = PLANS.get(block);
        if (plan == null) {
            plan = plan(expected); // любое состояние того же блока даёт тот же набор свойств
            PLANS.put(block, plan);
        }
        for (Property<?> property : plan.compare()) {
            if (!same(current, expected, property)) return false;
        }
        return true;
    }

    private static <T extends Comparable<T>> boolean same(BlockState current, BlockState expected, Property<T> property) {
        return current.getValue(property).equals(expected.getValue(property));
    }

    private static Plan plan(BlockState state) {
        boolean connecting = hasProperty(state, "north") && hasProperty(state, "south"); // забор, прутья, панель, стена
        boolean stairs = state.getBlock() instanceof StairBlock; // угол (shape) ступеней меняется по соседям после постановки
        List<Property<?>> kept = new ArrayList<>();
        for (Property<?> property : state.getProperties()) {
            String name = property.getName();
            if (NEIGHBOUR_DRIVEN.contains(name)) continue;
            if (connecting && (isSide(name) || name.equals("up"))) continue;
            if (stairs && name.equals("shape")) continue;
            kept.add(property);
        }
        return new Plan(kept.toArray(new Property<?>[0]));
    }

    private static boolean hasProperty(BlockState state, String name) {
        for (Property<?> property : state.getProperties()) {
            if (property.getName().equals(name)) return true;
        }
        return false;
    }

    private static boolean isSide(String name) {
        return name.equals("north") || name.equals("south") || name.equals("east") || name.equals("west");
    }
}
