package io.github.knap43.ironhorse.block;

import com.mojang.serialization.MapCodec;
import io.github.knap43.ironhorse.track.TrackData;
import io.github.knap43.ironhorse.track.TrackGraph;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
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
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A switch lever for the nearest junction. Click it to throw the switch; a redstone signal sets it to the
 * branch that turns off, and no signal to the straight one.
 */
public final class SwitchStandBlock extends HorizontalDirectionalBlock {
    public static final MapCodec<SwitchStandBlock> CODEC = simpleCodec(SwitchStandBlock::new);
    public static final BooleanProperty DIVERGING = BooleanProperty.create("diverging");
    public static final BooleanProperty POWERED = BlockStateProperties.POWERED;
    private static final VoxelShape SHAPE = net.minecraft.world.phys.shapes.Shapes.or(Block.box(1, 0, 1, 15, 9, 15),
            Block.box(6.5, 9, 6.5, 9.5, 23, 9.5), Block.box(2.5, 14.5, 2.5, 13.5, 21.5, 13.5));

    public SwitchStandBlock(Properties props) {
        super(props);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(DIVERGING, false).setValue(POWERED, false));
    }

    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING, DIVERGING, POWERED);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite())
                .setValue(POWERED, ctx.getLevel().hasNeighborSignal(ctx.getClickedPos()));
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPE;
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        if (!(level instanceof ServerLevel sl)) return;
        TrackData data = TrackData.get(sl);
        boolean linked = data.linkStand(pos);
        if (placer instanceof Player p)
            p.displayClientMessage(Component.translatable(linked ? "message.ironhorse.stand_linked" : "message.ironhorse.stand_unlinked"), true);
        if (linked) {
            TrackData.Stand s = data.stand(pos);
            if (state.getValue(POWERED)) data.setDiverging(sl, s.node(), s.side(), true);
            data.refreshStands(sl, s.node());
        }
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        if (!state.is(newState.getBlock()) && level instanceof ServerLevel sl) TrackData.get(sl).removeStand(pos);
        super.onRemove(state, level, pos, newState, moved);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level instanceof ServerLevel sl) {
            TrackData data = TrackData.get(sl);
            TrackData.Stand s = data.stand(pos);
            TrackGraph.Node n = s == null ? null : data.graph().node(s.node());
            if (n == null || n.side(s.side()).size() < 2) {
                if (!data.linkStand(pos)) {
                    player.displayClientMessage(Component.translatable("message.ironhorse.stand_unlinked"), true);
                    return InteractionResult.CONSUME;
                }
                s = data.stand(pos);
                n = data.graph().node(s.node());
            }
            data.setSwitch(sl, n.id, s.side(), n.selection(s.side()) + 1);
            level.playSound(null, pos, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.6F, 0.9F);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, BlockPos from, boolean moving) {
        if (!(level instanceof ServerLevel sl)) return;
        boolean powered = level.hasNeighborSignal(pos);
        if (powered == state.getValue(POWERED)) return;
        level.setBlock(pos, state.setValue(POWERED, powered), 3);
        TrackData data = TrackData.get(sl);
        TrackData.Stand s = data.stand(pos);
        if (s != null) data.setDiverging(sl, s.node(), s.side(), powered);
    }
}
