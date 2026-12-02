package io.github.knap43.township.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.knap43.township.Township;
import io.github.knap43.township.TownshipRegistry;
import io.github.knap43.township.blueprint.Blueprint;
import io.github.knap43.township.blueprint.Blueprints;
import io.github.knap43.township.item.ConstructionPlanItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.model.data.ModelData;

/** Ghost buildings while holding a construction plan, and the selection box of the survey rod. */
final class WorldPreviews {
    private WorldPreviews() {
    }

    static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        ItemStack main = mc.player.getMainHandItem();
        ItemStack off = mc.player.getOffhandItem();
        PoseStack pose = event.getPoseStack();
        Vec3 cam = event.getCamera().getPosition();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();

        pose.pushPose();
        pose.translate(-cam.x, -cam.y, -cam.z);
        if (main.is(TownshipRegistry.CONSTRUCTION_PLAN.get())) {
            renderPlan(mc, main, pose, buffers);
        } else if (main.is(TownshipRegistry.SURVEY_ROD.get()) || off.is(TownshipRegistry.SURVEY_ROD.get())) {
            renderSelection(mc, main.is(TownshipRegistry.SURVEY_ROD.get()) ? main : off, pose, buffers);
        }
        pose.popPose();
    }

    private static void renderPlan(Minecraft mc, ItemStack stack, PoseStack pose, MultiBufferSource.BufferSource buffers) {
        Blueprint blueprint = Blueprints.get(stack.getOrDefault(TownshipRegistry.BLUEPRINT.get(), ""));
        if (blueprint == null || !(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return;
        BlockPos origin = ConstructionPlanItem.originFor(hit.getBlockPos(), hit.getDirection());
        Rotation rotation = Blueprint.rotationFor(mc.player.getDirection());
        BlockPos hall = stack.get(TownshipRegistry.TOWN.get());
        BlockPos[] bounds = blueprint.bounds(origin, rotation);
        boolean inside = hall != null && within(hall, bounds[0]) && within(hall, bounds[1]);

        RenderType ghostType = Sheets.translucentCullBlockSheet();
        VertexConsumer ghost = new AlphaVertexConsumer(buffers.getBuffer(ghostType), 0.42F);
        MultiBufferSource ghostSource = type -> ghost;
        for (Blueprint.Placement p : blueprint.place(origin, rotation)) {
            BlockState state = p.state();
            if (state.isAir() || state.getRenderShape() != RenderShape.MODEL) continue;
            if (mc.level.getBlockState(p.pos()).getBlock() == state.getBlock()) continue;
            pose.pushPose();
            pose.translate(p.pos().getX(), p.pos().getY(), p.pos().getZ());
            mc.getBlockRenderer().renderSingleBlock(state, pose, ghostSource, LightTexture.FULL_BRIGHT,
                    OverlayTexture.NO_OVERLAY, ModelData.EMPTY, ghostType);
            pose.popPose();
        }
        buffers.endBatch(ghostType);

        AABB box = new AABB(bounds[0].getX(), bounds[0].getY(), bounds[0].getZ(),
                bounds[1].getX() + 1, bounds[1].getY() + 1, bounds[1].getZ() + 1);
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        LevelRenderer.renderLineBox(pose, lines, box, inside ? 0.4F : 1.0F, inside ? 1.0F : 0.3F, 0.3F, 1.0F);
        buffers.endBatch(RenderType.lines());
    }

    private static boolean within(BlockPos hall, BlockPos p) {
        return Math.abs(p.getX() - hall.getX()) <= Township.TOWN_RADIUS && Math.abs(p.getZ() - hall.getZ()) <= Township.TOWN_RADIUS;
    }

    private static void renderSelection(Minecraft mc, ItemStack rod, PoseStack pose, MultiBufferSource.BufferSource buffers) {
        BlockPos a = rod.get(TownshipRegistry.CORNER_A.get());
        BlockPos b = rod.get(TownshipRegistry.CORNER_B.get());
        if (a == null && b == null) return;
        if (a == null || b == null) {
            BlockPos set = a != null ? a : b;
            BlockPos other = set;
            if (mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) other = hit.getBlockPos();
            a = set;
            b = other;
        }
        AABB box = new AABB(Math.min(a.getX(), b.getX()), Math.min(a.getY(), b.getY()), Math.min(a.getZ(), b.getZ()),
                Math.max(a.getX(), b.getX()) + 1, Math.max(a.getY(), b.getY()) + 1, Math.max(a.getZ(), b.getZ()) + 1);
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        LevelRenderer.renderLineBox(pose, lines, box.inflate(0.002), 0.3F, 0.9F, 1.0F, 1.0F);
        buffers.endBatch(RenderType.lines());
    }

    /** Passes vertices through with their alpha scaled down, for see-through ghosts. */
    private record AlphaVertexConsumer(VertexConsumer inner, float alpha) implements VertexConsumer {
        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            inner.addVertex(x, y, z);
            return this;
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            inner.setColor(r, g, b, (int) (a * alpha));
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            inner.setUv(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            inner.setUv1(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            inner.setUv2(u, v);
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            inner.setNormal(x, y, z);
            return this;
        }
    }
}
