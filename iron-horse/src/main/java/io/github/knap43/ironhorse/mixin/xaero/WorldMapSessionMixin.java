package io.github.knap43.ironhorse.mixin.xaero;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.knap43.ironhorse.client.xaero.RailHighlighter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import xaero.map.WorldMapSession;
import xaero.map.highlight.HighlighterRegistry;

/** Adds Iron Horse's railways to the highlighters Xaero's World Map draws, as it sets up a map session. */
@Mixin(value = WorldMapSession.class, remap = false)
abstract class WorldMapSessionMixin {
    @WrapOperation(method = "init", at = @At(value = "INVOKE", target = "Lxaero/map/highlight/HighlighterRegistry;end()V"))
    private void ironhorse$addRails(HighlighterRegistry registry, Operation<Void> original) {
        registry.register(new RailHighlighter());
        original.call(registry);
    }
}
