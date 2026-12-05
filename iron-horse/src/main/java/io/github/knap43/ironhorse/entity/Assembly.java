package io.github.knap43.ironhorse.entity;

import io.github.knap43.ironhorse.IHRegistry;
import io.github.knap43.ironhorse.track.TrackData;
import io.github.knap43.ironhorse.track.TrackGraph;
import io.github.knap43.ironhorse.track.TrackPlanner;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Turns blocks built on bogies into a railway car, and a car back into blocks. */
public final class Assembly {
    /** Leaves the world alone while blocks are lifted or set down: no drops, no shape updates, as if moved by a piston. */
    private static final int QUIET = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS | Block.UPDATE_MOVE_BY_PISTON;

    private Assembly() {
    }

    /** What came of assembling or taking apart: a description of the car, or why it failed. */
    public record Result(Component message, boolean ok) {
        static Result done(Component message) {
            return new Result(message, true);
        }

        static Result fail(String key, Object... args) {
            return new Result(Component.translatable("message.ironhorse." + key, args), false);
        }

        /** Why it failed, or null if it worked. */
        @Nullable
        public Component error() {
            return ok ? null : message;
        }
    }

    private static net.minecraft.network.chat.MutableComponent msg(String key, Object... args) {
        return Component.translatable("message.ironhorse." + key, args);
    }

    /** What a freshly assembled car is and what it still needs, sentence by sentence. */
    static Component describe(CarStructure s, boolean coupled) {
        net.minecraft.network.chat.MutableComponent m = msg("assembled", s.blocks.size(), s.maxZ - s.minZ + 1);
        if (s.isLocomotive()) {
            m.append(" ").append(msg("is_locomotive", s.fireboxes, s.boilers, s.waterCapacity() / 1000));
            if (s.fireboxes != s.boilers) m.append(" ").append(msg("unmatched", s.engines()));
            m.append(" ").append(msg(s.regulators > 0 ? "how_to_drive" : "no_regulator"));
        } else if (s.fireboxes > 0) {
            m.append(" ").append(msg("needs_boiler"));
        } else if (s.boilers > 0) {
            m.append(" ").append(msg("needs_firebox"));
        } else if (s.tanks > 0) {
            m.append(" ").append(msg("carries_water", s.waterCapacity() / 1000));
        }
        int stairs = s.seats.size() - s.regulators;
        if (stairs > 0) m.append(" ").append(msg("seats", stairs));
        if (!s.containers.isEmpty()) m.append(" ").append(msg("containers", s.containers.size()));
        m.append(" ").append(msg(coupled ? "coupled_on" : "stands_alone"));
        return m;
    }

    private static String at(BlockPos p) {
        return p.getX() + " " + p.getY() + " " + p.getZ();
    }

    /** The rotation that turns something facing {@code from} to face {@code to}. */
    static Rotation rotation(Direction from, Direction to) {
        int turns = Math.floorMod(to.get2DDataValue() - from.get2DDataValue(), 4);
        return switch (turns) {
            case 1 -> Rotation.CLOCKWISE_90;
            case 2 -> Rotation.CLOCKWISE_180;
            case 3 -> Rotation.COUNTERCLOCKWISE_90;
            default -> Rotation.NONE;
        };
    }

    private static boolean movable(BlockState s) {
        return !s.isAir() && !(s.getBlock() instanceof LiquidBlock) && (!s.canBeReplaced() || CarStructure.isBogie(s));
    }

    /** How far, in blocks, a bogie may stand from the rails it is to be set on. */
    private static final double TRACK_REACH = 2.5;
    /** The least cosine between the track and the assembler's facing: about 45 degrees either way, so diagonals pass. */
    private static final double MIN_ALIGNMENT = 0.7;

    /**
     * Lifts everything joined to the assembler at {@code origin} off the track as one car, its front the way the
     * assembler faces. The car is whatever stands on the bogies' layer or above it and connects to the
     * assembler; in the bogies' own layer only bogies are taken.
     */
    public static Result assemble(ServerLevel level, BlockPos origin, Direction facing) {
        // The bogies' layer: that of the nearest bogie below the assembler.
        BlockPos nearest = null;
        for (BlockPos p : BlockPos.betweenClosed(origin.offset(-20, -16, -20), origin.offset(20, 0, 20))) {
            if (CarStructure.isBogie(level.getBlockState(p)) && (nearest == null || p.distSqr(origin) < nearest.distSqr(origin)))
                nearest = p.immutable();
        }
        if (nearest == null) return Result.fail("no_bogies");
        int layer = nearest.getY();

        // Everything joined to the assembler.
        Set<BlockPos> found = new HashSet<>();
        List<BlockPos> order = new ArrayList<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        queue.add(origin);
        found.add(origin);
        while (!queue.isEmpty()) {
            BlockPos p = queue.poll();
            order.add(p);
            if (order.size() > CarStructure.MAX_BLOCKS) return Result.fail("too_many_blocks", CarStructure.MAX_BLOCKS);
            for (Direction d : Direction.values()) {
                BlockPos n = p.relative(d);
                if (n.getY() < layer || found.contains(n)) continue;
                BlockState s = level.getBlockState(n);
                if (!movable(s)) continue;
                if (n.getY() == layer && !CarStructure.isBogie(s)) continue;
                found.add(n);
                queue.add(n);
            }
        }

        // The car's own frame: the bogies' line runs along the assembler's facing.
        List<BlockPos> bogies = order.stream().filter(p -> CarStructure.isBogie(level.getBlockState(p))).toList();
        if (bogies.size() < 2) return Result.fail("need_two_bogies");
        BlockPos o = bogies.get(0);
        int fx = facing.getStepX(), fz = facing.getStepZ();
        for (BlockPos b : bogies) {
            int across = (b.getX() - o.getX()) * fz - (b.getZ() - o.getZ()) * fx;
            if (across != 0) return Result.fail("bogies_in_line");
        }
        Rotation toSouth = rotation(facing, Direction.SOUTH);
        CarStructure s = new CarStructure();
        Map<BlockPos, BlockPos> worldOf = new LinkedHashMap<>();
        for (BlockPos p : order) {
            BlockState st = level.getBlockState(p);
            if (st.getDestroySpeed(level, p) < 0) return Result.fail("unmovable", st.getBlock().getName(), at(p));
            int dx = p.getX() - o.getX(), dz = p.getZ() - o.getZ();
            BlockPos local = new BlockPos(dx * fz - dz * fx, p.getY() - layer, dx * fx + dz * fz);
            if (Math.abs(local.getX()) > CarStructure.MAX_HALF_WIDTH || local.getY() >= CarStructure.MAX_HEIGHT)
                return Result.fail("too_wide", at(p));
            s.blocks.put(local, st.rotate(toSouth));
            worldOf.put(local, p);
        }
        if (!s.analyse()) return Result.fail("need_two_bogies");
        if (s.maxZ - s.minZ + 1 > CarStructure.MAX_LENGTH) return Result.fail("car_too_long", CarStructure.MAX_LENGTH);

        // The bogies must stand on or near track running roughly the same way; the car settles onto the rails.
        TrackGraph g = TrackData.get(level).graph();
        Vec3 axis = new Vec3(fx, 0, fz);
        for (BlockPos b : bogies) {
            TrackGraph.SegmentHit hit = g.segmentNear(TrackPlanner.groundPoint(b.below()), TRACK_REACH);
            if (hit == null) return Result.fail("bogie_off_track", at(b));
            if (Math.abs(hit.segment().curve.tangentAt(hit.s()).normalize().dot(axis)) < MIN_ALIGNMENT)
                return Result.fail("bogie_crooked", at(b));
        }

        // Where the car will stand: its middle is halfway between the end bogies.
        BlockPos front = worldOf.get(new BlockPos(0, 0, s.bogieFrontZ)), rear = worldOf.get(new BlockPos(0, 0, s.bogieRearZ));
        Vec3 mid = TrackPlanner.groundPoint(front.below()).add(TrackPlanner.groundPoint(rear.below())).scale(0.5);
        TrackGraph.SegmentHit hit = g.segmentNear(mid, TRACK_REACH);
        if (hit == null) return Result.fail("bogie_off_track", at(front));
        TrackGraph.Segment seg = hit.segment();
        boolean fwd = axis.dot(seg.curve.tangentAt(hit.s())) >= 0;
        TrainCar car = IHRegistry.TRAIN_CAR.get().create(level);
        if (car == null) return Result.fail("no_bogies");
        CarSpec spec = s.spec();
        Train t = new Train();
        t.cars.add(car.getUUID());
        t.specs.add(spec);
        t.flipped.add(false);
        t.lastPos.add(mid);
        t.path.add(new TrackGraph.DirSeg(seg.id, fwd));
        t.front = (fwd ? hit.s() : seg.length() - hit.s()) + (s.maxZ + 0.5 - s.zMid);
        t.fit(g);
        if (!t.fits(g)) return Result.fail("not_enough_track");
        Train.Pose pose = t.carPose(g, 0);
        net.minecraft.world.phys.AABB mine = TrainCar.boxFor(pose.pos(), pose.yaw(), s).deflate(0.4);
        for (TrainCar other : level.getEntitiesOfClass(TrainCar.class, mine.inflate(2))) {
            if (other.getBoundingBox().deflate(0.4).intersects(mine)) return Result.fail("blocked");
        }

        // Take the blocks out of the world, keeping what their block entities held.
        var registries = level.registryAccess();
        for (Map.Entry<BlockPos, BlockPos> e : worldOf.entrySet()) {
            BlockEntity be = level.getBlockEntity(e.getValue());
            if (be == null) continue;
            if (be instanceof Container c) {
                SimpleContainer copy = new SimpleContainer(c.getContainerSize());
                for (int i = 0; i < c.getContainerSize(); i++) copy.setItem(i, c.removeItemNoUpdate(i));
                s.containers.put(e.getKey(), copy);
            }
            s.blockEntities.put(e.getKey(), be.saveWithoutMetadata(registries));
        }
        // From the top down, so nothing is left hanging for a moment.
        List<BlockPos> lift = new ArrayList<>(worldOf.values());
        lift.sort((a, b) -> Integer.compare(b.getY(), a.getY()));
        for (BlockPos p : lift) {
            level.removeBlockEntity(p);
            level.setBlock(p, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), QUIET);
        }
        for (BlockPos p : lift) level.blockUpdated(p, net.minecraft.world.level.block.Blocks.AIR);

        car.setStructure(s);
        t.lastPos.set(0, pose.pos());
        car.startTrain(t);
        car.applyPose(pose);
        level.addFreshEntity(car);
        level.playSound(null, pose.pos().x, pose.pos().y, pose.pos().z, SoundEvents.NETHERITE_BLOCK_PLACE, SoundSource.NEUTRAL, 1F, 0.6F);
        boolean coupled = car.coupleNearby(level, 3.2);
        return Result.done(describe(s, coupled));
    }

    /** Where each of the car's blocks would go if it were set down now, or an error. */
    record Placement(Map<BlockPos, BlockPos> worldOf, Rotation rotation, @Nullable Result error) {
    }

    /** The steepest track, in degrees, a car may be set down from; its blocks are laid level all the same. */
    private static final float MAX_SET_DOWN_PITCH = 15;

    static Placement placement(TrainCar car) {
        float pitch = car.bodyPitch();
        if (Math.abs(pitch) > MAX_SET_DOWN_PITCH) return new Placement(Map.of(), Rotation.NONE, Result.fail("on_slope"));
        // The blocks go down squared to whichever axis the car points nearest, on curves and diagonals too.
        Direction facing = Direction.fromYRot(car.bodyYaw());
        CarStructure s = car.structure();
        double r = Math.toRadians(facing.toYRot());
        double cy = Math.round(Math.cos(r)), sy = Math.round(Math.sin(r));
        Map<BlockPos, BlockPos> worldOf = new HashMap<>();
        for (BlockPos p : s.blocks.keySet()) {
            Vec3 c = s.centre(p);
            double wx = c.x * cy - c.z * sy, wz = c.x * sy + c.z * cy;
            worldOf.put(p, BlockPos.containing(car.getX() + wx, car.getY() + c.y, car.getZ() + wz));
        }
        return new Placement(worldOf, rotation(Direction.SOUTH, facing), null);
    }

    /** Sets a standing car back down as blocks. */
    public static Result disassemble(ServerLevel level, TrainCar car) {
        Placement pl = placement(car);
        if (pl.error() != null) return pl.error();
        CarStructure s = car.structure();
        for (Map.Entry<BlockPos, BlockPos> e : pl.worldOf().entrySet()) {
            BlockPos w = e.getValue();
            if (!level.getBlockState(w).canBeReplaced()) return Result.fail("no_room", at(w));
        }
        car.leaveTrain(level);
        car.ejectPassengers();
        // Coal and buckets left in the cab come out at the assembler.
        BlockPos drop = s.blocks.entrySet().stream().filter(e -> e.getValue().is(IHRegistry.ASSEMBLER.get()))
                .map(e -> pl.worldOf().get(e.getKey())).findFirst().orElse(BlockPos.containing(car.position()));
        for (int i = 0; i < car.fuel.getContainerSize(); i++)
            if (!car.fuel.getItem(i).isEmpty()) Block.popResource(level, drop.above(), car.fuel.removeItemNoUpdate(i));
        var registries = level.registryAccess();
        // From the bottom up, so what hangs on something finds it there.
        List<BlockPos> order = new ArrayList<>(s.blocks.keySet());
        order.sort((a, b) -> Integer.compare(a.getY(), b.getY()));
        Map<BlockPos, BlockState> placed = new LinkedHashMap<>();
        for (BlockPos local : order) {
            BlockPos w = pl.worldOf().get(local);
            BlockState st = s.blocks.get(local).rotate(pl.rotation());
            level.setBlock(w, st, QUIET);
            placed.put(w, st);
            BlockEntity be = level.getBlockEntity(w);
            if (be == null) continue;
            CompoundTag tag = s.blockEntities.get(local);
            if (tag != null) be.loadWithComponents(tag, registries);
            SimpleContainer items = s.containers.get(local);
            if (items != null && be instanceof Container c) {
                for (int i = 0; i < Math.min(items.getContainerSize(), c.getContainerSize()); i++) c.setItem(i, items.getItem(i));
                for (int i = c.getContainerSize(); i < items.getContainerSize(); i++)
                    if (!items.getItem(i).isEmpty()) Block.popResource(level, w, items.getItem(i));
            }
            be.setChanged();
        }
        // Now that everything is in place, let the blocks join up with each other and their surroundings.
        for (Map.Entry<BlockPos, BlockState> e : placed.entrySet()) {
            BlockState st = e.getValue();
            BlockState fixed = Block.updateFromNeighbourShapes(st, level, e.getKey());
            if (fixed != st && !fixed.isAir()) level.setBlock(e.getKey(), fixed, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }
        for (BlockPos w : placed.keySet()) level.blockUpdated(w, level.getBlockState(w).getBlock());
        level.playSound(null, car.getX(), car.getY(), car.getZ(), SoundEvents.NETHERITE_BLOCK_BREAK, SoundSource.NEUTRAL, 1F, 0.6F);
        car.structure().containers.clear();
        car.discard();
        return Result.done(msg("disassembled", s.blocks.size()));
    }
}
