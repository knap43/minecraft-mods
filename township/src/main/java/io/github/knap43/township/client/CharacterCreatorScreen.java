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

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.IntSupplier;

/**
 * Lets a player design their own look, shown live on their character. With an MCA skin pack
 * loaded it offers the pack's skins, faces, hair and clothes; otherwise Township's own options.
 */
public class CharacterCreatorScreen extends Screen {
    private static final int ROW = 21;

    /** One editable line: which field it changes, how many choices there are, and how to show it. */
    private record Row(String label, int field, IntSupplier count) {
    }

    private final boolean firstTime;
    private final int[] fields;
    private final List<Row> rows = new ArrayList<>();
    private boolean pack;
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

    private boolean female() {
        return fields[0] == 1;
    }

    private void buildRows() {
        rows.clear();
        pack = ClientLooks.usingPack();
        McaPack p = McaPack.INSTANCE;
        rows.add(new Row(pack ? "gender" : "body", 0, () -> 2));
        rows.add(new Row("skin", 1, () -> Palettes.SKIN.length));
        if (pack) {
            rows.add(new Row("skin_texture", 10, () -> p.skins(female()).size()));
            rows.add(new Row("face", 11, () -> p.faces().size()));
            rows.add(new Row("hair_style", 12, () -> p.hair(female()).size()));
            rows.add(new Row("hair_colour", 3, () -> Palettes.HAIR.length));
            rows.add(new Row("eyes", 4, () -> Palettes.EYES.length));
            rows.add(new Row("clothing", 13, () -> p.wardrobe(female()).size()));
        } else {
            rows.add(new Row("hair_style", 2, () -> Palettes.HAIR_STYLES.length));
            rows.add(new Row("hair_colour", 3, () -> Palettes.HAIR.length));
            rows.add(new Row("eyes", 4, () -> Palettes.EYES.length));
            rows.add(new Row("facial_hair", 5, () -> Palettes.BEARDS.length));
            rows.add(new Row("outfit", 6, () -> Palettes.OUTFITS.length));
            rows.add(new Row("shirt", 7, () -> Palettes.CLOTH.length));
            rows.add(new Row("trousers", 8, () -> Palettes.CLOTH.length));
            rows.add(new Row("accent", 9, () -> Palettes.CLOTH.length));
        }
    }

    @Override
    protected void init() {
        buildRows();
        int panelW = 230;
        int totalW = 140 + panelW;
        int x0 = (width - totalW) / 2;
        panelX = x0 + 140;
        panelY = Math.max(30, (height - (rows.size() * ROW + 30)) / 2);
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            int y = panelY + i * ROW;
            addRenderableWidget(Button.builder(Component.literal("<"), b -> change(row, -1)).bounds(panelX + 96, y, 20, 20).build());
            addRenderableWidget(Button.builder(Component.literal(">"), b -> change(row, 1)).bounds(panelX + panelW - 20, y, 20, 20).build());
        }
        int by = panelY + rows.size() * ROW + 8;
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

    /** Pack choices are stored as free-running numbers; show and step them within the pack's range. */
    private int shown(Row row) {
        int n = Math.max(1, row.count.getAsInt());
        return Math.floorMod(fields[row.field], n);
    }

    private void change(Row row, int delta) {
        int n = Math.max(1, row.count.getAsInt());
        fields[row.field] = Math.floorMod(shown(row) + delta, n);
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

    private String valueText(Row row) {
        int v = shown(row);
        return switch (row.field) {
            case 0 -> pack ? (v == 1 ? "Female" : "Male") : (v == 1 ? "Slim" : "Broad");
            case 1 -> "Tone " + (v + 1);
            case 2 -> Palettes.HAIR_STYLES[v];
            case 3 -> Palettes.HAIR_NAMES[v];
            case 4 -> Palettes.EYE_NAMES[v];
            case 5 -> Palettes.BEARDS[v];
            case 6 -> Palettes.OUTFITS[v];
            case 7, 8, 9 -> Palettes.CLOTH_NAMES[v];
            default -> (v + 1) + " of " + row.count.getAsInt();
        };
    }

    private int swatch(Row row) {
        int v = shown(row);
        return switch (row.field) {
            case 1 -> pack ? PackSkins.skinSwatch(v) : Palettes.SKIN[v];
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
        Component hint = firstTime ? Component.translatable("screen.township.creator_hint")
                : pack ? Component.translatable("screen.township.creator_pack") : null;
        if (hint != null) g.drawCenteredString(font, hint, width / 2, Math.max(16, panelY - 16), 0xFFA0A0A0);
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            int y = panelY + i * ROW;
            g.drawString(font, Component.translatable("screen.township.creator." + row.label), panelX, y + 6, 0xFFE0E0E0);
            int sw = swatch(row);
            int textX = panelX + 120;
            if (sw >= 0) {
                g.fill(textX, y + 4, textX + 12, y + 16, 0xFF000000);
                g.fill(textX + 1, y + 5, textX + 11, y + 15, 0xFF000000 | sw);
                textX += 16;
            }
            g.drawString(font, valueText(row), textX, y + 6, 0xFFFFFFFF);
        }
        if (minecraft != null && minecraft.player != null) {
            int px = panelX - 140;
            int top = panelY;
            int bottom = panelY + rows.size() * ROW;
            g.fill(px, top, px + 120, bottom, 0x50000000);
            InventoryScreen.renderEntityInInventoryFollowsMouse(g, px, top, px + 120, bottom, 70, 0.0625F,
                    mouseX, mouseY, minecraft.player);
        }
    }
}
