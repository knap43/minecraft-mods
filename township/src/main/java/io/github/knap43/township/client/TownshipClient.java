package io.github.knap43.township.client;

import io.github.knap43.township.Township;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.world.entity.EntityType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;

@Mod(value = Township.MOD_ID, dist = Dist.CLIENT)
public final class TownshipClient {
    public TownshipClient(IEventBus modBus) {
        modBus.addListener(TownshipClient::renderers);
        modBus.addListener((RegisterClientReloadListenersEvent e) -> e.registerReloadListener(McaPack.INSTANCE));
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e) -> ClientHooks.tick());
        modBus.addListener(TownshipClient::layers);
        NeoForge.EVENT_BUS.addListener((RenderLevelStageEvent e) -> WorldPreviews.render(e));
        NeoForge.EVENT_BUS.addListener(VillagerVoices::onSound);
    }

    /**
     * Villagers get their own copy of the player geometry. Animation packs written for players
     * (Fresh Moves and the like, through Entity Model Features) target the player layer and move
     * only the base parts, which would leave hair, hats and clothing floating apart.
     */
    private static void layers(EntityRenderersEvent.RegisterLayerDefinitions event) {
        event.registerLayerDefinition(HumanVillagerRenderer.LAYER,
                () -> LayerDefinition.create(PlayerModel.createMesh(CubeDeformation.NONE, false), 64, 64));
        event.registerLayerDefinition(HumanVillagerRenderer.LAYER_SLIM,
                () -> LayerDefinition.create(PlayerModel.createMesh(CubeDeformation.NONE, true), 64, 64));
    }

    private static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(EntityType.VILLAGER, HumanVillagerRenderer::new);
    }
}
