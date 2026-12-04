package io.github.knap43.ironhorse.network;

import io.github.knap43.ironhorse.IronHorse;
import io.github.knap43.ironhorse.client.ClientTracks;
import io.github.knap43.ironhorse.client.StationScreen;
import io.github.knap43.ironhorse.entity.TrainCar;
import io.github.knap43.ironhorse.track.TrackData;
import io.github.knap43.ironhorse.track.TrackGraph;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

public final class IHNetwork {
    private IHNetwork() {
    }

    /** Server → client: the whole railway of a dimension. */
    public record TrackSync(ResourceLocation dimension, TrackGraph graph) implements CustomPacketPayload {
        public static final Type<TrackSync> TYPE = new Type<>(IronHorse.id("track_sync"));
        public static final StreamCodec<FriendlyByteBuf, TrackSync> STREAM_CODEC = StreamCodec.of(
                (buf, p) -> {
                    buf.writeResourceLocation(p.dimension);
                    p.graph.write(buf);
                },
                buf -> new TrackSync(buf.readResourceLocation(), TrackGraph.read(buf)));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Server → client: a switch was thrown. */
    public record SwitchSync(ResourceLocation dimension, int node, boolean side, int index) implements CustomPacketPayload {
        public static final Type<SwitchSync> TYPE = new Type<>(IronHorse.id("switch_sync"));
        public static final StreamCodec<FriendlyByteBuf, SwitchSync> STREAM_CODEC = StreamCodec.composite(
                ResourceLocation.STREAM_CODEC, SwitchSync::dimension,
                ByteBufCodecs.VAR_INT, SwitchSync::node,
                ByteBufCodecs.BOOL, SwitchSync::side,
                ByteBufCodecs.VAR_INT, SwitchSync::index,
                SwitchSync::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Server → client: open a station's settings. */
    public record OpenStation(BlockPos pos, String name, int dwell, boolean terminus) implements CustomPacketPayload {
        public static final Type<OpenStation> TYPE = new Type<>(IronHorse.id("open_station"));
        public static final StreamCodec<FriendlyByteBuf, OpenStation> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, OpenStation::pos,
                ByteBufCodecs.STRING_UTF8, OpenStation::name,
                ByteBufCodecs.VAR_INT, OpenStation::dwell,
                ByteBufCodecs.BOOL, OpenStation::terminus,
                OpenStation::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Client → server: a station's settings were changed. */
    public record EditStation(BlockPos pos, String name, int dwell, boolean terminus) implements CustomPacketPayload {
        public static final Type<EditStation> TYPE = new Type<>(IronHorse.id("edit_station"));
        public static final StreamCodec<FriendlyByteBuf, EditStation> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, EditStation::pos,
                ByteBufCodecs.STRING_UTF8, EditStation::name,
                ByteBufCodecs.VAR_INT, EditStation::dwell,
                ByteBufCodecs.BOOL, EditStation::terminus,
                EditStation::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Client → server: the driver worked a control, or the cab screen's automatic button was pressed. */
    public record DriverAction(int entity, int action) implements CustomPacketPayload {
        public static final Type<DriverAction> TYPE = new Type<>(IronHorse.id("driver_action"));
        public static final StreamCodec<RegistryFriendlyByteBuf, DriverAction> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, DriverAction::entity,
                ByteBufCodecs.VAR_INT, DriverAction::action,
                DriverAction::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** One block of a car changed, as when a door on it was opened. */
    public record CarBlock(int entity, net.minecraft.core.BlockPos cell, int state) implements CustomPacketPayload {
        public static final Type<CarBlock> TYPE = new Type<>(IronHorse.id("car_block"));
        public static final StreamCodec<RegistryFriendlyByteBuf, CarBlock> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, CarBlock::entity,
                net.minecraft.core.BlockPos.STREAM_CODEC, CarBlock::cell,
                ByteBufCodecs.VAR_INT, CarBlock::state,
                CarBlock::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar r = event.registrar("1");
        r.playToClient(TrackSync.TYPE, STREAM(TrackSync.STREAM_CODEC), (p, ctx) -> ClientTracks.accept(p.dimension(), p.graph()));
        r.playToClient(SwitchSync.TYPE, STREAM(SwitchSync.STREAM_CODEC), (p, ctx) -> ClientTracks.setSwitch(p.dimension(), p.node(), p.side(), p.index()));
        r.playToClient(OpenStation.TYPE, STREAM(OpenStation.STREAM_CODEC), (p, ctx) -> StationScreen.open(p));
        r.playToServer(EditStation.TYPE, STREAM(EditStation.STREAM_CODEC), (p, ctx) -> {
            if (!(ctx.player() instanceof ServerPlayer sp) || !(sp.level() instanceof ServerLevel sl)) return;
            if (sp.distanceToSqr(p.pos().getCenter()) > 12 * 12) return;
            TrackData data = TrackData.get(sl);
            TrackData.Station st = data.station(p.pos());
            if (st == null) return;
            String name = p.name().strip();
            if (name.length() > 32) name = name.substring(0, 32);
            if (!name.isEmpty()) st.name = name;
            st.dwellSeconds = Math.max(1, Math.min(120, p.dwell()));
            st.terminus = p.terminus();
            data.putStation(p.pos(), st);
            sl.sendBlockUpdated(p.pos(), sl.getBlockState(p.pos()), sl.getBlockState(p.pos()), Block.UPDATE_CLIENTS);
        });
        r.playToClient(CarBlock.TYPE, CarBlock.STREAM_CODEC, (p, ctx) -> {
            if (ctx.player().level().getEntity(p.entity()) instanceof TrainCar car)
                car.setCarBlock(p.cell(), Block.stateById(p.state()));
        });
        r.playToServer(DriverAction.TYPE, DriverAction.STREAM_CODEC, (p, ctx) -> {
            if (!(ctx.player() instanceof ServerPlayer sp)) return;
            if (sp.level().getEntity(p.entity()) instanceof TrainCar car) car.driverAction(sp, p.action());
        });
    }

    @SuppressWarnings("unchecked")
    private static <T> StreamCodec<RegistryFriendlyByteBuf, T> STREAM(StreamCodec<? super RegistryFriendlyByteBuf, T> codec) {
        return (StreamCodec<RegistryFriendlyByteBuf, T>) codec;
    }
}
