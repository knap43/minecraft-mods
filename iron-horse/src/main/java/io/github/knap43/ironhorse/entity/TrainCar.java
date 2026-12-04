package io.github.knap43.ironhorse.entity;

import io.github.knap43.ironhorse.IHRegistry;
import io.github.knap43.ironhorse.IronHorse;
import io.github.knap43.ironhorse.item.TrackToolItem;
import io.github.knap43.ironhorse.track.TrackData;
import io.github.knap43.ironhorse.track.TrackGraph;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.entity.IEntityWithComplexSpawn;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * One railway car, built by a player out of blocks (see {@link Assembly}). The first car of a train keeps the
 * {@link Train} and moves every car in it; the others only remember which car leads them. A car with fireboxes
 * and boilers is a locomotive: it keeps a fire, steam pressure and water.
 */
public class TrainCar extends Entity implements IEntityWithComplexSpawn {
    private static final EntityDataAccessor<Float> YAW = SynchedEntityData.defineId(TrainCar.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> PITCH = SynchedEntityData.defineId(TrainCar.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> PRESSURE = SynchedEntityData.defineId(TrainCar.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> WATER = SynchedEntityData.defineId(TrainCar.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> TANK = SynchedEntityData.defineId(TrainCar.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> FUEL = SynchedEntityData.defineId(TrainCar.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> FIRE = SynchedEntityData.defineId(TrainCar.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> THROTTLE = SynchedEntityData.defineId(TrainCar.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> SPEED = SynchedEntityData.defineId(TrainCar.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Boolean> FLIPPED = SynchedEntityData.defineId(TrainCar.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> AUTO = SynchedEntityData.defineId(TrainCar.class, EntityDataSerializers.BOOLEAN);
    /** Whether the car's headlights are switched on. */
    private static final EntityDataAccessor<Boolean> LIGHTS = SynchedEntityData.defineId(TrainCar.class, EntityDataSerializers.BOOLEAN);
    /** Which of the car's own ends are coupled to a neighbour: 1 the front, 2 the rear. */
    private static final EntityDataAccessor<Byte> COUPLED = SynchedEntityData.defineId(TrainCar.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<String> STATUS = SynchedEntityData.defineId(TrainCar.class, EntityDataSerializers.STRING);
    /** Who sits where: passenger entity id to seat number. */
    private static final EntityDataAccessor<CompoundTag> SEATS = SynchedEntityData.defineId(TrainCar.class, EntityDataSerializers.COMPOUND_TAG);

    /** Burn time a firebox uses up per tick: one coal lasts about 27 seconds. */
    private static final int BURN_RATE = 3;

    public static final int ACTION_THROTTLE_UP = 1, ACTION_THROTTLE_DOWN = 2, ACTION_WHISTLE = 3,
            ACTION_SWITCH_LEFT = 4, ACTION_SWITCH_RIGHT = 5, ACTION_TOGGLE_AUTO = 6, ACTION_STOP = 7, ACTION_OPEN_CAB = 8, ACTION_LIGHTS = 9;

    /** Trains whose front car is loaded, per dimension, so trains can find each other. */
    private static final Map<Level, Map<UUID, TrainCar>> HEADS = new HashMap<>();
    /** Every loaded car, per level (client and server alike), for collisions. */
    private static final Map<Level, java.util.Set<TrainCar>> LOADED = new java.util.WeakHashMap<>();

    private CarStructure structure = new CarStructure();
    @Nullable
    private UUID headId;
    @Nullable
    private Train train;
    /** The cab: a fuel slot per firebox, then a slot to pour water buckets into. */
    public SimpleContainer fuel = new SimpleContainer(1);
    private int water;
    private float pressure;
    private int burnLeft, burnMax;
    private int activeTimer;
    private int whistleCooldown;
    private int orphanCheck;

    // Client-side smoothing and effects.
    public float prevYaw, curYaw, prevPitch, curPitch;
    /** How far the wheels have rolled, in blocks, for turning them. */
    public float prevWheel, wheel;
    private float yawDelta;
    private boolean posed;
    /** Whether the car has stood somewhere yet, so there is somewhere to carry riders from. */
    private boolean posedOnServer;
    private double lerpX, lerpY, lerpZ;
    private int lerpSteps;
    private double chuffDist, clackDist;
    private int chuffCooldown;
    /** Block entities made on the client to draw chests, signs and the like on board. */
    @Nullable
    public Map<BlockPos, net.minecraft.world.level.block.entity.BlockEntity> clientBlockEntities;
    /** The car's heading, kept apart from the vanilla rotation so the hitbox can follow it. */
    private float bodyYaw;

    public TrainCar(EntityType<? extends TrainCar> type, Level level) {
        super(type, level);
        this.noPhysics = true;
        this.blocksBuilding = true;
    }

    // ---------------------------------------------------------------- basics

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) {
        b.define(YAW, 0F);
        b.define(PITCH, 0F);
        b.define(PRESSURE, 0F);
        b.define(WATER, 0);
        b.define(TANK, 0);
        b.define(FUEL, 0);
        b.define(FIRE, 0F);
        b.define(THROTTLE, 0F);
        b.define(SPEED, 0F);
        b.define(FLIPPED, false);
        b.define(AUTO, false);
        b.define(LIGHTS, false);
        b.define(STATUS, "");
        b.define(COUPLED, (byte) 0);
        b.define(SEATS, new CompoundTag());
    }

    public CarStructure structure() {
        return structure;
    }

    public void setStructure(CarStructure s) {
        structure = s;
        SimpleContainer old = fuel;
        fuel = new SimpleContainer(s.fuelSlots() + 1);
        for (int i = 0; i < Math.min(old.getContainerSize(), fuel.getContainerSize()); i++) fuel.setItem(i, old.getItem(i));
        entityData.set(TANK, s.waterCapacity());
        clientBlockEntities = null;
        setBoundingBox(makeBoundingBox());
    }

    @Override
    public void writeSpawnData(RegistryFriendlyByteBuf buf) {
        structure.write(buf);
        buf.writeFloat(bodyYaw);
    }

    @Override
    public void readSpawnData(RegistryFriendlyByteBuf buf) {
        setStructure(CarStructure.read(buf));
        bodyYaw = buf.readFloat();
    }

    /** The space a car of this shape takes up, standing at {@code pos} heading {@code yaw}. */
    public static AABB boxFor(Vec3 pos, float yaw, CarStructure s) {
        double r = Math.toRadians(yaw);
        double fx = Math.abs(Math.sin(r)), fz = Math.abs(Math.cos(r));
        double hl = s.isEmpty() ? 0.5 : s.halfLength(), hw = s.isEmpty() ? 0.5 : s.halfWidth();
        double ex = hl * fx + hw * fz, ez = hl * fz + hw * fx;
        double bottom = -Train.RAIL_TOP, top = s.isEmpty() ? 1 : s.top();
        return new AABB(pos.x - ex, pos.y + bottom, pos.z - ez, pos.x + ex, pos.y + top, pos.z + ez);
    }

    @Override
    protected AABB makeBoundingBox() {
        if (structure == null) return super.makeBoundingBox();
        return boxFor(position(), bodyYaw, structure);
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        return getBoundingBox().inflate(2);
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
        return true;
    }

    @Override
    public ItemStack getPickResult() {
        return new ItemStack(IHRegistry.ASSEMBLER_ITEM.get());
    }

    public float bodyYaw() {
        return bodyYaw;
    }

    public float bodyPitch() {
        return entityData.get(PITCH);
    }

    public boolean coupledFront() {
        return (entityData.get(COUPLED) & 1) != 0;
    }

    public boolean coupledRear() {
        return (entityData.get(COUPLED) & 2) != 0;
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
        return entityData.get(TANK);
    }

    public int fuelCount() {
        return entityData.get(FUEL);
    }

    public float fire() {
        return entityData.get(FIRE);
    }

    /** The driver's lever as this car faces, from -1 (full reverse) to 1. */
    public float throttle() {
        return entityData.get(THROTTLE);
    }

    public float speed() {
        return entityData.get(SPEED);
    }

    public boolean lightsOn() {
        return entityData.get(LIGHTS);
    }

    public boolean isAuto() {
        return entityData.get(AUTO);
    }

    public String status() {
        return entityData.get(STATUS);
    }

    // ---------------------------------------------------------------- saving

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        setStructure(CarStructure.load(tag.getCompound("structure"), level().holderLookup(Registries.BLOCK), registryAccess()));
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
        fuel.fromTag(tag.getList("fuel", Tag.TAG_COMPOUND), registryAccess());
        entityData.set(LIGHTS, tag.getBoolean("lights"));
        // Light left in the world when the car was last unloaded; it is taken away on the first tick.
        staleLights.clear();
        for (long l : tag.getLongArray("lightBlocks")) staleLights.add(BlockPos.of(l));
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.put("structure", structure.save(registryAccess()));
        if (headId != null) tag.putUUID("head", headId);
        if (train != null) tag.put("train", train.save());
        tag.putInt("water", water);
        tag.putFloat("pressure", pressure);
        tag.putInt("burn", burnLeft);
        tag.putInt("burnMax", burnMax);
        tag.putFloat("bodyYaw", bodyYaw);
        tag.putFloat("bodyPitch", entityData.get(PITCH));
        tag.putBoolean("flipped", isFlipped());
        tag.put("fuel", fuel.createTag(registryAccess()));
        tag.putBoolean("lights", lightsOn());
        long[] lit = new long[litBlocks.size() + staleLights.size()];
        int n = 0;
        for (BlockPos p : litBlocks) lit[n++] = p.asLong();
        for (BlockPos p : staleLights) lit[n++] = p.asLong();
        tag.putLongArray("lightBlocks", lit);
    }

    // ---------------------------------------------------------------- headlights

    /** Light blocks this car has put in the world ahead of its headlights. */
    private final java.util.Set<BlockPos> litBlocks = new java.util.HashSet<>();
    /** Light blocks from before the car was last unloaded. */
    private final List<BlockPos> staleLights = new ArrayList<>();
    /** How far ahead of a headlight light is put, and how bright. */
    private static final double[] BEAM_AT = {0.8, 3, 6, 9, 12, 15, 18};
    private static final int[] BEAM_LEVEL = {15, 15, 15, 14, 14, 13, 12};

    /** A headlight's lens and the way it points, in the world. */
    public record Lamp(Vec3 pos, Vec3 dir) {
    }

    public List<Lamp> lamps() {
        List<Lamp> out = new ArrayList<>();
        for (BlockPos cell : structure.headlights) {
            BlockState st = structure.blocks.get(cell);
            if (st == null) continue;
            Direction d = st.getValue(io.github.knap43.ironhorse.block.HeadlightBlock.FACING);
            Vec3 local = new Vec3(d.getStepX(), 0, d.getStepZ());
            Vec3 dir = toWorld(local).subtract(position()).normalize();
            Vec3 lens = toWorld(structure.centre(cell).add(local.scale(0.45)).add(0, 0.1, 0));
            out.add(new Lamp(lens, dir));
        }
        return out;
    }

    /** Keeps invisible light blocks in the air ahead of the lit headlights, moving with the train. */
    private void lightTick(ServerLevel sl) {
        if (!staleLights.isEmpty()) {
            for (BlockPos p : staleLights) unlight(sl, p);
            staleLights.clear();
        }
        if ((tickCount & 1) != 0) return;
        java.util.Map<BlockPos, Integer> want = new java.util.HashMap<>();
        if (lightsOn()) {
            for (Lamp l : lamps()) {
                for (int i = 0; i < BEAM_AT.length; i++) {
                    Vec3 at = l.pos().add(l.dir().scale(BEAM_AT[i]));
                    BlockPos p = BlockPos.containing(at);
                    // Where the beam meets something, light the air just above it instead.
                    if (!sl.getBlockState(p).isAir() && !litBlocks.contains(p)) p = p.above();
                    want.merge(p, BEAM_LEVEL[i], Math::max);
                }
            }
        }
        for (java.util.Iterator<BlockPos> it = litBlocks.iterator(); it.hasNext(); ) {
            BlockPos p = it.next();
            if (!want.containsKey(p)) {
                unlight(sl, p);
                it.remove();
            }
        }
        for (var e : want.entrySet()) {
            BlockPos p = e.getKey();
            if (!sl.isLoaded(p)) continue;
            BlockState now = sl.getBlockState(p);
            BlockState light = net.minecraft.world.level.block.Blocks.LIGHT.defaultBlockState()
                    .setValue(net.minecraft.world.level.block.LightBlock.LEVEL, e.getValue());
            if (now.isAir() || (litBlocks.contains(p) && now.is(net.minecraft.world.level.block.Blocks.LIGHT) && now != light)) {
                sl.setBlock(p, light, net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
                litBlocks.add(p);
            }
        }
    }

    /** Takes away a light block this car put down, if it is still there. */
    private static void unlight(ServerLevel sl, BlockPos p) {
        if (sl.isLoaded(p) && sl.getBlockState(p).is(net.minecraft.world.level.block.Blocks.LIGHT))
            sl.setBlock(p, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
    }

    @Override
    public void remove(RemovalReason reason) {
        // A car that is gone for good, or off to another dimension, takes its light with it. One merely
        // unloaded keeps the list in its save and clears it when it comes back.
        if (level() instanceof ServerLevel sl && reason != RemovalReason.UNLOADED_TO_CHUNK && reason != RemovalReason.UNLOADED_WITH_PLAYER) {
            for (BlockPos p : litBlocks) unlight(sl, p);
            for (BlockPos p : staleLights) unlight(sl, p);
            litBlocks.clear();
            staleLights.clear();
        }
        super.remove(reason);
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
    public void onAddedToLevel() {
        super.onAddedToLevel();
        LOADED.computeIfAbsent(level(), l -> java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>())).add(this);
    }

    @Override
    public void onRemovedFromLevel() {
        super.onRemovedFromLevel();
        Map<UUID, TrainCar> m = HEADS.get(level());
        if (m != null) m.remove(getUUID());
        java.util.Set<TrainCar> all = LOADED.get(level());
        if (all != null) all.remove(this);
    }

    // ---------------------------------------------------------------- collision

    /** Adds the car's solid parts that reach into {@code area}, as boxes square to the world's axes. */
    private void collectCollisions(AABB area, List<net.minecraft.world.phys.shapes.VoxelShape> out) {
        if (structure.isEmpty() || !getBoundingBox().intersects(area)) return;
        double yr = Math.toRadians(bodyYaw);
        double ac = Math.abs(Math.cos(yr)), as = Math.abs(Math.sin(yr));
        for (AABB b : structure.collisionBoxes()) {
            Vec3 c = toWorld(b.getCenter());
            double hx = b.getXsize() / 2, hy = b.getYsize() / 2, hz = b.getZsize() / 2;
            double ex = ac * hx + as * hz, ez = as * hx + ac * hz;
            AABB w = new AABB(c.x - ex, c.y - hy, c.z - ez, c.x + ex, c.y + hy, c.z + ez);
            if (w.intersects(area)) out.add(net.minecraft.world.phys.shapes.Shapes.create(w));
        }
    }

    /**
     * The solid parts of every car reaching into {@code area}, for {@code mover} to bump into or stand on.
     * Someone seated on a car passes through cars.
     */
    public static List<net.minecraft.world.phys.shapes.VoxelShape> collisions(Entity mover, AABB area) {
        java.util.Set<TrainCar> cars = LOADED.get(mover.level());
        if (cars == null || cars.isEmpty() || mover instanceof TrainCar || mover.getVehicle() instanceof TrainCar) return List.of();
        List<net.minecraft.world.phys.shapes.VoxelShape> out = new ArrayList<>();
        for (TrainCar car : cars) if (!car.isRemoved()) car.collectCollisions(area, out);
        return out;
    }

    /** Whether an entity's feet rest on this car. */
    public boolean supports(Entity e) {
        if (e == this || e.getVehicle() != null || e instanceof TrainCar || e.isSpectator()) return false;
        if (climbs(e)) return true;
        AABB f = e.getBoundingBox();
        List<net.minecraft.world.phys.shapes.VoxelShape> under = new ArrayList<>();
        collectCollisions(new AABB(f.minX + 0.01, f.minY - 0.2, f.minZ + 0.01, f.maxX - 0.01, f.minY + 0.01, f.maxZ - 0.01), under);
        for (var s : under) if (s.max(net.minecraft.core.Direction.Axis.Y) <= f.minY + 0.05) return true;
        return false;
    }

    /** Everything standing on this car that the server moves: mobs, items, other players' mounts. */
    private List<Entity> standing() {
        if (structure.isEmpty()) return List.of();
        List<Entity> out = new ArrayList<>();
        for (Entity e : level().getEntities(this, getBoundingBox().inflate(0.5, 2.5, 0.5), x -> !(x instanceof Player)))
            if (supports(e)) out.add(e);
        return out;
    }

    /** Moves an entity along with the car from where it stood ({@code oldPos}, {@code oldYaw}, {@code oldPitch}). */
    private void carry(Entity e, Vec3 oldPos, float oldYaw, float oldPitch, boolean smooth) {
        Vec3 local = toLocal(e.position().subtract(oldPos), oldYaw, oldPitch);
        Vec3 now = toWorld(local, bodyYaw, entityData.get(PITCH));
        Vec3 d = now.subtract(e.position());
        if (d.lengthSqr() < 1e-10 && Mth.wrapDegrees(bodyYaw - oldYaw) == 0) return;
        e.setPos(now);
        if (smooth) {
            e.xo += d.x;
            e.yo += d.y;
            e.zo += d.z;
            e.xOld += d.x;
            e.yOld += d.y;
            e.zOld += d.z;
        }
        float turn = Mth.wrapDegrees(bodyYaw - oldYaw);
        if (turn != 0) {
            e.setYRot(e.getYRot() + turn);
            e.setYHeadRot(e.getYHeadRot() + turn);
            if (smooth) e.yRotO += turn;
        }
    }

    /** A point in the world, relative to the car's position, in car space for a car posed at {@code yaw}, {@code pitch}. */
    private static Vec3 toLocal(Vec3 w, float yaw, float pitch) {
        double yr = Math.toRadians(yaw), pr = Math.toRadians(pitch);
        double cy = Math.cos(yr), sy = Math.sin(yr), cp = Math.cos(pr), sp = Math.sin(pr);
        double lx = w.x * cy + w.z * sy;
        double lz1 = -w.x * sy + w.z * cy;
        return new Vec3(lx, w.y * cp - lz1 * sp, w.y * sp + lz1 * cp);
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
            // Towards the train's front lies car i - 1; a car turned round has its own rear that way.
            boolean ahead = i > 0, behind = i < cars.size() - 1;
            boolean front = t.flipped.get(i) ? behind : ahead, rear = t.flipped.get(i) ? ahead : behind;
            c.entityData.set(COUPLED, (byte) ((front ? 1 : 0) | (rear ? 2 : 0)));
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

    /** Takes this car out of whatever train it is in. */
    void leaveTrain(ServerLevel sl) {
        TrainCar h = head();
        if (h != null && h.train != null) h.removeFromTrain(sl, getUUID());
        train = null;
        headId = null;
        entityData.set(COUPLED, (byte) 0);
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
        float old = bodyYaw, oldPitch = entityData.get(PITCH);
        Vec3 oldPos = position();
        List<Entity> riders = level().isClientSide || !posedOnServer ? List.of() : standing();
        posedOnServer = true;
        bodyYaw = p.yaw();
        yawDelta = Mth.wrapDegrees(bodyYaw - old);
        entityData.set(YAW, p.yaw());
        entityData.set(PITCH, p.pitch());
        setYRot(p.yaw());
        setPos(p.pos().x, p.pos().y, p.pos().z);
        for (Entity e : riders) carry(e, oldPos, old, oldPitch, false);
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

    /** A direction in the world, in car space. */
    private Vec3 toLocalDir(Vec3 w) {
        return toLocal(w, bodyYaw, entityData.get(PITCH));
    }

    /** The block of this car a player is looking at, as a grid position, or null. */
    @Nullable
    public BlockPos pick(Player player) {
        Vec3 from = toLocalDir(player.getEyePosition().subtract(position()));
        Vec3 dir = toLocalDir(player.getViewVector(1));
        double reach = player.blockInteractionRange() + 1;
        for (double t = 0; t <= reach; t += 0.05) {
            Vec3 p = from.add(dir.scale(t));
            BlockPos cell = structure.cellAt(p);
            if (structure.blocks.containsKey(cell) && structure.outlineContains(cell, p)) return cell;
        }
        return null;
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
        // Someone standing on a car has nothing but air below in the world's eyes: they aren't flying.
        for (ServerPlayer sp : sl.getEntitiesOfClass(ServerPlayer.class, getBoundingBox().inflate(0.5, 2.5, 0.5)))
            if (supports(sp)) ((io.github.knap43.ironhorse.mixin.ServerGamePacketListenerAccess) sp.connection).ironhorse$setAboveGroundTickCount(0);
        if (whistleCooldown > 0) whistleCooldown--;
        if (structure.waterCapacity() > 0) waterTick(sl);
        if (structure.isLocomotive()) steamTick();
        if (!structure.headlights.isEmpty() || !litBlocks.isEmpty() || !staleLights.isEmpty()) lightTick(sl);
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
        if (hit == null || structure.isEmpty()) return;
        Vec3 fwd = Vec3.directionFromRotation(0, bodyYaw);
        boolean dirFwd = fwd.dot(hit.segment().curve.tangentAt(hit.s())) >= 0;
        Train t = new Train();
        t.cars.add(getUUID());
        t.specs.add(structure.spec());
        t.flipped.add(false);
        t.lastPos.add(position());
        t.path.add(new TrackGraph.DirSeg(hit.segment().id, dirFwd));
        double along = dirFwd ? hit.s() : hit.segment().length() - hit.s();
        t.front = along + (structure.maxZ + 0.5 - structure.zMid);
        t.fit(g);
        if (!t.fits(g)) return;
        install(sl, t);
    }

    /** Whether an entity sits in one of this car's driving places. */
    public boolean isDriver(Entity e) {
        return hasPassenger(e) && structure.isDriverSeat(seatOf(e));
    }

    @Nullable
    private Player driver() {
        for (Entity e : getPassengers()) if (e instanceof Player p && isDriver(p)) return p;
        return null;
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
                    rebuilt.specs.add(t.specs.get(i));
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
            if (c.structure.isLocomotive()) locos.add(c);
            Player p = c.driver();
            if (driver == null && p != null) {
                driver = p;
                driven = c;
            }
        }
        boolean active = driver != null || t.auto || Math.abs(t.speed) > 1e-3 || t.throttle != 0;
        if (active) for (TrainCar l : locos) l.activeTimer = 600;
        if (tickCount % 20 == 0) feed(cars, locos);

        // How hard the engines can pull: each boiler a firebox keeps going adds a share.
        double eff = 0;
        for (TrainCar l : locos) eff += (l.pressure < 0.1F ? 0 : Math.min(1, l.pressure / 0.5)) * l.structure.engines();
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
        TrainCar firstLoco = locos.isEmpty() ? null : locos.get(0);
        for (TrainCar c : cars) {
            c.entityData.set(SPEED, (float) (t.speed * (c.isFlipped() ? -1 : 1)));
            c.entityData.set(AUTO, t.auto);
            if (c.structure.regulators > 0) {
                c.entityData.set(THROTTLE, (float) (t.throttle * (c.isFlipped() ? -1 : 1)));
                if (tickCount % 5 == 0 || autoStatus != null) c.entityData.set(STATUS, status);
                // A cab away from the engine shows the engine's gauges.
                if (!c.structure.isLocomotive() && firstLoco != null) {
                    c.entityData.set(PRESSURE, firstLoco.pressure());
                    c.entityData.set(WATER, firstLoco.water());
                    c.entityData.set(TANK, firstLoco.tankSize());
                    c.entityData.set(FIRE, firstLoco.fire());
                    c.entityData.set(FUEL, firstLoco.fuelCount());
                }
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
        double hl = structure.halfLength(), hw = structure.halfWidth();
        for (Entity e : sl.getEntities(this, getBoundingBox(), x -> x instanceof LivingEntity && x.isAlive())) {
            if (e.getVehicle() instanceof TrainCar || e.isSpectator() || supports(e)) continue;
            if (e instanceof Player p && p.isCreative()) continue;
            Vec3 d = e.position().subtract(position());
            double along = d.dot(fwd), across = d.dot(right);
            if (Math.abs(along) > hl || Math.abs(across) > hw + e.getBbWidth() / 2) continue;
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

    private int bucketSlot() {
        return fuel.getContainerSize() - 1;
    }

    private void steamTick() {
        if (activeTimer > 0) activeTimer--;
        int engines = structure.engines();
        if (burnLeft <= 0 && activeTimer > 0 && water > 0 && pressure < 0.97F) {
            for (int i = 0; i < bucketSlot(); i++) {
                ItemStack f = fuel.getItem(i);
                if (f.isEmpty() || !f.is(IronHorse.FUEL)) continue;
                int burn = f.getBurnTime(RecipeType.SMELTING);
                if (burn <= 0) continue;
                burnLeft = burnMax = burn;
                ItemStack rest = f.getCraftingRemainingItem();
                f.shrink(1);
                if (f.isEmpty() && !rest.isEmpty()) fuel.setItem(i, rest);
                fuel.setChanged();
                break;
            }
        }
        if (burnLeft > 0) {
            burnLeft = Math.max(0, burnLeft - BURN_RATE * engines);
            if (water > 0) {
                pressure = Math.min(1, pressure + 0.004F);
                if (tickCount % 2 == 0) water = Math.max(0, water - engines);
            }
        }
        pressure = Math.max(0, pressure - 0.0004F);
        entityData.set(PRESSURE, pressure);
        entityData.set(FIRE, burnMax <= 0 ? 0 : (float) burnLeft / burnMax);
        int coal = 0;
        for (int i = 0; i < bucketSlot(); i++) if (fuel.getItem(i).is(IronHorse.FUEL)) coal += fuel.getItem(i).getCount();
        entityData.set(FUEL, coal);
    }

    private void waterTick(ServerLevel sl) {
        int cap = structure.waterCapacity();
        if (structure.fireboxes > 0) {
            ItemStack b = fuel.getItem(bucketSlot());
            if (b.is(Items.WATER_BUCKET) && water + 1000 <= cap) {
                water += 1000;
                fuel.setItem(bucketSlot(), new ItemStack(Items.BUCKET));
            }
        }
        if (tickCount % 5 == 0 && sl.isRainingAt(BlockPos.containing(getX(), getBoundingBox().maxY + 0.5, getZ())))
            water = Math.min(cap, water + 10 * (structure.boilers + structure.tanks));
        // Standing still beside water fills the tanks: put a water source by the track at your station.
        if (tickCount % 10 == 0 && water < cap && Math.abs(entityData.get(SPEED)) < 0.01 && nearWater(sl))
            water = Math.min(cap, water + 500 * (structure.boilers + structure.tanks));
        entityData.set(WATER, water);
        entityData.set(TANK, cap);
    }

    private boolean nearWater(ServerLevel sl) {
        AABB box = getBoundingBox().inflate(3, 1, 3);
        for (BlockPos p : BlockPos.betweenClosed(BlockPos.containing(box.minX, box.minY - 1, box.minZ), BlockPos.containing(box.maxX, box.minY + 1, box.maxZ))) {
            if (sl.getFluidState(p).isSourceOfType(Fluids.WATER)) return true;
            if (sl.getBlockState(p).is(net.minecraft.world.level.block.Blocks.WATER_CAULDRON)) return true;
        }
        return false;
    }

    /** Chests anywhere on the train keep the fireboxes stoked; tanks on other cars top up the boilers. */
    private static void feed(List<TrainCar> cars, List<TrainCar> locos) {
        for (TrainCar l : locos) {
            for (int slot = 0; slot < l.bucketSlot(); slot++) {
                ItemStack have = l.fuel.getItem(slot);
                for (TrainCar c : cars) {
                    for (SimpleContainer box : c.structure.containers.values()) {
                        for (int i = 0; i < box.getContainerSize() && have.getCount() < 16; i++) {
                            ItemStack s = box.getItem(i);
                            if (s.isEmpty() || !s.is(IronHorse.FUEL)) continue;
                            if (have.isEmpty()) {
                                l.fuel.setItem(slot, s.split(Math.min(16, s.getCount())));
                                have = l.fuel.getItem(slot);
                            } else if (ItemStack.isSameItemSameComponents(have, s)) {
                                int move = Math.min(16 - have.getCount(), s.getCount());
                                have.grow(move);
                                s.shrink(move);
                            }
                            box.setChanged();
                        }
                    }
                }
            }
            int room = l.structure.waterCapacity() - l.water;
            for (TrainCar c : cars) {
                if (c == l || c.structure.isLocomotive() || room < 500 || c.water <= 0) continue;
                int move = Math.min(room, Math.min(c.water, 2000));
                l.water += move;
                c.water -= move;
                room -= move;
            }
        }
    }

    public boolean addWater(int amount) {
        int cap = structure.waterCapacity();
        if (water + amount > cap) return false;
        water += amount;
        entityData.set(WATER, water);
        return true;
    }

    // ---------------------------------------------------------------- driving

    /** A key the driver pressed, or a button on the cab screen. */
    public void driverAction(ServerPlayer player, int action) {
        if (structure.regulators == 0) return;
        boolean isDriver = isDriver(player);
        if (action != ACTION_TOGGLE_AUTO && action != ACTION_LIGHTS && !isDriver) return;
        if (action == ACTION_OPEN_CAB) {
            openMenu(player);
            return;
        }
        if ((action == ACTION_TOGGLE_AUTO || action == ACTION_LIGHTS) && player.distanceToSqr(this) > 24 * 24) return;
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
            case ACTION_LIGHTS -> {
                boolean on = !lightsOn();
                for (TrainCar c : resolvePresent(sl, t)) if (c != null) c.entityData.set(LIGHTS, on);
                sl.playSound(null, getX(), getY(), getZ(), SoundEvents.LEVER_CLICK, SoundSource.NEUTRAL, 0.6F, on ? 0.7F : 0.6F);
                player.displayClientMessage(Component.translatable(on ? "message.ironhorse.lights_on" : "message.ironhorse.lights_off"), true);
            }
            case ACTION_TOGGLE_AUTO -> {
                t.auto = !t.auto;
                t.dwell = 0;
                t.reverseAfterDwell = false;
                // Start off the way the train is set to go, or the way this cab faces.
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
        BlockPos cell = pick(player);
        if (cell == null) return InteractionResult.PASS;
        BlockState st = structure.blocks.get(cell);
        Vec3 at = toWorld(structure.centre(cell));

        if (held.is(Items.WATER_BUCKET) && structure.waterCapacity() > 0) {
            if (addWater(1000)) {
                if (!player.getAbilities().instabuild) player.setItemInHand(hand, new ItemStack(Items.BUCKET));
                sl.playSound(null, at.x, at.y, at.z, SoundEvents.BUCKET_EMPTY, SoundSource.NEUTRAL, 1F, 1F);
                player.displayClientMessage(Component.translatable("message.ironhorse.water_added", water / 1000, structure.waterCapacity() / 1000), true);
            } else {
                player.displayClientMessage(Component.translatable("message.ironhorse.tank_full"), true);
            }
            return InteractionResult.CONSUME;
        }
        if (held.is(IronHorse.FUEL) && structure.fireboxes > 0 && st.is(IHRegistry.FIREBOX.get())) {
            for (int i = 0; i < bucketSlot() && !held.isEmpty(); i++) {
                ItemStack s = fuel.getItem(i);
                if (s.isEmpty()) {
                    fuel.setItem(i, held.split(held.getCount()));
                } else if (ItemStack.isSameItemSameComponents(s, held)) {
                    int move = Math.min(s.getMaxStackSize() - s.getCount(), held.getCount());
                    s.grow(move);
                    held.shrink(move);
                }
            }
            fuel.setChanged();
            sl.playSound(null, at.x, at.y, at.z, SoundEvents.STONE_PLACE, SoundSource.NEUTRAL, 1F, 0.7F);
            int coal = 0;
            for (int i = 0; i < bucketSlot(); i++) if (fuel.getItem(i).is(IronHorse.FUEL)) coal += fuel.getItem(i).getCount();
            player.displayClientMessage(Component.translatable(held.isEmpty() ? "message.ironhorse.coal_added" : "message.ironhorse.firebox_full", coal), true);
            return InteractionResult.CONSUME;
        }

        if (st.is(IHRegistry.ASSEMBLER.get())) {
            if (h != null && h.train != null && (Math.abs(h.train.speed) > 1e-3 || h.train.auto)) {
                player.displayClientMessage(Component.translatable("message.ironhorse.stop_first"), true);
                return InteractionResult.CONSUME;
            }
            Assembly.Result r;
            try {
                r = Assembly.disassemble(sl, this);
            } catch (RuntimeException ex) {
                com.mojang.logging.LogUtils.getLogger().error("Iron Horse: taking apart a car failed", ex);
                player.displayClientMessage(Component.translatable("message.ironhorse.assembly_error").withStyle(net.minecraft.ChatFormatting.RED), false);
                return InteractionResult.CONSUME;
            }
            player.displayClientMessage(r.message().copy().withStyle(r.ok() ? net.minecraft.ChatFormatting.GREEN : net.minecraft.ChatFormatting.RED), true);
            return InteractionResult.CONSUME;
        }
        if (st.is(IHRegistry.FIREBOX.get()) || (st.is(IHRegistry.REGULATOR.get()) && player.isSecondaryUseActive())) {
            if (structure.fireboxes > 0 || structure.regulators > 0) openMenu(sp);
            return InteractionResult.CONSUME;
        }
        if (st.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.OPEN)
                && (st.getBlock() instanceof net.minecraft.world.level.block.DoorBlock
                || st.getBlock() instanceof net.minecraft.world.level.block.TrapDoorBlock
                || st.getBlock() instanceof net.minecraft.world.level.block.FenceGateBlock)) {
            toggle(sl, cell, st, at);
            return InteractionResult.CONSUME;
        }
        if (CarStructure.isSeat(st)) {
            int seat = structure.seats.indexOf(cell);
            if (seatTaken(seat)) {
                player.displayClientMessage(Component.translatable("message.ironhorse.seat_taken"), true);
            } else if (player.getVehicle() != this) {
                if (player.startRiding(this)) setSeat(player, seat);
            } else {
                setSeat(player, seat);
            }
            if (isDriver(player)) player.displayClientMessage(Component.translatable("message.ironhorse.at_controls"), true);
            return InteractionResult.CONSUME;
        }
        SimpleContainer box = structure.containers.get(cell);
        if (box != null && box.getContainerSize() % 9 == 0 && box.getContainerSize() <= 54) {
            int rows = box.getContainerSize() / 9;
            MenuType<ChestMenu> type = switch (rows) {
                case 1 -> MenuType.GENERIC_9x1;
                case 2 -> MenuType.GENERIC_9x2;
                case 3 -> MenuType.GENERIC_9x3;
                case 4 -> MenuType.GENERIC_9x4;
                case 5 -> MenuType.GENERIC_9x5;
                default -> MenuType.GENERIC_9x6;
            };
            sp.openMenu(new SimpleMenuProvider((id, inv, p) -> new ChestMenu(type, id, inv, box, rows) {
                @Override
                public boolean stillValid(Player pl) {
                    return isAlive() && pl.distanceToSqr(TrainCar.this) < 32 * 32;
                }
            }, st.getBlock().getName()));
            sl.playSound(null, at.x, at.y, at.z, SoundEvents.CHEST_OPEN, SoundSource.NEUTRAL, 0.5F, 1F);
            return InteractionResult.CONSUME;
        }
        player.displayClientMessage(Component.translatable("message.ironhorse.car_block"), true);
        return InteractionResult.CONSUME;
    }

    /**
     * Opens or shuts a door, trapdoor or gate. There is no redstone aboard, so iron ones open by hand too.
     */
    private void toggle(ServerLevel sl, BlockPos cell, BlockState st, Vec3 at) {
        var OPEN = net.minecraft.world.level.block.state.properties.BlockStateProperties.OPEN;
        boolean open = !st.getValue(OPEN);
        setCarBlock(cell, st.setValue(OPEN, open));
        if (st.getBlock() instanceof net.minecraft.world.level.block.DoorBlock door) {
            // The other half of the door swings with it.
            BlockPos other = st.getValue(net.minecraft.world.level.block.DoorBlock.HALF) == net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER ? cell.above() : cell.below();
            BlockState o = structure.blocks.get(other);
            if (o != null && o.is(st.getBlock())) setCarBlock(other, o.setValue(OPEN, open));
            sl.playSound(null, at.x, at.y, at.z, open ? door.type().doorOpen() : door.type().doorClose(), SoundSource.BLOCKS, 1F, sl.random.nextFloat() * 0.1F + 0.9F);
        } else if (st.getBlock() instanceof net.minecraft.world.level.block.TrapDoorBlock) {
            boolean iron = st.is(net.minecraft.world.level.block.Blocks.IRON_TRAPDOOR);
            sl.playSound(null, at.x, at.y, at.z, iron ? (open ? SoundEvents.IRON_TRAPDOOR_OPEN : SoundEvents.IRON_TRAPDOOR_CLOSE)
                    : (open ? SoundEvents.WOODEN_TRAPDOOR_OPEN : SoundEvents.WOODEN_TRAPDOOR_CLOSE), SoundSource.BLOCKS, 1F, sl.random.nextFloat() * 0.1F + 0.9F);
        } else {
            sl.playSound(null, at.x, at.y, at.z, open ? SoundEvents.FENCE_GATE_OPEN : SoundEvents.FENCE_GATE_CLOSE, SoundSource.BLOCKS, 1F, sl.random.nextFloat() * 0.1F + 0.9F);
        }
        sl.gameEvent(null, open ? net.minecraft.world.level.gameevent.GameEvent.BLOCK_OPEN : net.minecraft.world.level.gameevent.GameEvent.BLOCK_CLOSE, at);
    }

    /** Changes one of the car's blocks and tells everyone who can see the car. */
    public void setCarBlock(BlockPos cell, BlockState state) {
        structure.setBlock(cell, state);
        if (!level().isClientSide)
            net.neoforged.neoforge.network.PacketDistributor.sendToPlayersTrackingEntity(this,
                    new io.github.knap43.ironhorse.network.IHNetwork.CarBlock(getId(), cell, net.minecraft.world.level.block.Block.getId(state)));
    }

    /** Whether a living thing is climbing a ladder (or vine, or scaffolding) on any car. */
    public static boolean climbing(Entity e) {
        java.util.Set<TrainCar> cars = LOADED.get(e.level());
        if (cars == null || e.getVehicle() instanceof TrainCar) return false;
        for (TrainCar car : cars) if (!car.isRemoved() && car.climbs(e)) return true;
        return false;
    }

    private boolean climbs(Entity e) {
        if (structure.isEmpty() || !getBoundingBox().intersects(e.getBoundingBox())) return false;
        return structure.climbableAt(toLocalDir(e.position().subtract(position())));
    }

    private void openMenu(ServerPlayer sp) {
        sp.openMenu(new SimpleMenuProvider((id, inv, p) -> new CarMenu(id, inv, this), Component.translatable("gui.ironhorse.cab")),
                buf -> {
                    buf.writeVarInt(getId());
                    buf.writeVarInt(fuel.getContainerSize());
                });
    }

    // ---------------------------------------------------------------- seats

    public int seatOf(Entity e) {
        CompoundTag seats = entityData.get(SEATS);
        String key = Integer.toString(e.getId());
        return seats.contains(key) ? seats.getInt(key) : -1;
    }

    private boolean seatTaken(int seat) {
        for (Entity e : getPassengers()) if (seatOf(e) == seat) return true;
        return false;
    }

    private void setSeat(Entity e, int seat) {
        CompoundTag seats = new CompoundTag();
        for (Entity p : getPassengers()) {
            if (p == e) continue;
            int s = seatOf(p);
            if (s >= 0) seats.putInt(Integer.toString(p.getId()), s);
        }
        if (seat >= 0) seats.putInt(Integer.toString(e.getId()), seat);
        entityData.set(SEATS, seats);
    }

    @Override
    protected boolean canAddPassenger(Entity passenger) {
        return getPassengers().size() < structure.seats.size();
    }

    @Override
    protected void addPassenger(Entity passenger) {
        super.addPassenger(passenger);
        // Someone getting back on after loading the world takes the first free seat.
        if (!level().isClientSide && seatOf(passenger) < 0) {
            for (int i = 0; i < structure.seats.size(); i++) {
                if (!seatTaken(i)) {
                    setSeat(passenger, i);
                    break;
                }
            }
        }
    }

    @Override
    protected void removePassenger(Entity passenger) {
        super.removePassenger(passenger);
        if (!level().isClientSide) setSeat(passenger, -1);
    }

    @Override
    protected void positionRider(Entity passenger, MoveFunction move) {
        if (!hasPassenger(passenger)) return;
        int seat = seatOf(passenger);
        Vec3 local = seat >= 0 && seat < structure.seats.size() ? structure.centre(structure.seats.get(seat)) : new Vec3(0, structure.top(), 0);
        Vec3 w = toWorld(local, bodyYaw, entityData.get(PITCH));
        Vec3 att = passenger.getVehicleAttachmentPoint(this);
        move.accept(passenger, w.x - att.x, w.y - att.y, w.z - att.z);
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
            for (double up = -1.5; up <= 1.5; up += 0.5) {
                Vec3 at = seat.add(right.scale(side * (structure.halfWidth() + 0.8 - Math.abs(right.dot(seat.subtract(position())))))).add(0, up, 0);
                AABB box = passenger.getDimensions(passenger.getPose()).makeBoundingBox(at);
                if (level().noCollision(passenger, box) && !level().getBlockState(BlockPos.containing(at).below()).isAir()
                        && !insideAnyCar(box))
                    return at;
            }
        }
        return super.getDismountLocationForPassenger(passenger);
    }

    private boolean insideAnyCar(AABB box) {
        java.util.Set<TrainCar> cars = LOADED.get(level());
        if (cars == null) return false;
        List<net.minecraft.world.phys.shapes.VoxelShape> hit = new ArrayList<>();
        for (TrainCar c : cars) c.collectCollisions(box, hit);
        return !hit.isEmpty();
    }

    // ---------------------------------------------------------------- breaking

    /** A built car can't be broken: take it apart at its assembler. */
    @Override
    public boolean hurt(DamageSource source, float amount) {
        return false;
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
        Player me = io.github.knap43.ironhorse.client.ClientCarry.localPlayer();
        boolean carrying = me != null && supports(me);
        Vec3 oldPos = position();
        float oldYaw = bodyYaw, oldPitch = prevPitch;
        yawDelta = curYaw - prevYaw;
        bodyYaw = curYaw;
        if (lerpSteps > 0) {
            lerpSteps = 0;
            setPos(lerpX, lerpY, lerpZ);
        } else {
            setBoundingBox(makeBoundingBox());
        }
        // The game moves the local player itself; take them along with the car they stand on.
        if (carrying) carry(me, oldPos, oldYaw, oldPitch, true);
        Vec3 fwd = Vec3.directionFromRotation(0, curYaw);
        double moved = (getX() - xo) * fwd.x + (getY() - yo) * fwd.y + (getZ() - zo) * fwd.z;
        prevWheel = wheel;
        wheel += (float) moved;
        // Keep the count small; a whole number of turns of the wheels changes nothing you can see.
        float lap = (float) (2 * Math.PI * 0.35 * 1000);
        if (Math.abs(wheel) > lap) {
            float back = Math.signum(wheel) * lap;
            wheel -= back;
            prevWheel -= back;
        }
        clackDist += Math.abs(moved);
        if (clackDist > 9 && Math.abs(moved) > 0.05) {
            clackDist = 0;
            level().playLocalSound(getX(), getY(), getZ(), IHRegistry.CLACK.get(), SoundSource.NEUTRAL,
                    0.25F + (float) Math.abs(moved) * 0.5F, 0.9F + random.nextFloat() * 0.2F, false);
        }
        if (structure.isLocomotive()) locoEffects(Math.abs(moved));
    }

    private void locoEffects(double moved) {
        boolean burning = fire() > 0;
        if (chuffCooldown > 0) chuffCooldown--;
        if (structure.chimneys.isEmpty()) return;
        if (burning) {
            chuffDist += moved;
            boolean working = Math.abs(throttle()) > 0.01 || isAuto() || Math.abs(speed()) > 0.01;
            boolean chuff = moved > 0.02 && working && chuffDist > 1.25 && chuffCooldown == 0;
            if (chuff) {
                chuffDist = 0;
                chuffCooldown = 2;
                Vec3 c = toWorld(structure.chimneys.get(0), curYaw, curPitch);
                level().playLocalSound(c.x, c.y, c.z, IHRegistry.CHUFF.get(), SoundSource.NEUTRAL, 0.9F, 0.9F + random.nextFloat() * 0.15F, false);
            }
            for (Vec3 local : structure.chimneys) {
                Vec3 c = toWorld(local, curYaw, curPitch);
                if (chuff) {
                    for (int i = 0; i < 3; i++)
                        level().addAlwaysVisibleParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, true, c.x, c.y, c.z,
                                (random.nextDouble() - 0.5) * 0.05, 0.12 + random.nextDouble() * 0.05, (random.nextDouble() - 0.5) * 0.05);
                } else if (random.nextInt(moved > 0.02 ? 3 : 8) == 0) {
                    level().addAlwaysVisibleParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, true, c.x, c.y, c.z,
                            0, 0.05 + random.nextDouble() * 0.03, 0);
                }
            }
        }
        if (pressure() > 0.96F && random.nextInt(6) == 0) {
            Vec3 valve = toWorld(structure.chimneys.get(0).add(0, -0.3, 0), curYaw, curPitch);
            level().addParticle(ParticleTypes.CLOUD, valve.x, valve.y, valve.z, 0, 0.15, 0);
            if (random.nextInt(8) == 0)
                level().playLocalSound(valve.x, valve.y, valve.z, SoundEvents.FIRE_EXTINGUISH, SoundSource.NEUTRAL, 0.3F, 1.6F, false);
        }
    }
}
