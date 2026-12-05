package io.github.knap43.township.worker;

import io.github.knap43.township.town.ConstructionOrder;
import io.github.knap43.township.town.WorkSite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.ScaffoldingBlock;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

/**
 * Digs the quarry out layer by layer from the top. One block on the rim of each layer is left
 * standing, stepping down and around the walls, so the pit always has a staircase out. A quarry
 * marked on the surface goes {@link #DEPTH} layers down; corners marked further apart vertically
 * set a deeper bottom. Digging stops a few blocks above the bottom of the world.
 */
final class MinerJob implements JobBehavior {
    private static final ItemStack PICK = new ItemStack(Items.IRON_PICKAXE);
    static final int DEPTH = 82;
    /** A ring of torches, and the timber beams they hang on, every this-many layers. */
    private static final int TORCH_EVERY = 5;
    /** An upright timber post every this-many blocks along each wall. */
    private static final int POST_EVERY = 4;

    private BlockPos target;
    private int timer, total;
    private int layer = Integer.MAX_VALUE;
    private int siteId = -1;
    /** When a miner whose quarry is dug out next looks for another. */
    private long nextLook;

    @Override
    public void tick(WorkContext c) {
        WorkSite site = c.site();
        c.hold(Job.MINER.tool());
        if (site == null) {
            c.status("No quarry assigned");
            c.idleAt(c.town.getBlockPos());
            return;
        }
        if (site.id != siteId) {
            siteId = site.id;
            layer = site.max.getY();
            target = null;
        }
        if (target != null) {
            dig(c);
            return;
        }
        if (c.nearlyFull() && c.deposit(MinerJob::keep) != WorkContext.Trip.DONE) return;

        int bottom = bottom(c, site);
        while (layer >= bottom) {
            target = nearestInLayer(c, site, layer);
            if (target != null) {
                fixStair(c, site, layer);
                break;
            }
            shore(c, site, layer);
            light(c, site, layer);
            layer--;
        }
        if (target == null) {
            WorkContext.Trip trip = c.deposit(s -> false);
            if (trip == WorkContext.Trip.BUSY) return;
            if (trip == WorkContext.Trip.EMPTY) return;
            layer = bottom - 1;
            // On to the next quarry that still has stone in it, if the town has one.
            if (c.level.getGameTime() >= nextLook) {
                nextLook = c.level.getGameTime() + 200;
                WorkSite next = c.nextSite(s -> hasWork(c, s));
                if (next != null) {
                    c.status("Moving on to quarry #" + next.id);
                    return;
                }
            }
            c.status("Quarry dug out — mark a new one");
            c.idleAt(site.center());
            return;
        }
        timer = 0;
        total = c.breakTime(target);
    }

    /** Whether anything is left to dig in {@code site}. */
    private boolean hasWork(WorkContext c, WorkSite site) {
        for (int y = site.max.getY(); y >= bottom(c, site); y--) if (nearestInLayer(c, site, y) != null) return true;
        return false;
    }

    static int bottom(WorkContext c, WorkSite site) {
        int deepest = Math.min(site.min.getY(), site.max.getY() - DEPTH + 1);
        return Math.max(c.level.getMinBuildHeight() + 5, deepest);
    }

    /** A little building stone is kept back to patch the stairs. */
    private static boolean keep(ItemStack s) {
        return (s.is(Items.COBBLESTONE) || s.is(Items.COBBLED_DEEPSLATE)) && s.getCount() <= 16;
    }

    private static boolean isLog(ItemStack s) {
        return s.is(ItemTags.LOGS) && s.getItem() instanceof BlockItem;
    }

    /** The kind of log the stockpile holds most of, or oak if it holds none. */
    private static Item mostLogs(Map<Item, Integer> stock) {
        Item best = Items.OAK_LOG;
        int most = 0;
        for (Map.Entry<Item, Integer> e : stock.entrySet()) {
            if (e.getValue() > most && isLog(new ItemStack(e.getKey()))) {
                best = e.getKey();
                most = e.getValue();
            }
        }
        return best;
    }

    /**
     * Timbers the walls beside a dug-out layer, set into the rock like mine-shaft framing so the
     * stair along the rim stays clear: an upright post every few blocks on every layer, and on
     * every torch layer a beam along the whole wall. The timber costs nothing; it is cut in the
     * town's most common wood, so the framing matches what the woodcutters bring in.
     */
    private void shore(WorkContext c, WorkSite site, int y) {
        Item wood = mostLogs(c.town.stock(c.level));
        boolean beamLayer = (site.max.getY() - y) % TORCH_EVERY == TORCH_EVERY - 1;
        int x0 = site.min.getX(), x1 = site.max.getX(), z0 = site.min.getZ(), z1 = site.max.getZ();
        for (int z = z0; z <= z1; z++) {
            boolean post = (z - z0) % POST_EVERY == 0 || z == z1;
            if (!post && !beamLayer) continue;
            Direction.Axis axis = post ? Direction.Axis.Y : Direction.Axis.Z;
            timber(c, new BlockPos(x0 - 1, y, z), axis, wood);
            timber(c, new BlockPos(x1 + 1, y, z), axis, wood);
        }
        for (int x = x0; x <= x1; x++) {
            boolean post = (x - x0) % POST_EVERY == 0 || x == x1;
            if (!post && !beamLayer) continue;
            Direction.Axis axis = post ? Direction.Axis.Y : Direction.Axis.X;
            timber(c, new BlockPos(x, y, z0 - 1), axis, wood);
            timber(c, new BlockPos(x, y, z1 + 1), axis, wood);
        }
    }

    /** Swaps the wall block at {@code pos} for a log of {@code kind}. */
    private static void timber(WorkContext c, BlockPos pos, Direction.Axis axis, Item kind) {
        BlockState world = c.level.getBlockState(pos);
        if (world.is(BlockTags.LOGS) || ConstructionOrder.obstructed(c.level, pos, world)) return;
        // The rock goes into the satchel and the log takes its place in one step, so a torch hanging
        // on this block never loses its hold.
        if (!world.isAir() && !(world.getBlock() instanceof LiquidBlock)) {
            c.giveAll(net.minecraft.world.level.block.Block.getDrops(world, c.level, pos, null, c.villager, PICK));
        }
        BlockState timber = ((BlockItem) kind).getBlock().defaultBlockState();
        if (timber.hasProperty(RotatedPillarBlock.AXIS)) timber = timber.setValue(RotatedPillarBlock.AXIS, axis);
        c.placeBlock(pos, timber);
    }

    private void dig(WorkContext c) {
        BlockState state = c.level.getBlockState(target);
        if (!minable(c, target, state)) {
            target = null;
            return;
        }
        c.status("Quarrying at y " + target.getY());
        if (!c.walkTo(target, 4.5)) return;
        c.lookAt(target);
        if (++timer % 6 == 0) c.swing();
        c.cracks(target, Math.min(9, timer * 10 / total));
        if (timer >= total) {
            c.breakBlock(target, PICK, true);
            target = null;
        }
    }

    private BlockPos nearestInLayer(WorkContext c, WorkSite site, int y) {
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (int x = site.min.getX(); x <= site.max.getX(); x++) {
            for (int z = site.min.getZ(); z <= site.max.getZ(); z++) {
                BlockPos p = new BlockPos(x, y, z);
                if (isStair(site, p)) continue;
                BlockState s = c.level.getBlockState(p);
                if (!minable(c, p, s)) continue;
                double d = p.distToCenterSqr(c.villager.position());
                if (d < bestDist) {
                    bestDist = d;
                    best = p;
                }
            }
        }
        return best;
    }

    /**
     * Solid ground worth digging. Anything that can be walked through is left alone: torches and
     * lanterns lighting the pit, ladders, scaffolding and rails leading into it, and plants.
     */
    private static boolean minable(WorkContext c, BlockPos p, BlockState s) {
        if (s.isAir() || s.getBlock() instanceof LiquidBlock || ConstructionOrder.obstructed(c.level, p, s)) return false;
        if (s.getCollisionShape(c.level, p).isEmpty()) return false;
        return !s.is(BlockTags.CLIMBABLE) && !(s.getBlock() instanceof LanternBlock) && !(s.getBlock() instanceof ScaffoldingBlock);
    }

    /**
     * Every few layers, once a layer is dug out, a torch goes on the middle of each quarry wall so
     * the pit stays lit and nothing spawns in it.
     */
    private static void light(WorkContext c, WorkSite site, int y) {
        if ((site.max.getY() - y) % TORCH_EVERY != TORCH_EVERY - 1) return;
        int midX = (site.min.getX() + site.max.getX()) / 2, midZ = (site.min.getZ() + site.max.getZ()) / 2;
        torch(c, site, new BlockPos(site.min.getX(), y, midZ), Direction.EAST);
        torch(c, site, new BlockPos(site.max.getX(), y, midZ), Direction.WEST);
        torch(c, site, new BlockPos(midX, y, site.min.getZ()), Direction.SOUTH);
        torch(c, site, new BlockPos(midX, y, site.max.getZ()), Direction.NORTH);
    }

    /** A wall torch at {@code pos}, facing into the pit, if the wall behind it can hold one. */
    private static void torch(WorkContext c, WorkSite site, BlockPos pos, Direction facing) {
        if (isStair(site, pos) || !c.level.getBlockState(pos).isAir()) return;
        BlockPos wall = pos.relative(facing.getOpposite());
        if (!c.level.getBlockState(wall).isFaceSturdy(c.level, wall, facing)) return;
        c.placeBlock(pos, Blocks.WALL_TORCH.defaultBlockState().setValue(WallTorchBlock.FACING, facing));
    }

    /** Makes sure this layer's stair block is solid stone that will not fall. */
    private void fixStair(WorkContext c, WorkSite site, int y) {
        BlockPos stair = stairAt(site, y);
        if (stair == null) return;
        BlockState s = c.level.getBlockState(stair);
        boolean solid = s.isFaceSturdy(c.level, stair, Direction.UP) && !(s.getBlock() instanceof FallingBlock);
        if (solid) return;
        if (s.getBlock() instanceof FallingBlock) {
            c.breakBlock(stair, PICK, false);
        }
        ItemStack stone = c.take(MinerJob::keep, 1);
        if (stone.isEmpty()) stone = c.take(st -> st.is(Items.DIRT) || st.is(Items.STONE), 1);
        if (!stone.isEmpty() && stone.getItem() instanceof net.minecraft.world.item.BlockItem bi) {
            c.placeBlock(stair, bi.getBlock().defaultBlockState());
        } else if (c.level.getBlockState(stair).isAir()) {
            c.placeBlock(stair, Blocks.COBBLESTONE.defaultBlockState());
        }
    }

    static boolean isStair(WorkSite site, BlockPos p) {
        BlockPos s = stairAt(site, p.getY());
        return s != null && s.equals(p);
    }

    /** The rim block kept for the stairs on layer {@code y}: one step further round per layer down. */
    static BlockPos stairAt(WorkSite site, int y) {
        int w = site.max.getX() - site.min.getX() + 1;
        int d = site.max.getZ() - site.min.getZ() + 1;
        if (w < 3 || d < 3) return null;
        int perimeter = 2 * (w + d) - 4;
        int i = Math.floorMod(site.max.getY() - y, perimeter);
        int x0 = site.min.getX(), z0 = site.min.getZ();
        if (i < w) return new BlockPos(x0 + i, y, z0);
        i -= w;
        if (i < d - 1) return new BlockPos(x0 + w - 1, y, z0 + 1 + i);
        i -= d - 1;
        if (i < w - 1) return new BlockPos(x0 + w - 2 - i, y, z0 + d - 1);
        i -= w - 1;
        return new BlockPos(x0, y, z0 + d - 2 - i);
    }

    @Override
    public void stop(WorkContext c) {
        if (target != null) c.cracks(target, -1);
        target = null;
    }
}
