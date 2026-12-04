package io.github.knap43.ironhorse.block;

import io.github.knap43.ironhorse.entity.Assembly;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/**
 * The heart of a car: click it and everything built on the bogies around it lifts off as a railway car, its front
 * the way the assembler points. Click it on the car, standing still, to set the car back down as blocks.
 */
public final class AssemblerBlock extends FacingBlock {
    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    public AssemblerBlock(Properties props) {
        super(props, true, false);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level.isClientSide) return InteractionResult.SUCCESS;
        player.displayClientMessage(Component.translatable("message.ironhorse.assembling").withStyle(ChatFormatting.GRAY), true);
        Assembly.Result r;
        try {
            r = Assembly.assemble((ServerLevel) level, pos, state.getValue(FACING));
        } catch (RuntimeException ex) {
            LOG.error("Iron Horse: assembling the car at {} failed", pos, ex);
            player.displayClientMessage(Component.translatable("message.ironhorse.assembly_error").withStyle(ChatFormatting.RED), false);
            return InteractionResult.CONSUME;
        }
        // Success goes to the chat, so the description stays to be read; a failure shows above the hotbar.
        if (r.ok()) player.displayClientMessage(r.message().copy().withStyle(ChatFormatting.GREEN), false);
        else player.displayClientMessage(r.message().copy().withStyle(ChatFormatting.RED), true);
        return InteractionResult.CONSUME;
    }
}
