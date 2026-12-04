package io.github.knap43.township.client;

import io.github.knap43.township.appearance.Appearance;
import io.github.knap43.township.appearance.VillagerLooks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.npc.Villager;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Client-side record of everyone's looks, and the choice between skins built from an MCA skin
 * pack (when one is loaded) and Township's own generated skins.
 */
public final class ClientLooks {
    /** A ready texture and the arm width it was drawn for. */
    public record Skin(ResourceLocation texture, boolean slim) {
    }

    private record Look(boolean enabled, Appearance appearance) {
    }

    private static final Map<UUID, Look> PLAYERS = new HashMap<>();

    /** The look being edited in the character creator, shown on the local player meanwhile. */
    @Nullable
    static Appearance editing;

    private ClientLooks() {
    }

    static void setPlayer(UUID uuid, boolean enabled, Appearance appearance) {
        PLAYERS.put(uuid, new Look(enabled, appearance));
    }

    public static boolean usingPack() {
        return McaPack.INSTANCE.available();
    }

    /** Hired villagers' Township jobs, as the server tells us: they dress for them. */
    private static final java.util.Map<UUID, io.github.knap43.township.worker.Job> JOBS = new java.util.concurrent.ConcurrentHashMap<>();

    static void setJob(UUID villager, String job) {
        try {
            JOBS.put(villager, io.github.knap43.township.worker.Job.valueOf(job));
        } catch (IllegalArgumentException e) {
            JOBS.remove(villager);
        }
    }

    /** The Township job of a hired villager, or null if it is not hired. */
    @org.jetbrains.annotations.Nullable
    public static io.github.knap43.township.worker.Job job(UUID villager) {
        return JOBS.get(villager);
    }

    public static String profession(Villager v) {
        var job = JOBS.get(v.getUUID());
        return job != null ? job.outfit : BuiltInRegistries.VILLAGER_PROFESSION.getKey(v.getVillagerData().getProfession()).getPath();
    }

    public static Skin villager(Villager v) {
        return villager(v.getUUID(), profession(v), v.isBaby());
    }

    public static Skin villager(UUID uuid, String profession, boolean young) {
        if (usingPack()) {
            String key = "mca:" + McaPack.INSTANCE.generation() + ":" + uuid + ":" + profession + ":" + young;
            return new Skin(SkinFactory.texture(key, () -> PackSkins.villager(uuid, profession, young)), false);
        }
        Appearance a = VillagerLooks.of(uuid, profession);
        return new Skin(SkinFactory.texture("gen:" + a.key(), () -> SkinPainter.paint(a)), a.slim());
    }

    public static Skin player(Appearance a) {
        if (usingPack()) {
            String key = "mcap:" + McaPack.INSTANCE.generation() + ":" + a.key();
            return new Skin(SkinFactory.texture(key, () -> PackSkins.player(a)), false);
        }
        return new Skin(SkinFactory.texture("gen:" + a.key(), () -> SkinPainter.paint(a)), a.slim());
    }

    @Nullable
    public static PlayerSkin skinFor(AbstractClientPlayer player, PlayerSkin original) {
        Appearance a = null;
        if (editing != null && Minecraft.getInstance().player != null && player.getUUID().equals(Minecraft.getInstance().player.getUUID())) {
            a = editing;
        } else {
            Look look = PLAYERS.get(player.getUUID());
            if (look != null && look.enabled) a = look.appearance;
        }
        if (a == null) return null;
        Skin skin = player(a);
        return new PlayerSkin(skin.texture(), null, original.capeTexture(), original.elytraTexture(),
                skin.slim() ? PlayerSkin.Model.SLIM : PlayerSkin.Model.WIDE, false);
    }
}
