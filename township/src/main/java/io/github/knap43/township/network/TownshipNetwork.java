package io.github.knap43.township.network;

import io.github.knap43.township.Township;
import io.github.knap43.township.TownshipRegistry;
import io.github.knap43.township.appearance.Appearance;
import io.github.knap43.township.appearance.PlayerLook;
import io.github.knap43.township.town.TownActions;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.UUID;

public final class TownshipNetwork {
    private TownshipNetwork() {
    }

    /** Client → server: a button pressed on the town hall screen. */
    public record TownAction(BlockPos hall, int action, UUID target, int arg, String text) implements CustomPacketPayload {
        public static final Type<TownAction> TYPE = new Type<>(Township.id("town_action"));
        public static final StreamCodec<RegistryFriendlyByteBuf, TownAction> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, TownAction::hall,
                ByteBufCodecs.VAR_INT, TownAction::action,
                UUIDUtil.STREAM_CODEC, TownAction::target,
                ByteBufCodecs.VAR_INT, TownAction::arg,
                ByteBufCodecs.STRING_UTF8, TownAction::text,
                TownAction::new);

        public static final UUID NONE = new UUID(0, 0);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Client → server: the player saved a look in the character creator. */
    public record SetAppearance(boolean enabled, Appearance appearance) implements CustomPacketPayload {
        public static final Type<SetAppearance> TYPE = new Type<>(Township.id("set_appearance"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SetAppearance> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, SetAppearance::enabled,
                Appearance.STREAM_CODEC, SetAppearance::appearance,
                SetAppearance::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Server → client: a player's look, for rendering. */
    public record PlayerLookSync(UUID player, boolean enabled, Appearance appearance) implements CustomPacketPayload {
        public static final Type<PlayerLookSync> TYPE = new Type<>(Township.id("player_look"));
        public static final StreamCodec<RegistryFriendlyByteBuf, PlayerLookSync> STREAM_CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, PlayerLookSync::player,
                ByteBufCodecs.BOOL, PlayerLookSync::enabled,
                Appearance.STREAM_CODEC, PlayerLookSync::appearance,
                PlayerLookSync::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Server → client: open the character creator, with the look to start from. */
    public record OpenCreator(boolean firstTime, Appearance appearance) implements CustomPacketPayload {
        public static final Type<OpenCreator> TYPE = new Type<>(Township.id("open_creator"));
        public static final StreamCodec<RegistryFriendlyByteBuf, OpenCreator> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, OpenCreator::firstTime,
                Appearance.STREAM_CODEC, OpenCreator::appearance,
                OpenCreator::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Server → client: a hired villager's Township job (its name), or empty once it is let go. */
    public record WorkerOutfit(UUID villager, String job) implements CustomPacketPayload {
        public static final Type<WorkerOutfit> TYPE = new Type<>(Township.id("worker_outfit"));
        public static final StreamCodec<RegistryFriendlyByteBuf, WorkerOutfit> STREAM_CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, WorkerOutfit::villager,
                ByteBufCodecs.STRING_UTF8, WorkerOutfit::job,
                WorkerOutfit::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Every town in the world, for players' maps. */
    public record TownMap(java.util.List<io.github.knap43.township.town.TownIndex.Entry> towns) implements CustomPacketPayload {
        public static final Type<TownMap> TYPE = new Type<>(Township.id("town_map"));
        public static final StreamCodec<RegistryFriendlyByteBuf, TownMap> STREAM_CODEC = StreamCodec.composite(
                io.github.knap43.township.town.TownIndex.Entry.STREAM_CODEC.apply(ByteBufCodecs.list()).cast(), TownMap::towns,
                TownMap::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar r = event.registrar("1");
        r.playToServer(TownAction.TYPE, TownAction.STREAM_CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> TownActions.handle((ServerPlayer) ctx.player(), p)));
        r.playToServer(SetAppearance.TYPE, SetAppearance.STREAM_CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> setAppearance(ctx, p)));
        r.playToClient(TownSnapshot.TYPE, TownSnapshot.STREAM_CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> io.github.knap43.township.client.ClientHooks.townSnapshot(p)));
        r.playToClient(PlayerLookSync.TYPE, PlayerLookSync.STREAM_CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> io.github.knap43.township.client.ClientHooks.playerLook(p)));
        r.playToClient(WorkerOutfit.TYPE, WorkerOutfit.STREAM_CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> io.github.knap43.township.client.ClientHooks.workerOutfit(p)));
        r.playToClient(TownMap.TYPE, TownMap.STREAM_CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> io.github.knap43.township.client.ClientTowns.set(p.towns())));
        r.playToClient(OpenCreator.TYPE, OpenCreator.STREAM_CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> io.github.knap43.township.client.ClientHooks.openCreator(p)));
    }

    private static void setAppearance(IPayloadContext ctx, SetAppearance p) {
        ServerPlayer player = (ServerPlayer) ctx.player();
        PlayerLook look = player.getData(TownshipRegistry.PLAYER_LOOK);
        look.chosen = true;
        look.enabled = p.enabled();
        look.appearance = Appearance.fromArray(p.appearance().toArray());
        player.setData(TownshipRegistry.PLAYER_LOOK, look);
        PacketDistributor.sendToAllPlayers(new PlayerLookSync(player.getUUID(), look.enabled, look.appearance));
    }

    public static PlayerLookSync syncOf(ServerPlayer player) {
        PlayerLook look = player.getData(TownshipRegistry.PLAYER_LOOK);
        return new PlayerLookSync(player.getUUID(), look.enabled, look.appearance);
    }
}
