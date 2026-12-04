package io.github.knap43.ironhorse.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.knap43.ironhorse.IronHorse;
import io.github.knap43.ironhorse.entity.CarKind;
import io.github.knap43.ironhorse.entity.TrainCar;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * Draws railway cars from the imported models in {@link TrainModels}, or, should those fail to load, out of block textures. Model space: x to the car's left, y up from the rail tops,
 * z forwards, in blocks, centred on the car.
 */
public final class CarRenderer extends EntityRenderer<TrainCar> {
    private static final ResourceLocation PALETTE = IronHorse.id("block/train_palette");
    /** Where the rails run, either side of the middle. */
    private static final float RAIL_X = 1.0F;
    private static final int BLACK = 0x2A2A2E, RED = 0xB03A2E, BRASS = 0xFFFFFF, GREEN = 0x3E7A4A, CREAM = 0xF1E6C8;

    public CarRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        shadowRadius = 0;
    }

    @Override
    public ResourceLocation getTextureLocation(TrainCar car) {
        return TextureAtlas.LOCATION_BLOCKS;
    }

    @Override
    public void render(TrainCar car, float entityYaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        pose.pushPose();
        float yaw = Mth.rotLerp(partial, car.prevYaw, car.curYaw);
        float pitch = Mth.lerp(partial, car.prevPitch, car.curPitch);
        pose.mulPose(Axis.YP.rotationDegrees(-yaw));
        pose.mulPose(Axis.XP.rotationDegrees(-pitch));
        float hurt = car.hurtTime() - partial;
        if (hurt > 0) pose.mulPose(Axis.ZP.rotationDegrees(Mth.sin(hurt) * hurt * Math.min(10, car.damage()) / 40F));
        VertexConsumer vc = buffers.getBuffer(RenderType.entityCutout(TextureAtlas.LOCATION_BLOCKS));
        float wheel = Mth.lerp(partial, car.prevWheel, car.wheel);
        TrainModels.CarModel model = TrainModels.INSTANCE.get(car.kind);
        if (model != null) {
            drawModel(model, car.kind, pose, vc, light, wheel * (car.kind == CarKind.LOCOMOTIVE ? 0.8F : 0.5F));
            pose.popPose();
            super.render(car, entityYaw, partial, pose, buffers, light);
            return;
        }
        Kit k = new Kit(pose, vc, light);
        switch (car.kind) {
            case LOCOMOTIVE -> locomotive(k, car, wheel);
            case TENDER -> tender(k, car, wheel);
            case PASSENGER -> passenger(k, wheel);
            case FREIGHT -> freight(k, wheel);
        }
        pose.popPose();
        super.render(car, entityYaw, partial, pose, buffers, light);
    }

    /**
     * Draws an imported model, scaled to the car's length and at least its width, with each wheel turned
     * by the distance travelled and set out onto the rails.
     */
    private static void drawModel(TrainModels.CarModel m, CarKind kind, PoseStack pose, VertexConsumer vc, int light, float travelled) {
        TextureAtlasSprite palette = Minecraft.getInstance().getTextureAtlas(TextureAtlas.LOCATION_BLOCKS).apply(PALETTE);
        float s = (float) kind.length / m.length();
        float sx = Math.max(s, (float) kind.width / m.width());
        pose.pushPose();
        pose.scale(sx, s, s);
        TrainModels.draw(m.body(), pose, vc, palette, light);
        float spread = (RAIL_X - TrainModels.WHEEL_X * sx) / sx;
        for (TrainModels.Wheel w : m.wheels()) {
            pose.pushPose();
            pose.translate(0, w.y(), w.z());
            pose.mulPose(Axis.XP.rotation(travelled / (w.radius() * s)));
            TrainModels.draw(w.mesh(), pose, vc, palette, light, spread);
            pose.popPose();
        }
        pose.popPose();
    }

    private static void couplers(Kit k, double half) {
        k.tex("black_concrete", 0x777777);
        for (int s : new int[]{-1, 1}) {
            k.box(-0.15, 0.95, s * half, 0.15, 1.2, s * (half + 0.5));
            k.box(-0.3, 0.9, s * (half + 0.45), 0.3, 1.25, s * (half + 0.55));
        }
    }

    private static void axle(Kit k, double z, double r, double turn) {
        for (int s : new int[]{-1, 1})
            k.wheel(s * 1.0, r, z, r, 0.2, turn, "iron_block", 0x9A9A9A, "black_concrete", 0x555555);
        k.tex("iron_block", 0x666666);
        k.box(-1.0, r - 0.06, z - 0.06, 1.0, r + 0.06, z + 0.06);
    }

    /** A two-axle bogie centred at z. */
    private static void bogie(Kit k, double z, double turn) {
        axle(k, z - 0.75, 0.45, turn / 0.45 * 0.5);
        axle(k, z + 0.75, 0.45, turn / 0.45 * 0.5);
        k.tex("black_concrete", BLACK);
        for (int s : new int[]{-1, 1}) k.box(s * 1.13, 0.3, z - 1.2, s * 1.25, 0.75, z + 1.2);
        k.box(-1.2, 0.75, z - 0.4, 1.2, 0.9, z + 0.4);
    }

    private static void locomotive(Kit k, TrainCar car, float turn) {
        // Wheels: leading truck, three coupled drivers, trailing truck under the cab.
        axle(k, 3.9, 0.45, turn * 0.8 / 0.45);
        axle(k, -4.3, 0.45, turn * 0.8 / 0.45);
        double[] drivers = {-1.9, -0.1, 1.7};
        for (double z : drivers) {
            for (int s : new int[]{-1, 1})
                k.wheel(s * 1.0, 0.8, z, 0.8, 0.2, turn, "iron_block", 0xA0A0A0, "red_concrete", RED);
            k.tex("iron_block", 0x666666);
            k.box(-1.0, 0.74, z - 0.06, 1.0, 0.86, z + 0.06);
        }
        // Coupling rods, swinging round with the cranks; the two sides a quarter turn apart.
        k.tex("iron_block", 0xC8C8C8);
        for (int s : new int[]{-1, 1}) {
            double a = turn + (s > 0 ? 0 : Math.PI / 2);
            double dy = Math.sin(a) * 0.45, dz = Math.cos(a) * 0.45;
            double x = s * 1.17;
            k.box(x - 0.05, 0.8 + dy - 0.07, -1.9 + dz - 0.1, x + 0.05, 0.8 + dy + 0.07, 1.7 + dz + 0.1);
            // Main rod from the crosshead to the middle driver.
            k.box(x - 0.04 + s * 0.08, 0.9 - 0.06, 3.0, x + 0.04 + s * 0.08, 0.9 + 0.06, 3.3);
            k.box(x - 0.04 + s * 0.08, 0.8 + dy * 0.5 - 0.06, -0.1 + dz, x + 0.04 + s * 0.08, 0.8 + dy * 0.5 + 0.06, 3.0);
        }
        // Cylinders.
        k.tex("black_concrete", BLACK);
        for (int s : new int[]{-1, 1}) {
            k.prismZ(s * 1.18, 0.95, 2.6, 3.7, 0.36, 10, 0, true);
        }
        // Frame, footplate and buffer beam.
        k.tex("red_concrete", RED);
        k.box(-0.85, 0.9, -5.2, 0.85, 1.35, 5.3);
        k.box(-1.5, 0.95, 5.2, 1.5, 1.55, 5.5);
        k.tex("black_concrete", BLACK);
        for (int s : new int[]{-1, 1}) k.box(s * 1.12, 1.62, -1.45, s * 1.52, 1.72, 4.9);
        k.tex("black_concrete", 0x444444);
        for (int s : new int[]{-1, 1}) k.box(s * 0.85, 1.08, 5.5, s * 1.2, 1.38, 5.85);
        // Cowcatcher.
        k.tex("iron_block", 0x8A8A8A);
        k.box(-1.3, 0.12, 5.35, 1.3, 0.45, 5.95);
        k.box(-1.0, 0.45, 5.3, 1.0, 0.9, 5.7);
        // Boiler with brass bands, smokebox and chimney.
        k.tex("black_concrete", BLACK);
        k.prismZ(0, 2.35, -1.45, 4.0, 1.0, 14, 0, true);
        k.tex("gold_block", BRASS);
        k.prismZ(0, 2.35, 0.3, 0.42, 1.04, 14, 0, false);
        k.prismZ(0, 2.35, 2.5, 2.62, 1.04, 14, 0, false);
        k.tex("black_concrete", 0x3A3A3E);
        k.prismZ(0, 2.35, 4.0, 5.1, 1.06, 14, 0, true);
        k.tex("black_concrete", BLACK);
        k.prismY(0, 3.2, 4.35, 4.4, 0.36, 10);
        k.prismY(0, 4.25, 4.5, 4.4, 0.47, 10);
        k.tex("gold_block", BRASS);
        k.prismY(0, 3.25, 3.8, 1.5, 0.42, 10);
        k.prismY(0, 3.25, 3.55, -0.6, 0.2, 8);
        // Headlamp.
        int light = k.light();
        k.tex("black_concrete", BLACK);
        k.box(-0.3, 3.3, 4.75, 0.3, 3.75, 5.15);
        k.light(Kit.FULL_BRIGHT).tex("glowstone");
        k.box(-0.22, 3.37, 5.15, 0.22, 3.68, 5.18);
        k.light(light);
        // Cab.
        k.tex("dark_oak_planks");
        k.box(-1.45, 1.2, -5.0, 1.45, 1.35, -1.4);
        k.tex("red_concrete", RED);
        for (int s : new int[]{-1, 1}) {
            k.box(s * 1.35, 1.35, -5.0, s * 1.5, 2.45, -1.4);
            k.box(s * 1.35, 2.45, -1.65, s * 1.5, 3.9, -1.4);
            k.box(s * 1.35, 2.45, -5.0, s * 1.5, 3.9, -4.75);
            k.box(s * 1.35, 3.5, -4.75, s * 1.5, 3.9, -1.65);
            // Front wall either side of the boiler, with a window.
            k.box(s * 0.95, 1.35, -1.55, s * 1.35, 2.5, -1.4);
            k.box(s * 0.95, 3.45, -1.55, s * 1.35, 3.9, -1.4);
        }
        k.box(-0.95, 3.3, -1.55, 0.95, 3.9, -1.4);
        k.box(-1.35, 1.35, -5.0, 1.35, 1.9, -4.85);
        k.tex("black_concrete", BLACK);
        k.box(-1.65, 3.9, -5.25, 1.65, 4.05, -1.25);
        // Firebox door: glowing while the fire burns.
        if (car.fire() > 0) k.light(Kit.FULL_BRIGHT).tex("fire_0");
        else k.tex("black_concrete", 0x222222);
        k.box(-0.4, 1.5, -1.47, 0.4, 2.05, -1.44);
        k.light(light);
        // Gauges on the backhead.
        k.tex("gold_block", BRASS);
        k.box(-0.5, 2.9, -1.47, -0.25, 3.15, -1.44);
        k.box(0.25, 2.9, -1.47, 0.5, 3.15, -1.44);
        couplers(k, 5.5);
    }

    private static void tender(Kit k, TrainCar car, float turn) {
        bogie(k, 2.38, turn);
        bogie(k, -2.38, turn);
        k.tex("red_concrete", RED);
        k.box(-1.4, 0.9, -3.45, 1.4, 1.25, 3.45);
        k.tex("black_concrete", BLACK);
        k.box(-1.45, 1.25, -3.3, 1.45, 2.5, 3.3);
        for (int s : new int[]{-1, 1}) {
            k.box(s * 1.3, 2.5, -3.3, s * 1.45, 3.1, 3.3);
            k.box(-1.3, 2.5, s * 3.15, 1.3, 3.1, s * 3.3);
        }
        k.tex("gold_block", BRASS);
        k.box(-1.47, 2.0, -3.32, 1.47, 2.1, 3.32, false);
        // Coal heap, rising with what is in the bunker.
        double fill = Math.min(1, car.fuelCount() / 320.0);
        if (car.fuelCount() > 0) {
            k.tex("coal_block");
            k.box(-1.3, 2.5, -1.2, 1.3, 2.6 + fill * 0.75, 3.15, false);
            k.box(-0.9, 2.6 + fill * 0.75, -0.4, 0.9, 2.75 + fill * 0.9, 2.6, false);
        }
        k.tex("black_concrete", 0x3A3A3E);
        k.box(-1.3, 2.5, -3.15, 1.3, 2.7, -1.2, false);
        k.prismY(0, 2.7, 3.0, -2.3, 0.35, 8);
        couplers(k, 3.5);
    }

    private static void passenger(Kit k, float turn) {
        bogie(k, 4.08, turn);
        bogie(k, -4.08, turn);
        k.tex("black_concrete", BLACK);
        k.box(-1.4, 0.85, -6.0, 1.4, 1.1, 6.0);
        k.tex("dark_oak_planks");
        k.box(-1.55, 1.1, -6.0, 1.55, 1.3, 6.0);
        // Sides: green below, a band of windows, cream above.
        for (int s : new int[]{-1, 1}) {
            double x0 = s * 1.45, x1 = s * 1.6;
            k.tex("white_concrete", GREEN);
            k.box(x0, 1.3, -6.0, x1, 2.3, 6.0);
            k.tex("white_concrete", CREAM);
            k.box(x0, 3.2, -6.0, x1, 3.6, 6.0);
            for (double z = -5.4; z <= 5.41; z += 1.6) {
                k.tex("white_concrete", GREEN);
                k.box(x0, 2.3, z - 0.6, x1, 3.2, z - 0.2);
                if (z + 1.0 <= 5.41) {
                    k.tex("glass");
                    k.box(s * 1.5, 2.3, z - 0.2, s * 1.55, 3.2, z + 1.0);
                }
            }
            k.tex("white_concrete", GREEN);
            k.box(x0, 2.3, 5.0, x1, 3.2, 6.0);
            k.box(x0, 2.3, -6.0, x1, 3.2, -5.8);
        }
        // Ends with a door.
        for (int s : new int[]{-1, 1}) {
            double z0 = s * 5.85, z1 = s * 6.0;
            k.tex("white_concrete", GREEN);
            k.box(-1.45, 1.3, z0, -0.5, 3.6, z1);
            k.box(0.5, 1.3, z0, 1.45, 3.6, z1);
            k.box(-0.5, 3.2, z0, 0.5, 3.6, z1);
            k.tex("dark_oak_planks");
            k.box(-0.5, 1.3, s * 5.9, 0.5, 2.4, s * 5.95);
            k.tex("glass");
            k.box(-0.5, 2.4, s * 5.9, 0.5, 3.2, s * 5.95);
        }
        // Roof.
        k.tex("light_gray_concrete", 0x9A9A9A);
        k.box(-1.65, 3.6, -6.05, 1.65, 3.75, 6.05);
        k.box(-1.2, 3.75, -6.05, 1.2, 3.92, 6.05);
        k.box(-0.6, 3.92, -6.05, 0.6, 4.02, 6.05);
        // Benches in pairs, facing each other across each seat.
        k.tex("spruce_planks");
        for (int row = 0; row < 4; row++) {
            double z = -3.9 + row * 2.6;
            for (int s : new int[]{-1, 1}) {
                k.box(s * 0.25, 1.3, z - 0.35, s * 1.4, 1.55, z + 0.35);
                k.box(s * 0.25, 1.55, z - 0.55, s * 1.4, 2.35, z - 0.42);
            }
        }
        couplers(k, 6.0);
    }

    private static void freight(Kit k, float turn) {
        bogie(k, 3.4, turn);
        bogie(k, -3.4, turn);
        k.tex("black_concrete", BLACK);
        k.box(-1.4, 0.85, -5.0, 1.4, 1.05, 5.0);
        k.tex("spruce_planks", 0xC07050);
        k.box(-1.55, 1.05, -4.95, 1.55, 1.2, 4.95);
        for (int s : new int[]{-1, 1}) {
            k.box(s * 1.45, 1.2, -4.95, s * 1.6, 3.9, 4.95);
            k.box(-1.45, 1.2, s * 4.8, 1.45, 3.9, s * 4.95);
        }
        k.tex("iron_block", 0x777777);
        for (int s : new int[]{-1, 1}) {
            for (double z : new double[]{-4.85, -2.6, 2.6, 4.85}) k.box(s * 1.6, 1.15, z - 0.12, s * 1.66, 3.95, z + 0.12);
            k.box(s * 1.6, 3.8, -1.3, s * 1.68, 3.9, 1.3);
        }
        k.tex("dark_oak_planks");
        for (int s : new int[]{-1, 1}) k.box(s * 1.6, 1.25, -1.2, s * 1.66, 3.75, 1.2);
        k.tex("iron_block", 0x8C8C8C);
        k.box(-1.65, 3.9, -5.0, 1.65, 4.05, 5.0);
        k.tex("dark_oak_planks");
        k.box(-0.3, 4.05, -5.0, 0.3, 4.12, 5.0);
        couplers(k, 5.0);
    }
}
