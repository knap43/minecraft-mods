package io.github.knap43.township.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.knap43.township.appearance.Names;
import io.github.knap43.township.appearance.VillagerLooks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import io.github.knap43.township.Township;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.npc.Villager;

/** Draws villagers as people, with a body shape, skin and clothes of their own. */
public class HumanVillagerRenderer extends HumanoidMobRenderer<Villager, PlayerModel<Villager>> {
    public static final ModelLayerLocation LAYER = new ModelLayerLocation(Township.id("villager_human"), "main");
    public static final ModelLayerLocation LAYER_SLIM = new ModelLayerLocation(Township.id("villager_human_slim"), "main");

    private final PlayerModel<Villager> wide;
    private final PlayerModel<Villager> slim;

    public HumanVillagerRenderer(EntityRendererProvider.Context ctx) {
        super(ctx, new PlayerModel<>(ctx.bakeLayer(LAYER), false), 0.5F);
        this.wide = this.model;
        this.slim = new PlayerModel<>(ctx.bakeLayer(LAYER_SLIM), true);
    }

    @Override
    public void render(Villager villager, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        this.model = ClientLooks.villager(villager).slim() ? slim : wide;
        super.render(villager, yaw, partialTick, pose, buffers, light);
    }

    @Override
    public ResourceLocation getTextureLocation(Villager villager) {
        return ClientLooks.villager(villager).texture();
    }

    @Override
    protected void scale(Villager villager, PoseStack pose, float partialTick) {
        float s = 0.9375F * VillagerLooks.heightScale(villager.getUUID());
        pose.scale(s, s, s);
    }

    @Override
    protected boolean shouldShowName(Villager villager) {
        if (super.shouldShowName(villager)) return true;
        Minecraft mc = Minecraft.getInstance();
        return Minecraft.renderNames() && mc.crosshairPickEntity == villager && villager.distanceToSqr(mc.gameRenderer.getMainCamera().getPosition()) < 100;
    }

    @Override
    protected void renderNameTag(Villager villager, Component name, PoseStack pose, MultiBufferSource buffers, int light, float partialTick) {
        Component shown = villager.hasCustomName() ? name : Component.literal(Names.of(villager.getUUID()));
        super.renderNameTag(villager, shown, pose, buffers, light, partialTick);
    }
}
