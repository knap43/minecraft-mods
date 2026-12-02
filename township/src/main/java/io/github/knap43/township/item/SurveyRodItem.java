package io.github.knap43.township.item;

import io.github.knap43.township.TownshipRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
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

/** Marks out a work site: use on a block for the first corner, sneak-use for the second. */
public class SurveyRodItem extends Item {
    public SurveyRodItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        Player player = ctx.getPlayer();
        ItemStack stack = ctx.getItemInHand();
        BlockPos pos = ctx.getClickedPos();
        boolean second = player != null && player.isShiftKeyDown();
        if (!ctx.getLevel().isClientSide) {
            stack.set(second ? TownshipRegistry.CORNER_B.get() : TownshipRegistry.CORNER_A.get(), pos);
            if (player != null) {
                BlockPos a = stack.get(TownshipRegistry.CORNER_A.get());
                BlockPos b = stack.get(TownshipRegistry.CORNER_B.get());
                Component msg = a != null && b != null
                        ? Component.translatable("message.township.area", size(a, b))
                        : Component.translatable(second ? "message.township.corner_b" : "message.township.corner_a",
                        pos.getX(), pos.getY(), pos.getZ());
                player.displayClientMessage(msg, true);
            }
        }
        return InteractionResult.sidedSuccess(ctx.getLevel().isClientSide);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player.isShiftKeyDown()) {
            stack.remove(TownshipRegistry.CORNER_A.get());
            stack.remove(TownshipRegistry.CORNER_B.get());
            if (!level.isClientSide) player.displayClientMessage(Component.translatable("message.township.cleared"), true);
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        }
        return InteractionResultHolder.pass(stack);
    }

    public static String size(BlockPos a, BlockPos b) {
        return (Math.abs(a.getX() - b.getX()) + 1) + "×" + (Math.abs(a.getY() - b.getY()) + 1) + "×" + (Math.abs(a.getZ() - b.getZ()) + 1);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        BlockPos a = stack.get(TownshipRegistry.CORNER_A.get());
        BlockPos b = stack.get(TownshipRegistry.CORNER_B.get());
        if (a != null && b != null) tooltip.add(Component.translatable("message.township.area", size(a, b)).withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.township.survey_rod.hint").withStyle(ChatFormatting.DARK_GRAY));
    }
}
