package io.github.knap43.township.client;

import io.github.knap43.township.network.TownSnapshot;
import io.github.knap43.township.network.TownshipNetwork;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.Nullable;

/** Packet handlers that touch client-only classes. Only ever called on the client. */
public final class ClientHooks {
    @Nullable
    private static TownshipNetwork.OpenCreator pendingCreator;

    private ClientHooks() {
    }

    public static void townSnapshot(TownSnapshot snapshot) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof PlannerScreen planner && planner.hall().equals(snapshot.hall())) {
            planner.update(snapshot);
        } else if (mc.screen instanceof TownHallScreen screen && screen.hall().equals(snapshot.hall())) {
            screen.update(snapshot);
        } else {
            mc.setScreen(new TownHallScreen(snapshot));
        }
    }

    public static void playerLook(TownshipNetwork.PlayerLookSync sync) {
        ClientLooks.setPlayer(sync.player(), sync.enabled(), sync.appearance());
    }

    public static void workerOutfit(TownshipNetwork.WorkerOutfit outfit) {
        ClientLooks.setOutfit(outfit.villager(), outfit.outfit());
    }

    public static void openCreator(TownshipNetwork.OpenCreator open) {
        pendingCreator = open;
    }

    /** Opens the creator once the world has loaded and no other screen is up. */
    static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (pendingCreator != null && mc.player != null && mc.level != null && mc.screen == null) {
            mc.setScreen(new CharacterCreatorScreen(pendingCreator.firstTime(), pendingCreator.appearance()));
            pendingCreator = null;
        }
    }
}
