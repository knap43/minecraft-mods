package io.github.knap43.township.client;

import io.github.knap43.township.town.TownIndex;
import net.neoforged.fml.ModList;

import java.util.List;

/** The towns the server last told this player about, for the world map. */
public final class ClientTowns {
    private static volatile List<TownIndex.Entry> towns = List.of();

    private ClientTowns() {
    }

    public static List<TownIndex.Entry> all() {
        return towns;
    }

    public static void set(List<TownIndex.Entry> list) {
        towns = List.copyOf(list);
        if (ModList.get().isLoaded("xaeroworldmap")) io.github.knap43.township.client.xaero.XaeroTowns.refresh();
    }
}
