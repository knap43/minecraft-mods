package io.github.knap43.ironhorse.client;

import io.github.knap43.ironhorse.IHRegistry;
import io.github.knap43.ironhorse.IronHorse;
import net.minecraft.ChatFormatting;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import io.github.knap43.ironhorse.network.IHNetwork;
import net.minecraft.client.gui.screens.inventory.EffectRenderingInventoryScreen;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

@Mod(value = IronHorse.MOD_ID, dist = Dist.CLIENT)
public final class IronHorseClient {
    public IronHorseClient(IEventBus modBus) {
        modBus.addListener((EntityRenderersEvent.RegisterRenderers e) -> e.registerEntityRenderer(IHRegistry.TRAIN_CAR.get(), CarRenderer::new));
        modBus.addListener((net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent e) -> e.register(DriverInput.LIGHTS));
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
        // E while driving opens the cab instead of the inventory; passengers get their inventory as usual.
        NeoForge.EVENT_BUS.addListener((ScreenEvent.Opening e) -> {
            var mc = net.minecraft.client.Minecraft.getInstance();
            if (e.getNewScreen() instanceof EffectRenderingInventoryScreen<?> && mc.player != null
                    && mc.player.getVehicle() instanceof io.github.knap43.ironhorse.entity.TrainCar car && car.isDriver(mc.player)) {
                e.setCanceled(true);
                PacketDistributor.sendToServer(new IHNetwork.DriverAction(car.getId(), io.github.knap43.ironhorse.entity.TrainCar.ACTION_OPEN_CAB));
            }
        });
        // The building blocks explain what they are for.
        NeoForge.EVENT_BUS.addListener((ItemTooltipEvent e) -> {
            String key = e.getItemStack().getDescriptionId() + ".tip";
            if (key.startsWith("block." + IronHorse.MOD_ID + ".") && I18n.exists(key))
                e.getToolTip().add(Component.translatable(key).withStyle(ChatFormatting.GRAY));
        });
    }
}
