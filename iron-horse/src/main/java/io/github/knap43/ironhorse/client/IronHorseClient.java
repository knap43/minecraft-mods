package io.github.knap43.ironhorse.client;

import io.github.knap43.ironhorse.IHRegistry;
import io.github.knap43.ironhorse.IronHorse;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.common.NeoForge;

@Mod(value = IronHorse.MOD_ID, dist = Dist.CLIENT)
public final class IronHorseClient {
    public IronHorseClient(IEventBus modBus) {
        modBus.addListener((EntityRenderersEvent.RegisterRenderers e) -> {
            e.registerEntityRenderer(IHRegistry.LOCOMOTIVE.get(), CarRenderer::new);
            e.registerEntityRenderer(IHRegistry.TENDER.get(), CarRenderer::new);
            e.registerEntityRenderer(IHRegistry.PASSENGER_CAR.get(), CarRenderer::new);
            e.registerEntityRenderer(IHRegistry.FREIGHT_CAR.get(), CarRenderer::new);
        });
        modBus.addListener((RegisterClientReloadListenersEvent e) -> e.registerReloadListener(TrainModels.INSTANCE));
        modBus.addListener((RegisterMenuScreensEvent e) -> e.register(IHRegistry.CAR_MENU.get(), CarScreen::new));
        modBus.addListener((RegisterGuiLayersEvent e) ->
                e.registerAbove(VanillaGuiLayers.HOTBAR, IronHorse.id("driver"), DriverHud::render));
        NeoForge.EVENT_BUS.addListener((RenderLevelStageEvent e) -> {
            TrackRenderer.render(e);
            ToolPreview.render(e);
        });
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e) -> {
            DriverInput.tick();
            ToolPreview.tick();
        });
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> ClientTracks.clear());
    }
}
