package io.github.knap43.township.client.xaero;

import xaero.map.WorldMapSession;

/** Asks Xaero's World Map to redraw town outlines. Only loaded when that mod is installed. */
public final class XaeroTowns {
    private XaeroTowns() {
    }

    public static void refresh() {
        WorldMapSession session = WorldMapSession.getCurrentSession();
        if (session == null || session.getMapProcessor() == null) return;
        xaero.map.world.MapWorld world = session.getMapProcessor().getMapWorld();
        if (world != null) world.clearAllCachedHighlightHashes();
    }
}
