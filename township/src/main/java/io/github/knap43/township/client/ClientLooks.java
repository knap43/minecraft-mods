package io.github.knap43.township.client;

import io.github.knap43.township.appearance.Appearance;
import io.github.knap43.township.appearance.VillagerLooks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.npc.Villager;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Client-side record of everyone's looks. */
public final class ClientLooks {
    private record Look(boolean enabled, Appearance appearance) {
    }

    private record VillagerKey(UUID uuid, String profession) {
    }

    private static final Map<UUID, Look> PLAYERS = new HashMap<>();
    private static final Map<VillagerKey, Appearance> VILLAGERS = new HashMap<>();

    /** The look being edited in the character creator, shown on the local player meanwhile. */
    @Nullable
    static Appearance editing;

    private ClientLooks() {
    }

    static void setPlayer(UUID uuid, boolean enabled, Appearance appearance) {
        PLAYERS.put(uuid, new Look(enabled, appearance));
    }

    public static Appearance villager(Villager v) {
        String profession = BuiltInRegistries.VILLAGER_PROFESSION.getKey(v.getVillagerData().getProfession()).getPath();
        return VILLAGERS.computeIfAbsent(new VillagerKey(v.getUUID(), profession), k -> VillagerLooks.of(k.uuid, k.profession));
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
        return new PlayerSkin(SkinFactory.texture(a), null, original.capeTexture(), original.elytraTexture(),
                a.slim() ? PlayerSkin.Model.SLIM : PlayerSkin.Model.WIDE, false);
    }
}
