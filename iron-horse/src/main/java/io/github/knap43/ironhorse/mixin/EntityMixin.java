package io.github.knap43.ironhorse.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import io.github.knap43.ironhorse.entity.TrainCar;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.ArrayList;
import java.util.List;

/** Makes railway cars solid: their blocks join what a moving entity bumps into and stands on. */
@Mixin(Entity.class)
public abstract class EntityMixin {
    @ModifyExpressionValue(method = "collide", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;getEntityCollisions(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;)Ljava/util/List;"))
    private List<VoxelShape> ironhorse$carCollisions(List<VoxelShape> shapes) {
        Entity self = (Entity) (Object) this;
        AABB box = self.getBoundingBox();
        // The game asks about the box swept along the move; cars are checked a little more widely.
        List<VoxelShape> cars = TrainCar.collisions(self, box.inflate(Math.max(1.0, self.getDeltaMovement().length() + 0.5)));
        if (cars.isEmpty()) return shapes;
        List<VoxelShape> all = new ArrayList<>(shapes);
        all.addAll(cars);
        return all;
    }
}
