package io.github.knap43.ironhorse.entity;

import io.github.knap43.ironhorse.IHRegistry;
import io.github.knap43.ironhorse.IronHorse;
import io.github.knap43.ironhorse.item.TrackToolItem;
import io.github.knap43.ironhorse.track.TrackData;
import io.github.knap43.ironhorse.track.TrackGraph;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.HasCustomInventoryScreen;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * One railway car. The first car of a train keeps the {@link Train} and moves every car in it; the others
 * only remember which car leads them. Locomotives also keep a fire, a boiler and a water tank.
 */
public class TrainCar extends Entity implements HasCustomInventoryScreen {
    private static final EntityDataAccessor<Float> YAW = SynchedEntityData.defineId(TrainCar.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> PITCH = SynchedEntityData.defineId(TrainCar.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DAMAGE = SynchedEntityData.defineId(TrainCar.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> HURT = SynchedEntityData.defineId(TrainCar.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> PRESSURE = SynchedEntityData.defineId(TrainCar.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> WATER = SynchedEntityData.defineId(TrainCar.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> FUEL = SynchedEntityData.defineId(TrainCar.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> FIRE = SynchedEntityData.defineId(TrainCar.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> THROTTLE = SynchedEntityData.defineId(TrainCar.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> SPEED = SynchedEntityData.defineId(TrainCar.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Boolean> FLIPPED = SynchedEntityData.defineId(TrainCar.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> AUTO = SynchedEntityData.defineId(TrainCar.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<String> STATUS = SynchedEntityData.defineId(TrainCar.class, EntityDataSerializers.STRING);

    public static final int LOCO_TANK = 6000;
    public static final int TENDER_TANK = 32000;
    /** Burn time a locomotive's fire uses up per tick: one coal lasts about 27 seconds. */
    private static final int BURN_RATE = 3;

    public static final int ACTION_THROTTLE_UP = 1, ACTION_THROTTLE_DOWN = 2, ACTION_WHISTLE = 3,
            ACTION_SWITCH_LEFT = 4, ACTION_SWITCH_RIGHT = 5, ACTION_TOGGLE_AUTO = 6, ACTION_STOP = 7;

    /** Trains whose front car is loaded, per dimension, so trains can find each other. */
    private static final Map<Level, Map<UUID, TrainCar>> HEADS = new HashMap<>();

    public final CarKind kind;
    @Nullable
    private UUID headId;
    @Nullable
    private Train train;
    public final SimpleContainer inventory;
    private int water;
    private float pressure;
    private int burnLeft, burnMax;
    private int activeTimer;
    private int whistleCooldown;
    private int orphanCheck;

    // Client-side smoothing and effects.
    public float prevYaw, curYaw, prevPitch, curPitch;
    public float prevWheel, wheel;
    private float yawDelta;
    private boolean posed;
    private double lerpX, lerpY, lerpZ;
    private int lerpSteps;
    private double chuffDist, clackDist;
    private int chuffCooldown;
    /** The car's heading, kept apart from the vanilla rotation so the hitbox can follow it. */
    private float bodyYaw;

    public TrainCar(EntityType<? extends TrainCar> type, Level level, CarKind kind) {
        super(type, level);
        this.kind = kind;
        this.inventory = new SimpleContainer(Math.max(1, kind.slots));
        this.noPhysics = true;
        this.blocksBuilding = true;
    }

    // ---------------------------------------------------------------- basics

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) {
        b.define(YAW, 0F);
        b.define(PITCH, 0F);
        b.define(DAMAGE, 0F);
        b.define(HURT, 0);
        b.define(PRESSURE, 0F);
        b.define(WATER, 0);
        b.define(FUEL, 0);
        b.define(FIRE, 0F);
        b.define(THROTTLE, 0F);
        b.define(SPEED, 0F);
        b.define(FLIPPED, false);
        b.define(AUTO, false);
        b.define(STATUS, "");
    }

    @Override
    protected AABB makeBoundingBox() {
        if (kind == null) return super.makeBoundingBox();
        double r = Math.toRadians(bodyYaw);
        double fx = Math.abs(Math.sin(r)), fz = Math.abs(Math.cos(r));
        double hl = kind.length / 2, hw = kind.width / 2;
        double ex = hl * fx + hw * fz, ez = hl * fz + hw * fx;
        return new AABB(getX() - ex, getY() - 0.6, getZ() - ez, getX() + ex, getY() + kind.height - 0.6, getZ() + ez);
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        return getBoundingBox().inflate(1.5);
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double d) {
        return d < 256 * 256;
    }

    @Override
    public boolean isPickable() {
        return !isRemoved();
    }

    @Override
    public boolean canBeCollidedWith() {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public boolean shouldRiderSit() {
        return kind != CarKind.LOCOMOTIVE;
    }

    @Override
    public ItemStack getPickResult() {
        return new ItemStack(IHRegistry.carItem(kind));
    }

    public boolean isFlipped() {
        return entityData.get(FLIPPED);
    }

    public float pressure() {
        return entityData.get(PRESSURE);
    }

    public int water() {
        return entityData.get(WATER);
    }

    public int tankSize() {
        return kind == CarKind.TENDER ? TENDER_TANK : LOCO_TANK;
    }

    public int fuelCount() {
        return entityData.get(FUEL);
    }

    public float fire() {
        return entityData.get(FIRE);
    }

    /** The driver's lever as this locomotive faces, from -1 (full reverse) to 1. */
    public float throttle() {
        return entityData.get(THROTTLE);
    }

    public float speed() {
        return entityData.get(SPEED);
    }

    public boolean isAuto() {
        return entityData.get(AUTO);
    }

    public String status() {
        return entityData.get(STATUS);
    }

    public float hurtTime() {
        return entityData.get(HURT);
    }

    public float damage() {
        return entityData.get(DAMAGE);
    }

    // ---------------------------------------------------------------- saving

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        if (tag.hasUUID("head")) headId = tag.getUUID("head");
        if (tag.contains("train", Tag.TAG_COMPOUND)) train = Train.load(tag.getCompound("train"));
        water = tag.getInt("water");
        pressure = tag.getFloat("pressure");
        burnLeft = tag.getInt("burn");
        burnMax = tag.getInt("burnMax");
        bodyYaw = tag.getFloat("bodyYaw");
        entityData.set(YAW, bodyYaw);
        entityData.set(PITCH, tag.getFloat("bodyPitch"));
        entityData.set(FLIPPED, tag.getBoolean("flipped"));
        inventory.fromTag(tag.getList("items", Tag.TAG_COMPOUND), registryAccess());
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        if (headId != null) tag.putUUID("head", headId);
        if (train != null) tag.put("train", train.save());
        tag.putInt("water", water);
        tag.putFloat("pressure", pressure);
        tag.putInt("burn", burnLeft);
        tag.putInt("burnMax", burnMax);
        tag.putFloat("bodyYaw", bodyYaw);
        tag.putFloat("bodyPitch", entityData.get(PITCH));
        tag.putBoolean("flipped", isFlipped());
        tag.put("items", inventory.createTag(registryAccess()));
    }

    // ---------------------------------------------------------------- train membership

    /** Makes this car the only car of a new train standing at {@code t}. */
    public void startTrain(Train t) {
        train = t;
        headId = getUUID();
        entityData.set(FLIPPED, t.flipped.get(0));
    }

    @Nullable
    public Train train() {
        return train;
    }

    @Nullable
    public TrainCar head() {
        if (train != null) return this;
        if (headId == null || !(level() instanceof ServerLevel sl)) return null;
        return sl.getEntity(headId) instanceof TrainCar h && h.train != null ? h : null;
    }

    public static List<TrainCar> heads(Level level) {
        Map<UUID, TrainCar> m = HEADS.get(level);
        if (m == null) return List.of();
        m.values().removeIf(c -> c.isRemoved() || c.train == null || c.level() != level);
        return new ArrayList<>(m.values());
    }

    private void register() {
        HEADS.computeIfAbsent(level(), l -> new HashMap<>()).put(getUUID(), this);
    }

    @Override
    public void onRemovedFromLevel() {
        super.onRemovedFromLevel();
        Map<UUID, TrainCar> m = HEADS.get(level());
        if (m != null) m.remove(getUUID());
    }

    public static void forgetLevel(Level level) {
        HEADS.remove(level);
    }

    /** The cars of this head's train that are loaded, or null if any is missing. */
    @Nullable
    private List<TrainCar> resolveCars(ServerLevel sl) {
        List<TrainCar> list = new ArrayList<>();
        for (UUID id : train.cars) {
            Entity e = id.equals(getUUID()) ? this : sl.getEntity(id);
            if (!(e instanceof TrainCar c) || c.isRemoved()) return null;
            list.add(c);
        }
        return list;
    }

    private List<TrainCar> resolvePresent(ServerLevel sl, Train t) {
        List<TrainCar> list = new ArrayList<>();
        for (UUID id : t.cars) {
            Entity e = id.equals(getUUID()) ? this : sl.getEntity(id);
            list.add(e instanceof TrainCar c && !c.isRemoved() ? c : null);
        }
        return list;
    }

    /** Hands a train to its first car, telling every car in it who leads. */
    private void install(ServerLevel sl, Train t) {
        TrackGraph g = TrackData.get(sl).graph();
        t.fit(g);
        List<TrainCar> cars = resolvePresent(sl, t);
        TrainCar lead = cars.get(0);
        if (lead == null) return;
        for (int i = 0; i < cars.size(); i++) {
            TrainCar c = cars.get(i);
            if (c == null) continue;
            c.headId = lead.getUUID();
            c.train = c == lead ? t : null;
            c.entityData.set(FLIPPED, t.flipped.get(i));
            c.entityData.set(AUTO, false);
            c.entityData.set(STATUS, "");
        }
        lead.register();
        for (int i = 0; i < cars.size(); i++) if (cars.get(i) != null) cars.get(i).applyPose(t.carPose(g, i));
    }

    /** Takes car {@code id} out of this head's train, leaving the cars before and after it as trains of their own. */
    private void removeFromTrain(ServerLevel sl, UUID id) {
        Train t = train;
        int i = t.cars.indexOf(id);
        if (i < 0) return;
        List<Train> parts = new ArrayList<>();
        if (i > 0) parts.add(t.slice(0, i));
        if (i + 1 < t.cars.size()) parts.add(t.slice(i + 1, t.cars.size()));
        train = null;
        for (Train p : parts) install(sl, p);
    }

    /** Uncouples the train in front of car {@code index}. */
    private void splitAt(ServerLevel sl, int index) {
        Train t = train;
        if (index <= 0 || index >= t.cars.size()) return;
        Train a = t.slice(0, index), b = t.slice(index, t.cars.size());
        train = null;
        install(sl, a);
        install(sl, b);
    }

    /** Couples this head's train to any train whose end is within {@code reach} of one of its ends. */
    public boolean coupleNearby(ServerLevel sl, double reach) {
        if (train == null) return false;
        TrackGraph g = TrackData.get(sl).graph();
        for (TrainCar other : heads(sl)) {
            if (other == this || other.train == null || !other.train.valid(g)) continue;
            if (other.distanceToSqr(this) > 160 * 160) continue;
            Train joined = Train.join(g, train, other.train, reach);
            if (joined == null) continue;
            train = null;
            other.train = null;
            install(sl, joined);
            sl.playSound(null, getX(), getY(), getZ(), SoundEvents.CHAIN_PLACE, SoundSource.NEUTRAL, 1.5F, 0.6F);
            return true;
        }
        return false;
    }

    public void applyPose(Train.Pose p) {
        float old = bodyYaw;
        bodyYaw = p.yaw();
        yawDelta = Mth.wrapDegrees(bodyYaw - old);
        entityData.set(YAW, p.yaw());
        entityData.set(PITCH, p.pitch());
        setYRot(p.yaw());
        setPos(p.pos().x, p.pos().y, p.pos().z);
    }

    /** A point given in car space (x left, y up, z forward) in the world. */
    public Vec3 toWorld(Vec3 local, float yaw, float pitch) {
        double yr = Math.toRadians(yaw), pr = Math.toRadians(pitch);
        double cy = Math.cos(yr), sy = Math.sin(yr), cp = Math.cos(pr), sp = Math.sin(pr);
        // Pitch about the car's sideways axis, then yaw about the vertical.
        double ly = local.y * cp + local.z * sp;
        double lz = -local.y * sp + local.z * cp;
        double wx = local.x * cy - lz * sy;
        double wz = local.x * sy + lz * cy;
        return position().add(wx, ly, wz);
    }

    public Vec3 toWorld(Vec3 local) {
        return toWorld(local, bodyYaw, entityData.get(PITCH));
    }

    // ---------------------------------------------------------------- ticking

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            clientTick();
            return;
        }
        ServerLevel sl = (ServerLevel) level();
        int hurt = entityData.get(HURT);
        if (hurt > 0) entityData.set(HURT, hurt - 1);
        float dmg = entityData.get(DAMAGE);
        if (dmg > 0) entityData.set(DAMAGE, Math.max(0, dmg - 0.25F));
        if (whistleCooldown > 0) whistleCooldown--;
        if (kind == CarKind.LOCOMOTIVE || kind == CarKind.TENDER) waterTick(sl);
        if (kind == CarKind.LOCOMOTIVE) steamTick();
        if (train != null) {
            register();
            headTick(sl);
        } else if (++orphanCheck % 40 == 0) {
            checkOrphan(sl);
        }
    }

    /** A car whose leader no longer counts it as part of its train becomes a train of its own. */
    private void checkOrphan(ServerLevel sl) {
        if (headId != null) {
            Entity h = sl.getEntity(headId);
            if (h == null) return;
            if (h instanceof TrainCar hc && hc.train != null && hc.train.cars.contains(getUUID())) return;
        }
        TrackGraph g = TrackData.get(sl).graph();
        TrackGraph.SegmentHit hit = g.segmentNear(position().subtract(0, Train.RAIL_TOP, 0), 2);
        if (hit == null) return;
        Vec3 fwd = Vec3.directionFromRotation(0, bodyYaw);
        boolean dirFwd = fwd.dot(hit.segment().curve.tangentAt(hit.s())) >= 0;
        Train t = new Train();
        t.cars.add(getUUID());
        t.kinds.add(kind);
        t.flipped.add(false);
        t.lastPos.add(position());
        t.path.add(new TrackGraph.DirSeg(hit.segment().id, dirFwd));
        double along = dirFwd ? hit.s() : hit.segment().length() - hit.s();
        t.front = along + kind.length / 2;
        t.fit(g);
        if (!t.fits(g)) return;
        install(sl, t);
    }

    private void headTick(ServerLevel sl) {
        TrackData data = TrackData.get(sl);
        TrackGraph g = data.graph();
        Train t = train;
        List<TrainCar> cars = resolveCars(sl);
        if (cars == null) {
            t.waiting++;
            if (t.waiting % 10 == 1) for (Vec3 p : t.lastPos) ticket(sl, p, 2);
            if (t.waiting > 600) {
                // Cars that never turned up are gone for good: carry on without them.
                List<TrainCar> present = resolvePresent(sl, t);
                Train rebuilt = new Train();
                for (int i = 0; i < present.size(); i++) {
                    if (present.get(i) == null) continue;
                    rebuilt.cars.add(t.cars.get(i));
                    rebuilt.kinds.add(t.kinds.get(i));
                    rebuilt.flipped.add(t.flipped.get(i));
                    rebuilt.lastPos.add(t.lastPos.get(i));
                }
                rebuilt.path.addAll(t.path);
                rebuilt.front = t.front;
                train = null;
                if (!rebuilt.cars.isEmpty()) install(sl, rebuilt);
            }
            return;
        }
        t.waiting = 0;
        if (!t.valid(g)) {
            t.derailed = true;
            t.speed = 0;
            for (TrainCar c : cars) c.entityData.set(STATUS, "derailed");
            return;
        }

        List<TrainCar> locos = new ArrayList<>();
        Player driver = null;
        TrainCar driven = null;
        for (TrainCar c : cars) {
            if (c.kind != CarKind.LOCOMOTIVE) continue;
            locos.add(c);
            if (driver == null && c.getFirstPassenger() instanceof Player p) {
                driver = p;
                driven = c;
            }
        }
        boolean active = driver != null || t.auto || Math.abs(t.speed) > 1e-3 || t.throttle != 0;
        if (active) for (TrainCar l : locos) l.activeTimer = 600;
        if (tickCount % 20 == 0) feedFromTenders(cars, locos);

        // How hard the engines can pull.
        double eff = 0;
        for (TrainCar l : locos) eff += l.pressure < 0.1F ? 0 : Math.min(1, l.pressure / 0.5);
        double powerAcc = Train.POWER * eff / t.mass();

        double target;
        String autoStatus = null;
        if (t.auto && !locos.isEmpty()) {
            AutoResult r = autoDrive(data, g, t);
            target = r.target;
            autoStatus = r.status;
        } else {
            target = t.throttle * Train.MAX_SPEED;
        }
        if (locos.isEmpty()) target = 0;

        // Gravity on slopes and rolling resistance, then engine or brakes towards the wanted speed.
        double slope = 0;
        for (TrainCar c : cars) slope += Math.sin(Math.toRadians(c.entityData.get(PITCH))) * (c.isFlipped() ? -1 : 1);
        slope /= cars.size();
        double v = t.speed;
        double natural = -0.004 * slope - Math.signum(v) * 0.0003;
        if (Math.abs(v) < 0.0003 && Math.abs(slope) < 0.02) natural = 0;
        v += natural;
        double diff = target - v;
        boolean powered = target != 0 && Math.signum(diff) == Math.signum(target) && Math.signum(v) != -Math.signum(target);
        double step = powered ? powerAcc : Train.BRAKE;
        double applied = Mth.clamp(diff, -step, step);
        v += applied;
        if (target == 0 && Math.abs(v) < 0.002) v = 0;
        double usage = powered && powerAcc > 0 ? Math.abs(applied) / powerAcc : 0;
        for (TrainCar l : locos) l.pressure = Math.max(0, l.pressure - 0.003F * (float) usage);
        t.speed = Mth.clamp(v, -Train.MAX_SPEED * 1.2, Train.MAX_SPEED * 1.2);

        // Move, and stop at the end of the line.
        Vec3 frontBefore = t.frontPoint(g), rearBefore = t.rearPoint(g);
        double moved = t.speed;
        t.front += moved;
        int blocked = t.fit(g);
        if (blocked != 0 && Math.signum(blocked) == Math.signum(moved)) {
            if (Math.abs(t.speed) > 0.25) sl.playSound(null, getX(), getY(), getZ(), SoundEvents.ANVIL_LAND, SoundSource.NEUTRAL, 1.2F, 0.5F);
            t.speed = 0;
        }
        if (Math.abs(moved) > 0 && collide(sl, g, t, frontBefore, rearBefore, moved)) return;
        t.sinceStation += Math.abs(moved);

        for (int i = 0; i < cars.size(); i++) {
            Train.Pose p = t.carPose(g, i);
            TrainCar c = cars.get(i);
            c.applyPose(p);
            t.lastPos.set(i, p.pos());
            if (Math.abs(t.speed) > 0.15) c.strike(sl, p.forward(), Math.abs(t.speed));
        }

        if (active && tickCount % 10 == 0) {
            for (int i = 0; i < cars.size(); i++) ticket(sl, t.lastPos.get(i), 3);
            Vec3 ahead = (t.speed >= 0 ? t.frontPoint(g) : t.rearPoint(g));
            ticket(sl, ahead, 2);
        }

        // What the cab shows.
        String status = autoStatus != null ? autoStatus : "";
        if (driven != null && autoStatus == null && tickCount % 5 == 0) {
            int dir = t.speed > 0.01 ? 1 : t.speed < -0.01 ? -1 : t.throttle != 0 ? (int) Math.signum(t.throttle)
                    : (driven.isFlipped() ? -1 : 1);
            Train.Ahead a = t.lookAhead(g, data.stationPoints(), dir, 160, null);
            if (a.switchNode() >= 0) {
                TrackGraph.Node n = g.node(a.switchNode());
                List<Integer> order = g.branchesLeftToRight(n, a.switchSide(), a.arriving());
                int sel = n.side(a.switchSide()).get(n.selection(a.switchSide()));
                int idx = order.indexOf(sel);
                String which = idx == 0 ? "left" : idx == order.size() - 1 ? "right" : "middle";
                if (order.size() == 2 && data.straightest(n, a.switchSide()) == sel) which = "straight";
                status = "switch|" + (int) Math.max(0, a.switchDist() - t.length() / 2) + "|" + which;
            }
        }
        for (TrainCar c : cars) {
            c.entityData.set(SPEED, (float) (t.speed * (c.isFlipped() ? -1 : 1)));
            c.entityData.set(AUTO, t.auto);
            if (c.kind == CarKind.LOCOMOTIVE) {
                c.entityData.set(THROTTLE, (float) (t.throttle * (c.isFlipped() ? -1 : 1)));
                if (tickCount % 5 == 0 || autoStatus != null) c.entityData.set(STATUS, status);
            }
        }
    }

    private record AutoResult(double target, String status) {
    }

    /** Runs the train from station to station on its own, turning back at termini and the ends of the line. */
    private AutoResult autoDrive(TrackData data, TrackGraph g, Train t) {
        if (t.dwell > 0) {
            if (Math.abs(t.speed) > 0.002) return new AutoResult(0, "");
            t.dwell--;
            if (t.dwell == 0 && t.reverseAfterDwell) {
                t.autoDir = -t.autoDir;
                t.reverseAfterDwell = false;
            }
            String name = t.lastStation != null && data.station(t.lastStation) != null ? data.station(t.lastStation).name : "";
            return new AutoResult(0, "dwell|" + name + "|" + (t.dwell + 19) / 20);
        }
        BlockPos skip = t.sinceStation < t.length() + 12 ? t.lastStation : null;
        Train.Ahead a = t.lookAhead(g, data.stationPoints(), t.autoDir, 400, skip);
        double half = t.length() / 2;
        double endStop = a.end() - half - 0.3;
        double dist = Math.min(a.station(), endStop);
        double cruise = Train.MAX_SPEED * 0.8;
        double allowed = Math.sqrt(2 * Train.BRAKE * 0.75 * Math.max(0, dist));
        double target = Math.min(cruise, allowed);
        String status = a.stationPos() != null && data.station(a.stationPos()) != null
                ? "next|" + data.station(a.stationPos()).name + "|" + (int) Math.max(0, a.station())
                : "auto|";
        if (dist < 0.2) {
            target = 0;
            if (Math.abs(t.speed) < 0.03) {
                t.speed = 0;
                if (a.station() <= endStop && a.stationPos() != null) {
                    TrackData.Station st = data.station(a.stationPos());
                    t.dwell = Math.max(20, (st == null ? 10 : st.dwellSeconds) * 20);
                    t.lastStation = a.stationPos();
                    t.sinceStation = 0;
                    t.reverseAfterDwell = (st != null && st.terminus) || a.end() - half < 4;
                } else {
                    t.dwell = 60;
                    t.reverseAfterDwell = true;
                }
            }
        }
        return new AutoResult(target * t.autoDir, status);
    }

    /** Stops or couples when this train runs into the end of another. Returns true if this car stopped leading. */
    private boolean collide(ServerLevel sl, TrackGraph g, Train t, Vec3 frontBefore, Vec3 rearBefore, double moved) {
        Vec3 endNow = moved > 0 ? t.frontPoint(g) : t.rearPoint(g);
        Vec3 endBefore = moved > 0 ? frontBefore : rearBefore;
        for (TrainCar other : heads(sl)) {
            if (other == this || other.train == null || !other.train.valid(g)) continue;
            if (other.distanceToSqr(this) > 200 * 200) continue;
            Train o = other.train;
            for (Vec3 e : new Vec3[]{o.frontPoint(g), o.rearPoint(g)}) {
                double now = e.distanceTo(endNow);
                if (now > 1.15 || now >= e.distanceTo(endBefore) - 1e-4) continue;
                Train joined = Train.join(g, t, o, 1.6);
                if (joined == null) continue;
                if (Math.abs(t.speed) + Math.abs(o.speed) <= 0.12) {
                    train = null;
                    other.train = null;
                    install(sl, joined);
                    sl.playSound(null, e.x, e.y, e.z, SoundEvents.CHAIN_PLACE, SoundSource.NEUTRAL, 1.5F, 0.6F);
                    return true;
                }
                t.front -= moved;
                t.fit(g);
                sl.playSound(null, e.x, e.y, e.z, SoundEvents.ANVIL_LAND, SoundSource.NEUTRAL, 1.5F, 0.5F);
                sl.sendParticles(ParticleTypes.LARGE_SMOKE, e.x, e.y + 1.5, e.z, 12, 0.6, 0.6, 0.6, 0.02);
                t.speed = 0;
                o.speed = 0;
                return false;
            }
        }
        return false;
    }

    /** Knocks aside anything standing in the way of this car. */
    private void strike(ServerLevel sl, Vec3 fwd, double speed) {
        Vec3 right = new Vec3(-fwd.z, 0, fwd.x);
        for (Entity e : sl.getEntities(this, getBoundingBox(), x -> x instanceof LivingEntity && x.isAlive())) {
            if (e.getVehicle() instanceof TrainCar || e.isSpectator()) continue;
            if (e instanceof Player p && p.isCreative()) continue;
            Vec3 d = e.position().subtract(position());
            double along = d.dot(fwd), across = d.dot(right);
            if (Math.abs(along) > kind.length / 2 || Math.abs(across) > kind.width / 2 + e.getBbWidth() / 2) continue;
            if (e.hurt(sl.damageSources().source(IronHorse.TRAIN_DAMAGE), (float) (speed * 24))) {
                Vec3 push = right.scale(Math.signum(across == 0 ? 1 : across) * (0.6 + speed)).add(0, 0.45, 0);
                e.setDeltaMovement(push);
                e.hurtMarked = true;
            }
        }
    }

    private static final net.minecraft.server.level.TicketType<ChunkPos> TICKET =
            net.minecraft.server.level.TicketType.create("ironhorse_train", java.util.Comparator.comparingLong(ChunkPos::toLong), 60);

    private static void ticket(ServerLevel sl, Vec3 pos, int radius) {
        ChunkPos cp = new ChunkPos(BlockPos.containing(pos));
        sl.getChunkSource().addRegionTicket(TICKET, cp, radius, cp);
    }

    // ---------------------------------------------------------------- boiler

    private void steamTick() {
        if (activeTimer > 0) activeTimer--;
        if (burnLeft <= 0 && activeTimer > 0 && water > 0 && pressure < 0.97F) {
            ItemStack fuel = inventory.getItem(0);
            if (!fuel.isEmpty() && fuel.is(IronHorse.FUEL)) {
                int burn = fuel.getBurnTime(RecipeType.SMELTING);
                if (burn > 0) {
                    burnLeft = burnMax = burn;
                    ItemStack rest = fuel.getCraftingRemainingItem();
                    fuel.shrink(1);
                    if (fuel.isEmpty() && !rest.isEmpty()) inventory.setItem(0, rest);
                    inventory.setChanged();
                }
            }
        }
        if (burnLeft > 0) {
            burnLeft = Math.max(0, burnLeft - BURN_RATE);
            if (water > 0) {
                pressure = Math.min(1, pressure + 0.004F);
                if (tickCount % 2 == 0) water--;
            }
        }
        pressure = Math.max(0, pressure - 0.0004F);
        entityData.set(PRESSURE, pressure);
        entityData.set(FIRE, burnMax <= 0 ? 0 : (float) burnLeft / burnMax);
        entityData.set(FUEL, inventory.getItem(0).is(IronHorse.FUEL) ? inventory.getItem(0).getCount() : 0);
    }

    private void waterTick(ServerLevel sl) {
        int bucketSlot = kind == CarKind.TENDER ? 9 : 1;
        ItemStack b = inventory.getItem(bucketSlot);
        if (b.is(Items.WATER_BUCKET) && water + 1000 <= tankSize()) {
            water += 1000;
            inventory.setItem(bucketSlot, new ItemStack(Items.BUCKET));
        }
        if (tickCount % 5 == 0 && sl.isRainingAt(BlockPos.containing(getX(), getBoundingBox().maxY + 0.5, getZ())))
            water = Math.min(tankSize(), water + 10);
        // Standing still beside water fills the tank: put a water source by the track at your station.
        if (tickCount % 10 == 0 && water < tankSize() && Math.abs(entityData.get(SPEED)) < 0.01 && nearWater(sl))
            water = Math.min(tankSize(), water + 500);
        if (kind == CarKind.TENDER) {
            int coal = 0;
            for (int i = 0; i < 9; i++) if (inventory.getItem(i).is(IronHorse.FUEL)) coal += inventory.getItem(i).getCount();
            entityData.set(FUEL, coal);
        }
        entityData.set(WATER, water);
    }

    private boolean nearWater(ServerLevel sl) {
        BlockPos c = BlockPos.containing(position());
        for (BlockPos p : BlockPos.betweenClosed(c.offset(-3, -2, -3), c.offset(3, 1, 3))) {
            if (sl.getFluidState(p).isSourceOfType(Fluids.WATER)) return true;
            if (sl.getBlockState(p).is(net.minecraft.world.level.block.Blocks.WATER_CAULDRON)) return true;
        }
        return false;
    }

    /** Tenders top up the locomotives' fireboxes and tanks. */
    private static void feedFromTenders(List<TrainCar> cars, List<TrainCar> locos) {
        for (TrainCar l : locos) {
            for (TrainCar t : cars) {
                if (t.kind != CarKind.TENDER) continue;
                ItemStack slot = l.inventory.getItem(0);
                for (int i = 0; i < 9 && slot.getCount() < 16; i++) {
                    ItemStack s = t.inventory.getItem(i);
                    if (s.isEmpty() || !s.is(IronHorse.FUEL)) continue;
                    if (slot.isEmpty()) {
                        l.inventory.setItem(0, s.split(Math.min(16, s.getCount())));
                        slot = l.inventory.getItem(0);
                    } else if (ItemStack.isSameItemSameComponents(slot, s)) {
                        int move = Math.min(16 - slot.getCount(), s.getCount());
                        slot.grow(move);
                        s.shrink(move);
                    }
                    t.inventory.setChanged();
                }
                int room = LOCO_TANK - l.water;
                if (room >= 500 && t.water > 0) {
                    int move = Math.min(room, Math.min(t.water, 2000));
                    l.water += move;
                    t.water -= move;
                }
            }
        }
    }

    public void addWater(int amount) {
        water = Math.min(tankSize(), water + amount);
        entityData.set(WATER, water);
    }

    // ---------------------------------------------------------------- driving

    /** A key the driver pressed, or a button on the cab screen. */
    public void driverAction(ServerPlayer player, int action) {
        if (kind != CarKind.LOCOMOTIVE) return;
        boolean isDriver = getFirstPassenger() == player;
        if (action != ACTION_TOGGLE_AUTO && !isDriver) return;
        if (action == ACTION_TOGGLE_AUTO && player.distanceToSqr(this) > 20 * 20) return;
        TrainCar h = head();
        if (h == null || h.train == null) return;
        Train t = h.train;
        double face = isFlipped() ? -1 : 1;
        ServerLevel sl = (ServerLevel) level();
        switch (action) {
            case ACTION_THROTTLE_UP, ACTION_THROTTLE_DOWN -> {
                t.auto = false;
                double lever = t.throttle * face + (action == ACTION_THROTTLE_UP ? 0.1 : -0.1);
                lever = Math.round(Mth.clamp(lever, -1, 1) * 10) / 10.0;
                t.throttle = lever * face;
            }
            case ACTION_STOP -> {
                t.auto = false;
                t.throttle = 0;
            }
            case ACTION_WHISTLE -> {
                if (whistleCooldown == 0) {
                    whistleCooldown = 30;
                    sl.playSound(null, getX(), getY() + 4, getZ(), IHRegistry.WHISTLE.get(), SoundSource.NEUTRAL, 6F, 1F);
                }
            }
            case ACTION_SWITCH_LEFT, ACTION_SWITCH_RIGHT -> {
                TrackData data = TrackData.get(sl);
                TrackGraph g = data.graph();
                int dir = t.speed > 0.01 ? 1 : t.speed < -0.01 ? -1 : t.throttle != 0 ? (int) Math.signum(t.throttle) : (int) face;
                Train.Ahead a = t.lookAhead(g, data.stationPoints(), dir, 160, null);
                if (a.switchNode() < 0) {
                    player.displayClientMessage(Component.translatable("message.ironhorse.no_switch"), true);
                    return;
                }
                TrackGraph.Node n = g.node(a.switchNode());
                List<Integer> order = g.branchesLeftToRight(n, a.switchSide(), a.arriving());
                int pick = action == ACTION_SWITCH_LEFT ? order.get(0) : order.get(order.size() - 1);
                data.setSwitch(sl, n.id, a.switchSide(), n.side(a.switchSide()).indexOf(pick));
                sl.playSound(null, getX(), getY() + 2, getZ(), SoundEvents.LEVER_CLICK, SoundSource.NEUTRAL, 0.6F, 0.8F);
                player.displayClientMessage(Component.translatable(action == ACTION_SWITCH_LEFT
                        ? "message.ironhorse.switch_left" : "message.ironhorse.switch_right"), true);
            }
            case ACTION_TOGGLE_AUTO -> {
                t.auto = !t.auto;
                t.dwell = 0;
                t.reverseAfterDwell = false;
                // Start off the way the locomotive is set to go, or the way it faces.
                t.autoDir = t.throttle != 0 ? (int) Math.signum(t.throttle) : (int) face;
                t.throttle = 0;
                t.lastStation = null;
                player.displayClientMessage(Component.translatable(t.auto ? "message.ironhorse.auto_on" : "message.ironhorse.auto_off"), true);
            }
            default -> {
            }
        }
    }

    // ---------------------------------------------------------------- players

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        if (player.isSecondaryUseActive() && held.getItem() instanceof TrackToolItem) return InteractionResult.PASS;
        if (level().isClientSide) return InteractionResult.SUCCESS;
        ServerLevel sl = (ServerLevel) level();
        ServerPlayer sp = (ServerPlayer) player;
        TrainCar h = head();
        if (h != null && h.train != null && h.train.derailed) {
            player.displayClientMessage(Component.translatable("message.ironhorse.derailed"), true);
        }
        if (held.getItem() instanceof TrackToolItem) {
            if (h == null || h.train == null) return InteractionResult.CONSUME;
            int i = h.train.cars.indexOf(getUUID());
            if (i <= 0) {
                player.displayClientMessage(Component.translatable("message.ironhorse.uncouple_front"), true);
            } else {
                h.splitAt(sl, i);
                sl.playSound(null, getX(), getY(), getZ(), SoundEvents.CHAIN_BREAK, SoundSource.NEUTRAL, 1.5F, 0.7F);
                player.displayClientMessage(Component.translatable("message.ironhorse.uncoupled"), true);
            }
            return InteractionResult.CONSUME;
        }
        if (kind == CarKind.LOCOMOTIVE || kind == CarKind.TENDER) {
            if (held.is(Items.WATER_BUCKET)) {
                if (water + 1000 <= tankSize()) {
                    addWater(1000);
                    if (!player.getAbilities().instabuild) player.setItemInHand(hand, new ItemStack(Items.BUCKET));
                    sl.playSound(null, getX(), getY() + 2, getZ(), SoundEvents.BUCKET_EMPTY, SoundSource.NEUTRAL, 1F, 1F);
                } else {
                    player.displayClientMessage(Component.translatable("message.ironhorse.tank_full"), true);
                }
                return InteractionResult.CONSUME;
            }
            if (held.is(IronHorse.FUEL)) {
                int slots = kind == CarKind.TENDER ? 9 : 1;
                for (int i = 0; i < slots && !held.isEmpty(); i++) {
                    ItemStack s = inventory.getItem(i);
                    if (s.isEmpty()) {
                        inventory.setItem(i, held.split(held.getCount()));
                    } else if (ItemStack.isSameItemSameComponents(s, held)) {
                        int move = Math.min(s.getMaxStackSize() - s.getCount(), held.getCount());
                        s.grow(move);
                        held.shrink(move);
                    }
                }
                inventory.setChanged();
                sl.playSound(null, getX(), getY() + 1, getZ(), SoundEvents.STONE_PLACE, SoundSource.NEUTRAL, 1F, 0.7F);
                return InteractionResult.CONSUME;
            }
        }
        switch (kind) {
            case LOCOMOTIVE -> {
                if (player.isSecondaryUseActive() || getPassengers().size() >= kind.seats) openMenu(sp);
                else player.startRiding(this);
            }
            case PASSENGER -> {
                if (getPassengers().size() < kind.seats) player.startRiding(this);
                else player.displayClientMessage(Component.translatable("message.ironhorse.full"), true);
            }
            default -> openMenu(sp);
        }
        return InteractionResult.CONSUME;
    }

    @Override
    public void openCustomInventoryScreen(Player player) {
        if (player instanceof ServerPlayer sp) openMenu(sp);
    }

    private void openMenu(ServerPlayer sp) {
        if (kind == CarKind.FREIGHT) {
            sp.openMenu(new SimpleMenuProvider((id, inv, p) -> ChestMenu.threeRows(id, inv, inventory), getDisplayName()));
        } else if (kind == CarKind.LOCOMOTIVE || kind == CarKind.TENDER) {
            sp.openMenu(new SimpleMenuProvider((id, inv, p) -> new CarMenu(id, inv, this), getDisplayName()),
                    buf -> buf.writeVarInt(getId()));
        }
    }

    @Override
    protected boolean canAddPassenger(Entity passenger) {
        return getPassengers().size() < kind.seats;
    }

    @Override
    protected void positionRider(Entity passenger, MoveFunction move) {
        if (!hasPassenger(passenger)) return;
        int i = getPassengers().indexOf(passenger);
        Vec3 w = toWorld(kind.seat(i), bodyYaw, entityData.get(PITCH));
        if (kind == CarKind.LOCOMOTIVE) {
            move.accept(passenger, w.x, w.y, w.z);
        } else {
            Vec3 att = passenger.getVehicleAttachmentPoint(this);
            move.accept(passenger, w.x - att.x, w.y + 0.55 - att.y, w.z - att.z);
        }
        if (yawDelta != 0) {
            passenger.setYRot(passenger.getYRot() + yawDelta);
            passenger.setYHeadRot(passenger.getYHeadRot() + yawDelta);
        }
    }

    @Override
    public Vec3 getDismountLocationForPassenger(LivingEntity passenger) {
        Vec3 fwd = Vec3.directionFromRotation(0, bodyYaw);
        Vec3 right = new Vec3(-fwd.z, 0, fwd.x);
        Vec3 seat = passenger.position();
        for (int side : new int[]{1, -1}) {
            for (double up = 0; up <= 1.5; up += 0.5) {
                Vec3 at = seat.add(right.scale(side * (kind.width / 2 + 1.2))).add(0, up - 1.2, 0);
                AABB box = passenger.getDimensions(passenger.getPose()).makeBoundingBox(at);
                if (level().noCollision(passenger, box) && !level().getBlockState(BlockPos.containing(at).below()).isAir())
                    return at;
            }
        }
        return super.getDismountLocationForPassenger(passenger);
    }

    // ---------------------------------------------------------------- breaking

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (level().isClientSide || isRemoved()) return !isRemoved();
        if (isInvulnerableTo(source)) return false;
        boolean player = source.getEntity() instanceof Player;
        boolean explosion = source.is(net.minecraft.tags.DamageTypeTags.IS_EXPLOSION);
        if (!player && !explosion) return false;
        if (source.getEntity() instanceof Player p && p.getAbilities().instabuild) {
            destroy(false);
            return true;
        }
        entityData.set(HURT, 10);
        float dmg = entityData.get(DAMAGE) + amount * 10;
        entityData.set(DAMAGE, dmg);
        if (dmg > 60 || explosion) destroy(true);
        return true;
    }

    private void destroy(boolean drop) {
        ServerLevel sl = (ServerLevel) level();
        if (drop) {
            spawnAtLocation(new ItemStack(IHRegistry.carItem(kind)), 1);
            Containers.dropContents(sl, BlockPos.containing(position()), inventory);
        }
        ejectPassengers();
        TrainCar h = head();
        if (h != null && h.train != null) h.removeFromTrain(sl, getUUID());
        discard();
    }

    // ---------------------------------------------------------------- client

    @Override
    public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps) {
        lerpX = x;
        lerpY = y;
        lerpZ = z;
        lerpSteps = 1;
    }

    private void clientTick() {
        float targetYaw = entityData.get(YAW);
        float targetPitch = entityData.get(PITCH);
        if (!posed) {
            posed = true;
            curYaw = prevYaw = bodyYaw = targetYaw;
            curPitch = prevPitch = targetPitch;
        }
        prevYaw = curYaw;
        prevPitch = curPitch;
        curYaw = prevYaw + Mth.wrapDegrees(targetYaw - prevYaw);
        curPitch = targetPitch;
        yawDelta = curYaw - prevYaw;
        bodyYaw = curYaw;
        if (lerpSteps > 0) {
            lerpSteps = 0;
            setPos(lerpX, lerpY, lerpZ);
        } else {
            setBoundingBox(makeBoundingBox());
        }
        Vec3 fwd = Vec3.directionFromRotation(0, curYaw);
        double moved = (getX() - xo) * fwd.x + (getY() - yo) * fwd.y + (getZ() - zo) * fwd.z;
        prevWheel = wheel;
        wheel += (float) (moved / (kind == CarKind.LOCOMOTIVE ? 0.8 : 0.5));
        clackDist += Math.abs(moved);
        if (clackDist > 9 && Math.abs(moved) > 0.05) {
            clackDist = 0;
            level().playLocalSound(getX(), getY(), getZ(), IHRegistry.CLACK.get(), SoundSource.NEUTRAL,
                    0.25F + (float) Math.abs(moved) * 0.5F, 0.9F + random.nextFloat() * 0.2F, false);
        }
        if (kind == CarKind.LOCOMOTIVE) locoEffects(Math.abs(moved));
    }

    private void locoEffects(double moved) {
        boolean burning = fire() > 0;
        Vec3 chimney = toWorld(new Vec3(0, 4.5, 4.35), curYaw, curPitch);
        if (chuffCooldown > 0) chuffCooldown--;
        if (burning) {
            chuffDist += moved;
            boolean working = Math.abs(throttle()) > 0.01 || isAuto();
            if (moved > 0.02 && working && chuffDist > 1.25 && chuffCooldown == 0) {
                chuffDist = 0;
                chuffCooldown = 2;
                level().playLocalSound(chimney.x, chimney.y, chimney.z, IHRegistry.CHUFF.get(), SoundSource.NEUTRAL,
                        0.9F, 0.9F + random.nextFloat() * 0.15F, false);
                for (int i = 0; i < 4; i++)
                    level().addAlwaysVisibleParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, true, chimney.x, chimney.y, chimney.z,
                            (random.nextDouble() - 0.5) * 0.05, 0.12 + random.nextDouble() * 0.05, (random.nextDouble() - 0.5) * 0.05);
            } else if (random.nextInt(moved > 0.02 ? 3 : 8) == 0) {
                level().addAlwaysVisibleParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, true, chimney.x, chimney.y, chimney.z,
                        0, 0.05 + random.nextDouble() * 0.03, 0);
            }
            if (random.nextInt(4) == 0) {
                Vec3 box = toWorld(new Vec3(random.nextDouble() * 1.2 - 0.6, 1.4, -1.45), curYaw, curPitch);
                level().addParticle(ParticleTypes.SMALL_FLAME, box.x, box.y, box.z, 0, 0.01, 0);
            }
        }
        if (pressure() > 0.96F && random.nextInt(6) == 0) {
            Vec3 valve = toWorld(new Vec3(0, 4.0, 0.2), curYaw, curPitch);
            level().addParticle(ParticleTypes.CLOUD, valve.x, valve.y, valve.z, 0, 0.15, 0);
            if (random.nextInt(8) == 0)
                level().playLocalSound(valve.x, valve.y, valve.z, SoundEvents.FIRE_EXTINGUISH, SoundSource.NEUTRAL, 0.3F, 1.6F, false);
        }
    }
}
