package io.github.knap43.township.client.xaero;

import io.github.knap43.township.Township;
import io.github.knap43.township.client.ClientTowns;
import io.github.knap43.township.settlement.SettlementTier;
import io.github.knap43.township.town.TownIndex;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import xaero.map.highlight.ChunkHighlighter;

import java.util.List;
import java.util.Objects;

/**
 * Outlines towns on Xaero's World Map, chunk by chunk over the ground each town governs: player
 * towns in a colour of their owner's, free settlements in grey. Hovering one names it.
 */
public class TownHighlighter extends ChunkHighlighter {
    private static final int FREE = 0xBFBFBF;
    private static final int FILL_ALPHA = 0x38, BORDER_ALPHA = 0xD0;

    public TownHighlighter() {
        super(false);
    }

    /** The first chunk and last chunk, on each axis, a town's ground covers. */
    private static int minChunk(int hall) {
        return (hall - Township.TOWN_RADIUS) >> 4;
    }

    private static int maxChunk(int hall) {
        return (hall + Township.TOWN_RADIUS) >> 4;
    }

    /** The town governing chunk ({@code cx}, {@code cz}); where two overlap, the one whose hall is nearer. */
    @Nullable
    private static TownIndex.Entry townAt(ResourceKey<Level> dimension, int cx, int cz) {
        TownIndex.Entry best = null;
        long bestDist = Long.MAX_VALUE;
        for (TownIndex.Entry t : ClientTowns.all()) {
            if (!t.dimension().equals(dimension.location())) continue;
            int hx = t.hall().getX(), hz = t.hall().getZ();
            if (cx < minChunk(hx) || cx > maxChunk(hx) || cz < minChunk(hz) || cz > maxChunk(hz)) continue;
            long dx = (cx << 4) + 8 - hx, dz = (cz << 4) + 8 - hz;
            long d = dx * dx + dz * dz;
            if (d < bestDist) {
                best = t;
                bestDist = d;
            }
        }
        return best;
    }

    /** Towns whose ground reaches into region ({@code rx}, {@code rz}) or the chunks around it. */
    private static List<TownIndex.Entry> inRegion(ResourceKey<Level> dimension, int rx, int rz) {
        int c0x = (rx << 5) - 1, c1x = (rx << 5) + 32, c0z = (rz << 5) - 1, c1z = (rz << 5) + 32;
        return ClientTowns.all().stream().filter(t -> t.dimension().equals(dimension.location())
                && maxChunk(t.hall().getX()) >= c0x && minChunk(t.hall().getX()) <= c1x
                && maxChunk(t.hall().getZ()) >= c0z && minChunk(t.hall().getZ()) <= c1z).toList();
    }

    @Override
    public int calculateRegionHash(ResourceKey<Level> dimension, int rx, int rz) {
        return Objects.hash(inRegion(dimension, rx, rz).toArray());
    }

    @Override
    public boolean regionHasHighlights(ResourceKey<Level> dimension, int rx, int rz) {
        return !inRegion(dimension, rx, rz).isEmpty();
    }

    @Override
    public boolean chunkIsHighlit(ResourceKey<Level> dimension, int cx, int cz) {
        return townAt(dimension, cx, cz) != null;
    }

    @Override
    protected int[] getColors(ResourceKey<Level> dimension, int cx, int cz) {
        TownIndex.Entry town = townAt(dimension, cx, cz);
        if (town == null) return null;
        int rgb = colourOf(town);
        int fill = xaeroColour(rgb, FILL_ALPHA), border = xaeroColour(rgb, BORDER_ALPHA);
        resultStore[0] = fill;
        resultStore[1] = townAt(dimension, cx, cz - 1) == town ? fill : border;
        resultStore[2] = townAt(dimension, cx + 1, cz) == town ? fill : border;
        resultStore[3] = townAt(dimension, cx, cz + 1) == town ? fill : border;
        resultStore[4] = townAt(dimension, cx - 1, cz) == town ? fill : border;
        return resultStore;
    }

    /** Xaero's map takes colours with blue in the top byte and alpha in the bottom one. */
    private static int xaeroColour(int rgb, int alpha) {
        return (rgb & 0xFF) << 24 | ((rgb >> 8) & 0xFF) << 16 | ((rgb >> 16) & 0xFF) << 8 | alpha;
    }

    /** Grey for a free settlement; for an owned town, a bright colour that is always the same for its owner. */
    private static int colourOf(TownIndex.Entry town) {
        if (town.free()) return FREE;
        float hue = (town.owner().get().hashCode() & 0xFFFF) / 65536.0F;
        return Mth.hsvToRgb(hue, 0.7F, 0.95F);
    }

    private static Component label(TownIndex.Entry town) {
        if (town.free()) {
            return Component.translatable("map.township.free", town.name(),
                    Component.translatable("settlement.township." + SettlementTier.byIndex(Math.max(0, town.tier())).label));
        }
        return town.name().isEmpty() ? Component.translatable("town.township.owned", town.ownerName())
                : Component.translatable("map.township.taken", town.name(), town.ownerName());
    }

    @Override
    public Component getChunkHighlightSubtleTooltip(ResourceKey<Level> dimension, int cx, int cz) {
        TownIndex.Entry town = townAt(dimension, cx, cz);
        return town == null ? null : label(town);
    }

    @Override
    public Component getChunkHighlightBluntTooltip(ResourceKey<Level> dimension, int cx, int cz) {
        return getChunkHighlightSubtleTooltip(dimension, cx, cz);
    }

    @Override
    public void addMinimapBlockHighlightTooltips(List<Component> list, ResourceKey<Level> dimension, int x, int z, int width) {
    }
}
