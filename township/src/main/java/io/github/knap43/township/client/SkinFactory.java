package io.github.knap43.township.client;

import com.mojang.blaze3d.platform.NativeImage;
import io.github.knap43.township.Township;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

/** Turns painted skins into textures, once each. */
public final class SkinFactory {
    private static final Map<String, ResourceLocation> CACHE = new HashMap<>();
    private static int counter;

    private SkinFactory() {
    }

    /** The texture for {@code key}, painting it with {@code painter} the first time. */
    public static ResourceLocation texture(String key, Supplier<int[]> painter) {
        ResourceLocation cached = CACHE.get(key);
        if (cached != null) return cached;
        int[] argb = painter.get();
        SkinEyes.apply(argb);
        NativeImage image = new NativeImage(64, 64, true);
        for (int y = 0; y < 64; y++) {
            for (int x = 0; x < 64; x++) {
                int c = argb[y * 64 + x];
                // NativeImage stores ABGR.
                image.setPixelRGBA(x, y, (c & 0xFF00FF00) | ((c >> 16) & 0xFF) | ((c & 0xFF) << 16));
            }
        }
        ResourceLocation id = Township.id("skin/" + counter++);
        Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(image));
        CACHE.put(key, id);
        return id;
    }

    /** Drops every painted texture, e.g. after the resource packs change. */
    static void clear() {
        for (ResourceLocation id : CACHE.values()) Minecraft.getInstance().getTextureManager().release(id);
        CACHE.clear();
    }
}
