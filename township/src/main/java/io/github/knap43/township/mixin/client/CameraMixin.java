package io.github.knap43.township.mixin.client;

import io.github.knap43.township.client.PlannerScreen;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** While the town planner is open, the camera hangs over the town at the isometric angle. */
@Mixin(Camera.class)
public abstract class CameraMixin {
    @Shadow
    private boolean detached;

    @Shadow
    protected abstract void setRotation(float yRot, float xRot);

    @Shadow
    protected abstract void setPosition(Vec3 pos);

    @Inject(method = "setup", at = @At("TAIL"))
    private void township$planner(BlockGetter level, Entity entity, boolean detached, boolean mirrored, float partialTick,
                                  CallbackInfo ci) {
        PlannerScreen planner = PlannerScreen.current();
        if (planner == null) return;
        planner.animate();
        setRotation(planner.yaw(), PlannerScreen.PITCH);
        setPosition(planner.focus());
        this.detached = true;
    }
}
