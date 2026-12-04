package io.github.knap43.ironhorse.block;

import com.mojang.serialization.MapCodec;
import io.github.knap43.ironhorse.network.IHNetwork;
import io.github.knap43.ironhorse.track.TrackData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * A station sign. Set it beside the track: trains on automatic stop with their middle level with it,
 * wait, and carry on (or turn back, if it is a terminus).
 */
public final class StationBlock extends HorizontalDirectionalBlock {
    public static final MapCodec<StationBlock> CODEC = simpleCodec(StationBlock::new);
    /** The post, the nameboard and the lantern on its bracket, as the model stands facing north. */
    private static final double[][] PARTS = {{5, 0, 5, 11, 3, 11}, {7, 3, 7, 9, 29, 9}, {0.5, 7, 7, 15.5, 15, 9}, {9, 25, 7.5, 14, 27, 8.5}, {10, 16, 5, 16, 25, 11}};
    private static final java.util.Map<Direction, VoxelShape> SHAPES = new java.util.EnumMap<>(Direction.class);

    static {
        for (Direction d : Direction.Plane.HORIZONTAL) {
            VoxelShape s = Shapes.empty();
            for (double[] p : PARTS) {
                // Turn the north-facing box as the blockstate turns the model: clockwise seen from above.
                double x0 = p[0], z0 = p[2], x1 = p[3], z1 = p[5];
                for (int i = 0; i < Math.floorMod((int) d.toYRot() - 180, 360) / 90; i++) {
                    double nx0 = 16 - z1, nx1 = 16 - z0;
                    z0 = x0;
                    z1 = x1;
                    x0 = nx0;
                    x1 = nx1;
                }
                s = Shapes.or(s, Block.box(x0, p[1], z0, x1, p[4], z1));
            }
            SHAPES.put(d, s);
        }
    }

    public StationBlock(Properties props) {
        super(props);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPES.get(state.getValue(FACING));
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        if (!(level instanceof ServerLevel sl)) return;
        TrackData data = TrackData.get(sl);
        String name = stack.has(net.minecraft.core.component.DataComponents.CUSTOM_NAME)
                ? stack.getHoverName().getString()
                : Component.translatable("block.ironhorse.station.default_name", pos.getX(), pos.getZ()).getString();
        data.putStation(pos, new TrackData.Station(name, 10, false));
        if (placer instanceof Player p && data.stationPoints().get(pos) == null)
            p.displayClientMessage(Component.translatable("message.ironhorse.station_no_track"), true);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        if (!state.is(newState.getBlock()) && level instanceof ServerLevel sl) TrackData.get(sl).removeStation(pos);
        super.onRemove(state, level, pos, newState, moved);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level instanceof ServerLevel sl && player instanceof ServerPlayer sp) {
            TrackData data = TrackData.get(sl);
            TrackData.Station st = data.station(pos);
            if (st == null) {
                st = new TrackData.Station(Component.translatable("block.ironhorse.station.default_name", pos.getX(), pos.getZ()).getString(), 10, false);
                data.putStation(pos, st);
            }
            PacketDistributor.sendToPlayer(sp, new IHNetwork.OpenStation(pos, st.name, st.dwellSeconds, st.terminus));
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
