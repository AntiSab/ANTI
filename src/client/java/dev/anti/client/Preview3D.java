package dev.anti.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.gui.GuiPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.resources.Identifier;

/**
 * Текстура с 3D-предпросмотром: пиксели считает {@code VoxelRenderer}, здесь они загружаются на видеокарту
 * и рисуются на области предпросмотра. Размер текстуры меняется вместе с размером окна; при нехватке
 * бюджета лучей картинка меньше области и растягивается на неё (апскейл), уменьшения разрешения «по
 * две пиксель-строки», как в 1.21.1, по умолчанию нет.
 */
final class Preview3D {
    private final String name;
    private final Identifier id;
    /** 26.4: вместо DynamicTexture — GPU-текстура, залитая из {@link #pixels}; держим её сами, TextureManager её не освобождает. */
    private TextureResources texture;
    /** Пиксели превью на стороне CPU; ими же текстура и перезаливается при каждом обновлении. */
    private NativeImage pixels;
    private int texW;
    private int texH;

    Preview3D() {
        this("preview3d");
    }

    /** Своя текстура под именем anti:name: так же рисуются и другие картинки, посчитанные на процессоре (круговое меню). */
    Preview3D(String name) {
        this.name = "anti:" + name;
        this.id = Identifier.tryParse(this.name);
    }

    boolean hasSize(int w, int h) {
        return texture != null && texW == w && texH == h;
    }

    void update(Minecraft client, int w, int h, int[] argb) {
        if (texture != null && (texW != w || texH != h)) {
            close(client);
        }
        if (texture == null) {
            pixels = new NativeImage(w, h, true);
            texture = TextureResources.from2dImage(() -> name, pixels);
            client.getTextureManager().registerProvider(id, new ExternalTextureProvider(texture));
            texW = w;
            texH = h;
        }
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int c = argb[y * w + x];
                // NativeImage хранит цвет как ABGR
                pixels.setPixelABGR(x, y, (c & 0xFF00FF00) | ((c >> 16) & 0xFF) | ((c & 0xFF) << 16));
            }
        }
        // 26.4: вместо DynamicTexture#upload() пиксели заливают в ту же GPU-текстуру; размер тот же, пересоздания не нужно
        pixels.writeToGpuTexture(RenderSystem.getDevice().createCommandEncoder(), texture.texture());
    }

    boolean ready() {
        return texture != null;
    }

    void draw(GuiGraphicsExtractor ctx, int x, int y, int drawW, int drawH) {
        if (texture != null) {
            ctx.blit(GuiPipeline.TEXTURED, id, x, y, 0f, 0f, drawW, drawH, texW, texH, texW, texH);
        }
    }

    void close(Minecraft client) {
        if (texture != null) {
            client.getTextureManager().release(id);
            texture.close();
            texture = null;
        }
        if (pixels != null) {
            pixels.close();
            pixels = null;
        }
    }
}
