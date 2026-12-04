package io.github.knap43.ironhorse.entity;

import net.minecraft.world.phys.Vec3;

/** The kinds of railway car, with their sizes along and across the track. */
public enum CarKind {
    LOCOMOTIVE("locomotive", 11.0, 3.0, 4.6, 3.0, 1, 2),
    TENDER("tender", 7.0, 3.0, 3.4, 2.0, 0, 10),
    PASSENGER("passenger_car", 12.0, 3.2, 4.4, 1.5, 8, 0),
    FREIGHT("freight_car", 10.0, 3.2, 4.2, 1.5, 0, 27);

    /** Space between the bodies of neighbouring cars, taken up by couplers. */
    public static final double GAP = 1.0;

    public final String id;
    public final double length;
    public final double width;
    public final double height;
    /** Relative weight, for acceleration. */
    public final double mass;
    public final int seats;
    public final int slots;

    CarKind(String id, double length, double width, double height, double mass, int seats, int slots) {
        this.id = id;
        this.length = length;
        this.width = width;
        this.height = height;
        this.mass = mass;
        this.seats = seats;
        this.slots = slots;
    }

    /** Distance from the car's middle to each of its bogies (or wheel groups). */
    public double bogieOffset() {
        return this == LOCOMOTIVE ? 3.0 : length * 0.34;
    }

    /** Where seat {@code i} is, in car space: x across (left positive), y up from the rails, z along (forward positive). */
    public Vec3 seat(int i) {
        return switch (this) {
            case LOCOMOTIVE -> new Vec3(0.9, 1.35, -3.0);
            case PASSENGER -> {
                double z = -3.9 + (i / 2) * 2.6;
                double x = (i % 2 == 0) ? 0.85 : -0.85;
                yield new Vec3(x, 1.0, z);
            }
            default -> new Vec3(0, 3.5, 0);
        };
    }

    public static CarKind byId(String id) {
        for (CarKind k : values()) if (k.id.equals(id)) return k;
        return FREIGHT;
    }
}
