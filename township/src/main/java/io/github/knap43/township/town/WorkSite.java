package io.github.knap43.township.town;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/** A marked-out area where gatherers work. */
public final class WorkSite {
    public final int id;
    public final SiteType type;
    public final BlockPos min, max;

    public WorkSite(int id, SiteType type, BlockPos a, BlockPos b) {
        this.id = id;
        this.type = type;
        this.min = new BlockPos(Math.min(a.getX(), b.getX()), Math.min(a.getY(), b.getY()), Math.min(a.getZ(), b.getZ()));
        this.max = new BlockPos(Math.max(a.getX(), b.getX()), Math.max(a.getY(), b.getY()), Math.max(a.getZ(), b.getZ()));
    }

    public BoundingBox volume() {
        return type.workVolume(min, max);
    }

    public BlockPos center() {
        return new BlockPos((min.getX() + max.getX()) / 2, max.getY(), (min.getZ() + max.getZ()) / 2);
    }

    public String label() {
        return type.label + " #" + id;
    }

    CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("id", id);
        tag.putString("type", type.name());
        tag.putLong("min", min.asLong());
        tag.putLong("max", max.asLong());
        return tag;
    }

    static WorkSite load(CompoundTag tag) {
        SiteType type;
        try {
            type = SiteType.valueOf(tag.getString("type"));
        } catch (IllegalArgumentException e) {
            type = SiteType.FOREST;
        }
        return new WorkSite(tag.getInt("id"), type, BlockPos.of(tag.getLong("min")), BlockPos.of(tag.getLong("max")));
    }
}
