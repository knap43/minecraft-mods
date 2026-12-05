package io.github.knap43.township;

import io.github.knap43.township.appearance.PlayerLook;
import io.github.knap43.township.network.TownshipNetwork;
import io.github.knap43.township.worker.GuardJob;
import io.github.knap43.township.worker.Job;
import io.github.knap43.township.worker.WorkerData;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.commands.Commands;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.network.PacketDistributor;

public final class ServerEvents {
    private ServerEvents() {
    }

    /** Orders and gifts for a player's own soldiers, given by using something on them. */
    @SubscribeEvent
    public static void onInteract(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteract event) {
        if (!(event.getEntity() instanceof ServerPlayer player)
                || !(event.getTarget() instanceof net.minecraft.world.entity.npc.Villager villager)) return;
        if (io.github.knap43.township.worker.SoldierCommands.interact(player, villager, event.getItemStack())) {
            event.setCanceled(true);
            event.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS);
        }
    }

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        Township.LOG.info("Loaded {} blueprints", io.github.knap43.township.blueprint.Blueprints.all().size());
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        PacketDistributor.sendToAllPlayers(TownshipNetwork.syncOf(player));
        for (ServerPlayer other : player.server.getPlayerList().getPlayers()) {
            if (other != player) PacketDistributor.sendToPlayer(player, TownshipNetwork.syncOf(other));
        }
        io.github.knap43.township.town.TownIndex.get(player.server).sendTo(player);
        PlayerLook look = player.getData(TownshipRegistry.PLAYER_LOOK);
        if (!look.chosen) {
            player.setData(TownshipRegistry.PLAYER_LOOK, look);
            PacketDistributor.sendToPlayer(player, new TownshipNetwork.OpenCreator(true, look.appearance));
        }
    }

    /** Players who come within sight of a hired villager learn which job's clothes it wears. */
    @SubscribeEvent
    public static void onStartTracking(PlayerEvent.StartTracking event) {
        if (event.getTarget() instanceof Villager v && event.getEntity() instanceof ServerPlayer player) {
            io.github.knap43.township.worker.Professions.sendOutfitTo(player, v);
        }
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) PacketDistributor.sendToAllPlayers(TownshipNetwork.syncOf(player));
    }

    /**
     * A struck villager raises the alarm for the guards. Miners shrug off falls into their pit,
     * blocks shifting onto them and flooded tunnels.
     */
    @SubscribeEvent
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (!(event.getEntity() instanceof Villager v) || v.level().isClientSide) return;
        GuardJob.alarm((net.minecraft.server.level.ServerLevel) v.level(), v, event.getSource().getEntity());
        if (!v.hasData(TownshipRegistry.WORKER)) return;
        WorkerData d = v.getData(TownshipRegistry.WORKER);
        if (!d.hired() || d.job != Job.MINER) return;
        if (event.getSource().is(DamageTypeTags.IS_FALL) || event.getSource().is(DamageTypeTags.IS_DROWNING)
                || event.getSource().is(DamageTypes.IN_WALL)) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof Villager v && !v.level().isClientSide && v.hasData(TownshipRegistry.WORKER)) {
            WorkerData d = v.getData(TownshipRegistry.WORKER);
            for (int i = 0; i < d.inventory.getSlots(); i++) {
                ItemStack s = d.inventory.getStackInSlot(i);
                if (!s.isEmpty()) v.spawnAtLocation(s.copy());
                d.inventory.setStackInSlot(i, ItemStack.EMPTY);
            }
        }
    }

    @SubscribeEvent
    public static void onCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("township")
                .then(Commands.literal("appearance").executes(ctx -> {
                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                    PlayerLook look = player.getData(TownshipRegistry.PLAYER_LOOK);
                    PacketDistributor.sendToPlayer(player, new TownshipNetwork.OpenCreator(false, look.appearance));
                    return 1;
                })));
    }
}
