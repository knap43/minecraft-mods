package io.github.knap43.township.town;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/** Kinds of work site a player can mark out with the survey rod. */
public enum SiteType {
    FOREST("Forest", 2, 32, 3),
    QUARRY("Quarry", 0, 0, 0),
    FARM("Farm field", 2, 2, 0),
    PASTURE("Pasture", 2, 4, 0),
    FISHERY("Fishing spot", 3, 2, 0);

    public final String label;
    private final int below, above, around;

    SiteType(String label, int below, int above, int around) {
        this.label = label;
        this.below = below;
        this.above = above;
        this.around = around;
    }

    /**
     * The volume workers search: the marked area, stretched up and down to suit the work. A forest
     * also reaches a few blocks past its edges, so trees standing on the line are not missed.
     */
    public BoundingBox workVolume(BlockPos min, BlockPos max) {
        return new BoundingBox(min.getX() - around, min.getY() - below, min.getZ() - around,
                max.getX() + around, max.getY() + above, max.getZ() + around);
    }

    public static SiteType byIndex(int i) {
        SiteType[] v = values();
        return v[Math.floorMod(i, v.length)];
    }
}
