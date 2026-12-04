package io.github.knap43.ironhorse.mixin;

import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Lets a car tell the server that a player standing on it is not flying. */
@Mixin(ServerGamePacketListenerImpl.class)
public interface ServerGamePacketListenerAccess {
    @Accessor("aboveGroundTickCount")
    void ironhorse$setAboveGroundTickCount(int ticks);
}
