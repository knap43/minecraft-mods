package io.github.knap43.ironhorse.client.xaero;

import xaero.map.WorldMapSession;

/** Asks Xaero's World Map to redraw the railways. Only loaded when that mod is installed. */
public final class XaeroRails {
    private XaeroRails() {
    }

    public static void refresh() {
        RailHighlighter.forget();
        WorldMapSession session = WorldMapSession.getCurrentSession();
        if (session == null || session.getMapProcessor() == null) return;
        xaero.map.world.MapWorld world = session.getMapProcessor().getMapWorld();
        if (world != null) world.clearAllCachedHighlightHashes();
    }
}
