package io.github.knap43.ironhorse.client;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

/** The player at this computer, whom a car carries along on the client side. */
public final class ClientCarry {
    private ClientCarry() {
    }

    @Nullable
    public static Player localPlayer() {
        return Minecraft.getInstance().player;
    }
}
