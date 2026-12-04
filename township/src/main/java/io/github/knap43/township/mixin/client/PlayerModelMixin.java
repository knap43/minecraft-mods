package io.github.knap43.township.mixin.client;

import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Iterator;

/**
 * Keeps hair, hats and clothing on the limbs they cover. Vanilla copies each limb's pose onto its
 * outer layer while setting up the animation, but animation packs such as Fresh Moves (through
 * Entity Model Features) move the limbs later, while the model is drawn, and leave the outer
 * layers behind. Each outer layer is drawn after its limb, so it takes the limb's pose right
 * before it is drawn: after any animation has run.
 */
@Mixin(PlayerModel.class)
public abstract class PlayerModelMixin {
    @Inject(method = "bodyParts", at = @At("RETURN"), cancellable = true)
    private void township$followLimbs(CallbackInfoReturnable<Iterable<ModelPart>> cir) {
        Iterable<ModelPart> parts = cir.getReturnValue();
        PlayerModel<?> model = (PlayerModel<?>) (Object) this;
        cir.setReturnValue(() -> new Iterator<>() {
            private final Iterator<ModelPart> inner = parts.iterator();

            @Override
            public boolean hasNext() {
                return inner.hasNext();
            }

            @Override
            public ModelPart next() {
                ModelPart part = inner.next();
                ModelPart limb = part == model.hat ? model.head
                        : part == model.jacket ? model.body
                        : part == model.leftSleeve ? model.leftArm
                        : part == model.rightSleeve ? model.rightArm
                        : part == model.leftPants ? model.leftLeg
                        : part == model.rightPants ? model.rightLeg
                        : null;
                if (limb != null) part.copyFrom(limb);
                return part;
            }
        });
    }
}
