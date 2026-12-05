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
        modBus.addListener(Township::addPacks);
        NeoForge.EVENT_BUS.register(ServerEvents.class);
    }

    /**
     * Epic Structures raises villages of its own; with Township installed its buildings go into
     * Township's settlements instead, so a pack that always sits on top switches its villages off.
     * The pack's override only applies while Epic Structures is installed.
     */
    private static void addPacks(net.neoforged.neoforge.event.AddPackFindersEvent event) {
        event.addPackFinders(id("compat/epic_structures"), net.minecraft.server.packs.PackType.SERVER_DATA,
                net.minecraft.network.chat.Component.literal("Township: Epic Structures villages"),
                net.minecraft.server.packs.repository.PackSource.BUILT_IN, true, net.minecraft.server.packs.repository.Pack.Position.TOP);
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }
}
