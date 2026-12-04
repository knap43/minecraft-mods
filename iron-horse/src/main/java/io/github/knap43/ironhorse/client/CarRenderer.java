package io.github.knap43.ironhorse.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.logging.LogUtils;
import com.mojang.math.Axis;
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

import java.util.HashMap;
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
        pose.popPose();
        super.render(car, entityYaw, partial, pose, buffers, light);
    }

    private static void drawBlocks(TrainCar car, CarStructure s, PoseStack pose, MultiBufferSource buffers, int light, float partial) {
        Minecraft mc = Minecraft.getInstance();
        BlockRenderDispatcher blocks = mc.getBlockRenderer();
        Getter getter = new Getter(s, car.level(), BlockPos.containing(car.position()), light);
        RandomSource random = RandomSource.create();
        Map<BlockPos, BlockEntity> bes = clientBlockEntities(car, s);
        for (Map.Entry<BlockPos, BlockState> e : s.blocks.entrySet()) {
            BlockPos p = e.getKey();
            BlockState st = e.getValue();
            pose.pushPose();
            pose.translate(p.getX() - 0.5, p.getY() - Train.RAIL_TOP, p.getZ() - s.zMid - 0.5);
            if (st.getRenderShape() == RenderShape.MODEL) {
                BakedModel model = blocks.getBlockModel(st);
                long seed = st.getSeed(p);
                random.setSeed(seed);
                for (RenderType rt : model.getRenderTypes(st, random, ModelData.EMPTY)) {
                    blocks.getModelRenderer().tesselateBlock(getter, model, st, p, pose,
                            buffers.getBuffer(RenderTypeHelper.getMovingBlockRenderType(rt)), true, random, seed,
                            OverlayTexture.NO_OVERLAY, ModelData.EMPTY, rt);
                }
            }
            BlockEntity be = bes.get(p);
            if (be != null) drawBlockEntity(be, pose, buffers, light, partial);
            pose.popPose();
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
