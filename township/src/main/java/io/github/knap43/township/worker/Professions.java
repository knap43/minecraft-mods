package io.github.knap43.township.worker;

import io.github.knap43.township.Township;
import io.github.knap43.township.network.TownshipNetwork;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerData;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.item.trading.MerchantOffers;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * A hired villager works for the town, not at a workstation: its vanilla profession, level,
 * experience and trades are set aside while it is hired, and given back unchanged when it is let
 * go. Meanwhile it is an unemployed villager with nothing to trade, kept from taking up a job.
 */
public final class Professions {
    private Professions() {
    }

    /** Sets the profession aside, once; afterwards keeps the villager from claiming a new one. */
    static void hold(Villager villager, WorkerData data, ServerLevel level) {
        boolean employed = villager.getVillagerData().getProfession() != VillagerProfession.NONE;
        if (data.heldProfession == null) {
            CompoundTag held = new CompoundTag();
            RegistryOps<Tag> ops = level.registryAccess().createSerializationContext(NbtOps.INSTANCE);
            VillagerData.CODEC.encodeStart(ops, villager.getVillagerData()).ifSuccess(t -> held.put("data", t));
            MerchantOffers.CODEC.encodeStart(ops, villager.getOffers()).ifSuccess(t -> held.put("offers", t));
            held.putInt("xp", villager.getVillagerXp());
            data.heldProfession = held;
            employed = true;
        }
        boolean jobSite = villager.getBrain().hasMemoryValue(MemoryModuleType.JOB_SITE)
                || villager.getBrain().hasMemoryValue(MemoryModuleType.POTENTIAL_JOB_SITE);
        if (!employed && !jobSite) return;
        // Give the workstation back for other villagers, and forget about taking one up.
        villager.releasePoi(MemoryModuleType.JOB_SITE);
        villager.releasePoi(MemoryModuleType.POTENTIAL_JOB_SITE);
        villager.getBrain().eraseMemory(MemoryModuleType.JOB_SITE);
        villager.getBrain().eraseMemory(MemoryModuleType.POTENTIAL_JOB_SITE);
        if (employed) {
            villager.setVillagerData(villager.getVillagerData().setProfession(VillagerProfession.NONE).setLevel(1));
            villager.setOffers(new MerchantOffers());
            villager.setVillagerXp(0);
        }
    }

    /** Gives a let-go villager its own profession, level, experience and trades back. */
    static void restore(Villager villager, WorkerData data, ServerLevel level) {
        CompoundTag held = data.heldProfession;
        data.heldProfession = null;
        if (held == null) return;
        RegistryOps<Tag> ops = level.registryAccess().createSerializationContext(NbtOps.INSTANCE);
        VillagerData own = VillagerData.CODEC.parse(ops, held.get("data")).resultOrPartial(Township.LOG::warn).orElse(null);
        if (own != null) {
            // The villager keeps the type it has now, in case it has moved to another biome meanwhile.
            villager.setVillagerData(villager.getVillagerData().setProfession(own.getProfession()).setLevel(own.getLevel()));
        }
        if (held.contains("offers")) {
            MerchantOffers.CODEC.parse(ops, held.get("offers")).resultOrPartial(Township.LOG::warn).ifPresent(villager::setOffers);
        }
        villager.setVillagerXp(held.getInt("xp"));
    }

    /** Tells watching players what the worker wears, whenever that changes. */
    static void sendOutfit(Villager villager, WorkerData data) {
        String outfit = data.job.outfit;
        if (outfit.equals(data.sentOutfit)) return;
        data.sentOutfit = outfit;
        PacketDistributor.sendToPlayersTrackingEntity(villager, new TownshipNetwork.WorkerOutfit(villager.getUUID(), outfit));
    }

    /** For a player who has just come within sight of a villager. */
    public static void sendOutfitTo(ServerPlayer player, Villager villager) {
        if (!villager.hasData(io.github.knap43.township.TownshipRegistry.WORKER)) return;
        WorkerData data = villager.getData(io.github.knap43.township.TownshipRegistry.WORKER);
        if (data.hired()) PacketDistributor.sendToPlayer(player, new TownshipNetwork.WorkerOutfit(villager.getUUID(), data.job.outfit));
    }
}
