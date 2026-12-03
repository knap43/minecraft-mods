package io.github.knap43.township.mixin.client;

import io.github.knap43.township.client.PlannerScreen;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Clouds and rain would hang between the town planner's camera and the town. */
@Mixin(LevelRenderer.class)
public abstract class LevelRendererMixin {
    @Inject(method = {"renderClouds", "renderSnowAndRain"}, at = @At("HEAD"), cancellable = true)
    private void township$clearSkies(CallbackInfo ci) {
        if (PlannerScreen.current() != null) ci.cancel();
    }
}
