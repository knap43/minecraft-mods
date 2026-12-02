package io.github.knap43.township.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import io.github.knap43.township.worker.WorkerAI;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.npc.Villager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** While a hired villager is at work, its own brain stands aside and the worker AI drives it. */
@Mixin(Villager.class)
abstract class VillagerMixin {
    @WrapWithCondition(method = "customServerAiStep", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/ai/Brain;tick(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/LivingEntity;)V"))
    private boolean township$work(Brain<?> brain, ServerLevel level, LivingEntity entity) {
        return !WorkerAI.tick((Villager) (Object) this, level);
    }
}
