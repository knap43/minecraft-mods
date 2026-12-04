package io.github.knap43.ironhorse.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.knap43.ironhorse.IHRegistry;
import io.github.knap43.ironhorse.item.TrackToolItem;
import io.github.knap43.ironhorse.track.Curve;
import io.github.knap43.ironhorse.track.TrackGraph;
import io.github.knap43.ironhorse.track.TrackPlanner;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.jetbrains.annotations.Nullable;

/** Shows, while holding the Track Layer, where the next click would start or lay track. */
public final class ToolPreview {
    @Nullable
    private static TrackPlanner.Plan plan;
    @Nullable
    private static TrackPlanner.Anchor hover;
    @Nullable
    private static TrackPlanner.Anchor start;
    private static int ticks;

    private ToolPreview() {
    }

    @Nullable
    private static ItemStack heldTool() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return null;
        for (InteractionHand h : InteractionHand.values()) {
            ItemStack s = mc.player.getItemInHand(h);
            if (s.getItem() instanceof TrackToolItem) return s;
        }
        return null;
    }

    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        plan = null;
        hover = null;
        start = null;
        ItemStack tool = heldTool();
        if (tool == null || mc.player == null || mc.screen != null) return;
        TrackGraph g = ClientTracks.current();
        TrackToolItem.TrackStart st = tool.get(IHRegistry.TRACK_START.get());
        if (st != null) start = TrackPlanner.resolveStart(g, st.pos(), st.dir());
        if (!(mc.hitResult instanceof BlockHitResult bhr) || bhr.getType() != HitResult.Type.BLOCK) return;
        ticks++;
        if (start == null) {
            hover = TrackPlanner.anchorAt(g, bhr.getBlockPos(), bhr.getLocation(), mc.player.getLookAngle());
            return;
        }
        plan = TrackPlanner.plan(g, start, bhr.getBlockPos(), bhr.getLocation());
        if (ticks % 4 != 0) return;
        Component msg;
        if (plan.ok()) {
            int have = mc.player.getInventory().countItem(IHRegistry.TRACK.get());
            boolean free = mc.player.getAbilities().instabuild;
            msg = Component.translatable(free ? "message.ironhorse.preview_free" : "message.ironhorse.preview",
                            (int) Math.round(plan.curve().length()), plan.cost(), have)
                    .withStyle(free || have >= plan.cost() ? ChatFormatting.GREEN : ChatFormatting.GOLD);
        } else {
            msg = plan.error() == null ? Component.empty() : plan.error().copy().withStyle(ChatFormatting.RED);
        }
        mc.gui.setOverlayMessage(msg, false);
    }

    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        if (plan == null && hover == null && start == null) return;
        Minecraft mc = Minecraft.getInstance();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        VertexConsumer vc = buffers.getBuffer(RenderType.lines());
        PoseStack pose = event.getPoseStack();
        Vec3 cam = event.getCamera().getPosition();
        pose.pushPose();
        pose.translate(-cam.x, -cam.y, -cam.z);
        if (plan != null && plan.curve() != null) {
            float[] c = plan.ok() ? new float[]{0.35F, 1F, 0.45F} : new float[]{1F, 0.3F, 0.3F};
            drawCurve(pose, vc, plan.curve(), c);
            marker(pose, vc, plan.end(), c);
        }
        if (start != null) marker(pose, vc, start, new float[]{0.4F, 0.8F, 1F});
        if (hover != null) marker(pose, vc, hover, new float[]{1F, 1F, 0.5F});
        pose.popPose();
        buffers.endBatch(RenderType.lines());
    }

    private static void drawCurve(PoseStack pose, VertexConsumer vc, Curve curve, float[] c) {
        double len = curve.length();
        int n = Math.max(2, (int) Math.ceil(len / 0.5));
        double[][] offsets = {{-TrackRenderer.GAUGE, 0.65}, {TrackRenderer.GAUGE, 0.65}, {-2.1, 0.22}, {2.1, 0.22}};
        for (double[] o : offsets) {
            Vec3 prev = null;
            for (int i = 0; i <= n; i++) {
                double s = len * i / n;
                Vec3 p = side(curve, s, o[0], o[1]);
                if (prev != null) line(pose, vc, prev, p, c, o[1] > 0.5 ? 1F : 0.5F);
                prev = p;
            }
        }
        for (double s = 0; s <= len; s += 2) line(pose, vc, side(curve, s, -1.8, 0.35), side(curve, s, 1.8, 0.35), c, 0.6F);
    }

    private static Vec3 side(Curve c, double s, double across, double up) {
        Vec3 p = c.pointAt(s);
        Vec3 t = c.tangentAt(s);
        Vec3 r = new Vec3(-t.z, 0, t.x).normalize();
        return p.add(r.scale(across)).add(0, up, 0);
    }

    private static void marker(PoseStack pose, VertexConsumer vc, TrackPlanner.Anchor a, float[] c) {
        Vec3 p = a.pos().add(0, 0.3, 0);
        Vec3 d = a.dir();
        Vec3 r = new Vec3(-d.z, 0, d.x);
        line(pose, vc, p.add(r.scale(-2)), p.add(r.scale(2)), c, 1F);
        line(pose, vc, p, p.add(0, 2.5, 0), c, 1F);
        Vec3 tip = p.add(d.scale(3));
        line(pose, vc, p, tip, c, 1F);
        line(pose, vc, tip, tip.subtract(d.scale(0.8)).add(r.scale(0.6)), c, 1F);
        line(pose, vc, tip, tip.subtract(d.scale(0.8)).add(r.scale(-0.6)), c, 1F);
    }

    private static void line(PoseStack pose, VertexConsumer vc, Vec3 a, Vec3 b, float[] c, float alpha) {
        Vec3 n = b.subtract(a);
        if (n.lengthSqr() < 1e-9) return;
        n = n.normalize();
        PoseStack.Pose last = pose.last();
        vc.addVertex(last, (float) a.x, (float) a.y, (float) a.z).setColor(c[0], c[1], c[2], alpha).setNormal(last, (float) n.x, (float) n.y, (float) n.z);
        vc.addVertex(last, (float) b.x, (float) b.y, (float) b.z).setColor(c[0], c[1], c[2], alpha).setNormal(last, (float) n.x, (float) n.y, (float) n.z);
    }
}
