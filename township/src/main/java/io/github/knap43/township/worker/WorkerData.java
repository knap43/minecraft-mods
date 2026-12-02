package io.github.knap43.township.worker;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.neoforge.common.util.INBTSerializable;
import net.neoforged.neoforge.items.ItemStackHandler;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.UnknownNullability;

/** Stored on a hired villager: the town it works for, its job and its satchel. */
public final class WorkerData implements INBTSerializable<CompoundTag> {
    @Nullable
    public BlockPos hall;
    public Job job = Job.NONE;
    public int site = -1;
    public final ItemStackHandler inventory = new ItemStackHandler(12);

    // Not saved: rebuilt as the worker goes about its day.
    public String status = "Getting ready";
    boolean controlling;
    @Nullable
    JobBehavior behavior;
    @Nullable
    Job behaviorJob;
    @Nullable
    WorkContext context;
    long dangerUntil;

    public boolean hired() {
        return hall != null;
    }

    @Override
    public @UnknownNullability CompoundTag serializeNBT(HolderLookup.Provider provider) {
        CompoundTag tag = new CompoundTag();
        if (hall != null) tag.putLong("hall", hall.asLong());
        tag.putString("job", job.name());
        tag.putInt("site", site);
        tag.put("inventory", inventory.serializeNBT(provider));
        return tag;
    }

    @Override
    public void deserializeNBT(HolderLookup.Provider provider, CompoundTag tag) {
        hall = tag.contains("hall") ? BlockPos.of(tag.getLong("hall")) : null;
        try {
            job = Job.valueOf(tag.getString("job"));
        } catch (IllegalArgumentException e) {
            job = Job.NONE;
        }
        site = tag.contains("site") ? tag.getInt("site") : -1;
        inventory.deserializeNBT(provider, tag.getCompound("inventory"));
    }
}
