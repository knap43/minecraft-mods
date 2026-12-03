package io.github.knap43.township.mixin.client;

import io.github.knap43.township.client.PlannerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Sodium skips the faces of a chunk that point away from the camera's position. In an isometric
 * view the camera sits in the middle of the picture and looks along a direction instead, so every
 * block between it and the viewer would lose its near faces and show through. Sodium is optional:
 * without it this mixin is never applied.
 */
@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.render.chunk.DefaultChunkRenderer", remap = false)
public abstract class SodiumFaceCullingMixin {
    @Unique
    private static int township$allFaces = -1;

    @Inject(method = "getVisibleFaces", at = @At("HEAD"), cancellable = true, require = 0)
    private static void township$isometric(int originX, int originY, int originZ, int chunkX, int chunkY, int chunkZ,
                                           CallbackInfoReturnable<Integer> cir) {
        if (!(PlannerScreen.current() != null)) return;
        if (township$allFaces < 0) {
            try {
                township$allFaces = Class.forName("net.caffeinemc.mods.sodium.client.model.quad.properties.ModelQuadFacing")
                        .getField("ALL").getInt(null);
            } catch (ReflectiveOperationException | RuntimeException e) {
                township$allFaces = 0;
            }
        }
        if (township$allFaces > 0) cir.setReturnValue(township$allFaces);
    }
}
