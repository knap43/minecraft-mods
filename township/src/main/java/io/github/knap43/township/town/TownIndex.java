package io.github.knap43.township.town;

import io.github.knap43.township.network.TownshipNetwork;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Every town in the world, owned or free, as players' maps show them: where its hall stands, who
 * owns it and what it is called. Kept up to date as halls load, change hands and are torn down.
 */
public final class TownIndex extends SavedData {
    /** One town on the map. {@code name} is a settlement's name, empty for a town a player founded. */
    public record Entry(ResourceLocation dimension, BlockPos hall, Optional<UUID> owner, String ownerName, String name, int tier) {
        public static final StreamCodec<FriendlyByteBuf, Entry> STREAM_CODEC = StreamCodec.of((buf, e) -> {
            buf.writeResourceLocation(e.dimension);
            buf.writeBlockPos(e.hall);
            buf.writeOptional(e.owner, (b, u) -> b.writeUUID(u));
            buf.writeUtf(e.ownerName);
            buf.writeUtf(e.name);
            buf.writeVarInt(e.tier);
        }, buf -> new Entry(buf.readResourceLocation(), buf.readBlockPos(), buf.readOptional(b -> b.readUUID()),
                buf.readUtf(), buf.readUtf(), buf.readVarInt()));

        public boolean free() {
            return owner.isEmpty();
        }
    }

    private static final String NAME = "township_towns";
    private final Map<String, Entry> entries = new LinkedHashMap<>();

    public static TownIndex get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(TownIndex::new, TownIndex::load, null), NAME);
    }

    private static String key(ResourceLocation dimension, BlockPos pos) {
        return dimension + "|" + pos.asLong();
    }

    /** Records {@code hall} as it now stands, and tells every player if anything changed. */
    public static void update(ServerLevel level, TownHallBlockEntity hall) {
        TownIndex index = get(level.getServer());
        String key = key(level.dimension().location(), hall.getBlockPos());
        // A hall nobody has claimed yet, outside any settlement, is not a town yet.
        if (hall.owner() == null && !hall.isSettlement()) {
            if (index.entries.remove(key) != null) index.changed(level.getServer());
            return;
        }
        Entry e = new Entry(level.dimension().location(), hall.getBlockPos().immutable(), Optional.ofNullable(hall.owner()),
                hall.ownerName(), hall.settlementName(), hall.tier());
        if (!e.equals(index.entries.put(key, e))) index.changed(level.getServer());
    }

    /** Forgets the town whose hall stood at {@code pos}. */
    public static void remove(ServerLevel level, BlockPos pos) {
        TownIndex index = get(level.getServer());
        if (index.entries.remove(key(level.dimension().location(), pos)) != null) index.changed(level.getServer());
    }

    public void sendTo(ServerPlayer player) {
        PacketDistributor.sendToPlayer(player, payload());
    }

    private void changed(MinecraftServer server) {
        setDirty();
        PacketDistributor.sendToAllPlayers(payload());
    }

    private TownshipNetwork.TownMap payload() {
        return new TownshipNetwork.TownMap(new ArrayList<>(entries.values()));
    }

    // ---- persistence -----------------------------------------------------------------------

    private static TownIndex load(CompoundTag tag, HolderLookup.Provider provider) {
        TownIndex index = new TownIndex();
        for (Tag t : tag.getList("towns", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            ResourceLocation dim = ResourceLocation.tryParse(c.getString("dimension"));
            if (dim == null) continue;
            Entry e = new Entry(dim, BlockPos.of(c.getLong("hall")), c.hasUUID("owner") ? Optional.of(c.getUUID("owner")) : Optional.empty(),
                    c.getString("ownerName"), c.getString("name"), c.getInt("tier"));
            index.entries.put(key(dim, e.hall), e);
        }
        return index;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider provider) {
        ListTag list = new ListTag();
        for (Entry e : entries.values()) {
            CompoundTag c = new CompoundTag();
            c.putString("dimension", e.dimension.toString());
            c.putLong("hall", e.hall.asLong());
            e.owner.ifPresent(u -> c.putUUID("owner", u));
            c.putString("ownerName", e.ownerName);
            c.putString("name", e.name);
            c.putInt("tier", e.tier);
            list.add(c);
        }
        tag.put("towns", list);
        return tag;
    }

    /** Who owns the town whose hall stands at {@code hall}, if anyone does. */
    @org.jetbrains.annotations.Nullable
    public UUID ownerOf(ResourceLocation dimension, BlockPos hall) {
        Entry e = entries.get(key(dimension, hall));
        return e == null ? null : e.owner.orElse(null);
    }

    /** Every town, for a newly joined player. */
    public List<Entry> entries() {
        return List.copyOf(entries.values());
    }
}
