package io.github.knap43.ironhorse.mixin;

import io.github.knap43.ironhorse.entity.TrainCar;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Ladders, vines and scaffolding on railway cars can be climbed. */
@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin {
    @Inject(method = "onClimbable", at = @At("RETURN"), cancellable = true)
    private void ironhorse$carLadders(CallbackInfoReturnable<Boolean> cir) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (!cir.getReturnValueZ() && !self.isSpectator() && TrainCar.climbing(self)) cir.setReturnValue(true);
    }
}
