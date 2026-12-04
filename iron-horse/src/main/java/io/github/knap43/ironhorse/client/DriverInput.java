package io.github.knap43.ironhorse.client;

import io.github.knap43.ironhorse.entity.TrainCar;
import io.github.knap43.ironhorse.network.IHNetwork;
import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The driver's controls: forward and back move the lever a notch (and keep moving it while held), jump
 * blows the whistle, and left and right set the next switch.
 */
public final class DriverInput {
    private static int upHeld, downHeld;
    private static boolean jumpWas, leftWas, rightWas;

    /** L, while driving: the train's headlights on or off. */
    public static final net.minecraft.client.KeyMapping LIGHTS = new net.minecraft.client.KeyMapping(
            "key.ironhorse.headlights", org.lwjgl.glfw.GLFW.GLFW_KEY_L, "key.categories.ironhorse");

    private DriverInput() {
    }

    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.screen != null
                || !(mc.player.getVehicle() instanceof TrainCar loco) || !loco.isDriver(mc.player)) {
            upHeld = downHeld = 0;
            jumpWas = leftWas = rightWas = false;
            while (LIGHTS.consumeClick()) {
                // Not driving: the key does nothing.
            }
            return;
        }
        upHeld = repeat(mc.options.keyUp.isDown(), upHeld, loco, TrainCar.ACTION_THROTTLE_UP);
        downHeld = repeat(mc.options.keyDown.isDown(), downHeld, loco, TrainCar.ACTION_THROTTLE_DOWN);
        jumpWas = edge(mc.options.keyJump.isDown(), jumpWas, loco, TrainCar.ACTION_WHISTLE);
        leftWas = edge(mc.options.keyLeft.isDown(), leftWas, loco, TrainCar.ACTION_SWITCH_LEFT);
        rightWas = edge(mc.options.keyRight.isDown(), rightWas, loco, TrainCar.ACTION_SWITCH_RIGHT);
        while (LIGHTS.consumeClick()) send(loco, TrainCar.ACTION_LIGHTS);
    }

    private static int repeat(boolean down, int held, TrainCar loco, int action) {
        if (!down) return 0;
        if (held == 0 || (held >= 8 && held % 3 == 0)) send(loco, action);
        return held + 1;
    }

    private static boolean edge(boolean down, boolean was, TrainCar loco, int action) {
        if (down && !was) send(loco, action);
        return down;
    }

    private static void send(TrainCar loco, int action) {
        PacketDistributor.sendToServer(new IHNetwork.DriverAction(loco.getId(), action));
    }
}
