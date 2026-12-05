package io.github.knap43.township.worker;

import io.github.knap43.township.town.ConstructionOrder;
import io.github.knap43.township.town.TownHallBlockEntity;
import io.github.knap43.township.town.WorkSite;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.neoforged.neoforge.items.ItemStackHandler;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/** Everyday abilities shared by every job: walking, carrying, fetching and breaking. */
public final class WorkContext {
    public enum Trip { DONE, BUSY, EMPTY }

    static final double SPEED = 0.6;

    public Villager villager;
    public ServerLevel level;
    public TownHallBlockEntity town;
    public WorkerData data;

    // walking
    @Nullable
    private BlockPos navTarget;
    /** The goal the worker was last teleported towards, and whether no footing was found near it. */
    private BlockPos teleportedFor;
    private boolean noFooting;
    /** How far a worker reaches once teleported to the nearest footing, e.g. over a pit or into the air. */
    private static final double FAR_REACH = 9.0;
    private double bestDist;
    private int stuckTicks;
    private int repath;

    // stockpile runs
    @Nullable
    private BlockPos depositTarget, fetchTarget;
    @Nullable
    private BlockPos openChest;
    private long closeChestAt;

    void bind(Villager villager, ServerLevel level, TownHallBlockEntity town, WorkerData data) {
        this.villager = villager;
        this.level = level;
        this.town = town;
        this.data = data;
    }

    void afterTick() {
        if (openChest != null && level.getGameTime() >= closeChestAt) {
            BlockState state = level.getBlockState(openChest);
            if (level.getBlockEntity(openChest) instanceof ChestBlockEntity) {
                level.blockEvent(openChest, state.getBlock(), 1, 0);
                level.playSound(null, openChest, SoundEvents.CHEST_CLOSE, SoundSource.BLOCKS, 0.4F, 1.0F);
            } else if (state.hasProperty(BlockStateProperties.OPEN)) {
                level.setBlock(openChest, state.setValue(BlockStateProperties.OPEN, false), Block.UPDATE_ALL);
                level.playSound(null, openChest, SoundEvents.BARREL_CLOSE, SoundSource.BLOCKS, 0.4F, 1.0F);
            }
            openChest = null;
        }
    }

    public long now() {
        return level.getGameTime();
    }

    public void status(String s) {
        data.status = s;
    }

    // ---- sites -----------------------------------------------------------------------------

    /** The worker's assigned site, if it still exists and suits the job. */
    @Nullable
    public WorkSite site() {
        WorkSite s = town.site(data.site);
        return s != null && s.type == data.job.site ? s : null;
    }

    /**
     * Moves the worker on to the next of the town's sites of its kind, in the order they were
     * marked, that is loaded and that {@code hasWork} finds something to do at.
     *
     * @return the new site, or null if no other has work
     */
    @Nullable
    public WorkSite nextSite(java.util.function.Predicate<WorkSite> hasWork) {
        List<WorkSite> all = new java.util.ArrayList<>();
        for (WorkSite s : town.sites()) if (s.type == data.job.site) all.add(s);
        int start = 0;
        for (int i = 0; i < all.size(); i++) if (all.get(i).id == data.site) start = i;
        for (int i = 1; i < all.size(); i++) {
            WorkSite s = all.get((start + i) % all.size());
            if (!level.hasChunksAt(s.min, s.max) || !hasWork.test(s)) continue;
            data.site = s.id;
            return s;
        }
        return null;
    }

    public static AABB aabb(BoundingBox box) {
        return new AABB(box.minX(), box.minY(), box.minZ(), box.maxX() + 1, box.maxY() + 1, box.maxZ() + 1);
    }

    // ---- moving ----------------------------------------------------------------------------

    /**
     * Walks towards {@code pos} until the worker's eyes are within {@code reach} of its centre.
     * A worker that makes no headway for several seconds is moved next to the target, so a
     * missing path never leaves it stuck for good.
     *
     * @return true once in reach
     */
    public boolean walkTo(BlockPos pos, double reach) {
        Vec3 centre = Vec3.atCenterOf(pos);
        double dist = villager.getEyePosition().distanceToSqr(centre);
        double allowed = pos.equals(teleportedFor) ? Math.max(reach, FAR_REACH) : reach;
        if (dist <= allowed * allowed) {
            if (navTarget != null) villager.getNavigation().stop();
            navTarget = null;
            stuckTicks = 0;
            return true;
        }
        if (!pos.equals(navTarget)) {
            navTarget = pos.immutable();
            bestDist = dist;
            stuckTicks = 0;
            repath = 0;
            noFooting = false;
        }
        if (repath-- <= 0 || villager.getNavigation().isDone()) {
            repath = 40;
            boolean ok = villager.getNavigation().moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, SPEED);
            if (!ok) stuckTicks += 30;
        }
        if (dist < bestDist - 0.5) {
            bestDist = dist;
            stuckTicks = 0;
        } else if (++stuckTicks > 200) {
            // The path led as close as it could and no closer: stand on the nearest footing and work
            // from there at arm's length, rather than walking back down to the same dead end.
            noFooting = !teleportNear(pos);
            teleportedFor = pos.immutable();
            stuckTicks = 0;
            bestDist = Double.MAX_VALUE;
        }
        return false;
    }

    /** Strolls to within a few blocks of {@code pos} and waits there. */
    public void idleAt(BlockPos pos) {
        if (walkTo(pos, 5.0) && villager.tickCount % 60 == 0) {
            villager.getLookControl().setLookAt(villager.getX() + villager.getRandom().nextGaussian() * 4,
                    villager.getEyeY(), villager.getZ() + villager.getRandom().nextGaussian() * 4);
        }
    }

    /**
     * Moves the worker to the standable spot nearest {@code target}, looking a little further out if
     * nothing is right beside it. If there is nowhere to stand near it at all, the worker stays put.
     */
    public boolean teleportNear(BlockPos target) {
        BlockPos best = nearestStandable(target, 2, 3, 2);
        if (best == null) best = nearestStandable(target, 5, 6, 5);
        if (best == null) return false;
        villager.getNavigation().stop();
        villager.teleportTo(best.getX() + 0.5, best.getY(), best.getZ() + 0.5);
        return true;
    }

    /** True once the worker has tried to reach {@code pos} and found nowhere to stand within reach of it. */
    public boolean noFooting(BlockPos pos) {
        return noFooting && pos.equals(navTarget);
    }

    @Nullable
    private BlockPos nearestStandable(BlockPos target, int across, int down, int up) {
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (BlockPos p : BlockPos.betweenClosed(target.offset(-across, -down, -across), target.offset(across, up, across))) {
            if (!standable(p)) continue;
            double d = p.distSqr(target);
            if (d < bestDist) {
                bestDist = d;
                best = p.immutable();
            }
        }
        return best;
    }

    private boolean standable(BlockPos p) {
        BlockState below = level.getBlockState(p.below());
        return below.isFaceSturdy(level, p.below(), net.minecraft.core.Direction.UP)
                && level.getBlockState(p).getCollisionShape(level, p).isEmpty()
                && level.getBlockState(p.above()).getCollisionShape(level, p.above()).isEmpty()
                && level.getFluidState(p).isEmpty();
    }

    public void lookAt(BlockPos pos) {
        villager.getLookControl().setLookAt(Vec3.atCenterOf(pos));
    }

    public void swing() {
        villager.swing(InteractionHand.MAIN_HAND);
    }

    public void hold(ItemStack stack) {
        ItemStack current = villager.getMainHandItem();
        if (!ItemStack.isSameItem(current, stack)) villager.setItemSlot(EquipmentSlot.MAINHAND, stack.copyWithCount(1));
    }

    // ---- satchel ---------------------------------------------------------------------------

    public ItemStackHandler inv() {
        return data.inventory;
    }

    public int count(Predicate<ItemStack> p) {
        int n = 0;
        for (int i = 0; i < inv().getSlots(); i++) {
            ItemStack s = inv().getStackInSlot(i);
            if (!s.isEmpty() && p.test(s)) n += s.getCount();
        }
        return n;
    }

    public boolean has(Item item) {
        return count(s -> s.is(item)) > 0;
    }

    /** The first matching stack in the satchel, left in place. */
    public ItemStack peek(Predicate<ItemStack> p) {
        for (int i = 0; i < inv().getSlots(); i++) {
            ItemStack s = inv().getStackInSlot(i);
            if (!s.isEmpty() && p.test(s)) return s;
        }
        return ItemStack.EMPTY;
    }

    /** Removes up to {@code n} matching items and returns them. */
    public ItemStack take(Predicate<ItemStack> p, int n) {
        ItemStack out = ItemStack.EMPTY;
        for (int i = 0; i < inv().getSlots() && n > 0; i++) {
            ItemStack s = inv().getStackInSlot(i);
            if (s.isEmpty() || !p.test(s) || (!out.isEmpty() && !ItemStack.isSameItemSameComponents(out, s))) continue;
            ItemStack got = inv().extractItem(i, n, false);
            if (out.isEmpty()) out = got;
            else out.grow(got.getCount());
            n -= got.getCount();
        }
        return out;
    }

    /** Puts items in the satchel; whatever does not fit is dropped at the worker's feet. */
    public void give(ItemStack stack) {
        if (stack.isEmpty()) return;
        ItemStack rest = ItemHandlerHelper.insertItemStacked(inv(), stack.copy(), false);
        if (!rest.isEmpty()) villager.spawnAtLocation(rest);
    }

    public void giveAll(List<ItemStack> stacks) {
        for (ItemStack s : stacks) give(s);
    }

    public int freeSlots() {
        int n = 0;
        for (int i = 0; i < inv().getSlots(); i++) if (inv().getStackInSlot(i).isEmpty()) n++;
        return n;
    }

    public boolean nearlyFull() {
        return freeSlots() <= 1;
    }

    // ---- stockpile -------------------------------------------------------------------------

    private boolean anyToDeposit(Predicate<ItemStack> keep) {
        for (int i = 0; i < inv().getSlots(); i++) {
            ItemStack s = inv().getStackInSlot(i);
            if (!s.isEmpty() && !keep.test(s)) return true;
        }
        return false;
    }

    /**
     * Carries everything except what {@code keep} accepts to the stockpile.
     *
     * @return DONE when nothing is left to deliver, BUSY while under way, EMPTY if storage is full
     */
    public Trip deposit(Predicate<ItemStack> keep) {
        if (!anyToDeposit(keep)) {
            depositTarget = null;
            return Trip.DONE;
        }
        ItemStack first = ItemStack.EMPTY;
        for (int i = 0; i < inv().getSlots() && first.isEmpty(); i++) {
            ItemStack s = inv().getStackInSlot(i);
            if (!s.isEmpty() && !keep.test(s)) first = s;
        }
        Container target = depositTarget == null ? null : TownHallBlockEntity.container(level, depositTarget);
        if (target == null || !TownHallBlockEntity.hasSpace(target, first)) {
            depositTarget = town.findSpaceFor(level, villager.position(), first);
            if (depositTarget == null) {
                status(town.containers(level).isEmpty() ? "No chests by the town hall" : "Storage is full");
                idleAt(town.getBlockPos());
                return Trip.EMPTY;
            }
        }
        status("Delivering to storage");
        if (!walkTo(depositTarget, 3.0)) return Trip.BUSY;
        Container c = TownHallBlockEntity.container(level, depositTarget);
        if (c != null) {
            net.neoforged.neoforge.items.wrapper.InvWrapper handler = new net.neoforged.neoforge.items.wrapper.InvWrapper(c);
            for (int i = 0; i < inv().getSlots(); i++) {
                ItemStack s = inv().getStackInSlot(i);
                if (s.isEmpty() || keep.test(s)) continue;
                inv().setStackInSlot(i, ItemHandlerHelper.insertItemStacked(handler, s.copy(), false));
            }
            c.setChanged();
            openContainer(depositTarget);
        }
        depositTarget = null;
        return anyToDeposit(keep) ? Trip.BUSY : Trip.DONE;
    }

    /**
     * Fetches items from the stockpile, up to the amounts in {@code wanted}.
     *
     * @return DONE once something was collected, BUSY while walking, EMPTY if storage holds none
     */
    public Trip fetch(Map<Item, Integer> wanted) {
        if (wanted.isEmpty()) return Trip.EMPTY;
        // Only what the satchel still lacks: a chest holding nothing but things already carried
        // would otherwise be visited over and over without anything changing hands.
        Map<Item, Integer> missing = new java.util.LinkedHashMap<>();
        for (Map.Entry<Item, Integer> e : wanted.entrySet()) {
            int need = e.getValue() - count(s -> s.is(e.getKey()));
            if (need > 0) missing.put(e.getKey(), need);
        }
        if (missing.isEmpty()) return Trip.DONE;
        Predicate<ItemStack> want = s -> missing.containsKey(s.getItem());
        if (fetchTarget == null || !containerHas(fetchTarget, want)) {
            fetchTarget = town.findContaining(level, villager.position(), want);
            if (fetchTarget == null) return Trip.EMPTY;
        }
        status("Fetching from storage");
        if (!walkTo(fetchTarget, 3.0)) return Trip.BUSY;
        Container c = TownHallBlockEntity.container(level, fetchTarget);
        fetchTarget = null;
        if (c == null) return Trip.BUSY;
        boolean got = false;
        for (Map.Entry<Item, Integer> e : missing.entrySet()) {
            int need = e.getValue();
            for (int i = 0; i < c.getContainerSize() && need > 0; i++) {
                ItemStack s = c.getItem(i);
                if (s.isEmpty() || !s.is(e.getKey())) continue;
                ItemStack probe = s.copyWithCount(Math.min(need, s.getCount()));
                ItemStack rest = ItemHandlerHelper.insertItemStacked(inv(), probe.copy(), true);
                int moved = probe.getCount() - rest.getCount();
                if (moved <= 0) break;
                ItemHandlerHelper.insertItemStacked(inv(), s.split(moved), false);
                need -= moved;
                got = true;
            }
        }
        c.setChanged();
        openContainer(c instanceof net.minecraft.world.level.block.entity.BlockEntity be ? be.getBlockPos() : villager.blockPosition());
        if (got) return Trip.DONE;
        // Nothing fitted: with a full satchel another trip would end the same way.
        return freeSlots() == 0 ? Trip.EMPTY : Trip.BUSY;
    }

    /** Fetches one kind of thing, e.g. any seed, up to {@code max}. */
    public Trip fetchAny(Predicate<ItemStack> want, int max) {
        BlockPos pos = town.findContaining(level, villager.position(), want);
        if (pos == null) return Trip.EMPTY;
        Container c = TownHallBlockEntity.container(level, pos);
        if (c == null) return Trip.EMPTY;
        for (int i = 0; i < c.getContainerSize(); i++) {
            ItemStack s = c.getItem(i);
            if (!s.isEmpty() && want.test(s)) return fetch(Map.of(s.getItem(), max));
        }
        return Trip.EMPTY;
    }

    private boolean containerHas(BlockPos pos, Predicate<ItemStack> want) {
        Container c = TownHallBlockEntity.container(level, pos);
        if (c == null) return false;
        for (int i = 0; i < c.getContainerSize(); i++) {
            ItemStack s = c.getItem(i);
            if (!s.isEmpty() && want.test(s)) return true;
        }
        return false;
    }

    private void openContainer(BlockPos pos) {
        swing();
        lookAt(pos);
        BlockState state = level.getBlockState(pos);
        if (level.getBlockEntity(pos) instanceof ChestBlockEntity) {
            level.blockEvent(pos, state.getBlock(), 1, 1);
            level.playSound(null, pos, SoundEvents.CHEST_OPEN, SoundSource.BLOCKS, 0.4F, 1.0F);
        } else if (state.hasProperty(BlockStateProperties.OPEN)) {
            level.setBlock(pos, state.setValue(BlockStateProperties.OPEN, true), Block.UPDATE_ALL);
            level.playSound(null, pos, SoundEvents.BARREL_OPEN, SoundSource.BLOCKS, 0.4F, 1.0F);
        }
        openChest = pos.immutable();
        closeChestAt = level.getGameTime() + 15;
    }

    // ---- the world -------------------------------------------------------------------------

    /** Ticks needed to break a block, from its hardness. */
    public int breakTime(BlockPos pos) {
        float hardness = level.getBlockState(pos).getDestroySpeed(level, pos);
        return Math.max(6, Math.min(100, (int) (6 + hardness * 12)));
    }

    /** Shows cracks; {@code stage} runs 0–9, -1 clears them. */
    public void cracks(BlockPos pos, int stage) {
        level.destroyBlockProgress(villager.getId(), pos, stage);
    }

    /** Breaks a block as if mined with {@code tool}; its drops go into the satchel. */
    public boolean breakBlock(BlockPos pos, ItemStack tool, boolean effects) {
        BlockState state = level.getBlockState(pos);
        if (state.isAir() || ConstructionOrder.obstructed(level, pos, state)) return false;
        giveAll(Block.getDrops(state, level, pos, null, villager, tool));
        if (effects) level.levelEvent(2001, pos, Block.getId(state));
        level.setBlock(pos, state.getFluidState().createLegacyBlock(), Block.UPDATE_ALL);
        cracks(pos, -1);
        return true;
    }

    /** Breaks a block, keeping the drops {@code keep} accepts and leaving the rest where they fall. */
    public boolean breakBlock(BlockPos pos, ItemStack tool, boolean effects, Predicate<ItemStack> keep) {
        BlockState state = level.getBlockState(pos);
        if (state.isAir() || ConstructionOrder.obstructed(level, pos, state)) return false;
        for (ItemStack drop : Block.getDrops(state, level, pos, null, villager, tool)) {
            if (keep.test(drop)) give(drop);
            else Block.popResource(level, pos, drop);
        }
        if (effects) level.levelEvent(2001, pos, Block.getId(state));
        level.setBlock(pos, state.getFluidState().createLegacyBlock(), Block.UPDATE_ALL);
        cracks(pos, -1);
        return true;
    }

    /** Places a block with its sound, spending nothing. */
    public void placeBlock(BlockPos pos, BlockState state) {
        level.setBlock(pos, state, Block.UPDATE_ALL);
        var sound = state.getSoundType(level, pos, villager);
        level.playSound(null, pos, sound.getPlaceSound(), SoundSource.BLOCKS, (sound.getVolume() + 1) / 2F, sound.getPitch() * 0.8F);
        swing();
    }

    /**
     * Walks over and picks up loose items inside {@code area}.
     *
     * @return true while there is something to collect
     */
    public boolean collectItems(AABB area) {
        if (freeSlots() == 0) return false;
        List<ItemEntity> items = level.getEntitiesOfClass(ItemEntity.class, area, e -> e.isAlive() && !e.hasPickUpDelay());
        if (items.isEmpty()) return false;
        ItemEntity nearest = null;
        double best = Double.MAX_VALUE;
        for (ItemEntity e : items) {
            double d = e.distanceToSqr(villager);
            if (d < best) {
                best = d;
                nearest = e;
            }
        }
        status("Gathering up");
        if (nearest.distanceToSqr(villager) > 2.5 * 2.5) {
            walkTo(nearest.blockPosition(), 1.6);
            return true;
        }
        ItemStack stack = nearest.getItem();
        ItemStack rest = ItemHandlerHelper.insertItemStacked(inv(), stack.copy(), false);
        villager.take(nearest, stack.getCount() - rest.getCount());
        if (rest.isEmpty()) nearest.discard();
        else nearest.setItem(rest);
        return true;
    }

    static boolean isSoil(BlockState s) {
        return s.is(net.minecraft.tags.BlockTags.DIRT) || s.is(Blocks.FARMLAND);
    }
}
