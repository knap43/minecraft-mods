package io.github.knap43.refinery;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The refinery's shape, the same as an Alloy Forgery forge: a 3×3 floor of casing, and on it two
 * layers of four walls round a hollow centre, corners left open. The controller is the front wall
 * of the lower layer; the floor block beneath it may be a hopper, which then draws off the output.
 */
public final class RefineryStructure {
    private RefineryStructure() {
    }

    public static boolean isFormed(Level level, BlockPos controller, Direction facing) {
        BlockPos centre = controller.relative(facing.getOpposite());
        BlockPos underController = controller.below();

        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                BlockPos floor = centre.offset(dx, -1, dz);
                BlockState state = level.getBlockState(floor);
                boolean ok = state.is(Refinery.CASING) || floor.equals(underController) && state.is(Blocks.HOPPER);
                if (!ok) {
                    return false;
                }
            }
        }
        for (int dy = 0; dy <= 1; dy++) {
            BlockPos layer = centre.above(dy);
            for (Direction side : Direction.Plane.HORIZONTAL) {
                BlockPos wall = layer.relative(side);
                if (!wall.equals(controller) && !level.getBlockState(wall).is(Refinery.CASING)) {
                    return false;
                }
            }
        }
        return true;
    }
}
