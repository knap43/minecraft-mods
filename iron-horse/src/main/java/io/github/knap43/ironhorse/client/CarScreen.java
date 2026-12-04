package io.github.knap43.ironhorse.client;

import io.github.knap43.ironhorse.entity.CarMenu;
import io.github.knap43.ironhorse.entity.TrainCar;
import io.github.knap43.ironhorse.network.IHNetwork;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.neoforged.neoforge.network.PacketDistributor;

/** A car's cab: fire, boiler, water and automatic running. */
public final class CarScreen extends AbstractContainerScreen<CarMenu> {
    private static final int TEXT = 0x404040;
    private Button auto, lights;

    public CarScreen(CarMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        imageWidth = CarMenu.WIDTH;
        imageHeight = CarMenu.HEIGHT;
        inventoryLabelY = 92;
    }

    @Override
    protected void init() {
        super.init();
        if (menu.car != null && menu.car.structure().regulators > 0) {
            auto = addRenderableWidget(Button.builder(autoLabel(), b -> PacketDistributor.sendToServer(
                            new IHNetwork.DriverAction(menu.car.getId(), TrainCar.ACTION_TOGGLE_AUTO)))
                    .bounds(leftPos + 108, topPos + 3, 62, 14)
                    .tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("gui.ironhorse.auto.tip")))
                    .build());
            lights = addRenderableWidget(Button.builder(lightsLabel(), b -> PacketDistributor.sendToServer(
                            new IHNetwork.DriverAction(menu.car.getId(), TrainCar.ACTION_LIGHTS)))
                    .bounds(leftPos + 48, topPos + 3, 58, 14)
                    .tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("gui.ironhorse.lights.tip")))
                    .build());
        }
    }

    private Component lightsLabel() {
        return Component.translatable(menu.car != null && menu.car.lightsOn() ? "gui.ironhorse.lights_on" : "gui.ironhorse.lights_off");
    }

    private Component autoLabel() {
        boolean on = menu.car != null && menu.car.isAuto();
        return Component.translatable(on ? "gui.ironhorse.auto_on" : "gui.ironhorse.auto_off");
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        if (auto != null) auto.setMessage(autoLabel());
        if (lights != null) lights.setMessage(lightsLabel());
    }

    @Override
    protected void renderBg(GuiGraphics g, float partial, int mx, int my) {
        Gui.panel(g, leftPos, topPos, imageWidth, imageHeight);
        for (Slot s : menu.slots) Gui.slot(g, leftPos + s.x - 1, topPos + s.y - 1);
        TrainCar car = menu.car;
        if (car == null) return;
        int x = leftPos, y = topPos;
        gauge(g, x, y + 20, "gui.ironhorse.steam", car.pressure(), 0xFFE0A030);
        gauge(g, x, y + 32, "gui.ironhorse.water", car.tankSize() == 0 ? 0 : (float) car.water() / car.tankSize(), 0xFF3A7BD5);
        gauge(g, x, y + 44, "gui.ironhorse.fire", car.fire(), 0xFFE04020);
        g.drawString(font, Component.translatable("gui.ironhorse.speed", DriverHud.kmh(car.speed())), x + 8, y + 58, TEXT, false);
        g.drawString(font, Component.translatable("gui.ironhorse.lever", DriverHud.percent(car.throttle())), x + 92, y + 58, TEXT, false);
        if (menu.fuelSlots == 0) g.drawString(font, Component.translatable("gui.ironhorse.no_firebox"), x + 8, y + 77, TEXT, false);
    }

    private void gauge(GuiGraphics g, int x, int y, String key, float frac, int colour) {
        g.drawString(font, Component.translatable(key), x + 8, y, TEXT, false);
        Gui.bar(g, x + 46, y, 92, 9, frac, colour);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        super.render(g, mx, my, partial);
        if (hoveredSlot != null && !hoveredSlot.hasItem() && hoveredSlot.index <= menu.fuelSlots) {
            boolean water = hoveredSlot.index == menu.fuelSlots;
            g.renderTooltip(font, Component.translatable(water ? "gui.ironhorse.water_slot" : "gui.ironhorse.fuel_slot"), mx, my);
        } else {
            renderTooltip(g, mx, my);
        }
    }
}
