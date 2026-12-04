package io.github.knap43.ironhorse;

import io.github.knap43.ironhorse.entity.TrainCar;
import io.github.knap43.ironhorse.network.IHNetwork;
import io.github.knap43.ironhorse.track.TrackData;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

@Mod(IronHorse.MOD_ID)
public final class IronHorse {
    public static final String MOD_ID = "ironhorse";
    public static final TagKey<Item> FUEL = ItemTags.create(id("locomotive_fuel"));
    public static final ResourceKey<DamageType> TRAIN_DAMAGE = ResourceKey.create(Registries.DAMAGE_TYPE, id("train"));

    public IronHorse(IEventBus modBus) {
        IHRegistry.register(modBus);
        modBus.addListener(IHNetwork::register);
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> {
            for (ServerLevel level : e.getServer().getAllLevels()) TrackData.get(level).flushSync(level);
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e) -> sync(e.getEntity()));
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerChangedDimensionEvent e) -> sync(e.getEntity()));
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerRespawnEvent e) -> sync(e.getEntity()));
        NeoForge.EVENT_BUS.addListener((LevelEvent.Unload e) -> {
            if (e.getLevel() instanceof net.minecraft.world.level.Level l) TrainCar.forgetLevel(l);
        });
    }

    private static void sync(net.minecraft.world.entity.player.Player player) {
        if (player instanceof ServerPlayer sp && sp.level() instanceof ServerLevel sl) TrackData.get(sl).sendTo(sp);
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }
}
