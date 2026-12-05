package io.github.knap43.township.network;

import io.github.knap43.township.Township;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.item.Item;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Everything the town hall screen shows, sent from server to client. */
public record TownSnapshot(BlockPos hall, String owner, List<WorkerRow> workers, List<SiteRow> sites,
                           List<OrderRow> orders, List<StockRow> stock, int containers,
                           int townsfolk, int beds,
                           /** The town's name if it has an owner who may change it, else empty. */ String name) implements CustomPacketPayload {

    public record WorkerRow(UUID uuid, String name, String profession, boolean hired, int job, int site, String status) {
    }

    public record SiteRow(int id, int type, BlockPos min, BlockPos max, int workers) {
    }

    public record OrderRow(int id, String blueprint, int progress, String status, BlockPos origin, int rotation) {
    }

    public record StockRow(Item item, int count) {
    }

    public static final Type<TownSnapshot> TYPE = new Type<>(Township.id("town_snapshot"));

    private static final StreamCodec<RegistryFriendlyByteBuf, Item> ITEM = ByteBufCodecs.registry(Registries.ITEM);

    public static final StreamCodec<RegistryFriendlyByteBuf, TownSnapshot> STREAM_CODEC = StreamCodec.of(
            TownSnapshot::write, TownSnapshot::read);

    private static void write(RegistryFriendlyByteBuf buf, TownSnapshot s) {
        buf.writeBlockPos(s.hall);
        buf.writeUtf(s.owner);
        buf.writeVarInt(s.workers.size());
        for (WorkerRow w : s.workers) {
            buf.writeUUID(w.uuid);
            buf.writeUtf(w.name);
            buf.writeUtf(w.profession);
            buf.writeBoolean(w.hired);
            buf.writeVarInt(w.job);
            buf.writeVarInt(w.site);
            buf.writeUtf(w.status);
        }
        buf.writeVarInt(s.sites.size());
        for (SiteRow r : s.sites) {
            buf.writeVarInt(r.id);
            buf.writeVarInt(r.type);
            buf.writeBlockPos(r.min);
            buf.writeBlockPos(r.max);
            buf.writeVarInt(r.workers);
        }
        buf.writeVarInt(s.orders.size());
        for (OrderRow o : s.orders) {
            buf.writeVarInt(o.id);
            buf.writeUtf(o.blueprint);
            buf.writeVarInt(o.progress);
            buf.writeUtf(o.status);
            buf.writeBlockPos(o.origin);
            buf.writeByte(o.rotation);
        }
        buf.writeVarInt(s.stock.size());
        for (StockRow r : s.stock) {
            ITEM.encode(buf, r.item);
            buf.writeVarInt(r.count);
        }
        buf.writeVarInt(s.containers);
        buf.writeVarInt(s.townsfolk);
        buf.writeVarInt(s.beds);
        buf.writeUtf(s.name);
    }

    private static TownSnapshot read(RegistryFriendlyByteBuf buf) {
        BlockPos hall = buf.readBlockPos();
        String owner = buf.readUtf();
        int n = buf.readVarInt();
        List<WorkerRow> workers = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            workers.add(new WorkerRow(buf.readUUID(), buf.readUtf(), buf.readUtf(), buf.readBoolean(),
                    buf.readVarInt(), buf.readVarInt(), buf.readUtf()));
        }
        n = buf.readVarInt();
        List<SiteRow> sites = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            sites.add(new SiteRow(buf.readVarInt(), buf.readVarInt(), buf.readBlockPos(), buf.readBlockPos(), buf.readVarInt()));
        }
        n = buf.readVarInt();
        List<OrderRow> orders = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            orders.add(new OrderRow(buf.readVarInt(), buf.readUtf(), buf.readVarInt(), buf.readUtf(), buf.readBlockPos(), buf.readByte()));
        }
        n = buf.readVarInt();
        List<StockRow> stock = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            stock.add(new StockRow(ITEM.decode(buf), buf.readVarInt()));
        }
        int containers = buf.readVarInt();
        int townsfolk = buf.readVarInt();
        int beds = buf.readVarInt();
        return new TownSnapshot(hall, owner, workers, sites, orders, stock, containers, townsfolk, beds, buf.readUtf());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
