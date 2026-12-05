package io.github.knap43.township.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.knap43.township.appearance.VillagerLooks;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.npc.Villager;

/** Draws villagers as people, with a body shape, skin and clothes of their own. */
public class HumanVillagerRenderer extends HumanoidMobRenderer<Villager, PlayerModel<Villager>> {

    private final PlayerModel<Villager> wide;
    private final PlayerModel<Villager> slim;

    public HumanVillagerRenderer(EntityRendererProvider.Context ctx) {
        super(ctx, new PlayerModel<>(ctx.bakeLayer(ModelLayers.PLAYER), false), 0.5F);
        this.wide = this.model;
        this.slim = new PlayerModel<>(ctx.bakeLayer(ModelLayers.PLAYER_SLIM), true);
        // Guards wear armour.
        addLayer(new HumanoidArmorLayer<>(this, new HumanoidModel<>(ctx.bakeLayer(ModelLayers.PLAYER_INNER_ARMOR)),
                new HumanoidModel<>(ctx.bakeLayer(ModelLayers.PLAYER_OUTER_ARMOR)), ctx.getModelManager()));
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
}
