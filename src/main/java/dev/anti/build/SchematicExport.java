package dev.anti.build;

import dev.anti.core.BlockOp;
import dev.anti.core.BuildingPlan;
import dev.anti.core.Pos;
import dev.anti.core.Role;
import dev.anti.core.Rotation;
import net.minecraft.SharedConstants;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.nbt.CompoundTag;

import net.minecraft.world.level.block.state.BlockState;

import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPOutputStream;

/**
 * Сохранение плана здания в файл схемы Sponge Schematic v2 (.schem) — его открывают Litematica и WorldEdit. Блоки —
 * те же, что ставит постройка (та же палитра и seed), вход — как в плане (без поворота к игроку). В Metadata —
 * команда и параметры, по которым здание можно повторить.
 */
public final class SchematicExport {
    private SchematicExport() {}

    public static Path write(BuildingPlan plan, BlockResolver resolver, Path dir, String name, Map<String, String> meta)
            throws IOException {
        List<BlockOp> ops = plan.placed(Pos.ORIGIN, Rotation.R0);
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (BlockOp op : ops) {
            minX = Math.min(minX, op.pos().x());
            minY = Math.min(minY, op.pos().y());
            minZ = Math.min(minZ, op.pos().z());
            maxX = Math.max(maxX, op.pos().x());
            maxY = Math.max(maxY, op.pos().y());
            maxZ = Math.max(maxZ, op.pos().z());
        }
        if (ops.isEmpty()) {
            minX = minY = minZ = maxX = maxY = maxZ = 0;
        }
        int w = maxX - minX + 1, h = maxY - minY + 1, l = maxZ - minZ + 1;
        int[] blocks = new int[w * h * l]; // номер состояния в палитре, 0 — воздух
        // палитра: состояние сериализуют один раз на уникальное состояние (в здании их десятки), а не на каждый блок;
        // состояния интернированы игрой, поэтому индекс — по идентичности, без хеша и строки на операцию
        List<String> paletteNames = new ArrayList<>();
        paletteNames.add("minecraft:air"); // 0 — воздух, им заполнен весь массив по умолчанию
        Map<BlockState, Integer> palette = new IdentityHashMap<>();
        for (BlockOp op : ops) {
            if (op.role() == Role.CUSHION) {
                continue; // подушки — сущности, в схему блоков не входят
            }
            BlockState state = resolver.resolve(op);
            if (state.isAir()) {
                continue;
            }
            Integer id = palette.get(state);
            if (id == null) {
                id = paletteNames.size();
                palette.put(state, id);
                paletteNames.add(BlockStateParser.serialize(state));
            }
            int x = op.pos().x() - minX, y = op.pos().y() - minY, z = op.pos().z() - minZ;
            blocks[(y * l + z) * w + x] = id;
        }
        // номера блоков — varint, порядок x, потом z, потом y
        ByteArrayOutputStream data = new ByteArrayOutputStream(Math.max(64, blocks.length)); // id палитры обычно <128 → байт на клетку
        for (int v : blocks) {
            while ((v & ~0x7F) != 0) {
                data.write((v & 0x7F) | 0x80);
                v >>>= 7;
            }
            data.write(v);
        }
        CompoundTag root = new CompoundTag();
        root.putInt("Version", 2);
        root.putInt("DataVersion", SharedConstants.WORLD_VERSION);
        root.putShort("Width", (short) w);
        root.putShort("Height", (short) h);
        root.putShort("Length", (short) l);
        root.putIntArray("Offset", new int[] {0, 0, 0});
        CompoundTag pal = new CompoundTag();
        for (int i = 0; i < paletteNames.size(); i++) {
            pal.putInt(paletteNames.get(i), i);
        }
        root.putInt("PaletteMax", paletteNames.size());
        root.put("Palette", pal);
        root.putByteArray("BlockData", data.toByteArray());
        CompoundTag md = new CompoundTag();
        meta.forEach(md::putString);
        root.put("Metadata", md);
        Files.createDirectories(dir);
        Path file = dir.resolve(name + ".schem");
        // корень — именованный тег «Schematic», как в формате Sponge v2
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(Files.newOutputStream(file))))) {
            out.writeByte(10);
            out.writeUTF("Schematic");
            root.write(out);
        }
        return file;
    }
}
