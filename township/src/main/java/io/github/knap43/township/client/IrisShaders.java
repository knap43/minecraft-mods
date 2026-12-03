package io.github.knap43.township.client;

import net.neoforged.fml.ModList;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Method;

/**
 * Turns Iris shaders off while an isometric view is up, and back on afterwards. Shader packs
 * rebuild positions assuming a perspective camera, so an orthographic view comes out smeared into
 * a tunnel. Iris is optional and reached through its public API by reflection.
 */
final class IrisShaders {
    private static final Logger LOG = LoggerFactory.getLogger(IrisShaders.class);
    private static boolean looked;
    private static Object api;
    private static Method inUse, config, setEnabled;
    /** True while shaders are off because of us. */
    private static boolean suspended;

    private IrisShaders() {
    }

    /** Suspends shaders when {@code isometric} is true, and restores them once it is false again. */
    static void isometric(boolean isometric) {
        if (isometric == suspended || !find()) return;
        try {
            if (isometric) {
                if (!(boolean) inUse.invoke(api)) return;
                suspended = true;
                setEnabled.invoke(config.invoke(api), false);
            } else {
                suspended = false;
                setEnabled.invoke(config.invoke(api), true);
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            LOG.warn("Could not switch Iris shaders", e);
        }
    }

    private static boolean find() {
        if (!looked) {
            looked = true;
            if (!ModList.get().isLoaded("iris")) return false;
            try {
                Class<?> c = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
                api = c.getMethod("getInstance").invoke(null);
                inUse = c.getMethod("isShaderPackInUse");
                config = c.getMethod("getConfig");
                setEnabled = Class.forName("net.irisshaders.iris.api.v0.IrisApiConfig")
                        .getMethod("setShadersEnabledAndApply", boolean.class);
            } catch (ReflectiveOperationException | RuntimeException e) {
                LOG.warn("Iris is installed but its API could not be found", e);
                api = null;
            }
        }
        return api != null;
    }
}
