package io.github.knap43.township.town;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/** Kinds of work site a player can mark out with the survey rod. */
public enum SiteType {
    FOREST("Forest", 2, 32),
    QUARRY("Quarry", 0, 0),
    FARM("Farm field", 2, 2),
    PASTURE("Pasture", 2, 4),
    FISHERY("Fishing spot", 3, 2);

    public final String label;
    private final int below, above;

    SiteType(String label, int below, int above) {
        this.label = label;
        this.below = below;
        this.above = above;
    }

    /** The volume workers search: the marked area, stretched up and down to suit the work. */
    public BoundingBox workVolume(BlockPos min, BlockPos max) {
        return new BoundingBox(min.getX(), min.getY() - below, min.getZ(), max.getX(), max.getY() + above, max.getZ());
    }

    public static SiteType byIndex(int i) {
        SiteType[] v = values();
        return v[Math.floorMod(i, v.length)];
    }
}
