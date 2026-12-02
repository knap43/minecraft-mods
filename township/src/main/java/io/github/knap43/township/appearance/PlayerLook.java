package io.github.knap43.township.appearance;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.neoforge.common.util.INBTSerializable;
import org.jetbrains.annotations.UnknownNullability;

import java.util.Random;

/** A player's chosen look, stored on the player and copied across deaths. */
public final class PlayerLook implements INBTSerializable<CompoundTag> {
    /** True once the player has been through the character creator. */
    public boolean chosen;
    /** False keeps the player's own Minecraft skin. */
    public boolean enabled;
    public Appearance appearance = Appearance.random(new Random(), null);

    @Override
    public @UnknownNullability CompoundTag serializeNBT(HolderLookup.Provider provider) {
        CompoundTag tag = new CompoundTag();
        tag.putBoolean("chosen", chosen);
        tag.putBoolean("enabled", enabled);
        tag.put("appearance", appearance.save());
        return tag;
    }

    @Override
    public void deserializeNBT(HolderLookup.Provider provider, CompoundTag tag) {
        chosen = tag.getBoolean("chosen");
        enabled = tag.getBoolean("enabled");
        appearance = Appearance.load(tag.getCompound("appearance"));
    }
}
