package io.github.knap43.township.town;

import io.github.knap43.township.blueprint.Blueprint;
import io.github.knap43.township.blueprint.Blueprints;
import io.github.knap43.township.crafting.Woods;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

import org.jetbrains.annotations.Nullable;

/** A blueprint placed in the world, waiting for builders. */
public class ConstructionOrder {
    private static final long CLAIM_TICKS = 400;

    private record Claim(UUID who, long until) {
    }

    public final int id;
    public final String blueprintId;
    public final BlockPos origin;
    public final Rotation rotation;
    private List<Blueprint.Placement> placements;
    /** The one wood the whole building is made of, once a builder has chosen it from the stockpile. */
    @Nullable
    private String wood;
    @Nullable
    private Boolean wooden;
    private final Map<BlockPos, Claim> claims = new HashMap<>();

    public ConstructionOrder(int id, String blueprintId, BlockPos origin, Rotation rotation) {
        this.id = id;
        this.blueprintId = blueprintId;
        this.origin = origin;
        this.rotation = rotation;
    }

    public Blueprint blueprint() {
        return Blueprints.get(blueprintId);
    }

    public String name() {
        Blueprint b = blueprint();
        return b == null ? blueprintId : b.name;
    }

    /** All placements, with wooden blocks in the chosen wood, or null if the blueprint no longer exists. */
    public List<Blueprint.Placement> placements() {
        if (placements == null) {
            Blueprint b = blueprint();
            if (b == null) return null;
            List<Blueprint.Placement> list = b.place(origin, rotation);
            if (wood != null) {
                List<Blueprint.Placement> mapped = new ArrayList<>(list.size());
                for (Blueprint.Placement p : list) {
                    mapped.add(new Blueprint.Placement(p.pos(), Woods.remap(p.state(), wood), p.late(), p.companion()));
                }
                list = mapped;
            }
            placements = list;
        }
        return placements;
    }

    @Nullable
    public String wood() {
        return wood;
    }

    /** True while the building has wooden parts and no wood has been chosen for them yet. */
    public boolean needsWood() {
        if (wood != null) return false;
        if (wooden == null) {
            wooden = false;
            List<Blueprint.Placement> list = placements();
            if (list != null) for (Blueprint.Placement p : list) if (isWooden(p.state())) wooden = true;
        }
        return wooden;
    }

    public void chooseWood(String wood) {
        this.wood = wood;
        this.placements = null;
    }

    private static boolean isWooden(BlockState state) {
        return !state.isAir() && Woods.woodOf(state.getBlock()) != null;
    }

    /** Blocks the builders must leave alone: containers and the like, and anything unbreakable. */
    public static boolean obstructed(Level level, BlockPos pos, BlockState world) {
        return world.hasBlockEntity() || world.getDestroySpeed(level, pos) < 0;
    }

    public static boolean needsClear(BlockState world, BlockState target) {
        if (world.isAir() || world.getBlock() == target.getBlock()) return false;
        if (world.getBlock() instanceof LiquidBlock) return false;
        return target.isAir() || !world.canBeReplaced();
    }

    public static boolean needsPlace(BlockState world, BlockState target) {
        return !target.isAir() && world.getBlock() != target.getBlock();
    }

    private boolean free(BlockPos pos, UUID who, long now) {
        Claim c = claims.get(pos);
        return c == null || c.who.equals(who) || c.until < now;
    }

    public void claim(BlockPos pos, UUID who, long now) {
        claims.put(pos, new Claim(who, now + CLAIM_TICKS));
    }

    /** Nobody can reach {@code pos} yet: leave it for a minute, while the rest goes up around it. */
    public void defer(BlockPos pos, long now) {
        claims.put(pos.immutable(), new Claim(DEFERRED, now + 1200));
    }

    private static final UUID DEFERRED = new UUID(0, 1);

    public void release(BlockPos pos) {
        claims.remove(pos);
    }

    /** Whether the builders must leave whatever stands at {@code pos} alone. */
    public boolean leaveAlone(ServerLevel level, BlockPos pos, BlockState world) {
        return obstructed(level, pos, world);
    }

    /** Whether what stands at {@code p} must be knocked out first. */
    public boolean mustClear(ServerLevel level, BlockState world, Blueprint.Placement p) {
        return needsClear(world, p.state());
    }

    /** Whether {@code p} is still to be put in place. */
    public boolean mustPlace(ServerLevel level, BlockState world, Blueprint.Placement p) {
        return needsPlace(world, p.state());
    }

    /** What putting {@code p} in place costs. */
    public Item costOf(ServerLevel level, Blueprint.Placement p) {
        return Blueprint.costOf(p.state());
    }

    /** What a builder holding the items {@code has} accepts puts {@code p} in place with. */
    public Item material(ServerLevel level, Blueprint.Placement p, Predicate<Item> has) {
        return costOf(level, p);
    }

    /** The block {@code p} becomes when put in place with {@code material}. */
    public BlockState stateFor(Blueprint.Placement p, Item material) {
        return p.state();
    }

    /** Whether a builder carrying {@code item} should keep it for this order. */
    public boolean uses(Item item) {
        List<Blueprint.Placement> list = placements();
        if (list != null) for (Blueprint.Placement p : list) if (Blueprint.costOf(p.state()) == item) return true;
        return false;
    }

    /** A label for the order, sent to the town hall screen in place of a blueprint id. */
    public String label() {
        return blueprintId;
    }

    /** Called when a builder has finished the order, before it is removed. */
    public net.minecraft.network.chat.Component finishedMessage(String builder) {
        return net.minecraft.network.chat.Component.translatable("message.township.built", name(), builder);
    }

    /** The next block to knock out, top-down. */
    public BlockPos nextClear(ServerLevel level, UUID who, long now) {
        List<Blueprint.Placement> list = placements();
        if (list == null) return null;
        BlockPos best = null;
        int bestY = Integer.MIN_VALUE;
        for (Blueprint.Placement p : list) {
            if (p.pos().getY() <= bestY) continue;
            BlockState world = level.getBlockState(p.pos());
            if (mustClear(level, world, p) && !leaveAlone(level, p.pos(), world) && free(p.pos(), who, now)) {
                best = p.pos();
                bestY = p.pos().getY();
            }
        }
        return best;
    }

    /** The next block to place, in build order, among those the builder can pay for. */
    public Blueprint.Placement nextPlace(ServerLevel level, UUID who, long now, Predicate<Item> affordable) {
        List<Blueprint.Placement> list = placements();
        if (list == null) return null;
        for (Blueprint.Placement p : list) {
            if (p.companion()) continue;
            BlockState world = level.getBlockState(p.pos());
            if (!mustPlace(level, world, p) || mustClear(level, world, p)) continue;
            if (!free(p.pos(), who, now)) continue;
            // Wooden parts wait until the building's wood is settled, so it stays all one wood.
            if (wood == null && isWooden(p.state())) continue;
            if (!placeable(level, p)) continue;
            Item cost = costOf(level, p);
            if (cost == Items.AIR || affordable.test(cost)) return p;
        }
        return null;
    }

    /** Whether {@code p} can go in now, as far as what is around it goes. */
    protected boolean placeable(ServerLevel level, Blueprint.Placement p) {
        return true;
    }

    /** Materials still to be spent. */
    public Map<Item, Integer> remainingCost(ServerLevel level) {
        Map<Item, Integer> out = new LinkedHashMap<>();
        List<Blueprint.Placement> list = placements();
        if (list == null) return out;
        for (Blueprint.Placement p : list) {
            if (p.companion()) continue;
            BlockState world = level.getBlockState(p.pos());
            if (!mustPlace(level, world, p)) continue;
            if (!world.canBeReplaced() && leaveAlone(level, p.pos(), world)) continue;
            Item cost = costOf(level, p);
            if (cost != Items.AIR) out.merge(cost, 1, Integer::sum);
        }
        return out;
    }

    /** True when every block that can be built has been. */
    public boolean isComplete(ServerLevel level) {
        List<Blueprint.Placement> list = placements();
        if (list == null) return true;
        for (Blueprint.Placement p : list) {
            BlockState world = level.getBlockState(p.pos());
            if (leaveAlone(level, p.pos(), world) && !world.canBeReplaced()) continue;
            if (mustClear(level, world, p)) return false;
            if (!p.companion() && mustPlace(level, world, p)) return false;
        }
        return true;
    }

    /** Share of the blueprint already standing, 0–100. */
    public int progress(ServerLevel level) {
        List<Blueprint.Placement> list = placements();
        if (list == null || list.isEmpty()) return 100;
        int done = 0;
        for (Blueprint.Placement p : list) {
            BlockState world = level.getBlockState(p.pos());
            if (!mustClear(level, world, p) && !mustPlace(level, world, p)) done++;
        }
        return done * 100 / list.size();
    }

    /** Puts {@code p} into the world, with its other half if it has one. */
    public static void place(ServerLevel level, Blueprint.Placement p) {
        BlockState s = p.state();
        BlockPos pos = p.pos();
        if (s.getBlock() instanceof LiquidBlock) {
            level.setBlock(pos, s.getFluidState().createLegacyBlock(), Block.UPDATE_ALL);
            return;
        }
        level.setBlock(pos, s, Block.UPDATE_ALL);
        if (s.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)) {
            level.setBlock(pos.above(), s.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER), Block.UPDATE_ALL);
        } else if (s.hasProperty(BlockStateProperties.BED_PART)) {
            Direction facing = s.getValue(BlockStateProperties.HORIZONTAL_FACING);
            level.setBlock(pos.relative(facing), s.setValue(BlockStateProperties.BED_PART, BedPart.HEAD), Block.UPDATE_ALL);
        } else {
            BlockState shaped = Block.updateFromNeighbourShapes(s, level, pos);
            if (!shaped.isAir() && shaped != s) level.setBlock(pos, shaped, Block.UPDATE_ALL);
        }
        if (s.is(Blocks.FARMLAND) && !level.getBlockState(pos).is(Blocks.FARMLAND)) {
            level.setBlock(pos, s, Block.UPDATE_ALL);
        }
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("id", id);
        tag.putString("blueprint", blueprintId);
        tag.putLong("origin", origin.asLong());
        tag.putString("rotation", rotation.name());
        if (wood != null) tag.putString("wood", wood);
        return tag;
    }

    @Nullable
    static ConstructionOrder load(CompoundTag tag) {
        if (tag.getString("kind").equals("railway")) {
            return io.github.knap43.township.railway.Railways.available() ? io.github.knap43.township.railway.RailwayOrder.load(tag) : null;
        }
        Rotation rot;
        try {
            rot = Rotation.valueOf(tag.getString("rotation"));
        } catch (IllegalArgumentException e) {
            rot = Rotation.NONE;
        }
        ConstructionOrder order = new ConstructionOrder(tag.getInt("id"), tag.getString("blueprint"), BlockPos.of(tag.getLong("origin")), rot);
        if (tag.contains("wood") && Woods.ALL.contains(tag.getString("wood"))) order.wood = tag.getString("wood");
        return order;
    }
}
