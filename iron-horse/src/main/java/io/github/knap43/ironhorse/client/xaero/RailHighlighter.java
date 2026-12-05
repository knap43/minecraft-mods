package io.github.knap43.ironhorse.client.xaero;

import io.github.knap43.ironhorse.client.ClientTracks;
import io.github.knap43.ironhorse.track.Curve;
import io.github.knap43.ironhorse.track.TrackGraph;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import xaero.map.highlight.AbstractHighlighter;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Draws the railways on Xaero's World Map, block by block: steel along the middle of the line and
 * timber either side, where the sleepers reach.
 */
public class RailHighlighter extends AbstractHighlighter {
    /** How far from the middle of the line the rails and the sleepers reach, in blocks. */
    private static final double RAILS = 0.55, SLEEPERS = 0.95;
    private static final double STEP = 0.25;
    private static final byte NONE = 0, TIMBER = 1, STEEL = 2;
    private static final int[] COLOURS = {0, xaeroColour(0x5A4632, 0xC0), xaeroColour(0x2B2B30, 0xE8)};

    /** Each dimension's railway, as the tone of every block column it covers, kept until the railway changes. */
    private static final Map<ResourceLocation, Raster> RASTERS = new HashMap<>();

    private static final class Raster {
        final TrackGraph graph;
        final int revision;
        final Long2ObjectOpenHashMap<byte[]> chunks = new Long2ObjectOpenHashMap<>();
        final Long2IntOpenHashMap regionHashes = new Long2IntOpenHashMap();

        Raster(TrackGraph graph) {
            this.graph = graph;
            this.revision = graph.revision();
            for (TrackGraph.Segment seg : graph.segments()) draw(seg.curve);
            chunks.long2ObjectEntrySet().fastForEach(e -> {
                int cx = (int) (e.getLongKey() >> 32), cz = (int) e.getLongKey();
                regionHashes.addTo(key(cx >> 5, cz >> 5), 31 * Long.hashCode(e.getLongKey()) + Arrays.hashCode(e.getValue()));
            });
        }

        private void draw(Curve curve) {
            double len = curve.length();
            int steps = Math.max(1, (int) Math.ceil(len / STEP));
            for (int i = 0; i <= steps; i++) {
                Vec3 p = curve.pointAt(len * i / steps);
                for (int bx = Mth.floor(p.x - SLEEPERS); bx <= Mth.floor(p.x + SLEEPERS); bx++) {
                    for (int bz = Mth.floor(p.z - SLEEPERS); bz <= Mth.floor(p.z + SLEEPERS); bz++) {
                        double dx = bx + 0.5 - p.x, dz = bz + 0.5 - p.z, d = Math.sqrt(dx * dx + dz * dz);
                        if (d > SLEEPERS) continue;
                        byte tone = d <= RAILS ? STEEL : TIMBER;
                        byte[] tones = chunks.computeIfAbsent(key(bx >> 4, bz >> 4), k -> new byte[256]);
                        int at = (bz & 15) << 4 | (bx & 15);
                        if (tones[at] < tone) tones[at] = tone;
                    }
                }
            }
        }
    }

    public RailHighlighter() {
        super(false);
    }

    private static long key(int x, int z) {
        return (long) x << 32 | (z & 0xFFFFFFFFL);
    }

    /** The railway of a dimension, drawn again if it has changed since it was last drawn. */
    private static Raster raster(ResourceKey<Level> dimension) {
        TrackGraph graph = ClientTracks.get(dimension.location());
        Raster r = RASTERS.get(dimension.location());
        if (r == null || r.graph != graph || r.revision != graph.revision()) {
            r = new Raster(graph);
            RASTERS.put(dimension.location(), r);
        }
        return r;
    }

    public static void forget() {
        RASTERS.clear();
    }

    /** Xaero's map takes colours with blue in the top byte and alpha in the bottom one. */
    private static int xaeroColour(int rgb, int alpha) {
        return (rgb & 0xFF) << 24 | ((rgb >> 8) & 0xFF) << 16 | ((rgb >> 16) & 0xFF) << 8 | alpha;
    }

    @Override
    public int calculateRegionHash(ResourceKey<Level> dimension, int rx, int rz) {
        return raster(dimension).regionHashes.get(key(rx, rz));
    }

    @Override
    public boolean regionHasHighlights(ResourceKey<Level> dimension, int rx, int rz) {
        return raster(dimension).regionHashes.containsKey(key(rx, rz));
    }

    @Override
    public boolean chunkIsHighlit(ResourceKey<Level> dimension, int cx, int cz) {
        return raster(dimension).chunks.containsKey(key(cx, cz));
    }

    @Override
    public int[] getChunkHighlitColor(ResourceKey<Level> dimension, int cx, int cz) {
        byte[] tones = raster(dimension).chunks.get(key(cx, cz));
        if (tones == null) return null;
        for (int i = 0; i < 256; i++) resultStore[i] = COLOURS[tones[i]];
        return resultStore;
    }

    @Override
    public Component getBlockHighlightSubtleTooltip(ResourceKey<Level> dimension, int x, int z) {
        return null;
    }

    @Override
    public Component getBlockHighlightBluntTooltip(ResourceKey<Level> dimension, int x, int z) {
        return null;
    }

    @Override
    public void addMinimapBlockHighlightTooltips(List<Component> list, ResourceKey<Level> dimension, int x, int z, int width) {
    }
}
