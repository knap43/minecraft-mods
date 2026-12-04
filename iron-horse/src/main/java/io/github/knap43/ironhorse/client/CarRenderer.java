package io.github.knap43.ironhorse.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.logging.LogUtils;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.world.phys.Vec3;
import io.github.knap43.ironhorse.entity.CarStructure;
import io.github.knap43.ironhorse.entity.Train;
import io.github.knap43.ironhorse.entity.TrainCar;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;
import net.neoforged.neoforge.client.RenderTypeHelper;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Draws a car as the blocks it was built from, turned and tilted with it. */
public final class CarRenderer extends EntityRenderer<TrainCar> {
    private static final Logger LOG = LogUtils.getLogger();

    public CarRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        shadowRadius = 0;
    }

    @Override
    public ResourceLocation getTextureLocation(TrainCar car) {
        return TextureAtlas.LOCATION_BLOCKS;
    }

    @Override
    public void render(TrainCar car, float entityYaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        CarStructure s = car.structure();
        if (s.isEmpty()) return;
        pose.pushPose();
        float yaw = Mth.rotLerp(partial, car.prevYaw, car.curYaw);
        float pitch = Mth.lerp(partial, car.prevPitch, car.curPitch);
        pose.mulPose(Axis.YP.rotationDegrees(-yaw));
        pose.mulPose(Axis.XP.rotationDegrees(-pitch));
        drawBlocks(car, s, pose, buffers, light, partial);
        drawBogies(car, s, pose, buffers, light, partial);
        drawCouplings(car, s, pose, buffers, light);
        if (car.lightsOn()) drawBeams(s, pose, buffers);
        pose.popPose();
        super.render(car, entityYaw, partial, pose, buffers, light);
    }

    private static void drawBlocks(TrainCar car, CarStructure s, PoseStack pose, MultiBufferSource buffers, int light, float partial) {
        Minecraft mc = Minecraft.getInstance();
        BlockRenderDispatcher blocks = mc.getBlockRenderer();
        Getter getter = new Getter(s, car.level(), BlockPos.containing(car.position()), light);
        Getter glowing = new Getter(s, car.level(), BlockPos.containing(car.position()), Kit.FULL_BRIGHT);
        boolean lit = car.lightsOn();
        RandomSource random = RandomSource.create();
        Map<BlockPos, BlockEntity> bes = clientBlockEntities(car, s);
        for (Map.Entry<BlockPos, BlockState> e : s.blocks.entrySet()) {
            BlockPos p = e.getKey();
            BlockState st = e.getValue();
            // Bogies are drawn by drawBogies, with wheels that turn.
            if (CarStructure.isBogie(st)) continue;
            // A switched-on headlight shines whatever the light around it.
            boolean shining = lit && st.getBlock() instanceof io.github.knap43.ironhorse.block.HeadlightBlock;
            if (shining) st = st.setValue(io.github.knap43.ironhorse.block.HeadlightBlock.LIT, true);
            pose.pushPose();
            pose.translate(p.getX() - 0.5, p.getY() - Train.RAIL_TOP, p.getZ() - s.zMid - 0.5);
            if (st.getRenderShape() == RenderShape.MODEL) {
                BakedModel model = blocks.getBlockModel(st);
                long seed = st.getSeed(p);
                random.setSeed(seed);
                for (RenderType rt : model.getRenderTypes(st, random, ModelData.EMPTY)) {
                    blocks.getModelRenderer().tesselateBlock(shining ? glowing : getter, model, st, p, pose,
                            buffers.getBuffer(RenderTypeHelper.getMovingBlockRenderType(rt)), true, random, seed,
                            OverlayTexture.NO_OVERLAY, ModelData.EMPTY, rt);
                }
            }
            BlockEntity be = bes.get(p);
            if (be != null) drawBlockEntity(be, pose, buffers, light, partial);
            pose.popPose();
        }
    }

    private static final double WHEEL_R = 0.35, AXLE = 0.28, CRANK = 0.17;

    /**
     * Each bogie as a frame on two axles whose round wheels stand on the rails and turn as the car rolls. On a
     * locomotive, the wheels of every row of bogies standing end to end are driving wheels, joined on each side
     * by a coupling rod that swings round with the cranks, the two sides a quarter turn apart.
     */
    private static void drawBogies(TrainCar car, CarStructure s, PoseStack pose, MultiBufferSource buffers, int light, float partial) {
        List<BlockPos> bogies = new ArrayList<>();
        for (Map.Entry<BlockPos, BlockState> e : s.blocks.entrySet()) if (CarStructure.isBogie(e.getValue())) bogies.add(e.getKey());
        if (bogies.isEmpty()) return;
        bogies.sort(Comparator.<BlockPos>comparingInt(BlockPos::getX).thenComparingInt(BlockPos::getY).thenComparingInt(BlockPos::getZ));
        Kit k = new Kit(pose, buffers.getBuffer(RenderType.entityCutout(TextureAtlas.LOCATION_BLOCKS)), light);
        double turn = Mth.lerp(partial, car.prevWheel, car.wheel) / WHEEL_R;
        boolean driving = s.isLocomotive();
        for (BlockPos b : bogies) {
            double x = b.getX(), z = b.getZ() - s.zMid;
            double rail = b.getY(), top = b.getY() + 1 - Train.RAIL_TOP;
            // A plate to build on and a bolster across to the frames.
            k.tex("polished_blackstone", 0xFFFFFF);
            k.box(x - 0.5, top - 0.0625, z - 0.5, x + 0.5, top, z + 0.5);
            k.box(x - 1.25, top - 0.16, z - 0.14, x + 1.25, top - 0.04, z + 0.14);
            if (!driving) for (int side = -1; side <= 1; side += 2)
                k.box(x + side * 1.13, rail + 0.2, z - 0.56, x + side * 1.25, rail + 0.42, z + 0.56);
            for (double az : new double[]{z - AXLE, z + AXLE}) {
                k.tex("iron_block", 0x777777);
                k.box(x - 1.0, rail + WHEEL_R - 0.04, az - 0.04, x + 1.0, rail + WHEEL_R + 0.04, az + 0.04);
                for (int side = -1; side <= 1; side += 2)
                    k.wheel(x + side * 1.0, rail + WHEEL_R, az, WHEEL_R, 0.12, turn, "iron_block", 0x9A9A9A,
                            driving ? "red_concrete" : "black_concrete", driving ? 0xB03A2E : 0x555555);
            }
        }
        if (!driving) return;
        // Coupling rods along each row of bogies standing end to end.
        int start = 0;
        for (int i = 1; i <= bogies.size(); i++) {
            boolean breaks = i == bogies.size() || bogies.get(i).getX() != bogies.get(i - 1).getX()
                    || bogies.get(i).getY() != bogies.get(i - 1).getY() || bogies.get(i).getZ() != bogies.get(i - 1).getZ() + 1;
            if (!breaks) continue;
            BlockPos first = bogies.get(start), last = bogies.get(i - 1);
            double x = first.getX(), y = first.getY() + WHEEL_R;
            double z0 = first.getZ() - s.zMid - AXLE, z1 = last.getZ() - s.zMid + AXLE;
            k.tex("iron_block", 0xC8C8C8);
            for (int side = -1; side <= 1; side += 2) {
                double a = turn + (side > 0 ? Math.PI / 2 : 0);
                double dy = CRANK * Math.sin(a), dz = -CRANK * Math.cos(a);
                double rx = x + side * 1.11;
                k.box(rx - 0.035, y + dy - 0.05, z0 + dz - 0.07, rx + 0.035, y + dy + 0.05, z1 + dz + 0.07);
            }
            start = i;
        }
    }

    /** How far a headlight's beam is drawn, and how wide it opens. */
    private static final double BEAM_LENGTH = 9, BEAM_START = 0.32, BEAM_END = 2.2;

    /**
     * A soft cone of light in front of each switched-on headlight. It is drawn the way a beacon's beam is,
     * see-through and shining in the dark, which shader packs know how to draw.
     */
    private static void drawBeams(CarStructure s, PoseStack pose, MultiBufferSource buffers) {
        if (s.headlights.isEmpty()) return;
        VertexConsumer vc = buffers.getBuffer(RenderType.beaconBeam(TextureAtlas.LOCATION_BLOCKS, true));
        var white = Kit.sprite("white_concrete");
        float u = (white.getU0() + white.getU1()) / 2, v = (white.getV0() + white.getV1()) / 2;
        for (BlockPos cell : s.headlights) {
            BlockState st = s.blocks.get(cell);
            if (st == null) continue;
            Direction d = io.github.knap43.ironhorse.block.HeadlightBlock.shines(st);
            pose.pushPose();
            Vec3 lens = s.centre(cell).add(d.getStepX() * 0.45, 0.06, d.getStepZ() * 0.45);
            pose.translate(lens.x, lens.y, lens.z);
            // Turn so that +z runs along the beam.
            pose.mulPose(Axis.YP.rotationDegrees(-d.toYRot()));
            PoseStack.Pose last = pose.last();
            double a = BEAM_START, b = BEAM_END, len = BEAM_LENGTH;
            double[][] near = {{-a, -a}, {a, -a}, {a, a}, {-a, a}};
            double[][] far = {{-b, -b * 0.6}, {b, -b * 0.6}, {b, b * 0.6}, {-b, b * 0.6}};
            for (int i = 0; i < 4; i++) {
                int j = (i + 1) % 4;
                beamQuad(vc, last, u, v, near[i], near[j], far[j], far[i], len);
                beamQuad(vc, last, u, v, near[j], near[i], far[i], far[j], len);
            }
            pose.popPose();
        }
    }

    private static void beamQuad(VertexConsumer vc, PoseStack.Pose p, float u, float v, double[] n0, double[] n1, double[] f1, double[] f0, double len) {
        beamVertex(vc, p, u, v, n0[0], n0[1], 0, 0.22F);
        beamVertex(vc, p, u, v, n1[0], n1[1], 0, 0.22F);
        beamVertex(vc, p, u, v, f1[0], f1[1], len, 0F);
        beamVertex(vc, p, u, v, f0[0], f0[1], len, 0F);
    }

    private static void beamVertex(VertexConsumer vc, PoseStack.Pose p, float u, float v, double x, double y, double z, float alpha) {
        vc.addVertex(p, (float) x, (float) y, (float) z).setColor(1F, 0.95F, 0.75F, alpha).setUv(u, v)
                .setLight(Kit.FULL_BRIGHT).setNormal(p, 0, 1, 0);
    }

    /** Height of the couplings above the rails: just under a floor built on the bogies. */
    private static final double COUPLER_Y = 0.5;

    /**
     * At each coupled end, half of what joins it to the next car: a drawbar with its link, and a pair of sprung
     * buffers. The two halves meet in the middle of the gap between the cars.
     */
    private static void drawCouplings(TrainCar car, CarStructure s, PoseStack pose, MultiBufferSource buffers, int light) {
        if (!car.coupledFront() && !car.coupledRear()) return;
        Kit k = new Kit(pose, buffers.getBuffer(RenderType.entityCutout(TextureAtlas.LOCATION_BLOCKS)), light);
        double half = io.github.knap43.ironhorse.entity.CarSpec.GAP / 2;
        for (int dir = -1; dir <= 1; dir += 2) {
            if (dir > 0 ? !car.coupledFront() : !car.coupledRear()) continue;
            double end = dir > 0 ? s.maxZ + 0.5 - s.zMid : s.minZ - 0.5 - s.zMid;
            double tip = end + dir * (half + 0.02);
            // The drawbar and the link hanging between the hooks.
            k.tex("iron_block", 0x5A5A60);
            k.box(-0.08, COUPLER_Y - 0.07, end, 0.08, COUPLER_Y + 0.07, tip);
            k.tex("iron_block", 0x8A8A90);
            k.box(-0.13, COUPLER_Y - 0.12, tip - dir * 0.14, 0.13, COUPLER_Y - 0.02, tip);
            // Buffers: a stem and a round head on either side, touching the neighbour's.
            for (int side = -1; side <= 1; side += 2) {
                double x = side * 0.75;
                k.tex("black_concrete", 0x3A3A3E);
                k.prismZ(x, COUPLER_Y, Math.min(end, end + dir * (half - 0.12)), Math.max(end, end + dir * (half - 0.12)), 0.09, 8, 0, false);
                k.tex("iron_block", 0xB0B0B4);
                k.prismZ(x, COUPLER_Y, Math.min(tip - dir * 0.1, tip), Math.max(tip - dir * 0.1, tip), 0.17, 10, 0, true);
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static void drawBlockEntity(BlockEntity be, PoseStack pose, MultiBufferSource buffers, int light, float partial) {
        BlockEntityRenderer<BlockEntity> r = Minecraft.getInstance().getBlockEntityRenderDispatcher().getRenderer(be);
        if (r == null) return;
        try {
            r.render(be, partial, pose, buffers, light, OverlayTexture.NO_OVERLAY);
        } catch (RuntimeException ex) {
            // Some block entities can't be drawn away from the world; leave them out.
            LOG.debug("Iron Horse: could not draw {} on a train", be.getType(), ex);
        }
    }

    /** Block entities to draw chests, signs and the like, made once per car from their saved data. */
    private static Map<BlockPos, BlockEntity> clientBlockEntities(TrainCar car, CarStructure s) {
        if (car.clientBlockEntities != null) return car.clientBlockEntities;
        Map<BlockPos, BlockEntity> map = new HashMap<>();
        Level level = car.level();
        for (Map.Entry<BlockPos, BlockState> e : s.blocks.entrySet()) {
            BlockState st = e.getValue();
            if (!(st.getBlock() instanceof EntityBlock eb)) continue;
            try {
                BlockEntity be = eb.newBlockEntity(e.getKey(), st);
                if (be == null) continue;
                var tag = s.blockEntities.get(e.getKey());
                if (tag != null) be.loadWithComponents(tag, level.registryAccess());
                if (Minecraft.getInstance().getBlockEntityRenderDispatcher().getRenderer(be) != null) map.put(e.getKey(), be);
            } catch (RuntimeException ex) {
                LOG.debug("Iron Horse: could not make {} on a train", st, ex);
            }
        }
        car.clientBlockEntities = map;
        return map;
    }

    /** The car's blocks as a little world of their own, lit and tinted like the place the car stands. */
    private record Getter(CarStructure s, Level level, BlockPos at, int light) implements BlockAndTintGetter {
        @Override
        public BlockState getBlockState(BlockPos pos) {
            return s.blocks.getOrDefault(pos, Blocks.AIR.defaultBlockState());
        }

        @Override
        public FluidState getFluidState(BlockPos pos) {
            return getBlockState(pos).getFluidState();
        }

        @Nullable
        @Override
        public BlockEntity getBlockEntity(BlockPos pos) {
            return null;
        }

        @Override
        public int getHeight() {
            return level.getHeight();
        }

        @Override
        public int getMinBuildHeight() {
            return level.getMinBuildHeight();
        }

        @Override
        public float getShade(Direction dir, boolean shade) {
            return level.getShade(dir, shade);
        }

        @Override
        public LevelLightEngine getLightEngine() {
            return level.getLightEngine();
        }

        @Override
        public int getBlockTint(BlockPos pos, ColorResolver resolver) {
            return level.getBlockTint(at, resolver);
        }

        @Override
        public int getBrightness(LightLayer layer, BlockPos pos) {
            return layer == LightLayer.SKY ? LightTexture.sky(light) : LightTexture.block(light);
        }

        @Override
        public int getRawBrightness(BlockPos pos, int darkening) {
            return Math.max(LightTexture.sky(light) - darkening, LightTexture.block(light));
        }
    }
}
