package io.github.knap43.township.client;

import io.github.knap43.township.appearance.Appearance;
import io.github.knap43.township.appearance.Palettes;
import io.github.knap43.township.network.TownshipNetwork;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Random;

/** Lets a player design their own look, shown live on their character. */
public class CharacterCreatorScreen extends Screen {
    private static final String[] LABELS = {"body", "skin", "hair_style", "hair_colour", "eyes", "facial_hair",
            "outfit", "shirt", "trousers", "accent"};
    private static final int ROW = 21;

    private final boolean firstTime;
    private final int[] fields;
    private boolean saved;
    private int panelX, panelY;

    public CharacterCreatorScreen(boolean firstTime, Appearance start) {
        super(Component.translatable("screen.township.creator"));
        this.firstTime = firstTime;
        this.fields = start.toArray();
        ClientLooks.editing = start;
    }

    private Appearance current() {
        return Appearance.fromArray(fields);
    }

    @Override
    protected void init() {
        int panelW = 230;
        int totalW = 140 + panelW;
        int x0 = (width - totalW) / 2;
        panelX = x0 + 140;
        panelY = Math.max(30, (height - (LABELS.length * ROW + 30)) / 2);
        for (int i = 0; i < LABELS.length; i++) {
            int field = i;
            int y = panelY + i * ROW;
            addRenderableWidget(Button.builder(Component.literal("<"), b -> change(field, -1)).bounds(panelX + 96, y, 20, 20).build());
            addRenderableWidget(Button.builder(Component.literal(">"), b -> change(field, 1)).bounds(panelX + panelW - 20, y, 20, 20).build());
        }
        int by = panelY + LABELS.length * ROW + 8;
        addRenderableWidget(Button.builder(Component.translatable("screen.township.randomize"), b -> {
            int[] r = Appearance.random(new Random(), null).toArray();
            System.arraycopy(r, 0, fields, 0, fields.length);
            ClientLooks.editing = current();
        }).bounds(x0, by, 112, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("screen.township.keep_skin"), b -> save(false))
                .bounds(panelX, by, 112, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("screen.township.done"), b -> save(true))
                .bounds(panelX + 118, by, panelW - 118, 20).build());
    }

    private void change(int field, int delta) {
        int n = Appearance.optionCount(field);
        fields[field] = Math.floorMod(fields[field] + delta, n);
        ClientLooks.editing = current();
    }

    private void save(boolean enabled) {
        saved = true;
        Appearance a = current();
        PacketDistributor.sendToServer(new TownshipNetwork.SetAppearance(enabled, a));
        if (minecraft != null && minecraft.player != null) ClientLooks.setPlayer(minecraft.player.getUUID(), enabled, a);
        onClose();
    }

    @Override
    public void onClose() {
        // Closing a first-time creator without choosing keeps the Minecraft skin, so it is not asked again.
        if (!saved && firstTime) {
            saved = true;
            PacketDistributor.sendToServer(new TownshipNetwork.SetAppearance(false, current()));
        }
        ClientLooks.editing = null;
        super.onClose();
    }

    @Override
    public void removed() {
        ClientLooks.editing = null;
        super.removed();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private String valueText(int field) {
        int v = fields[field];
        return switch (field) {
            case 0 -> v == 1 ? "Slim" : "Broad";
            case 1 -> "Tone " + (v + 1);
            case 2 -> Palettes.HAIR_STYLES[v];
            case 3 -> Palettes.HAIR_NAMES[v];
            case 4 -> Palettes.EYE_NAMES[v];
            case 5 -> Palettes.BEARDS[v];
            case 6 -> Palettes.OUTFITS[v];
            default -> Palettes.CLOTH_NAMES[v];
        };
    }

    private int swatch(int field) {
        int v = fields[field];
        return switch (field) {
            case 1 -> Palettes.SKIN[v];
            case 3 -> Palettes.HAIR[v];
            case 4 -> Palettes.EYES[v];
            case 7, 8, 9 -> Palettes.CLOTH[v];
            default -> -1;
        };
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        g.drawCenteredString(font, title, width / 2, Math.max(6, panelY - 28), 0xFFFFFFFF);
        if (firstTime) {
            g.drawCenteredString(font, Component.translatable("screen.township.creator_hint"), width / 2, Math.max(16, panelY - 16), 0xFFA0A0A0);
        }
        for (int i = 0; i < LABELS.length; i++) {
            int y = panelY + i * ROW;
            g.drawString(font, Component.translatable("screen.township.creator." + LABELS[i]), panelX, y + 6, 0xFFE0E0E0);
            int sw = swatch(i);
            int textX = panelX + 120;
            if (sw >= 0) {
                g.fill(textX, y + 4, textX + 12, y + 16, 0xFF000000);
                g.fill(textX + 1, y + 5, textX + 11, y + 15, 0xFF000000 | sw);
                textX += 16;
            }
            g.drawString(font, valueText(i), textX, y + 6, 0xFFFFFFFF);
        }
        if (minecraft != null && minecraft.player != null) {
            int px = panelX - 140;
            int top = panelY;
            int bottom = panelY + LABELS.length * ROW;
            g.fill(px, top, px + 120, bottom, 0x50000000);
            InventoryScreen.renderEntityInInventoryFollowsMouse(g, px, top, px + 120, bottom, 70, 0.0625F,
                    mouseX, mouseY, minecraft.player);
        }
    }
}
