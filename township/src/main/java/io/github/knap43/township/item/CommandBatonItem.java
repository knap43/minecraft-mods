package io.github.knap43.township.item;

import io.github.knap43.township.worker.SoldierCommands;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * Commands a player's soldiers: use it in the air to call them to your side, on a block to have
 * those following you hold there, and sneaking to send them home. Used on one soldier, it calls
 * that one out, or tells it to hold where it stands.
 */
public final class CommandBatonItem extends Item {
    public CommandBatonItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player instanceof ServerPlayer sp) {
            if (player.isSecondaryUseActive()) SoldierCommands.home(sp);
            else SoldierCommands.follow(sp);
        }
        player.getCooldowns().addCooldown(this, 10);
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        Player player = ctx.getPlayer();
        if (player == null) return InteractionResult.PASS;
        if (player instanceof ServerPlayer sp) {
            if (player.isSecondaryUseActive()) SoldierCommands.home(sp);
            else SoldierCommands.hold(sp, ctx.getClickedPos().relative(ctx.getClickedFace()));
        }
        player.getCooldowns().addCooldown(this, 10);
        return InteractionResult.sidedSuccess(ctx.getLevel().isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
        for (int i = 1; i <= 4; i++) lines.add(Component.translatable("item.township.command_baton.tip" + i).withStyle(ChatFormatting.GRAY));
    }
}
