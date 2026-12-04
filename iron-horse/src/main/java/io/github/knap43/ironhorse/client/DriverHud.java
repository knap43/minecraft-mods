package io.github.knap43.ironhorse.client;

import io.github.knap43.ironhorse.entity.CarKind;
import io.github.knap43.ironhorse.entity.TrainCar;
import net.minecraft.ChatFormatting;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/** The driver's gauges and what lies ahead, at the top left while driving a locomotive. */
public final class DriverHud {
    private DriverHud() {
    }

    public static String kmh(float blocksPerTick) {
        return String.valueOf(Math.round(Math.abs(blocksPerTick) * 20 * 3.6));
    }

    public static String percent(float lever) {
        int p = Math.round(lever * 100);
        return (p > 0 ? "+" : "") + p + "%";
    }

    public static void render(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.player == null) return;
        if (!(mc.player.getVehicle() instanceof TrainCar loco) || loco.kind != CarKind.LOCOMOTIVE) return;
        if (loco.getFirstPassenger() != mc.player) return;
        Font font = mc.font;
        int x = 6, y = 6, w = 196;
        Component status = status(loco.status());
        int h = status == null ? 58 : 70;
        g.fill(x - 3, y - 3, x + w, y + h, 0x90000000);

        String dir = loco.speed() > 0.01 ? "▲ " : loco.speed() < -0.01 ? "▼ " : "■ ";
        g.drawString(font, Component.literal(dir).append(Component.translatable("gui.ironhorse.speed", kmh(loco.speed()))), x, y, 0xFFFFFF);
        Component lever = loco.isAuto()
                ? Component.translatable("gui.ironhorse.auto_short").withStyle(ChatFormatting.AQUA)
                : Component.translatable("gui.ironhorse.lever", percent(loco.throttle()));
        g.drawString(font, lever, x + 100, y, 0xFFFFFF);

        row(g, font, x, y + 13, "gui.ironhorse.steam", loco.pressure(), 0xFFE0A030);
        row(g, font, x, y + 24, "gui.ironhorse.water", (float) loco.water() / loco.tankSize(), 0xFF3A7BD5);
        row(g, font, x, y + 35, "gui.ironhorse.fire", loco.fire(), 0xFFE04020);
        g.drawString(font, Component.translatable("gui.ironhorse.coal_count", loco.fuelCount()), x + 150, y + 35, 0xDDDDDD);
        int ly = y + 47;
        if (status != null) {
            g.drawString(font, status, x, ly, 0xFFFFFF);
            ly += 12;
        }
        g.drawString(font, Component.translatable("gui.ironhorse.keys"), x, ly, 0x909090);
    }

    private static void row(GuiGraphics g, Font font, int x, int y, String key, float frac, int colour) {
        g.drawString(font, Component.translatable(key), x, y, 0xDDDDDD);
        Gui.bar(g, x + 44, y, 100, 8, frac, colour);
    }

    /** The status the server sends, as a line to show, or null. */
    static Component status(String s) {
        if (s == null || s.isEmpty()) return null;
        String[] p = s.split("\\|", -1);
        return switch (p[0]) {
            case "switch" -> Component.translatable("gui.ironhorse.status.switch", p[1],
                    Component.translatable("gui.ironhorse.branch." + p[2])).withStyle(ChatFormatting.YELLOW);
            case "next" -> Component.translatable("gui.ironhorse.status.next", p[1], p[2]).withStyle(ChatFormatting.AQUA);
            case "dwell" -> Component.translatable("gui.ironhorse.status.dwell", p[1], p[2]).withStyle(ChatFormatting.AQUA);
            case "auto" -> Component.translatable("gui.ironhorse.status.auto").withStyle(ChatFormatting.AQUA);
            case "derailed" -> Component.translatable("message.ironhorse.derailed").withStyle(ChatFormatting.RED);
            default -> null;
        };
    }
}
