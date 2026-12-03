package io.github.knap43.township.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import io.github.knap43.township.worker.WorkerAI;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * While a hired villager is at work, its own brain stands aside and the worker AI drives it.
 * Villagers also get their arm swing animated: vanilla only advances it for players and monsters,
 * so a working villager's swings with pickaxe, axe or hoe would otherwise freeze on the first frame.
 */
@Mixin(Villager.class)
abstract class VillagerMixin extends AbstractVillager {
    protected VillagerMixin(EntityType<? extends AbstractVillager> type, Level level) {
        super(type, level);
    }

    @Inject(method = "tick", at = @At("HEAD"))
    private void township$swing(CallbackInfo ci) {
        this.updateSwingTime();
    }

    @WrapWithCondition(method = "customServerAiStep", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/ai/Brain;tick(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/LivingEntity;)V"))
    private boolean township$work(Brain<?> brain, ServerLevel level, LivingEntity entity) {
        return !WorkerAI.tick((Villager) (Object) this, level);
    }
}
