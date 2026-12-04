package io.github.knap43.ironhorse.item;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.knap43.ironhorse.IHRegistry;
import io.github.knap43.ironhorse.entity.TrainCar;
import io.github.knap43.ironhorse.track.Curve;
import io.github.knap43.ironhorse.track.TrackData;
import io.github.knap43.ironhorse.track.TrackGraph;
import io.github.knap43.ironhorse.track.TrackPlanner;
import net.minecraft.ChatFormatting;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * The Track Layer: click where a track starts, then where it ends, and it lays a curve between them,
 * joining any track it touches. Sneak-click clears the start, or picks up the track you point at.
 */
public final class TrackToolItem extends Item {
    /** Where the next track starts and which way it heads, remembered between clicks. */
    public record TrackStart(double x, double y, double z, double dx, double dz) {
        public static final Codec<TrackStart> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.DOUBLE.fieldOf("x").forGetter(TrackStart::x),
                Codec.DOUBLE.fieldOf("y").forGetter(TrackStart::y),
                Codec.DOUBLE.fieldOf("z").forGetter(TrackStart::z),
                Codec.DOUBLE.fieldOf("dx").forGetter(TrackStart::dx),
                Codec.DOUBLE.fieldOf("dz").forGetter(TrackStart::dz)).apply(i, TrackStart::new));
        public static final StreamCodec<RegistryFriendlyByteBuf, TrackStart> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.DOUBLE, TrackStart::x, ByteBufCodecs.DOUBLE, TrackStart::y, ByteBufCodecs.DOUBLE, TrackStart::z,
                ByteBufCodecs.DOUBLE, TrackStart::dx, ByteBufCodecs.DOUBLE, TrackStart::dz, TrackStart::new);

        public Vec3 pos() {
            return new Vec3(x, y, z);
        }

        public Vec3 dir() {
            return new Vec3(dx, 0, dz);
        }

        static TrackStart of(Vec3 pos, Vec3 dir) {
            return new TrackStart(pos.x, pos.y, pos.z, dir.x, dir.z);
        }
    }

    public TrackToolItem(Properties props) {
        super(props);
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        Player player = ctx.getPlayer();
        if (player == null) return InteractionResult.PASS;
        if (ctx.getLevel().isClientSide) return InteractionResult.SUCCESS;
        ServerLevel level = (ServerLevel) ctx.getLevel();
        ItemStack stack = ctx.getItemInHand();
        TrackData data = TrackData.get(level);
        TrackGraph g = data.graph();
        TrackStart start = stack.get(IHRegistry.TRACK_START.get());
        Vec3 hit = ctx.getClickLocation();

        if (player.isSecondaryUseActive()) {
            if (start != null) {
                stack.remove(IHRegistry.TRACK_START.get());
                player.displayClientMessage(Component.translatable("message.ironhorse.start_cleared"), true);
            } else {
                pickUp(level, data, player, ctx);
            }
            return InteractionResult.CONSUME;
        }

        if (start == null) {
            TrackPlanner.Anchor a = TrackPlanner.anchorAt(g, ctx.getClickedPos(), hit, player.getLookAngle());
            stack.set(IHRegistry.TRACK_START.get(), TrackStart.of(a.pos(), a.dir()));
            player.displayClientMessage(Component.translatable("message.ironhorse.start_set"), true);
            level.playSound(null, ctx.getClickedPos(), SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, 0.6F, 1.4F);
            return InteractionResult.CONSUME;
        }

        TrackPlanner.Anchor s = TrackPlanner.resolveStart(g, start.pos(), start.dir());
        TrackPlanner.Plan plan = TrackPlanner.plan(g, s, ctx.getClickedPos(), hit);
        if (!plan.ok()) {
            player.displayClientMessage(plan.error() == null ? Component.empty() : plan.error().copy().withStyle(ChatFormatting.RED), true);
            return InteractionResult.FAIL;
        }
        TrackPlanner.Anchor e = plan.end();
        if ((s.kind() == TrackPlanner.Kind.SEGMENT && occupied(level, s.id())) || (e.kind() == TrackPlanner.Kind.SEGMENT && occupied(level, e.id()))) {
            player.displayClientMessage(Component.translatable("message.ironhorse.occupied").withStyle(ChatFormatting.RED), true);
            return InteractionResult.FAIL;
        }
        int cost = plan.cost();
        boolean free = player.getAbilities().instabuild;
        if (!free) {
            int have = player.getInventory().countItem(IHRegistry.TRACK.get());
            if (have < cost) {
                player.displayClientMessage(Component.translatable("message.ironhorse.need_track", cost, have).withStyle(ChatFormatting.RED), true);
                return InteractionResult.FAIL;
            }
        }

        TrackGraph.Node a = join(g, s);
        TrackGraph.Node b = join(g, e);
        Curve curve = Curve.between(a.pos, s.dir(), b.pos, e.dir());
        g.addSegment(a.id, b.id, curve);
        data.changed();
        if (!free) player.getInventory().clearOrCountMatchingItems(st -> st.is(IHRegistry.TRACK.get()), cost, player.inventoryMenu.getCraftSlots());
        stack.set(IHRegistry.TRACK_START.get(), TrackStart.of(b.pos, e.dir()));
        level.playSound(null, b.pos.x, b.pos.y, b.pos.z, SoundEvents.ANVIL_PLACE, SoundSource.BLOCKS, 0.4F, 1.6F);
        player.displayClientMessage(Component.translatable("message.ironhorse.laid", (int) Math.round(curve.length())), true);
        return InteractionResult.CONSUME;
    }

    /** The node an end of the new track ends on, making one if it ends in open ground or partway along a track. */
    private static TrackGraph.Node join(TrackGraph g, TrackPlanner.Anchor a) {
        return switch (a.kind()) {
            case NODE -> g.node(a.id());
            case SEGMENT -> g.split(a.id(), a.s());
            case FREE -> g.addNode(a.pos(), a.dir());
        };
    }

    public static boolean occupied(ServerLevel level, int segment) {
        for (TrainCar h : TrainCar.heads(level)) {
            if (h.train() == null) continue;
            for (TrackGraph.DirSeg d : h.train().path) if (d.seg() == segment) return true;
        }
        return false;
    }

    private static void pickUp(ServerLevel level, TrackData data, Player player, UseOnContext ctx) {
        TrackGraph g = data.graph();
        Vec3 ground = TrackPlanner.groundPoint(ctx.getClickedPos());
        TrackGraph.SegmentHit hit = g.segmentNear(new Vec3(ctx.getClickLocation().x, ground.y, ctx.getClickLocation().z), TrackPlanner.SEGMENT_SNAP);
        if (hit == null) {
            player.displayClientMessage(Component.translatable("message.ironhorse.no_track"), true);
            return;
        }
        if (occupied(level, hit.segment().id)) {
            player.displayClientMessage(Component.translatable("message.ironhorse.occupied").withStyle(ChatFormatting.RED), true);
            return;
        }
        int refund = (int) Math.ceil(hit.segment().length() / TrackPlanner.BLOCKS_PER_ITEM);
        g.removeSegment(hit.segment().id);
        data.changed();
        if (!player.getAbilities().instabuild) {
            ItemStack back = new ItemStack(IHRegistry.TRACK.get(), refund);
            while (!back.isEmpty()) {
                ItemStack part = back.split(Math.min(back.getCount(), back.getMaxStackSize()));
                if (!player.getInventory().add(part)) player.drop(part, false);
            }
        }
        level.playSound(null, ctx.getClickedPos(), SoundEvents.ANVIL_BREAK, SoundSource.BLOCKS, 0.4F, 1.4F);
        player.displayClientMessage(Component.translatable("message.ironhorse.removed"), true);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player.isSecondaryUseActive() && stack.has(IHRegistry.TRACK_START.get())) {
            if (!level.isClientSide) {
                stack.remove(IHRegistry.TRACK_START.get());
                player.displayClientMessage(Component.translatable("message.ironhorse.start_cleared"), true);
            }
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        }
        return InteractionResultHolder.pass(stack);
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return stack.has(IHRegistry.TRACK_START.get());
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
        for (int i = 1; i <= 4; i++)
            lines.add(Component.translatable("item.ironhorse.track_layer.tip" + i).withStyle(ChatFormatting.GRAY));
    }
}
