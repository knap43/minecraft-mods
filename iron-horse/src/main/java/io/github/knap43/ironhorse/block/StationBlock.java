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
    private static final VoxelShape SHAPE = Shapes.or(Block.box(6, 0, 6, 10, 10, 10), Block.box(1, 9, 6.5, 15, 16, 9.5));
    private static final VoxelShape SHAPE_X = Shapes.or(Block.box(6, 0, 6, 10, 10, 10), Block.box(6.5, 9, 1, 9.5, 16, 15));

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
        return state.getValue(FACING).getAxis() == Direction.Axis.Z ? SHAPE : SHAPE_X;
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
