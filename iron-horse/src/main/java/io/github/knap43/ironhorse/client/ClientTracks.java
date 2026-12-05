package io.github.knap43.ironhorse.client;

import io.github.knap43.ironhorse.track.TrackGraph;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.fml.ModList;

import java.util.HashMap;
import java.util.Map;

/** The railways the server has sent, one per dimension. */
public final class ClientTracks {
    private static final Map<ResourceLocation, TrackGraph> GRAPHS = new HashMap<>();
    private static final TrackGraph EMPTY = new TrackGraph();

    private ClientTracks() {
    }

    public static void accept(ResourceLocation dim, TrackGraph graph) {
        GRAPHS.put(dim, graph);
        refreshMap();
    }

    public static void setSwitch(ResourceLocation dim, int node, boolean side, int index) {
        TrackGraph g = GRAPHS.get(dim);
        if (g != null) g.setSelection(node, side, index);
    }

    /** The railway of a dimension, empty if the server has sent none. */
    public static TrackGraph get(ResourceLocation dim) {
        return GRAPHS.getOrDefault(dim, EMPTY);
    }

    public static TrackGraph current() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return EMPTY;
        return GRAPHS.getOrDefault(mc.level.dimension().location(), EMPTY);
    }

    public static void clear() {
        GRAPHS.clear();
        refreshMap();
    }

    /** Has Xaero's World Map, if it is installed, draw the railways again. */
    private static void refreshMap() {
        if (ModList.get().isLoaded("xaeroworldmap")) io.github.knap43.ironhorse.client.xaero.XaeroRails.refresh();
    }
}
