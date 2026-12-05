package io.github.knap43.refinery.client;

import io.github.knap43.refinery.Refinery;
import io.github.knap43.refinery.RefineryBlockEntity;
import io.github.knap43.refinery.RefineryMenu;
import io.github.knap43.refinery.RefineryMode;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;

public final class RefineryScreen extends AbstractContainerScreen<RefineryMenu> {
    private static final ResourceLocation BACKGROUND =
            ResourceLocation.fromNamespaceAndPath(Refinery.MOD_ID, "textures/gui/refinery.png");
    private static final ResourceLocation ARROW = ResourceLocation.withDefaultNamespace("container/furnace/burn_progress");

    private Button modeButton;
    private RefineryMode shownMode;

    public RefineryScreen(RefineryMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageHeight = 186;
        inventoryLabelY = imageHeight - 94;
    }

    @Override
    protected void init() {
        super.init();
        modeButton = addRenderableWidget(Button.builder(Component.empty(), button -> {
                    if (minecraft != null && minecraft.gameMode != null) {
                        minecraft.gameMode.handleInventoryButtonClick(menu.containerId, RefineryMenu.TOGGLE_MODE_BUTTON);
                    }
                })
                .bounds(leftPos + 48, topPos + 75, 80, 14)
                .build());
        shownMode = null;
        updateModeButton();
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        updateModeButton();
    }

    private void updateModeButton() {
        RefineryMode mode = menu.mode();
        if (mode != shownMode) {
            shownMode = mode;
            modeButton.setMessage(Component.translatable("gui.refinery.mode." + mode.key()));
            modeButton.setTooltip(Tooltip.create(Component.translatable("gui.refinery.mode.tooltip",
                    mode.cost, mode.result.getDescription())));
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        renderTooltip(graphics, mouseX, mouseY);
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        graphics.blit(BACKGROUND, leftPos, topPos, 0, 0, imageWidth, imageHeight);
        int width = Mth.ceil(menu.progress() * 24.0F / RefineryBlockEntity.REFINE_TIME);
        graphics.blitSprite(ARROW, 24, 16, 0, 0, leftPos + 76, topPos + 35, width, 16);
    }

    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        super.renderLabels(graphics, mouseX, mouseY);
        if (!menu.formed()) {
            Component warning = Component.translatable("gui.refinery.incomplete");
            graphics.drawString(font, warning, imageWidth - 8 - font.width(warning), titleLabelY, 0xB02E26, false);
        }
    }

    @Override
    protected void renderTooltip(GuiGraphics graphics, int x, int y) {
        super.renderTooltip(graphics, x, y);
        if (menu.getCarried().isEmpty() && !menu.formed() && isHovering(imageWidth / 2, 0, imageWidth / 2, 16, x, y)) {
            graphics.renderTooltip(font, font.split(Component.translatable("gui.refinery.incomplete.tooltip"), 200), x, y);
        }
    }
}
