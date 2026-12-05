package io.github.knap43.refinery.client;

import io.github.knap43.refinery.Refinery;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;

@EventBusSubscriber(modid = Refinery.MOD_ID, value = Dist.CLIENT)
public final class RefineryClient {
    private RefineryClient() {
    }

    @SubscribeEvent
    static void registerScreens(RegisterMenuScreensEvent event) {
        event.register(Refinery.MENU.get(), RefineryScreen::new);
    }
}
