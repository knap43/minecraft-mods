package io.github.knap43.township.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/**
 * The survey rod and construction plans, from before work sites and buildings were laid out on
 * the town hall's map. Kept registered so stacks in old worlds survive; they do nothing.
 */
public class RetiredItem extends Item {
    public RetiredItem(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.township.retired").withStyle(ChatFormatting.DARK_GRAY));
    }
}
