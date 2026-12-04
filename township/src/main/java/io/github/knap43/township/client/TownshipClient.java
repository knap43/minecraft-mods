package io.github.knap43.township.client;

import io.github.knap43.township.Township;
import io.github.knap43.township.crafting.Crafting;
import net.minecraft.world.entity.EntityType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RecipesUpdatedEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.RenderHighlightEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.common.NeoForge;

@Mod(value = Township.MOD_ID, dist = Dist.CLIENT)
public final class TownshipClient {
    public TownshipClient(IEventBus modBus) {
        modBus.addListener(TownshipClient::renderers);
        modBus.addListener((RegisterClientReloadListenersEvent e) -> e.registerReloadListener(McaPack.INSTANCE));
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e) -> ClientHooks.tick());
        NeoForge.EVENT_BUS.addListener((RenderLevelStageEvent e) -> PlannerScreen.renderWorld(e));
        // The planner shows the town alone: no hotbar, crosshair or block outline, but chat stays.
        NeoForge.EVENT_BUS.addListener((RenderGuiLayerEvent.Pre e) -> {
            if (PlannerScreen.current() != null && !e.getName().equals(VanillaGuiLayers.CHAT)) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener((RenderHighlightEvent.Block e) -> {
            if (PlannerScreen.current() != null) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener(VillagerVoices::onSound);
        NeoForge.EVENT_BUS.addListener((RecipesUpdatedEvent e) -> Crafting.forget(e.getRecipeManager()));
    }

    private static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(EntityType.VILLAGER, HumanVillagerRenderer::new);
    }
}
