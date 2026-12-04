package io.github.knap43.ironhorse.entity;

import net.minecraft.nbt.CompoundTag;

/**
 * What a train needs to know of one of its cars: how long it is, where its two bogies are, and how heavy it is.
 * The bogies are given as distances in from the car's front and rear ends, as the car itself faces.
 */
public record CarSpec(double length, double bogieFront, double bogieRear, double mass) {
    /** Space between the bodies of neighbouring cars, taken up by couplers. */
    public static final double GAP = 1.0;

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putDouble("length", length);
        t.putDouble("bogieFront", bogieFront);
        t.putDouble("bogieRear", bogieRear);
        t.putDouble("mass", mass);
        return t;
    }

    public static CarSpec load(CompoundTag t) {
        return new CarSpec(t.getDouble("length"), t.getDouble("bogieFront"), t.getDouble("bogieRear"), t.getDouble("mass"));
    }
}
