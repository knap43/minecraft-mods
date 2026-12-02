package io.github.knap43.township.mixin.client;

import io.github.knap43.township.client.ClientLooks;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.resources.PlayerSkin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Swaps in the skin made in the character creator, keeping the player's cape. */
@Mixin(AbstractClientPlayer.class)
abstract class AbstractClientPlayerMixin {
    @Inject(method = "getSkin", at = @At("RETURN"), cancellable = true)
    private void township$characterSkin(CallbackInfoReturnable<PlayerSkin> cir) {
        PlayerSkin custom = ClientLooks.skinFor((AbstractClientPlayer) (Object) this, cir.getReturnValue());
        if (custom != null) cir.setReturnValue(custom);
    }
}
