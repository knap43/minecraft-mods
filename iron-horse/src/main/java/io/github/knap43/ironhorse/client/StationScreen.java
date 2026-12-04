package io.github.knap43.ironhorse.client;

import io.github.knap43.ironhorse.network.IHNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/** A station's name, how long trains wait there, and whether they turn back. */
public final class StationScreen extends Screen {
    private final BlockPos pos;
    private final String initialName;
    private int dwell;
    private boolean terminus;
    private EditBox name;
    private Button dwellLabel;

    private StationScreen(IHNetwork.OpenStation p) {
        super(Component.translatable("gui.ironhorse.station"));
        pos = p.pos();
        initialName = p.name();
        dwell = p.dwell();
        terminus = p.terminus();
    }

    public static void open(IHNetwork.OpenStation p) {
        Minecraft.getInstance().setScreen(new StationScreen(p));
    }

    @Override
    protected void init() {
        int cx = width / 2, y = height / 2 - 50;
        name = new EditBox(font, cx - 100, y, 200, 20, Component.translatable("gui.ironhorse.station_name"));
        name.setMaxLength(32);
        name.setValue(initialName);
        addRenderableWidget(name);
        setInitialFocus(name);
        addRenderableWidget(Button.builder(Component.literal("-"), b -> setDwell(dwell - (hasShiftDown() ? 10 : 1))).bounds(cx - 100, y + 30, 20, 20).build());
        dwellLabel = addRenderableWidget(Button.builder(dwellText(), b -> {
        }).bounds(cx - 76, y + 30, 152, 20).build());
        dwellLabel.active = false;
        addRenderableWidget(Button.builder(Component.literal("+"), b -> setDwell(dwell + (hasShiftDown() ? 10 : 1))).bounds(cx + 80, y + 30, 20, 20).build());
        addRenderableWidget(CycleButton.onOffBuilder(terminus)
                .withTooltip(v -> net.minecraft.client.gui.components.Tooltip.create(Component.translatable("gui.ironhorse.terminus.tip")))
                .create(cx - 100, y + 56, 200, 20, Component.translatable("gui.ironhorse.terminus"), (b, v) -> terminus = v));
        addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose()).bounds(cx - 100, y + 90, 200, 20).build());
    }

    private Component dwellText() {
        return Component.translatable("gui.ironhorse.dwell", dwell);
    }

    private void setDwell(int v) {
        dwell = Math.max(1, Math.min(120, v));
        dwellLabel.setMessage(dwellText());
    }

    @Override
    public void onClose() {
        PacketDistributor.sendToServer(new IHNetwork.EditStation(pos, name.getValue(), dwell, terminus));
        super.onClose();
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        super.render(g, mx, my, partial);
        g.drawCenteredString(font, title, width / 2, height / 2 - 72, 0xFFFFFF);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
