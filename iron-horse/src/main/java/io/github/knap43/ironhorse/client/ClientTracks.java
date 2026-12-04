package io.github.knap43.ironhorse.client;

import io.github.knap43.ironhorse.track.TrackGraph;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;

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
    }

    public static void setSwitch(ResourceLocation dim, int node, boolean side, int index) {
        TrackGraph g = GRAPHS.get(dim);
        if (g != null) g.setSelection(node, side, index);
    }

    public static TrackGraph current() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return EMPTY;
        return GRAPHS.getOrDefault(mc.level.dimension().location(), EMPTY);
    }

    public static void clear() {
        GRAPHS.clear();
    }
}
