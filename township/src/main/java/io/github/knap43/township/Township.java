package io.github.knap43.township;

import io.github.knap43.township.network.TownshipNetwork;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Mod(Township.MOD_ID)
public final class Township {
    public static final String MOD_ID = "township";
    public static final Logger LOG = LoggerFactory.getLogger("Township");

    /** Horizontal distance from the town hall within which sites and buildings may be placed. */
    public static final int TOWN_RADIUS = 128;

    public Township(IEventBus modBus) {
        TownshipRegistry.register(modBus);
        io.github.knap43.township.settlement.SettlementRegistry.register(modBus);
        modBus.addListener(TownshipNetwork::register);
        NeoForge.EVENT_BUS.register(ServerEvents.class);
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }
}
