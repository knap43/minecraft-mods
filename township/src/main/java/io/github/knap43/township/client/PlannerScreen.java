package io.github.knap43.township.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.knap43.township.Township;
import io.github.knap43.township.blueprint.Blueprint;
import io.github.knap43.township.network.TownSnapshot;
import io.github.knap43.township.network.TownshipNetwork.TownAction;
import io.github.knap43.township.town.SiteType;
import io.github.knap43.township.town.TownActions;
import io.github.knap43.township.blueprint.Blueprints;
import net.minecraft.client.Camera;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;

/**
 * The town seen from above at the isometric angle, without perspective. Work sites are marked by
 * dragging out an area and buildings are placed with a click; the town hall screen opens it.
 */
public final class PlannerScreen extends Screen {
    /** The true isometric angle: the three axes of a block are drawn equally long. */
    public static final float PITCH = (float) Math.toDegrees(Math.atan(1 / Math.sqrt(2)));
    private static final float MIN_ZOOM = 16, MAX_ZOOM = 96;
    private static final int[] SITE_COLOURS = {0x55DD55, 0xFFAA33, 0xBB8855, 0xFFEE55, 0x55BBFF, 0xDD77FF};

    private TownSnapshot snap;
    private final int returnTab;
    /** The kind of site being marked, or -1 while placing a building. */
    private int siteType;
    @Nullable
    private final Blueprint blueprint;
    private int buildRotation;

    private double fx, fz, fy;
    private int quarter;
    private float yaw, zoom = 40, zoomTarget = 40;
    private long lastFrame;
    private boolean started;
    private double lastGraphX, lastGraphZ;
    private float lastGraphYaw, lastGraphZoom;

    @Nullable
    private BlockHitResult hover;
    @Nullable
    private BlockPos cornerA, cornerB;
    private boolean selecting;
    private double panDistance;
    private Button createButton;

    private PlannerScreen(TownSnapshot snap, int returnTab, int siteType, @Nullable Blueprint blueprint) {
        super(Component.translatable("screen.township.planner"));
        this.snap = snap;
        this.returnTab = returnTab;
        this.siteType = siteType;
        this.blueprint = blueprint;
    }

    public static PlannerScreen forSite(TownSnapshot snap, int returnTab, int siteType) {
        return new PlannerScreen(snap, returnTab, siteType, null);
    }

    public static PlannerScreen forBuilding(TownSnapshot snap, int returnTab, Blueprint blueprint) {
        return new PlannerScreen(snap, returnTab, -1, blueprint);
    }

    /** The planner on screen, if any. */
    @Nullable
    public static PlannerScreen current() {
        return net.minecraft.client.Minecraft.getInstance().screen instanceof PlannerScreen p ? p : null;
    }

    BlockPos hall() {
        return snap.hall();
    }

    void update(TownSnapshot snapshot) {
        this.snap = snapshot;
    }

    // ---- camera ----------------------------------------------------------------------------------

    public float yaw() {
        return yaw;
    }

    public Vec3 focus() {
        return new Vec3(fx, fy, fz);
    }

    /** Orthographic: the same size near and far, reaching far in front of and behind the camera. */
    public Matrix4f projection() {
        float h = zoom, w = zoom * aspect();
        return new Matrix4f().setOrtho(-w, w, -h, h, -1000, 1000);
    }

    private float aspect() {
        var window = minecraft.getWindow();
        return (float) window.getWidth() / Math.max(1, window.getHeight());
    }

    /** Eases turning and zooming, and pans while the movement keys are held. Called once a frame. */
    public void animate() {
        long now = System.nanoTime();
        float dt = lastFrame == 0 ? 0 : Math.min(0.1F, (now - lastFrame) / 1e9F);
        lastFrame = now;
        float k = 1 - (float) Math.exp(-dt * 12);
        float targetYaw = 45 + 90 * quarter;
        yaw = Math.abs(targetYaw - yaw) < 0.05F ? targetYaw : yaw + (targetYaw - yaw) * k;
        zoom = Math.abs(zoomTarget - zoom) < 0.01F ? zoomTarget : zoom + (zoomTarget - zoom) * k;

        long window = minecraft.getWindow().getWindow();
        double forward = 0, right = 0;
        if (held(window, GLFW.GLFW_KEY_W) || held(window, GLFW.GLFW_KEY_UP)) forward++;
        if (held(window, GLFW.GLFW_KEY_S) || held(window, GLFW.GLFW_KEY_DOWN)) forward--;
        if (held(window, GLFW.GLFW_KEY_D) || held(window, GLFW.GLFW_KEY_RIGHT)) right++;
        if (held(window, GLFW.GLFW_KEY_A) || held(window, GLFW.GLFW_KEY_LEFT)) right--;
        if (forward != 0 || right != 0) {
            double speed = zoom * 1.5 * dt;
            pan(right * speed, forward * speed);
        }

        // The section graph is not told when the view widens or the camera slides a little.
        if (Math.abs(fx - lastGraphX) > 4 || Math.abs(fz - lastGraphZ) > 4 || yaw != lastGraphYaw || zoom != lastGraphZoom) {
            lastGraphX = fx;
            lastGraphZ = fz;
            lastGraphYaw = yaw;
            lastGraphZoom = zoom;
            minecraft.levelRenderer.needsUpdate();
        }
    }

    private static boolean held(long window, int key) {
        return InputConstants.isKeyDown(window, key);
    }

    /** Moves the view over the ground, in blocks to the right and away from the viewer. */
    private void pan(double right, double forward) {
        double r = Math.toRadians(yaw);
        double sin = Math.sin(r), cos = Math.cos(r);
        fx += -sin * forward - cos * right;
        fz += cos * forward - sin * right;
        int limit = Township.TOWN_RADIUS + 24;
        BlockPos hall = snap.hall();
        fx = Mth.clamp(fx, hall.getX() + 0.5 - limit, hall.getX() + 0.5 + limit);
        fz = Mth.clamp(fz, hall.getZ() + 0.5 - limit, hall.getZ() + 0.5 + limit);
    }

    // ---- screen ----------------------------------------------------------------------------------

    @Override
    protected void init() {
        if (!started) {
            started = true;
            BlockPos hall = snap.hall();
            fx = hall.getX() + 0.5;
            fz = hall.getZ() + 0.5;
            fy = hall.getY() + 1.5;
            quarter = minecraft.player == null ? 0 : Math.round((Mth.wrapDegrees(minecraft.player.getYRot()) - 45) / 90F);
            yaw = 45 + 90 * quarter;
            buildRotation = Blueprint.rotationFor(net.minecraft.core.Direction.fromYRot(yaw - 1)).ordinal();
        }
        minecraft.smartCull = false;
        minecraft.levelRenderer.needsUpdate();
        IrisShaders.isometric(true);

        int x = 6;
        addRenderableWidget(Button.builder(Component.translatable("screen.township.done"), b -> onClose())
                .bounds(x, 6, 50, 20).build());
        x += 54;
        if (siteType >= 0) {
            addRenderableWidget(Button.builder(Component.literal(SiteType.byIndex(siteType).label), b -> {
                siteType = (siteType + 1) % SiteType.values().length;
                b.setMessage(Component.literal(SiteType.byIndex(siteType).label));
            }).bounds(x, 6, 92, 20).build());
            x += 96;
            createButton = addRenderableWidget(Button.builder(Component.translatable("screen.township.planner.create"),
                    b -> createSite()).bounds(x, 6, 130, 20).build());
        } else {
            addRenderableWidget(Button.builder(Component.translatable("screen.township.planner.turn"),
                    b -> buildRotation = (buildRotation + 1) % 4).bounds(x, 6, 80, 20).build());
        }
    }

    @Override
    public void removed() {
        minecraft.smartCull = true;
        minecraft.levelRenderer.needsUpdate();
        IrisShaders.isometric(false);
    }

    @Override
    public void onClose() {
        PacketDistributor.sendToServer(new TownAction(snap.hall(), TownActions.REFRESH, TownAction.NONE, 0, ""));
        minecraft.setScreen(new TownHallScreen(snap, returnTab));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        // The town itself is the background.
    }

    // ---- input -----------------------------------------------------------------------------------

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        switch (key) {
            case GLFW.GLFW_KEY_Q -> quarter--;
            case GLFW.GLFW_KEY_E -> quarter++;
            case GLFW.GLFW_KEY_R -> {
                if (blueprint != null) buildRotation = (buildRotation + 1) % 4;
            }
            case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> createSite();
            case GLFW.GLFW_KEY_BACKSPACE, GLFW.GLFW_KEY_DELETE -> clearSelection();
            case GLFW.GLFW_KEY_W, GLFW.GLFW_KEY_A, GLFW.GLFW_KEY_S, GLFW.GLFW_KEY_D,
                 GLFW.GLFW_KEY_UP, GLFW.GLFW_KEY_DOWN, GLFW.GLFW_KEY_LEFT, GLFW.GLFW_KEY_RIGHT -> {
                // Held keys pan smoothly in animate().
            }
            default -> {
                return super.keyPressed(key, scan, modifiers);
            }
        }
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        zoomTarget = Mth.clamp(zoomTarget * (float) Math.pow(0.85, scrollY), MIN_ZOOM, MAX_ZOOM);
        return true;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (super.mouseClicked(mouseX, mouseY, button)) return true;
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            pick(mouseX, mouseY);
            if (hover == null) return true;
            if (blueprint == null) {
                cornerA = cornerB = hover.getBlockPos();
                selecting = true;
            } else {
                placeBuilding();
            }
        } else {
            panDistance = 0;
        }
        return true;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            if (selecting) {
                pick(mouseX, mouseY);
                if (hover != null) cornerB = hover.getBlockPos();
                return true;
            }
            return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
        }
        // The ground follows the pointer; it lies foreshortened, so screen height covers more of it.
        double unit = 2 * zoom / height;
        pan(-dragX * unit, dragY * unit / Math.sin(Math.toRadians(PITCH)));
        panDistance += Math.abs(dragX) + Math.abs(dragY);
        return true;
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && selecting) {
            selecting = false;
            return true;
        }
        if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT && panDistance < 4) clearSelection();
        return super.mouseReleased(mouseX, mouseY, button);
    }

    private void clearSelection() {
        cornerA = cornerB = null;
        selecting = false;
    }

    // ---- actions ---------------------------------------------------------------------------------

    private void createSite() {
        if (siteType < 0 || cornerA == null || cornerB == null || siteProblem() != null) return;
        PacketDistributor.sendToServer(new TownAction(snap.hall(), TownActions.CREATE_SITE, TownAction.NONE, siteType,
                TownActions.encode(cornerA, cornerB)));
        clearSelection();
    }

    private void placeBuilding() {
        if (blueprint == null || hover == null) return;
        BlockPos origin = Blueprint.originFor(hover.getBlockPos(), hover.getDirection());
        if (!inTown(blueprint.bounds(origin, rotation()))) return;
        PacketDistributor.sendToServer(new TownAction(snap.hall(), TownActions.PLACE_ORDER, TownAction.NONE, buildRotation,
                blueprint.id + " " + TownActions.encode(origin)));
    }

    private Rotation rotation() {
        return Rotation.values()[buildRotation];
    }

    private boolean inTown(BlockPos... corners) {
        BlockPos hall = snap.hall();
        for (BlockPos p : corners) {
            if (Math.abs(p.getX() - hall.getX()) > Township.TOWN_RADIUS || Math.abs(p.getZ() - hall.getZ()) > Township.TOWN_RADIUS) {
                return false;
            }
        }
        return true;
    }

    /** Why the marked area cannot become a site, or null if it can. */
    @Nullable
    private Component siteProblem() {
        if (cornerA == null || cornerB == null) return null;
        if (Math.abs(cornerA.getX() - cornerB.getX()) >= TownActions.MAX_SITE_SPAN
                || Math.abs(cornerA.getZ() - cornerB.getZ()) >= TownActions.MAX_SITE_SPAN
                || Math.abs(cornerA.getY() - cornerB.getY()) >= 96) {
            return Component.translatable("message.township.site_too_big", TownActions.MAX_SITE_SPAN);
        }
        if (!inTown(cornerA, cornerB)) return Component.translatable("message.township.outside_town", Township.TOWN_RADIUS);
        return null;
    }

    // ---- picking ---------------------------------------------------------------------------------

    /** The block under the pointer: a ray straight into the screen, as the view has no perspective. */
    private void pick(double mouseX, double mouseY) {
        hover = null;
        if (minecraft.level == null) return;
        Camera cam = minecraft.gameRenderer.getMainCamera();
        Vector3f look = cam.getLookVector(), up = cam.getUpVector(), left = cam.getLeftVector();
        double sx = (mouseX / width * 2 - 1) * zoom * aspect(), sy = (1 - mouseY / height * 2) * zoom;
        Vec3 point = focus().add(-left.x() * sx + up.x() * sy, -left.y() * sx + up.y() * sy, -left.z() * sx + up.z() * sy);
        Vec3 dir = new Vec3(look.x(), look.y(), look.z());
        BlockHitResult hit = minecraft.level.clip(new ClipContext(point.subtract(dir.scale(400)), point.add(dir.scale(400)),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
        if (hit.getType() == HitResult.Type.BLOCK) hover = hit;
    }

    /** Where a point of the world appears on screen, in GUI coordinates. */
    private double[] toScreen(Vec3 world) {
        Camera cam = minecraft.gameRenderer.getMainCamera();
        Vector3f up = cam.getUpVector(), left = cam.getLeftVector();
        Vec3 d = world.subtract(focus());
        double x = -(d.x * left.x() + d.y * left.y() + d.z * left.z()) / (zoom * aspect());
        double y = (d.x * up.x() + d.y * up.y() + d.z * up.z()) / zoom;
        return new double[]{(x + 1) / 2 * width, (1 - y) / 2 * height};
    }

    // ---- drawing on screen -----------------------------------------------------------------------

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if (!selecting) pick(mouseX, mouseY);
        if (createButton != null) createButton.active = cornerA != null && siteProblem() == null;

        for (TownSnapshot.SiteRow s : snap.sites()) {
            label(g, new Vec3((s.min().getX() + s.max().getX() + 1) / 2.0, s.max().getY() + 1.5,
                    (s.min().getZ() + s.max().getZ() + 1) / 2.0), SiteType.byIndex(s.type()).label + " #" + s.id(), 0xFF000000 | SITE_COLOURS[s.type() % SITE_COLOURS.length]);
        }
        for (TownSnapshot.OrderRow o : snap.orders()) {
            Blueprint b = Blueprints.get(o.blueprint());
            if (b == null) continue;
            BlockPos[] box = b.bounds(o.origin(), Rotation.values()[o.rotation() & 3]);
            label(g, new Vec3((box[0].getX() + box[1].getX() + 1) / 2.0, box[1].getY() + 1.5, (box[0].getZ() + box[1].getZ() + 1) / 2.0),
                    b.name + " " + o.progress() + "%", 0xFFFFCC66);
        }
        label(g, Vec3.atCenterOf(snap.hall()).add(0, 1.5, 0), Component.translatable("block.township.town_hall").getString(), 0xFFFFFFFF);

        super.render(g, mouseX, mouseY, partialTick);

        Component heading = blueprint != null
                ? Component.translatable("screen.township.planner.place", blueprint.name)
                : Component.translatable("screen.township.planner.mark", SiteType.byIndex(siteType).label);
        Component hint = Component.translatable(blueprint != null ? "screen.township.planner.place_hint" : "screen.township.planner.mark_hint");
        Component controls = Component.translatable("screen.township.planner.controls");
        int barTop = height - 40;
        g.fill(0, barTop, width, height, 0x99000000);
        g.drawString(font, heading, 8, barTop + 5, 0xFFFFFF);
        g.drawString(font, hint, 8 + font.width(heading) + 10, barTop + 5, 0xBBBBBB);
        g.drawString(font, controls, 8, barTop + 23, 0x999999);

        Component status = status();
        if (status != null) g.drawString(font, status, width - font.width(status) - 8, 12, 0xFFFFFF);
    }

    @Nullable
    private Component status() {
        if (blueprint == null) {
            if (cornerA != null && cornerB != null) {
                Component problem = siteProblem();
                if (problem != null) return problem.copy().withStyle(s -> s.withColor(0xFF6655));
                return Component.translatable("message.township.area", (Math.abs(cornerA.getX() - cornerB.getX()) + 1) + "×"
                        + (Math.abs(cornerA.getY() - cornerB.getY()) + 1) + "×" + (Math.abs(cornerA.getZ() - cornerB.getZ()) + 1));
            }
        } else if (hover != null) {
            BlockPos origin = Blueprint.originFor(hover.getBlockPos(), hover.getDirection());
            if (!inTown(blueprint.bounds(origin, rotation()))) {
                return Component.translatable("message.township.outside_town", Township.TOWN_RADIUS).withStyle(s -> s.withColor(0xFF6655));
            }
        }
        if (hover == null) return null;
        BlockPos p = hover.getBlockPos();
        return Component.literal(p.getX() + ", " + p.getY() + ", " + p.getZ());
    }

    private void label(GuiGraphics g, Vec3 at, String text, int colour) {
        double[] s = toScreen(at);
        int w = font.width(text);
        int x = (int) s[0] - w / 2, y = (int) s[1] - 4;
        if (x + w < 0 || x > width || y < 0 || y > height) return;
        g.fill(x - 2, y - 2, x + w + 2, y + 10, 0x80000000);
        g.drawString(font, text, x, y, colour);
    }

    // ---- drawing in the world --------------------------------------------------------------------

    /** Outlines of the town, its sites and orders, and the area or building being laid out. */
    static void renderWorld(RenderLevelStageEvent event) {
        PlannerScreen p = current();
        if (p == null || event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || p.minecraft.level == null) return;
        PoseStack pose = event.getPoseStack();
        Vec3 cam = event.getCamera().getPosition();
        MultiBufferSource.BufferSource buffers = p.minecraft.renderBuffers().bufferSource();
        pose.pushPose();
        pose.translate(-cam.x, -cam.y, -cam.z);
        p.drawWorld(pose, buffers);
        pose.popPose();
    }

    private void drawWorld(PoseStack pose, MultiBufferSource.BufferSource buffers) {
        BlockPos hall = snap.hall();
        int r = Township.TOWN_RADIUS;

        if (blueprint != null && hover != null) {
            BlockPos origin = Blueprint.originFor(hover.getBlockPos(), hover.getDirection());
            RenderType ghostType = Sheets.translucentCullBlockSheet();
            VertexConsumer ghost = new AlphaVertexConsumer(buffers.getBuffer(ghostType), 0.5F);
            MultiBufferSource ghostSource = type -> ghost;
            for (Blueprint.Placement pl : blueprint.place(origin, rotation())) {
                BlockState state = pl.state();
                if (state.isAir() || state.getRenderShape() != RenderShape.MODEL) continue;
                if (minecraft.level.getBlockState(pl.pos()).getBlock() == state.getBlock()) continue;
                pose.pushPose();
                pose.translate(pl.pos().getX(), pl.pos().getY(), pl.pos().getZ());
                minecraft.getBlockRenderer().renderSingleBlock(state, pose, ghostSource, LightTexture.FULL_BRIGHT,
                        OverlayTexture.NO_OVERLAY, ModelData.EMPTY, ghostType);
                pose.popPose();
            }
            buffers.endBatch(ghostType);
        }

        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        LevelRenderer.renderLineBox(pose, lines, new AABB(hall.getX() - r, hall.getY(), hall.getZ() - r,
                hall.getX() + r + 1, hall.getY() + 0.05, hall.getZ() + r + 1), 1, 1, 1, 0.6F);
        for (TownSnapshot.SiteRow s : snap.sites()) {
            int c = SITE_COLOURS[s.type() % SITE_COLOURS.length];
            box(pose, lines, s.min(), s.max(), 0.02, c);
        }
        for (TownSnapshot.OrderRow o : snap.orders()) {
            Blueprint b = Blueprints.get(o.blueprint());
            if (b == null) continue;
            BlockPos[] bounds = b.bounds(o.origin(), Rotation.values()[o.rotation() & 3]);
            box(pose, lines, bounds[0], bounds[1], 0.02, 0xFFCC66);
        }

        if (blueprint == null) {
            if (cornerA != null && cornerB != null) {
                box(pose, lines, cornerA, cornerB, 0.04, siteProblem() == null ? 0x55DDFF : 0xFF5544);
            } else if (hover != null) {
                box(pose, lines, hover.getBlockPos(), hover.getBlockPos(), 0.01, 0xFFFFFF);
            }
        } else if (hover != null) {
            BlockPos[] bounds = blueprint.bounds(Blueprint.originFor(hover.getBlockPos(), hover.getDirection()), rotation());
            box(pose, lines, bounds[0], bounds[1], 0.03, inTown(bounds) ? 0x66FF66 : 0xFF5544);
        }
        buffers.endBatch(RenderType.lines());
    }

    private static void box(PoseStack pose, VertexConsumer lines, BlockPos a, BlockPos b, double grow, int rgb) {
        AABB box = new AABB(Math.min(a.getX(), b.getX()), Math.min(a.getY(), b.getY()), Math.min(a.getZ(), b.getZ()),
                Math.max(a.getX(), b.getX()) + 1, Math.max(a.getY(), b.getY()) + 1, Math.max(a.getZ(), b.getZ()) + 1).inflate(grow);
        LevelRenderer.renderLineBox(pose, lines, box, (rgb >> 16 & 255) / 255F, (rgb >> 8 & 255) / 255F, (rgb & 255) / 255F, 1);
    }

    /** Passes vertices through with their alpha scaled down, for see-through ghosts. */
    private record AlphaVertexConsumer(VertexConsumer inner, float alpha) implements VertexConsumer {
        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            inner.addVertex(x, y, z);
            return this;
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            inner.setColor(r, g, b, (int) (a * alpha));
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            inner.setUv(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            inner.setUv1(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            inner.setUv2(u, v);
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            inner.setNormal(x, y, z);
            return this;
        }
    }
}
