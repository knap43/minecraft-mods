package io.github.knap43.ironhorse.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A block that faces a way: towards whoever placed it, like a furnace, or ({@code ahead}) the way they looked.
 * A regulator is a low seat; the rest are whole blocks.
 */
public class FacingBlock extends HorizontalDirectionalBlock {
    private static final VoxelShape SEAT = Shapes.or(Block.box(1, 0, 1, 15, 8, 15), Block.box(6, 8, 10, 10, 15, 13));
    private final boolean ahead;
    private final boolean seat;

    public FacingBlock(Properties props, boolean ahead, boolean seat) {
        super(props);
        this.ahead = ahead;
        this.seat = seat;
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
        return simpleCodec(p -> new FacingBlock(p, ahead, seat));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Direction d = ctx.getHorizontalDirection();
        return defaultBlockState().setValue(FACING, ahead ? d : d.getOpposite());
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return seat ? SEAT : Shapes.block();
    }
}
