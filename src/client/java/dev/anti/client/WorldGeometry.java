package dev.anti.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.function.BiConsumer;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.client.renderer.rendertype.RenderType;

final class WorldGeometry {
    private WorldGeometry() {}

    static void draw(WorldRenderContext context, PoseStack poses, RenderType type,
                     BiConsumer<PoseStack.Pose, VertexConsumer> geometry) {
        geometry.accept(poses.last(), context.consumers().getBuffer(type));
    }
}
