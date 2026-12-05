package io.github.knap43.township.town;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;

import java.util.Comparator;

/** Keeps chunks loaded for Township's own work away from players: railheads, and soldiers going home. */
public final class Tickets {
    private static final TicketType<ChunkPos> TICKET = TicketType.create("township_railway", Comparator.comparingLong(ChunkPos::toLong), 300);

    private Tickets() {
    }

    /** Keeps the chunks around {@code pos} loaded and ticking for the next quarter of a minute. */
    public static void keepLoaded(ServerLevel level, BlockPos pos) {
        ChunkPos c = new ChunkPos(pos);
        level.getChunkSource().addRegionTicket(TICKET, c, 3, c);
    }
}
