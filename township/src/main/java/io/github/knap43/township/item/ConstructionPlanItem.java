package io.github.knap43.township.item;

import io.github.knap43.township.Township;
import io.github.knap43.township.TownshipRegistry;
import io.github.knap43.township.blueprint.Blueprint;
import io.github.knap43.township.blueprint.Blueprints;
import io.github.knap43.township.town.TownHallBlockEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Rotation;

import java.util.List;

/**
 * A blueprint taken from the town hall. Holding it shows a ghost of the building; using it on
 * the ground orders the building there, facing you.
 */
public class ConstructionPlanItem extends Item {
    public ConstructionPlanItem(Properties properties) {
        super(properties);
    }

    /** The block the blueprint's ground layer replaces, given the face clicked. */
    public static BlockPos originFor(BlockPos clicked, Direction face) {
        return face == Direction.UP ? clicked : clicked.relative(face);
    }

    @Override
    public Component getName(ItemStack stack) {
        Blueprint b = Blueprints.get(stack.getOrDefault(TownshipRegistry.BLUEPRINT.get(), ""));
        return b == null ? super.getName(stack) : Component.translatable("item.township.construction_plan.named", b.name);
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        ItemStack stack = ctx.getItemInHand();
        Player player = ctx.getPlayer();
        Blueprint blueprint = Blueprints.get(stack.getOrDefault(TownshipRegistry.BLUEPRINT.get(), ""));
        BlockPos hallPos = stack.get(TownshipRegistry.TOWN.get());
        if (blueprint == null || hallPos == null || player == null) return InteractionResult.FAIL;
        if (ctx.getLevel().isClientSide) return InteractionResult.SUCCESS;

        if (!(ctx.getLevel().getBlockEntity(hallPos) instanceof TownHallBlockEntity hall)) {
            player.displayClientMessage(Component.translatable("message.township.no_hall"), true);
            return InteractionResult.FAIL;
        }
        BlockPos origin = originFor(ctx.getClickedPos(), ctx.getClickedFace());
        Rotation rotation = Blueprint.rotationFor(player.getDirection());
        BlockPos[] bounds = blueprint.bounds(origin, rotation);
        if (!hall.inTown(bounds[0]) || !hall.inTown(bounds[1])) {
            player.displayClientMessage(Component.translatable("message.township.outside_town", Township.TOWN_RADIUS), true);
            return InteractionResult.FAIL;
        }
        hall.addOrder(blueprint.id, origin, rotation);
        player.sendSystemMessage(Component.translatable("message.township.ordered", blueprint.name));
        if (!player.getAbilities().instabuild) stack.shrink(1);
        return InteractionResult.CONSUME;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        Blueprint b = Blueprints.get(stack.getOrDefault(TownshipRegistry.BLUEPRINT.get(), ""));
        if (b != null) {
            tooltip.add(Component.literal(b.description).withStyle(ChatFormatting.GRAY));
            tooltip.add(Component.literal(b.sizeX + "×" + b.sizeY + "×" + b.sizeZ).withStyle(ChatFormatting.DARK_GRAY));
        }
        tooltip.add(Component.translatable("item.township.construction_plan.hint").withStyle(ChatFormatting.DARK_GRAY));
    }
}
