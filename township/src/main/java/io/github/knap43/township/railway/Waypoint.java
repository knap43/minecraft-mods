package io.github.knap43.township.railway;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;

/** A point a railway passes through, on the track bed, and the level heading it runs in there. */
public record Waypoint(double x, double y, double z, double dx, double dz) {
    public Vec3 pos() {
        return new Vec3(x, y, z);
    }

    public Vec3 dir() {
        return new Vec3(dx, 0, dz);
    }

    CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putDouble("x", x);
        t.putDouble("y", y);
        t.putDouble("z", z);
        t.putDouble("dx", dx);
        t.putDouble("dz", dz);
        return t;
    }

    static Waypoint load(CompoundTag t) {
        return new Waypoint(t.getDouble("x"), t.getDouble("y"), t.getDouble("z"), t.getDouble("dx"), t.getDouble("dz"));
    }
}
