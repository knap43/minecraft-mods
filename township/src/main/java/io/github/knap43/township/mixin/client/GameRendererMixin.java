package io.github.knap43.township.mixin.client;

import io.github.knap43.township.client.PlannerScreen;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The town planner draws the world without perspective, and without bobbing or a hand in view. */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    @Inject(method = "getProjectionMatrix", at = @At("HEAD"), cancellable = true)
    private void township$orthographic(double fov, CallbackInfoReturnable<Matrix4f> cir) {
        PlannerScreen planner = PlannerScreen.current();
        if (planner != null) cir.setReturnValue(planner.projection());
    }

    @Inject(method = {"bobView", "bobHurt", "renderItemInHand"}, at = @At("HEAD"), cancellable = true)
    private void township$still(CallbackInfo ci) {
        if (PlannerScreen.current() != null) ci.cancel();
    }
}
