package io.github.knap43.township.client;

import com.mojang.blaze3d.platform.NativeImage;
import io.github.knap43.township.Township;
import io.github.knap43.township.appearance.Appearance;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

import java.util.HashMap;
import java.util.Map;

/** Turns appearances into textures, once each. */
public final class SkinFactory {
    private static final Map<String, ResourceLocation> CACHE = new HashMap<>();

    private SkinFactory() {
    }

    public static ResourceLocation texture(Appearance a) {
        return CACHE.computeIfAbsent(a.key(), key -> {
            int[] argb = SkinPainter.paint(a);
            NativeImage image = new NativeImage(64, 64, true);
            for (int y = 0; y < 64; y++) {
                for (int x = 0; x < 64; x++) {
                    int c = argb[y * 64 + x];
                    // NativeImage stores ABGR.
                    int abgr = (c & 0xFF00FF00) | ((c >> 16) & 0xFF) | ((c & 0xFF) << 16);
                    image.setPixelRGBA(x, y, abgr);
                }
            }
            ResourceLocation id = Township.id("skin/" + key.toLowerCase());
            Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(image));
            return id;
        });
    }
}
