package dev.anti.client;

import dev.anti.core.Role;
import dev.anti.materials.Palette;
import net.minecraft.client.Minecraft;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;

/**
 * Пиксели текстур блоков для предпросмотра: берёт частицу блока (его характерную текстуру) из атласа
 * и приводит к 16x16. Если текстуру достать нельзя, для роли остаётся null и предпросмотр красит её цветом роли.
 */
final class BlockTextures {
    private BlockTextures() {}

    static final int SIZE = 16;

    /** @return текстуры по порядковому номеру роли (ARGB 16x16) или null для ролей без текстуры */
    static int[][] load(Minecraft client, Palette palette) {
        int[][] textures = new int[Role.values().length][];
        if (client == null || palette == null) {
            return textures;
        }
        for (Role role : Role.values()) {
            if (role == Role.AIR) {
                continue;
            }
            try {
                textures[role.ordinal()] = textureOf(client, palette.candidateBlocks(role).iterator().next());
            } catch (ReflectiveOperationException | RuntimeException e) {
                // нет текстуры или недоступны внутренности спрайта: роль будет окрашена цветом
                textures[role.ordinal()] = null;
            }
        }
        return textures;
    }

    /** Текстуры ролей плюс точные блоки образцов (дорога, тротуар, фонари...): i-й блок — после ролей. */
    static int[][] withLiterals(Minecraft client, int[][] roles, java.util.List<String> blocks) {
        int[][] all = java.util.Arrays.copyOf(roles, roles.length + blocks.size());
        for (int i = 0; i < blocks.size(); i++) {
            try {
                all[roles.length + i] = textureOf(client, blocks.get(i));
            } catch (ReflectiveOperationException | RuntimeException e) {
                all[roles.length + i] = null;
            }
        }
        return all;
    }

    private static int[] textureOf(Minecraft client, String blockId) throws ReflectiveOperationException {
        Identifier id = Identifier.tryParse(blockId);
        if (id == null) {
            return null;
        }
        var block = BuiltInRegistries.BLOCK.getOptional(id).orElse(null);
        if (block == null) {
            return null;
        }
        TextureAtlasSprite sprite = client.getModelManager().getBlockStateModelSet()
                .getParticleMaterial(block.defaultBlockState()).sprite();
        SpriteContents contents = sprite.contents();
        // Для блока без смоделированной частицы атлас отдаёт missingno — непрозрачную розово-чёрную
        // шахматку (MissingTextureAtlasSprite.java:26-29), а не null. Ваниль тоже сверяется с этим
        // спрайтом явно (Minecraft.java:1074-1076).
        if (contents.name().equals(MissingTextureAtlasSprite.getLocation())) {
            return null;
        }
        NativeImage image = imageOf(contents);
        // После перезагрузки атласа спрайты прошлого поколения закрываются (TextureAtlas#clearTextureData
        // -> SpriteContents#close -> NativeImage#close), и чтение освобождённого изображения бросает
        // IllegalStateException("Image is not allocated").
        if (image == null || image.isClosed()) {
            return null;
        }
        // Размер КАДРА спрайта, а не изображения: у анимированных текстур originalImage — это весь лист
        // кадров (SpriteContents.java:55,76), кадр 0 лежит в (0,0).
        int iw = contents.width();
        int ih = contents.height();
        int[] pixels = new int[SIZE * SIZE];
        for (int py = 0; py < SIZE; py++) {
            for (int px = 0; px < SIZE; px++) {
                pixels[py * SIZE + px] = image.getPixel(Math.min(iw - 1, px * iw / SIZE), Math.min(ih - 1, py * ih / SIZE));
            }
        }
        return pixels;
    }

    /**
     * У SpriteContents в Yarn 1.21.1 нет публичного доступа к изображению, поэтому поле ищется по типу,
     * а не по имени: так код не зависит от названия поля в mappings.
     */
    private static NativeImage imageOf(Object contents) throws ReflectiveOperationException {
        for (java.lang.reflect.Field field : contents.getClass().getDeclaredFields()) {
            if (NativeImage.class.isAssignableFrom(field.getType())) {
                field.setAccessible(true);
                if (field.get(contents) instanceof NativeImage image) {
                    return image;
                }
            }
        }
        return null;
    }
}
