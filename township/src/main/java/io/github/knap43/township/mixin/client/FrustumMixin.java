package io.github.knap43.township.mixin.client;

import io.github.knap43.township.client.PlannerScreen;
import net.minecraft.client.renderer.culling.Frustum;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Vanilla backs the frustum away from the camera until the blocks around it fit. Without
 * perspective, backing away never widens the view, so in the town planner it would never end.
 */
@Mixin(Frustum.class)
public abstract class FrustumMixin {
    @Inject(method = "offsetToFullyIncludeCameraCube", at = @At("HEAD"), cancellable = true)
    private void township$orthographic(int offset, CallbackInfoReturnable<Frustum> cir) {
        if (PlannerScreen.current() != null) cir.setReturnValue((Frustum) (Object) this);
    }
}
