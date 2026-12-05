package io.github.knap43.township.worker;

import io.github.knap43.township.TownshipRegistry;
import io.github.knap43.township.town.TownIndex;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.ItemHandlerHelper;

import java.util.List;

/**
 * Orders given with the Command Baton, and what a player hands a soldier: food for its rations,
 * or a better weapon or piece of armour.
 */
public final class SoldierCommands {
    /** How far the baton's call carries. */
    private static final double CALL = 64;

    private SoldierCommands() {
    }

    /** Whether {@code v} is a soldier of one of {@code player}'s towns. */
    static boolean commands(ServerPlayer player, Villager v) {
        if (!v.hasData(TownshipRegistry.WORKER)) return false;
        WorkerData d = v.getData(TownshipRegistry.WORKER);
        if (!d.hired() || d.job != Job.SOLDIER) return false;
        return player.getUUID().equals(TownIndex.get(player.server).ownerOf(v.level().dimension().location(), d.hall));
    }

    private static List<Villager> soldiers(ServerPlayer player) {
        return player.serverLevel().getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(CALL, 24, CALL),
                v -> v.isAlive() && !v.isBaby() && commands(player, v));
    }

    /** Every soldier of the player's within call comes to the player's side. */
    public static void follow(ServerPlayer player) {
        int n = 0;
        for (Villager v : soldiers(player)) {
            WorkerData d = v.getData(TownshipRegistry.WORKER);
            d.order = SoldierOrder.FOLLOW;
            d.leader = player.getUUID();
            n++;
        }
        report(player, n, "follow");
    }

    /** Every soldier following the player within call holds at {@code pos}. */
    public static void hold(ServerPlayer player, BlockPos pos) {
        int n = 0;
        for (Villager v : soldiers(player)) {
            WorkerData d = v.getData(TownshipRegistry.WORKER);
            if (d.order != SoldierOrder.FOLLOW || !player.getUUID().equals(d.leader)) continue;
            d.order = SoldierOrder.HOLD;
            d.holdAt = pos.immutable();
            n++;
        }
        report(player, n, "hold");
    }

    /** Every soldier of the player's within call, in the field, goes home. */
    public static void home(ServerPlayer player) {
        int n = 0;
        for (Villager v : soldiers(player)) {
            WorkerData d = v.getData(TownshipRegistry.WORKER);
            if (d.order == SoldierOrder.GARRISON) continue;
            d.order = SoldierOrder.HOMEWARD;
            d.leader = null;
            n++;
        }
        report(player, n, "home");
    }

    private static void report(ServerPlayer player, int n, String what) {
        Component text = n == 0 ? Component.translatable("message.township.soldiers_none").withStyle(ChatFormatting.GRAY)
                : Component.translatable("message.township.soldiers_" + what, n);
        player.displayClientMessage(text, true);
        if (n > 0) player.serverLevel().playSound(null, player.blockPosition(), SoundEvents.GOAT_HORN_SOUND_VARIANTS.get(0).value(),
                SoundSource.PLAYERS, 0.5F, 1.2F);
    }

    /**
     * The player uses something on one of their soldiers: the baton sends it out with them or tells it
     * to hold, food goes into its rations, and a better weapon or armour goes on.
     *
     * @return true if that was an order or a gift, and the villager's own response must not follow
     */
    public static boolean interact(ServerPlayer player, Villager v, ItemStack held) {
        if (!commands(player, v)) return false;
        WorkerData d = v.getData(TownshipRegistry.WORKER);
        String name = io.github.knap43.township.appearance.Names.of(v.getUUID());
        if (held.is(TownshipRegistry.COMMAND_BATON.get())) {
            if (d.order == SoldierOrder.FOLLOW && player.getUUID().equals(d.leader)) {
                d.order = SoldierOrder.HOLD;
                d.holdAt = v.blockPosition();
                player.displayClientMessage(Component.translatable("message.township.soldier_holds", name), true);
            } else {
                d.order = SoldierOrder.FOLLOW;
                d.leader = player.getUUID();
                player.displayClientMessage(Component.translatable("message.township.soldier_follows", name), true);
            }
            return true;
        }
        if (Meals.isMeal(held)) {
            ItemStack rest = ItemHandlerHelper.insertItemStacked(d.inventory, held.copy(), false);
            int given = held.getCount() - rest.getCount();
            if (given == 0) return false;
            if (!player.getAbilities().instabuild) held.shrink(given);
            player.displayClientMessage(Component.translatable("message.township.soldier_rations", name, Meals.carried(d)), true);
            return true;
        }
        if (GuardGear.isUpgrade(v, held)) {
            EquipmentSlot slot = GuardGear.slotOf(held);
            ItemStack old = v.getItemBySlot(slot);
            v.setItemSlot(slot, held.copyWithCount(1));
            v.setDropChance(slot, 2.0F);
            if (!player.getAbilities().instabuild) held.shrink(1);
            if (!old.isEmpty() && !player.getInventory().add(old)) player.drop(old, false);
            ServerLevel level = player.serverLevel();
            level.playSound(null, v.blockPosition(), SoundEvents.ARMOR_EQUIP_IRON.value(), SoundSource.NEUTRAL, 0.8F, 1.0F);
            return true;
        }
        return false;
    }
}
