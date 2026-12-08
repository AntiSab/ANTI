package dev.anti.materials;

import dev.anti.core.Pos;
import dev.anti.core.Role;

import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Палитра материалов: роль -> идентификатор блока вида namespace:block_id.
 * Если для роли заданы variants, блок выбирается из них по весу (детерминированно по seed и позиции),
 * а запись в blocks для этой роли не используется. Роли без записей берут запасной блок
 * из {@link Role#defaultBlockId()}. Существование блока в реестре проверяется на стороне Minecraft.
 *
 * <p>Класс (не record): выбор варианта роли идёт на каждый блок здания, поэтому префиксные суммы весов
 * и кандидатные блоки роли считаются один раз в конструкторе и лежат в закрытых полях.
 */
public final class Palette {

    public record WeightedBlock(String block, int weight) {}

    private static final Pattern BLOCK_ID = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");
    public static final Pattern PALETTE_ID = Pattern.compile("[a-z0-9_-]{1,40}");

    /** Предвычисленный взвешенный выбор роли: префиксные суммы вместо прохода по всему списку на каждый блок. */
    private record Choice(String[] ids, long[] prefix, long total, boolean increasing) {
        static Choice of(List<WeightedBlock> v) {
            String[] ids = new String[v.size()];
            long[] prefix = new long[v.size()];
            long sum = 0;
            for (int i = 0; i < ids.length; i++) {
                ids[i] = v.get(i).block();
                sum += v.get(i).weight();
                prefix[i] = sum;
            }
            boolean increasing = true;
            for (int i = 1; i < prefix.length; i++) {
                increasing &= prefix[i] > prefix[i - 1];
            }
            return new Choice(ids, prefix, sum, increasing);
        }
    }

    private final String id;
    private final String name;
    private final Map<Role, String> blocks;
    private final Map<Role, List<WeightedBlock>> variants;
    private final Set<Role> gradient;
    private final Map<Role, Choice> choices;
    private final Map<Role, Set<String>> candidates;
    private final int hash;

    public Palette(String id, String name, Map<Role, String> blocks,
                   Map<Role, List<WeightedBlock>> variants, Set<Role> gradient) {
        this.id = id;
        this.name = name == null || name.isBlank() ? id : name;
        Map<Role, String> derived = withDerived(blocks, variants);
        // прутья балконов только вощёные медные, стадия окисления — под цвет облицовки (забор и прочие блоки не трогаются)
        String facade = variants.containsKey(Role.FACADE_PRIMARY) && !variants.get(Role.FACADE_PRIMARY).isEmpty()
                ? variants.get(Role.FACADE_PRIMARY).get(0).block()
                : derived.getOrDefault(Role.FACADE_PRIMARY, Role.FACADE_PRIMARY.defaultBlockId());
        String copper = BlockFamilies.waxedCopperBarsFor(facade);
        if (isBars(derived.get(Role.BALCONY_RAILING)) || !derived.containsKey(Role.BALCONY_RAILING)) {
            Map<Role, String> b = new EnumMap<>(Role.class);
            b.putAll(derived);
            b.put(Role.BALCONY_RAILING, copper);
            derived = b;
        }
        this.blocks = Map.copyOf(derived);
        Map<Role, List<WeightedBlock>> copy = new EnumMap<>(Role.class);
        for (Map.Entry<Role, List<WeightedBlock>> e : variants.entrySet()) {
            List<WeightedBlock> list = e.getValue();
            if (e.getKey() == Role.BALCONY_RAILING) {
                List<WeightedBlock> turned = new java.util.ArrayList<>(list.size());
                for (WeightedBlock wb : list) {
                    turned.add(isBars(wb.block()) ? new WeightedBlock(copper, wb.weight()) : wb);
                }
                list = turned;
            }
            copy.put(e.getKey(), List.copyOf(list));
        }
        this.variants = Collections.unmodifiableMap(copy);
        this.gradient = gradient == null ? Set.of() : Set.copyOf(gradient);
        Map<Role, Choice> ch = new EnumMap<>(Role.class);
        for (Map.Entry<Role, List<WeightedBlock>> e : copy.entrySet()) {
            if (!e.getValue().isEmpty()) {
                ch.put(e.getKey(), Choice.of(e.getValue()));
            }
        }
        this.choices = ch;
        // кандидатные блоки роли собираются один раз: их перебирают BlockResolver и меню палитр
        Map<Role, Set<String>> cand = new EnumMap<>(Role.class);
        for (Role role : Role.values()) {
            List<WeightedBlock> v = copy.get(role);
            if (v != null && !v.isEmpty()) {
                Set<String> ids = new LinkedHashSet<>();
                for (WeightedBlock w : v) {
                    ids.add(w.block());
                }
                cand.put(role, Collections.unmodifiableSet(ids));
            } else {
                cand.put(role, Set.of(this.blocks.getOrDefault(role, role.defaultBlockId())));
            }
        }
        this.candidates = cand;
        this.hash = Objects.hash(id, this.name, this.blocks, this.variants, this.gradient);
    }

    /** Прутья (железные или медные любой стадии), в отличие от забора и решётчатых блоков. */
    private static boolean isBars(String id) {
        return id != null && id.endsWith("_bars");
    }

    /** Роль, которая по умолчанию берётся из другой: ступени и столбы крыльца — из фундамента, панели — из стекла окна. */
    private static final Map<Role, Object[]> DERIVED = Map.ofEntries(
            Map.entry(Role.WINDOW_PANE, new Object[] {Role.WINDOW, BlockFamilies.PANE}),
            Map.entry(Role.WALL_POST, new Object[] {Role.FOUNDATION, BlockFamilies.WALL}),
            Map.entry(Role.PORCH_STAIRS, new Object[] {Role.FOUNDATION, BlockFamilies.STAIRS}),
            Map.entry(Role.MODERN_STAIRS, new Object[] {Role.FACADE_PRIMARY, BlockFamilies.STAIRS}),
            Map.entry(Role.BRICK_WALL, new Object[] {Role.FACADE_PRIMARY, BlockFamilies.BRICKS}),
            Map.entry(Role.SHUTTER, new Object[] {Role.DOOR, BlockFamilies.TRAPDOOR}),
            Map.entry(Role.FRAME_SHELF, new Object[] {Role.DOOR, BlockFamilies.SHELF}),
            Map.entry(Role.FRAME_STAIRS, new Object[] {Role.DOOR, BlockFamilies.STAIRS}),
            Map.entry(Role.FRAME_SLAB, new Object[] {Role.DOOR, BlockFamilies.SLAB}),
            Map.entry(Role.BALCONY_GATE, new Object[] {Role.DOOR, BlockFamilies.FENCE_GATE}),
            Map.entry(Role.BENCH_BUTTON, new Object[] {Role.DOOR, BlockFamilies.BUTTON}),
            Map.entry(Role.INTERIOR_DOOR, new Object[] {Role.DOOR, "_door"}),
            Map.entry(Role.CHAIR, new Object[] {Role.DOOR, BlockFamilies.STAIRS}),
            Map.entry(Role.TABLE, new Object[] {Role.DOOR, BlockFamilies.SLAB}),
            Map.entry(Role.CABINET, new Object[] {Role.DOOR, BlockFamilies.SHELF}));

    /** Внутренние двери и мебель квартир: из дерева входной двери, а при железной или медной двери — из ели. */
    private static final Set<Role> INTERIOR_WOOD = EnumSet.of(Role.INTERIOR_DOOR, Role.CHAIR, Role.TABLE, Role.CABINET);

    /** Роли комплексов, которые палитры обычно не задают: берётся стандартный блок роли. */
    private static final Set<Role> FIXED = EnumSet.of(Role.AWNING, Role.AWNING_ALT, Role.WATER, Role.LAMP,
            Role.PATH, Role.PLANT, Role.GATE_PANEL, Role.CUSHION, Role.CAMPFIRE_SEAT,
            Role.TREE_TRUNK, Role.TREE_CROWN, Role.TRASH_BIN, Role.INSULATOR, Role.TERRAIN_FILL, Role.BED,
            Role.BOOKSHELF, Role.STOVE, Role.SINK, Role.APPLIANCE, Role.RUG, Role.POT_PLANT, Role.COUNTER, Role.TV, Role.TOY, Role.FURNITURE,
            Role.LADDER);

    /** Дополняет материалы выведенными ролями, если игрок их не задал: тот же материал, что у исходной роли. */
    private static Map<Role, String> withDerived(Map<Role, String> blocks, Map<Role, List<WeightedBlock>> variants) {
        Map<Role, String> out = new EnumMap<>(Role.class);
        out.putAll(blocks);
        for (Role role : FIXED) {
            out.putIfAbsent(role, role.defaultBlockId());
        }
        for (Map.Entry<Role, Object[]> e : DERIVED.entrySet()) {
            Role role = e.getKey();
            if (out.containsKey(role) || variants.containsKey(role)) {
                continue;
            }
            Role from = (Role) e.getValue()[0];
            List<WeightedBlock> v = variants.get(from);
            String source = v != null && !v.isEmpty() ? v.get(0).block() : out.getOrDefault(from, from.defaultBlockId());
            if (INTERIOR_WOOD.contains(role) && (source.contains("iron") || source.contains("copper"))) {
                source = "minecraft:spruce_door"; // внутренние двери и мебель всегда деревянные
            }
            out.put(role, BlockFamilies.derive(source, (String) e.getValue()[1]));
        }
        return out;
    }

    /** Палитра без градиентов: прежний 4-аргументный вид. */
    public Palette(String id, String name, Map<Role, String> blocks, Map<Role, List<WeightedBlock>> variants) {
        this(id, name, blocks, variants, Set.of());
    }

    public Palette(String id, Map<Role, String> blocks) {
        this(id, id, blocks, Map.of(), Set.of());
    }

    public static Palette defaults() {
        Map<Role, String> m = new EnumMap<>(Role.class);
        for (Role r : Role.values()) {
            if (r != Role.AIR) { // воздух не настраивается и в палитры не входит
                m.put(r, r.defaultBlockId());
            }
        }
        return new Palette("default", "Стандартная", m, Map.of());
    }

    public String id() {
        return id;
    }

    public String name() {
        return name;
    }

    public Map<Role, String> blocks() {
        return blocks;
    }

    public Map<Role, List<WeightedBlock>> variants() {
        return variants;
    }

    public Set<Role> gradient() {
        return gradient;
    }

    public String blockFor(Role role) {
        return blocks.getOrDefault(role, role.defaultBlockId());
    }

    /** Все блоки, которые могут понадобиться для роли (для проверки существования и совместимости). */
    public Set<String> candidateBlocks(Role role) {
        return candidates.get(role);
    }

    /** Блок для конкретной клетки: взвешенный выбор, одинаковый при одинаковых seed и позиции. */
    public String pick(Role role, int seed, Pos pos) {
        Choice c = choices.get(role);
        if (c == null) {
            return blockFor(role);
        }
        if (c.ids().length == 1) {
            return c.ids()[0];
        }
        return select(c, mix(seed, pos.x(), pos.y(), pos.z()));
    }

    /**
     * Блок для роли-градиента на относительной высоте t (0 — низ здания, 1 — верх): варианты идут снизу вверх,
     * вес варианта — толщина его полосы. Границы полос размыты шумом по позиции, чтобы переход не был линейкой.
     */
    public String pickGradient(Role role, int seed, Pos pos, double t) {
        Choice c = choices.get(role);
        if (c == null) {
            return blockFor(role);
        }
        if (c.ids().length == 1) {
            return c.ids()[0];
        }
        long total = c.total();
        double noise = (Math.floorMod(mix(seed, pos.x(), pos.y(), pos.z()), 1000) / 1000.0 - 0.5) * 0.18 * total / c.ids().length;
        double u = Math.max(0, Math.min(total - 1e-6, t * total + noise));
        long[] prefix = c.prefix();
        for (int i = 0; i < prefix.length; i++) {
            long w = i == 0 ? prefix[0] : prefix[i] - prefix[i - 1];
            if (u < w) {
                return c.ids()[i];
            }
            u -= w;
        }
        return c.ids()[prefix.length - 1];
    }

    /** Блок для элемента с ключом (например, балкон): один материал на весь элемент, не зависит от места постройки. */
    public String pickByKey(Role role, int seed, int key) {
        Choice c = choices.get(role);
        if (c == null) {
            return blockFor(role);
        }
        if (c.ids().length == 1) {
            return c.ids()[0];
        }
        return select(c, mix(seed, key, 0x51ED, 0x2F0F));
    }

    private static String select(Choice c, long h) {
        long r = Math.floorMod(h, c.total());
        long[] prefix = c.prefix();
        if (c.increasing()) {
            // первая позиция с префиксной суммой больше r — тот же результат, что у прежнего вычитания весов по порядку
            int lo = 0;
            int hi = prefix.length - 1;
            while (lo < hi) {
                int mid = (lo + hi) >>> 1;
                if (prefix[mid] > r) {
                    hi = mid;
                } else {
                    lo = mid + 1;
                }
            }
            return c.ids()[lo];
        }
        // нулевые или отрицательные веса (парсер их отбрасывает, но конструктор допускает любые) — прежняя линейная схема
        for (int i = 0; i < prefix.length; i++) {
            long w = i == 0 ? prefix[0] : prefix[i] - prefix[i - 1];
            if (r < w) {
                return c.ids()[i];
            }
            r -= w;
        }
        return c.ids()[prefix.length - 1];
    }

    private static long mix(int seed, int x, int y, int z) {
        long h = seed * 0x9E3779B97F4A7C15L;
        h ^= x * 0xC2B2AE3D27D4EB4FL;
        h ^= y * 0x165667B19E3779F9L;
        h ^= z * 0x27D4EB2F165667C5L;
        h += 0x9E3779B97F4A7C15L;
        h = (h ^ (h >>> 30)) * 0xBF58476D1CE4E5B9L;
        h = (h ^ (h >>> 27)) * 0x94D049BB133111EBL;
        return h ^ (h >>> 31);
    }

    public static boolean isValidId(String text) {
        return text != null && BLOCK_ID.matcher(text).matches();
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof Palette p)) {
            return false;
        }
        return id.equals(p.id) && name.equals(p.name) && blocks.equals(p.blocks) && variants.equals(p.variants)
                && gradient.equals(p.gradient);
    }

    @Override
    public int hashCode() {
        return hash;
    }

    @Override
    public String toString() {
        return "Palette[" + id + ", " + name + ", " + blocks.size() + " ролей]";
    }
}
