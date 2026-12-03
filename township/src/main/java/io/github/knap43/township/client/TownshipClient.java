package io.github.knap43.township.client;

import io.github.knap43.township.Township;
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

    /** Villagers get their own player-shaped model, with the outer skin layers fused to the limbs. */
    private static void layers(EntityRenderersEvent.RegisterLayerDefinitions event) {
        event.registerLayerDefinition(HumanVillagerRenderer.LAYER,
                () -> VillagerMesh.create(false));
        event.registerLayerDefinition(HumanVillagerRenderer.LAYER_SLIM,
                () -> VillagerMesh.create(true));
    }

    private static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(EntityType.VILLAGER, HumanVillagerRenderer::new);
    }
}
