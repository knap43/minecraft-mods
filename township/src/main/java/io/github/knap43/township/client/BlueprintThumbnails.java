package io.github.knap43.township.client;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexSorting;
import com.mojang.math.Axis;
import io.github.knap43.township.blueprint.Blueprint;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;

import java.util.HashMap;
import java.util.Map;

/**
 * Small isometric pictures of blueprints for the construction list. Each is drawn once, off screen,
 * and kept as a texture; only a couple are drawn per frame, so a long list fills in as it is shown.
 */
final class BlueprintThumbnails {
    /** How many new pictures may be drawn in one frame. */
    private static final int PER_FRAME = 2;
    private static final Map<String, ResourceLocation> DRAWN = new HashMap<>();
    private static int budget;
    private static TextureTarget target;

    private BlueprintThumbnails() {
    }

    /** Lets this frame draw a few more pictures. */
    static void newFrame() {
        budget = PER_FRAME;
    }

    /** The picture of {@code blueprint}, {@code size} screen pixels square, or null if it is not drawn yet. */
    @Nullable
    static ResourceLocation get(Blueprint blueprint, int size) {
        ResourceLocation done = DRAWN.get(blueprint.id);
        if (done != null || budget <= 0) return done;
        budget--;
        Minecraft mc = Minecraft.getInstance();
        int pixels = Math.max(16, (int) Math.round(size * mc.getWindow().getGuiScale()));
        ResourceLocation loc = draw(mc, blueprint, pixels);
        DRAWN.put(blueprint.id, loc);
        return loc;
    }

    private static ResourceLocation draw(Minecraft mc, Blueprint b, int pixels) {
        if (target == null || target.width != pixels) {
            if (target != null) target.destroyBuffers();
            target = new TextureTarget(pixels, pixels, true, Minecraft.ON_OSX);
            target.setClearColor(0, 0, 0, 0);
        }
        target.clear(Minecraft.ON_OSX);
        target.bindWrite(true);

        BlockPos[] bounds = b.bounds(BlockPos.ZERO, Rotation.NONE);
        float cx = (bounds[0].getX() + bounds[1].getX() + 1) / 2.0F;
        float cy = (bounds[0].getY() + bounds[1].getY() + 1) / 2.0F;
        float cz = (bounds[0].getZ() + bounds[1].getZ() + 1) / 2.0F;
        // Big enough for the building seen from any side, so every picture shares the same framing.
        float r = (float) Math.sqrt(b.sizeX * b.sizeX + b.sizeY * b.sizeY + b.sizeZ * b.sizeZ) / 2.0F;

        RenderSystem.backupProjectionMatrix();
        RenderSystem.setProjectionMatrix(new Matrix4f().setOrtho(-r, r, -r, r, -1000.0F, 1000.0F), VertexSorting.ORTHOGRAPHIC_Z);
        Matrix4fStack view = RenderSystem.getModelViewStack();
        view.pushMatrix();
        view.identity();
        RenderSystem.applyModelViewMatrix();
        Lighting.setupFor3DItems();

        // Seen from above, front and left: the front of every blueprint faces south.
        PoseStack pose = new PoseStack();
        pose.mulPose(Axis.XP.rotationDegrees(30.0F));
        pose.mulPose(Axis.YP.rotationDegrees(-45.0F));
        pose.translate(-cx, -cy, -cz);
        try (ByteBufferBuilder bytes = new ByteBufferBuilder(1 << 20)) {
            MultiBufferSource.BufferSource buffers = MultiBufferSource.immediate(bytes);
            for (Blueprint.Placement p : b.place(BlockPos.ZERO, Rotation.NONE)) {
                BlockState state = p.state();
                if (state.isAir() || state.getRenderShape() == RenderShape.INVISIBLE) continue;
                pose.pushPose();
                pose.translate(p.pos().getX(), p.pos().getY(), p.pos().getZ());
                mc.getBlockRenderer().renderSingleBlock(state, pose, buffers, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY,
                        ModelData.EMPTY, null);
                pose.popPose();
            }
            buffers.endBatch();
        }

        view.popMatrix();
        RenderSystem.applyModelViewMatrix();
        RenderSystem.restoreProjectionMatrix();
        mc.getMainRenderTarget().bindWrite(true);

        NativeImage image = new NativeImage(pixels, pixels, false);
        RenderSystem.bindTexture(target.getColorTextureId());
        image.downloadTexture(0, false);
        image.flipY();
        return mc.getTextureManager().register("township_blueprint", new DynamicTexture(image));
    }
}
