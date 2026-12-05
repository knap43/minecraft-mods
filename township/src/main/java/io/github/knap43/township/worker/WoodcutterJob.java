package io.github.knap43.township.worker;

import io.github.knap43.township.town.WorkSite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Fells whole trees in its forest, gathers the saplings, replants the stumps and plants out bare
 * ground on a loose grid so the forest keeps growing.
 */
final class WoodcutterJob implements JobBehavior {
    private static final ItemStack AXE = new ItemStack(Items.IRON_AXE);
    private static final int MAX_LOGS = 160;

    private BlockPos tree;
    private Item logKind;
    private int timer, chopTime;
    private int scanCooldown;
    private BlockPos plantAt;
    private final Set<BlockPos> notTrees = new HashSet<>();

    @Override
    public void tick(WorkContext c) {
        WorkSite site = c.site();
        c.hold(Job.WOODCUTTER.tool());
        if (site == null) {
            c.status("No forest assigned");
            c.idleAt(c.town.getBlockPos());
            return;
        }
        if (tree != null) {
            chop(c);
            return;
        }
        if (c.nearlyFull() && c.deposit(this::keep) != WorkContext.Trip.DONE) return;
        if (c.collectItems(WorkContext.aabb(site.volume()))) return;
        if (plantAt != null) {
            plant(c);
            return;
        }
        if (scanCooldown-- > 0) {
            c.idleAt(site.center());
            return;
        }
        tree = findTree(c, site.volume());
        if (tree != null) {
            List<BlockPos> logs = logsOf(c, tree);
            chopTime = 30 + Math.min(170, logs.size() * 8);
            logKind = c.level.getBlockState(tree).getBlock().asItem();
            timer = 0;
            return;
        }
        plantAt = findPlantingSpot(c, site);
        if (plantAt == null) {
            WorkContext.Trip trip = c.deposit(this::keep);
            if (trip == WorkContext.Trip.BUSY) return;
            scanCooldown = 100;
            if (trip == WorkContext.Trip.EMPTY) return;
            // While these trees grow, fell those of the next forest that has some ready.
            WorkSite next = c.nextSite(s -> findTree(c, s.volume()) != null);
            if (next != null) {
                c.status("Moving on to forest #" + next.id);
                return;
            }
            boolean saplings = c.count(st -> st.is(ItemTags.SAPLINGS)) > 0
                    || c.town.findContaining(c.level, c.villager.position(), st -> st.is(ItemTags.SAPLINGS)) != null;
            c.status(saplings ? "Waiting for the trees to grow" : "No trees here, and no saplings in storage");
        }
    }

    private boolean keep(ItemStack s) {
        return s.is(ItemTags.SAPLINGS) && s.getCount() <= 32;
    }

    private void chop(WorkContext c) {
        BlockState state = c.level.getBlockState(tree);
        if (!state.is(BlockTags.LOGS)) {
            tree = null;
            return;
        }
        c.status("Felling a tree");
        if (!c.walkTo(tree, 3.5)) return;
        c.lookAt(tree);
        timer++;
        if (timer % 8 == 0) {
            c.swing();
            var sound = state.getSoundType(c.level, tree, c.villager);
            c.level.playSound(null, tree, sound.getHitSound(), net.minecraft.sounds.SoundSource.BLOCKS, 0.6F, sound.getPitch());
        }
        c.cracks(tree, Math.min(9, timer * 10 / chopTime));
        if (timer < chopTime) return;

        BlockPos base = tree;
        List<BlockPos> logs = logsOf(c, base);
        Set<BlockPos> leaves = new HashSet<>();
        for (BlockPos log : logs) {
            for (BlockPos p : BlockPos.betweenClosed(log.offset(-3, -2, -3), log.offset(3, 3, 3))) {
                BlockState s = c.level.getBlockState(p);
                if (s.is(BlockTags.LEAVES) && s.hasProperty(BlockStateProperties.PERSISTENT)
                        && !s.getValue(BlockStateProperties.PERSISTENT)) leaves.add(p.immutable());
            }
        }
        logs.sort(Comparator.comparingInt((BlockPos p) -> p.getY()).reversed());
        int i = 0;
        for (BlockPos log : logs) c.breakBlock(log, AXE, i++ % 3 == 0);
        i = 0;
        for (BlockPos leaf : leaves) {
            if (i++ > 400) break;
            c.breakBlock(leaf, ItemStack.EMPTY, i % 6 == 0);
        }
        c.cracks(base, -1);
        replant(c, base);
        tree = null;
    }

    private void replant(WorkContext c, BlockPos base) {
        if (!WorkContext.isSoil(c.level.getBlockState(base.below())) || !c.level.getBlockState(base).isAir()) return;
        Item sapling = matchingSapling(logKind);
        ItemStack stack = c.take(s -> s.is(sapling), 1);
        if (stack.isEmpty()) stack = c.take(s -> s.is(ItemTags.SAPLINGS), 1);
        if (stack.getItem() instanceof BlockItem bi) c.placeBlock(base, bi.getBlock().defaultBlockState());
    }

    private static Item matchingSapling(Item log) {
        if (log == null) return Items.OAK_SAPLING;
        ResourceLocation key = BuiltInRegistries.ITEM.getKey(log);
        String path = key.getPath().replace("stripped_", "").replace("_log", "_sapling").replace("_wood", "_sapling");
        Item item = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath(key.getNamespace(), path));
        return item == Items.AIR ? Items.OAK_SAPLING : item;
    }

    private void plant(WorkContext c) {
        if (!c.level.getBlockState(plantAt).isAir() || !WorkContext.isSoil(c.level.getBlockState(plantAt.below()))) {
            plantAt = null;
            return;
        }
        if (c.count(s -> s.is(ItemTags.SAPLINGS)) == 0) {
            WorkContext.Trip trip = c.fetchAny(s -> s.is(ItemTags.SAPLINGS), 16);
            if (trip != WorkContext.Trip.BUSY) plantAt = null;
            return;
        }
        c.status("Planting saplings");
        if (!c.walkTo(plantAt, 3.0)) return;
        ItemStack stack = c.take(s -> s.is(ItemTags.SAPLINGS), 1);
        if (stack.getItem() instanceof BlockItem bi) {
            BlockState sapling = bi.getBlock().defaultBlockState();
            if (sapling.canSurvive(c.level, plantAt)) c.placeBlock(plantAt, sapling);
            else c.give(stack);
        }
        plantAt = null;
    }

    /**
     * The nearest tree trunk base in the forest: a natural log standing on soil, with leaves of its
     * own. Each column is followed down from the surface to the ground, so it does not matter at
     * what height the corners were marked.
     */
    private BlockPos findTree(WorkContext c, BoundingBox box) {
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int floor = box.minY() - 16;
        for (int x = box.minX(); x <= box.maxX(); x++) {
            for (int z = box.minZ(); z <= box.maxZ(); z++) {
                int top = c.level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1;
                for (int y = top; y > floor; y--) {
                    p.set(x, y, z);
                    BlockState s = c.level.getBlockState(p);
                    if (s.is(BlockTags.LOGS)) {
                        if (!WorkContext.isSoil(c.level.getBlockState(p.below()))) continue;
                        BlockPos candidate = p.immutable();
                        double d = candidate.distToCenterSqr(c.villager.position());
                        if (d < bestDist && !notTrees.contains(candidate)) {
                            if (hasNaturalLeaves(c, candidate)) {
                                best = candidate;
                                bestDist = d;
                            } else {
                                notTrees.add(candidate);
                            }
                        }
                        break;
                    }
                    if (s.isAir() || s.is(BlockTags.LEAVES) || s.canBeReplaced()) continue;
                    break;
                }
            }
        }
        return best;
    }

    private boolean hasNaturalLeaves(WorkContext c, BlockPos base) {
        for (BlockPos log : logsOf(c, base)) {
            for (BlockPos p : BlockPos.betweenClosed(log.offset(-1, -1, -1), log.offset(1, 1, 1))) {
                BlockState s = c.level.getBlockState(p);
                if (s.is(BlockTags.LEAVES) && s.hasProperty(BlockStateProperties.PERSISTENT)
                        && !s.getValue(BlockStateProperties.PERSISTENT)) return true;
            }
        }
        return false;
    }

    /** The trunk and branches connected to {@code base}, never reaching below it. */
    private List<BlockPos> logsOf(WorkContext c, BlockPos base) {
        List<BlockPos> out = new ArrayList<>();
        Set<BlockPos> seen = new HashSet<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        queue.add(base);
        seen.add(base);
        Block kind = c.level.getBlockState(base).getBlock();
        while (!queue.isEmpty() && out.size() < MAX_LOGS) {
            BlockPos p = queue.poll();
            out.add(p);
            for (BlockPos n : BlockPos.betweenClosed(p.offset(-1, 0, -1), p.offset(1, 1, 1))) {
                if (n.getY() < base.getY() || Math.abs(n.getX() - base.getX()) > 8 || Math.abs(n.getZ() - base.getZ()) > 8) continue;
                BlockPos im = n.immutable();
                if (seen.add(im) && c.level.getBlockState(im).is(kind)) queue.add(im);
            }
        }
        return out;
    }

    /** Bare soil on a four-block grid, clear of trunks, for a new sapling. */
    private BlockPos findPlantingSpot(WorkContext c, WorkSite site) {
        if (c.count(s -> s.is(ItemTags.SAPLINGS)) == 0 && c.town.findContaining(c.level, c.villager.position(), s -> s.is(ItemTags.SAPLINGS)) == null) {
            return null;
        }
        BoundingBox box = site.volume();
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (int x = site.min.getX(); x <= site.max.getX(); x++) {
            for (int z = site.min.getZ(); z <= site.max.getZ(); z++) {
                if (Math.floorMod(x - site.min.getX(), 4) != 1 || Math.floorMod(z - site.min.getZ(), 4) != 1) continue;
                for (int y = Math.min(box.maxY(), site.max.getY() + 4); y >= box.minY(); y--) {
                    BlockPos p = new BlockPos(x, y, z);
                    BlockState below = c.level.getBlockState(p.below());
                    if (below.isAir()) continue;
                    if (WorkContext.isSoil(below) && c.level.getBlockState(p).isAir() && clearAround(c, p)) {
                        double d = p.distToCenterSqr(c.villager.position());
                        if (d < bestDist) {
                            bestDist = d;
                            best = p;
                        }
                    }
                    break;
                }
            }
        }
        return best;
    }

    private static boolean clearAround(WorkContext c, BlockPos p) {
        for (BlockPos n : BlockPos.betweenClosed(p.offset(-1, 0, -1), p.offset(1, 2, 1))) {
            BlockState s = c.level.getBlockState(n);
            if (s.is(BlockTags.LOGS) || s.is(BlockTags.SAPLINGS)) return false;
        }
        return true;
    }

    @Override
    public void stop(WorkContext c) {
        if (tree != null) c.cracks(tree, -1);
        tree = null;
        plantAt = null;
    }
}
