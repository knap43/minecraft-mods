package io.github.knap43.ironhorse.item;

import io.github.knap43.ironhorse.entity.CarKind;
import io.github.knap43.ironhorse.entity.Train;
import io.github.knap43.ironhorse.entity.TrainCar;
import io.github.knap43.ironhorse.track.TrackData;
import io.github.knap43.ironhorse.track.TrackGraph;
import io.github.knap43.ironhorse.track.TrackPlanner;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.function.Supplier;

/** A railway car to set down on the track. It couples on to any train it is placed against. */
public final class TrainCarItem extends Item {
    private final CarKind kind;
    private final Supplier<? extends EntityType<? extends TrainCar>> type;

    public TrainCarItem(CarKind kind, Supplier<? extends EntityType<? extends TrainCar>> type, Properties props) {
        super(props);
        this.kind = kind;
        this.type = type;
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        Player player = ctx.getPlayer();
        if (ctx.getLevel().isClientSide) return InteractionResult.SUCCESS;
        ServerLevel level = (ServerLevel) ctx.getLevel();
        TrackGraph g = TrackData.get(level).graph();
        Vec3 ground = TrackPlanner.groundPoint(ctx.getClickedPos());
        Vec3 click = new Vec3(ctx.getClickLocation().x, ground.y, ctx.getClickLocation().z);
        TrackGraph.SegmentHit hit = g.segmentNear(click, 3);
        if (hit == null) {
            if (player != null) player.displayClientMessage(Component.translatable("message.ironhorse.place_on_track"), true);
            return InteractionResult.FAIL;
        }
        Vec3 look = player != null ? player.getLookAngle() : new Vec3(1, 0, 0);
        TrackGraph.Segment seg = hit.segment();
        boolean fwd = look.dot(seg.curve.tangentAt(hit.s())) >= 0;

        TrainCar car = type.get().create(level);
        if (car == null) return InteractionResult.FAIL;
        Train t = new Train();
        t.cars.add(car.getUUID());
        t.kinds.add(kind);
        t.flipped.add(false);
        t.lastPos.add(click);
        t.path.add(new TrackGraph.DirSeg(seg.id, fwd));
        t.front = (fwd ? hit.s() : seg.length() - hit.s()) + kind.length / 2;
        t.fit(g);
        if (!t.fits(g)) {
            if (player != null) player.displayClientMessage(Component.translatable("message.ironhorse.not_enough_track").withStyle(ChatFormatting.RED), true);
            return InteractionResult.FAIL;
        }
        Train.Pose pose = t.carPose(g, 0);
        for (TrainCar other : level.getEntitiesOfClass(TrainCar.class, car.getType().getDimensions().makeBoundingBox(pose.pos()).inflate(16))) {
            double room = (kind.length + other.kind.length) / 2 - 0.5;
            if (other.position().distanceTo(pose.pos()) < room * 0.85) {
                if (player != null) player.displayClientMessage(Component.translatable("message.ironhorse.blocked").withStyle(ChatFormatting.RED), true);
                return InteractionResult.FAIL;
            }
        }
        t.lastPos.set(0, pose.pos());
        car.startTrain(t);
        car.applyPose(pose);
        level.addFreshEntity(car);
        level.playSound(null, pose.pos().x, pose.pos().y, pose.pos().z, SoundEvents.NETHERITE_BLOCK_PLACE, SoundSource.NEUTRAL, 1F, 0.6F);
        if (car.coupleNearby(level, 3.2) && player != null)
            player.displayClientMessage(Component.translatable("message.ironhorse.coupled"), true);
        if (player == null || !player.getAbilities().instabuild) ctx.getItemInHand().shrink(1);
        return InteractionResult.CONSUME;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("item.ironhorse." + kind.id + ".tip").withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("item.ironhorse.car.tip").withStyle(ChatFormatting.DARK_GRAY));
    }
}
