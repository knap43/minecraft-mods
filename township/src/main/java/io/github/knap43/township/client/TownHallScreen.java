package io.github.knap43.township.client;

import com.mojang.blaze3d.systems.RenderSystem;
import io.github.knap43.township.blueprint.Blueprint;
import io.github.knap43.township.crafting.Crafting;
import io.github.knap43.township.blueprint.Blueprints;
import io.github.knap43.township.network.TownSnapshot;
import io.github.knap43.township.network.TownshipNetwork.TownAction;
import io.github.knap43.township.town.SiteType;
import io.github.knap43.township.town.TownActions;
import io.github.knap43.township.town.TownHallBlockEntity;
import io.github.knap43.township.worker.Job;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** Management screen for a town: workers, work sites, construction and the stockpile. */
public class TownHallScreen extends Screen {
    private static final int MIN_W = 352, MIN_H = 232, MAX_W = 600, MAX_H = 400, ROW = 22;
    /** The window grows with the screen, so long names and statuses fit. */
    private int W = MIN_W, H = MIN_H;
    private static final String[] TABS = {"workers", "sites", "construction", "storage"};

    private TownSnapshot snap;
    private final Map<String, Map<Item, Integer>> rawCache = new java.util.HashMap<>();
    private int tab, scroll, newSiteType, refreshTimer;
    private int left, top;
    /** The construction tab's search box, kept across rebuilds so typing is not interrupted. */
    private EditBox search;
    /** The box the town's new name is typed into, while it is being renamed. */
    private EditBox renameBox;
    private boolean renaming;
    private String query = "";
    private final Map<Blueprint, String> searchText = new java.util.HashMap<>();

    /** One line of the construction list: a heading, an order, or a catalogue entry. */
    private record ConstructionRow(String heading, TownSnapshot.OrderRow order, Blueprint blueprint, String group, int count,
                                   io.github.knap43.township.town.TownIndex.Entry town) {
        ConstructionRow(String heading, TownSnapshot.OrderRow order, Blueprint blueprint) {
            this(heading, order, blueprint, null, 0, null);
        }

        ConstructionRow(String group, int count) {
            this(null, null, null, group, count, null);
        }

        ConstructionRow(io.github.knap43.township.town.TownIndex.Entry town) {
            this(null, null, null, null, 0, town);
        }
    }

    /** What an order is called on screen: its blueprint's name, or for a railway, where it goes. */
    private static String orderName(TownSnapshot.OrderRow o) {
        if (o.blueprint().startsWith("railway:")) {
            return Component.translatable("screen.township.railway_to", o.blueprint().substring("railway:".length())).getString();
        }
        Blueprint b = Blueprints.get(o.blueprint());
        return b == null ? o.blueprint() : b.name;
    }

    /** Towns a railway could run to from here, nearest first, if Iron Horse is installed. */
    private List<io.github.knap43.township.town.TownIndex.Entry> railwayDestinations() {
        if (!net.neoforged.fml.ModList.get().isLoaded("ironhorse") || minecraft == null || minecraft.level == null) return List.of();
        ResourceLocation dim = minecraft.level.dimension().location();
        BlockPos here = snap.hall();
        int max = io.github.knap43.township.railway.Railways.MAX_DISTANCE;
        List<io.github.knap43.township.town.TownIndex.Entry> out = new ArrayList<>();
        for (io.github.knap43.township.town.TownIndex.Entry e : ClientTowns.all()) {
            if (!e.dimension().equals(dim) || e.hall().equals(here) || e.hall().distSqr(here) > (double) max * max) continue;
            if (!query.isBlank() && !townLabel(e).toLowerCase(Locale.ROOT).contains(query.toLowerCase(Locale.ROOT).trim())) continue;
            out.add(e);
        }
        out.sort(java.util.Comparator.comparingDouble(e -> e.hall().distSqr(here)));
        return out;
    }

    private static String townLabel(io.github.knap43.township.town.TownIndex.Entry e) {
        return e.name().isEmpty() ? e.ownerName() : e.name();
    }

    /** Catalogue groups the player has opened; kept for the session. */
    private static final java.util.Set<String> OPEN_GROUPS = new java.util.HashSet<>();
    /** The construction tab as it was when the map was opened from it, to come back to. */
    private static String keptQuery = "";
    private static int keptScroll;
    private static boolean returning;
    private static final int THUMB = 20;

    public TownHallScreen(TownSnapshot snapshot) {
        this(snapshot, 0);
        returning = false;
        query = "";
        scroll = 0;
    }

    public TownHallScreen(TownSnapshot snapshot, int tab) {
        super(Component.translatable("screen.township.town_hall"));
        this.snap = snapshot;
        this.tab = tab;
        if (returning && tab == 2) {
            query = keptQuery;
            scroll = keptScroll;
        }
        returning = false;
    }

    BlockPos hall() {
        return snap.hall();
    }

    void update(TownSnapshot snapshot) {
        this.snap = snapshot;
        rebuildWidgets();
    }

    @Override
    protected void rebuildWidgets() {
        boolean typing = search != null && search.isFocused();
        super.rebuildWidgets();
        if (renaming) setFocused(renameBox);
        else if (typing && tab == 2) setFocused(search);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private void send(int action, UUID target, int arg, String text) {
        PacketDistributor.sendToServer(new TownAction(snap.hall(), action, target, arg, text));
    }

    private void send(int action, int arg) {
        send(action, TownAction.NONE, arg, "");
    }

    private int listTop() {
        return top + 48;
    }

    private int visibleRows() {
        return (H - 48 - 34) / ROW;
    }

    // ---- layout ----------------------------------------------------------------------------

    @Override
    protected void init() {
        W = Math.min(width - 8, Math.max(MIN_W, Math.min(MAX_W, width - 40)));
        H = Math.min(height - 8, Math.max(MIN_H, Math.min(MAX_H, height - 40)));
        left = (width - W) / 2;
        top = (height - H) / 2;
        int tabW = (W - 16) / TABS.length;
        for (int i = 0; i < TABS.length; i++) {
            int index = i;
            Button b = Button.builder(Component.translatable("screen.township.tab." + TABS[i]), btn -> {
                tab = index;
                scroll = 0;
                rebuildWidgets();
            }).bounds(left + 8 + i * tabW, top + 22, tabW - 2, 18).build();
            b.active = tab != i;
            addRenderableWidget(b);
        }
        initRename();
        if (tab != 0) jobMenuFor = null;
        scroll = Math.max(0, Math.min(scroll, Math.max(0, rowCount() - visibleRows())));
        switch (tab) {
            case 0 -> initWorkers();
            case 1 -> initSites();
            case 2 -> initConstruction();
            default -> {
            }
        }
    }

    /** The rename button beside the title, or while renaming, the box for the new name. */
    private void initRename() {
        // A free settlement names itself: only a town with an owner, which sends its name, can be renamed.
        if (snap.name().isEmpty()) {
            renaming = false;
            return;
        }
        if (!renaming) {
            addRenderableWidget(Button.builder(Component.translatable("screen.township.rename"), b -> {
                renaming = true;
                renameBox = null;
                rebuildWidgets();
            }).bounds(left + W - 68, top + 4, 60, 16).build());
            return;
        }
        if (renameBox == null) {
            renameBox = new EditBox(font, 0, 0, 0, 0, Component.translatable("screen.township.rename"));
            renameBox.setMaxLength(TownHallBlockEntity.MAX_NAME);
            renameBox.setValue(snap.name());
        }
        renameBox.setRectangle(W - 84, 16, left + 8, top + 4);
        addRenderableWidget(renameBox);
        addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> finishRename(true))
                .bounds(left + W - 68, top + 4, 60, 16).build());
    }

    private void finishRename(boolean keep) {
        if (keep && !renameBox.getValue().isBlank()) send(TownActions.RENAME, TownAction.NONE, 0, renameBox.getValue());
        renaming = false;
        renameBox = null;
        rebuildWidgets();
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (jobMenuFor != null && key == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE) {
            jobMenuFor = null;
            return true;
        }
        if (renaming) {
            if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER || key == org.lwjgl.glfw.GLFW.GLFW_KEY_KP_ENTER) {
                finishRename(true);
                return true;
            }
            if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE) {
                finishRename(false);
                return true;
            }
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    private int rowCount() {
        return switch (tab) {
            case 0 -> snap.workers().size();
            case 1 -> snap.sites().size();
            case 2 -> constructionRows().size();
            default -> (snap.stock().size() + stockColumns() - 1) / stockColumns();
        };
    }

    private int stockColumns() {
        return Math.max(1, (W - 24) / 20);
    }

    /** Where the job button of a hired worker starts; the site and dismiss buttons follow it. */
    private int jobX() {
        return left + W - 180;
    }

    /** The worker whose job list is open, if any, and where the list is drawn. */
    @org.jetbrains.annotations.Nullable
    private UUID jobMenuFor;
    private int jobMenuX, jobMenuY, jobMenuButtonY;
    private static final int MENU_ROW = 12, MENU_W = 74;

    /** The job under the mouse in the open list, or -1. */
    private int jobMenuIndex(double mouseX, double mouseY) {
        if (jobMenuFor == null || mouseX < jobMenuX || mouseX >= jobMenuX + MENU_W || mouseY < jobMenuY + 1) return -1;
        int i = (int) ((mouseY - jobMenuY - 1) / MENU_ROW);
        return i < Job.values().length ? i : -1;
    }

    private void renderJobMenu(GuiGraphics g, int mouseX, int mouseY) {
        if (jobMenuFor == null) return;
        int current = -1;
        for (TownSnapshot.WorkerRow w : snap.workers()) if (w.uuid().equals(jobMenuFor)) current = w.job();
        int h = Job.values().length * MENU_ROW + 2;
        g.pose().pushPose();
        g.pose().translate(0, 0, 400);
        g.fill(jobMenuX, jobMenuY, jobMenuX + MENU_W, jobMenuY + h, 0xF0100C08);
        g.renderOutline(jobMenuX, jobMenuY, MENU_W, h, 0xFF8A6A3A);
        int hover = jobMenuIndex(mouseX, mouseY);
        for (int i = 0; i < Job.values().length; i++) {
            int y = jobMenuY + 1 + i * MENU_ROW;
            if (i == hover) g.fill(jobMenuX + 1, y, jobMenuX + MENU_W - 1, y + MENU_ROW, 0x40FFFFFF);
            g.drawString(font, Job.values()[i].label, jobMenuX + 5, y + 2, i == current ? 0xFFE8C880 : 0xFFFFFFFF);
        }
        g.pose().popPose();
    }

    private void initWorkers() {
        List<TownSnapshot.WorkerRow> rows = snap.workers();
        for (int i = 0; i < visibleRows() && scroll + i < rows.size(); i++) {
            TownSnapshot.WorkerRow w = rows.get(scroll + i);
            int y = listTop() + i * ROW;
            if (!w.hired()) {
                addRenderableWidget(Button.builder(Component.translatable("screen.township.hire"),
                        b -> send(TownActions.HIRE, w.uuid(), 0, "")).bounds(left + W - 62, y, 54, 20).build());
                continue;
            }
            Job job = Job.byIndex(w.job());
            addRenderableWidget(Button.builder(Component.literal(job.label + " ▾"), b -> {
                // The button opens the list of jobs beneath it, or above it near the bottom of the screen.
                boolean open = w.uuid().equals(jobMenuFor);
                jobMenuFor = open ? null : w.uuid();
                jobMenuX = jobX();
                jobMenuButtonY = y;
                int h = Job.values().length * MENU_ROW + 2;
                jobMenuY = y + 20 + h <= height - 4 ? y + 20 : y - h;
            }).bounds(jobX(), y, 74, 20).build());

            Button site = Button.builder(Component.literal(w.site() >= 0 && job.site != null ? "#" + w.site() : "—"), b -> {
                List<Integer> ids = new ArrayList<>();
                for (TownSnapshot.SiteRow s : snap.sites()) if (job.site != null && s.type() == job.site.ordinal()) ids.add(s.id());
                if (ids.isEmpty()) return;
                int at = ids.indexOf(w.site());
                send(TownActions.SET_SITE, w.uuid(), ids.get((at + 1) % ids.size()), "");
            }).bounds(jobX() + 76, y, 40, 20).tooltip(net.minecraft.client.gui.components.Tooltip.create(
                    Component.translatable("screen.township.site_hint"))).build();
            site.active = job.site != null;
            addRenderableWidget(site);

            addRenderableWidget(Button.builder(Component.translatable("screen.township.dismiss"),
                    b -> send(TownActions.DISMISS, w.uuid(), 0, "")).bounds(left + W - 62, y, 54, 20).build());
        }
    }

    private void initSites() {
        List<TownSnapshot.SiteRow> rows = snap.sites();
        for (int i = 0; i < visibleRows() && scroll + i < rows.size(); i++) {
            TownSnapshot.SiteRow s = rows.get(scroll + i);
            addRenderableWidget(Button.builder(Component.translatable("screen.township.remove"),
                    b -> send(TownActions.DELETE_SITE, s.id())).bounds(left + W - 62, listTop() + i * ROW, 54, 20).build());
        }
        int y = top + H - 28;
        addRenderableWidget(Button.builder(Component.literal(SiteType.byIndex(newSiteType).label), b -> {
            newSiteType = (newSiteType + 1) % SiteType.values().length;
            rebuildWidgets();
        }).bounds(left + 8, y, 92, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("screen.township.mark_site"),
                b -> minecraft.setScreen(PlannerScreen.forSite(snap, 1, newSiteType))).bounds(left + 102, y, 140, 20).build());
    }

    private List<ConstructionRow> constructionRows() {
        List<ConstructionRow> rows = new ArrayList<>();
        if (!snap.orders().isEmpty()) {
            rows.add(new ConstructionRow("screen.township.under_construction", null, null));
            for (TownSnapshot.OrderRow o : snap.orders()) rows.add(new ConstructionRow(null, o, null));
        }
        rows.add(new ConstructionRow("screen.township.catalogue", null, null));
        int before = rows.size();
        // Township's own blueprints first, then each group under a heading that opens and closes.
        java.util.Map<String, List<Blueprint>> groups = new java.util.LinkedHashMap<>();
        for (Blueprint b : Blueprints.all().values()) {
            if (!matches(b)) continue;
            if (b.group.isEmpty()) rows.add(new ConstructionRow(null, null, b));
            else groups.computeIfAbsent(b.group, k -> new ArrayList<>()).add(b);
        }
        boolean searching = !query.isBlank();
        for (java.util.Map.Entry<String, List<Blueprint>> g : groups.entrySet()) {
            rows.add(new ConstructionRow(g.getKey(), g.getValue().size()));
            if (searching || OPEN_GROUPS.contains(g.getKey())) for (Blueprint b : g.getValue()) rows.add(new ConstructionRow(null, null, b));
        }
        // Railways to other towns, under a heading of their own.
        List<io.github.knap43.township.town.TownIndex.Entry> towns = railwayDestinations();
        if (!towns.isEmpty()) {
            String railways = Component.translatable("screen.township.railways").getString();
            rows.add(new ConstructionRow(railways, towns.size()));
            if (searching || OPEN_GROUPS.contains(railways)) for (var t : towns) rows.add(new ConstructionRow(t));
        }
        if (rows.size() == before) rows.add(new ConstructionRow("screen.township.no_match", null, null));
        return rows;
    }

    /** Whether every word of the search turns up in the blueprint's name, description or id. */
    private boolean matches(Blueprint b) {
        if (query.isBlank()) return true;
        String text = searchText.computeIfAbsent(b, k -> (k.name + " " + k.description + " " + k.id.replace('_', ' ')).toLowerCase(Locale.ROOT));
        for (String word : query.toLowerCase(Locale.ROOT).trim().split("\\s+")) if (!text.contains(word)) return false;
        return true;
    }

    private void initConstruction() {
        if (search == null) {
            search = new EditBox(font, 0, 0, 0, 0, Component.translatable("screen.township.search"));
            search.setHint(Component.translatable("screen.township.search").withStyle(ChatFormatting.DARK_GRAY));
            search.setMaxLength(64);
            search.setValue(query);
            search.setResponder(text -> {
                if (text.equals(query)) return;
                query = text;
                scroll = 0;
                rebuildWidgets();
            });
        }
        search.setRectangle(W - 16, 18, left + 8, top + H - 27);
        addRenderableWidget(search);
        List<ConstructionRow> rows = constructionRows();
        for (int i = 0; i < visibleRows() && scroll + i < rows.size(); i++) {
            ConstructionRow r = rows.get(scroll + i);
            int y = listTop() + i * ROW;
            if (r.order != null) {
                addRenderableWidget(Button.builder(Component.translatable("screen.township.cancel"),
                        b -> send(TownActions.CANCEL_ORDER, r.order.id())).bounds(left + W - 62, y, 54, 20).build());
            } else if (r.town != null) {
                addRenderableWidget(Button.builder(Component.translatable("screen.township.lay_railway"),
                        b -> send(TownActions.PLAN_RAILWAY, TownAction.NONE, 0, TownActions.encode(r.town.hall())))
                        .bounds(left + W - 62, y, 54, 20).build());
            } else if (r.blueprint != null) {
                addRenderableWidget(Button.builder(Component.translatable("screen.township.place"),
                        b -> {
                            keptQuery = query;
                            keptScroll = scroll;
                            returning = true;
                            minecraft.setScreen(PlannerScreen.forBuilding(snap, 2, r.blueprint));
                        }).bounds(left + W - 62, y, 54, 20).build());
            }
        }
    }

    // ---- drawing ---------------------------------------------------------------------------

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(g, mouseX, mouseY, partialTick);
        g.fill(left, top, left + W, top + H, 0xF0201A14);
        g.renderOutline(left, top, W, H, 0xFF8A6A3A);
        g.fill(left + 4, listTop() - 4, left + W - 4, listTop() + visibleRows() * ROW, 0x60000000);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        if (!renaming) {
            g.drawString(font, fit(title.getString() + (snap.owner().isEmpty() ? "" : " — " + snap.owner()), W - 84), left + 8, top + 8, 0xFFE8D8B0);
        }
        switch (tab) {
            case 0 -> renderWorkers(g);
            case 1 -> renderSites(g);
            case 2 -> renderConstruction(g, mouseX, mouseY);
            default -> renderStorage(g, mouseX, mouseY);
        }
        if (rowCount() > visibleRows()) {
            int trackH = visibleRows() * ROW;
            int thumbH = Math.max(12, trackH * visibleRows() / rowCount());
            int thumbY = listTop() + (trackH - thumbH) * scroll / Math.max(1, rowCount() - visibleRows());
            g.fill(left + W - 6, thumbY, left + W - 4, thumbY + thumbH, 0xFFB09060);
        }
        renderJobMenu(g, mouseX, mouseY);
    }

    private String fit(String s, int width) {
        if (font.width(s) <= width) return s;
        return font.plainSubstrByWidth(s, width - font.width("…")) + "…";
    }

    private void renderWorkers(GuiGraphics g) {
        List<TownSnapshot.WorkerRow> rows = snap.workers();
        g.drawString(font, Component.translatable("screen.township.population", snap.townsfolk(), snap.beds()), left + 10, top + H - 24, 0xFF9A9080);
        if (rows.isEmpty()) {
            g.drawWordWrap(font, Component.translatable("screen.township.no_villagers"), left + 12, listTop() + 4, W - 24, 0xFFB0A080);
            return;
        }
        for (int i = 0; i < visibleRows() && scroll + i < rows.size(); i++) {
            TownSnapshot.WorkerRow w = rows.get(scroll + i);
            int y = listTop() + i * ROW;
            ResourceLocation skin = ClientLooks.villager(w.uuid(), w.profession(), false).texture();
            RenderSystem.enableBlend();
            g.blit(skin, left + 10, y + 2, 16, 16, 8, 8, 8, 8, 64, 64);
            g.blit(skin, left + 10, y + 2, 16, 16, 40, 8, 8, 8, 64, 64);
            int textW = (w.hired() ? jobX() - left - 4 : W - 66) - 32;
            g.drawString(font, fit(w.name(), textW), left + 30, y + 1, w.hired() ? 0xFFFFFFFF : 0xFFC0C0C0);
            g.drawString(font, fit(w.status(), textW), left + 30, y + 11, 0xFF9A9080);
        }
    }

    private void renderSites(GuiGraphics g) {
        List<TownSnapshot.SiteRow> rows = snap.sites();
        if (rows.isEmpty()) {
            g.drawWordWrap(font, Component.translatable("screen.township.no_sites"), left + 12, listTop() + 4, W - 24, 0xFFB0A080);
            return;
        }
        for (int i = 0; i < visibleRows() && scroll + i < rows.size(); i++) {
            TownSnapshot.SiteRow s = rows.get(scroll + i);
            int y = listTop() + i * ROW;
            SiteType type = SiteType.byIndex(s.type());
            String size = (s.max().getX() - s.min().getX() + 1) + "×" + (s.max().getY() - s.min().getY() + 1) + "×" + (s.max().getZ() - s.min().getZ() + 1);
            g.drawString(font, type.label + " #" + s.id(), left + 12, y + 1, 0xFFFFFFFF);
            g.drawString(font, size + "  ·  " + s.min().getX() + ", " + s.min().getY() + ", " + s.min().getZ()
                    + "  ·  " + s.workers() + " " + (s.workers() == 1 ? "worker" : "workers"), left + 12, y + 11, 0xFF9A9080);
        }
    }

    private void renderConstruction(GuiGraphics g, int mouseX, int mouseY) {
        BlueprintThumbnails.newFrame();
        List<ConstructionRow> rows = constructionRows();
        Blueprint hovered = null;
        for (int i = 0; i < visibleRows() && scroll + i < rows.size(); i++) {
            ConstructionRow r = rows.get(scroll + i);
            int y = listTop() + i * ROW;
            if (r.heading != null) {
                g.drawString(font, Component.translatable(r.heading).withStyle(ChatFormatting.BOLD), left + 10, y + 7, 0xFFE8C880);
            } else if (r.group != null) {
                boolean open = !query.isBlank() || OPEN_GROUPS.contains(r.group);
                if (query.isBlank() && mouseX >= left + 4 && mouseX < left + W - 4 && mouseY >= y && mouseY < y + ROW) {
                    g.fill(left + 6, y + 1, left + W - 8, y + ROW - 1, 0x30FFFFFF);
                }
                g.drawString(font, (open ? "▾ " : "▸ ") + r.group + "  (" + r.count + ")", left + 12, y + 7, 0xFFE8C880);
            } else if (r.order != null) {
                int barW = 90, barX = left + W - 66 - 34 - barW;
                g.drawString(font, fit(orderName(r.order), barX - left - 18), left + 12, y + 1, 0xFFFFFFFF);
                g.fill(barX, y + 3, barX + barW, y + 8, 0xFF3A3028);
                g.fill(barX, y + 3, barX + barW * r.order.progress() / 100, y + 8, 0xFF7FB04A);
                g.drawString(font, r.order.progress() + "%", barX + barW + 4, y + 1, 0xFFC0C0C0);
                g.drawString(font, fit(r.order.status(), W - 90), left + 12, y + 11, 0xFF9A9080);
            } else if (r.town != null) {
                var t = r.town;
                int blocks = (int) Math.round(Math.sqrt(t.hall().distSqr(snap.hall())));
                Component kind = Component.translatable("settlement.township."
                        + io.github.knap43.township.settlement.SettlementTier.byIndex(Math.max(0, t.tier())).label);
                String who = t.free() ? Component.translatable("screen.township.railway_free", kind).getString() : t.ownerName();
                g.drawString(font, fit(townLabel(t), W - 90), left + 12, y + 1, 0xFFFFFFFF);
                g.drawString(font, fit(Component.translatable("screen.township.railway_distance", blocks, who).getString(), W - 90),
                        left + 12, y + 11, 0xFF9A9080);
            } else if (r.blueprint != null) {
                Blueprint b = r.blueprint;
                int textX = left + 12 + THUMB + 4;
                ResourceLocation thumb = BlueprintThumbnails.get(b, THUMB);
                if (thumb != null) {
                    RenderSystem.enableBlend();
                    g.blit(thumb, left + 12, y + 1, 0, 0, THUMB, THUMB, THUMB, THUMB);
                    RenderSystem.disableBlend();
                }
                g.drawString(font, fit(b.name, left + W - 66 - textX), textX, y + 1, 0xFFFFFFFF);
                g.drawString(font, fit(b.sizeX + "×" + b.sizeY + "×" + b.sizeZ + "  ·  " + b.description, left + W - 66 - textX), textX, y + 11, 0xFF9A9080);
                if (mouseX >= left + 8 && mouseX < left + W - 66 && mouseY >= y && mouseY < y + ROW) hovered = b;
            }
        }
        if (hovered != null) {
            List<Component> lines = new ArrayList<>();
            lines.add(Component.translatable("screen.township.materials").withStyle(ChatFormatting.GOLD));
            for (Map.Entry<Item, Integer> e : rawMaterials(hovered).entrySet()) {
                lines.add(Component.literal(e.getValue() + " × ").append(Crafting.label(e.getKey(), true)));
            }
            lines.add(Component.translatable("screen.township.materials_hint").withStyle(ChatFormatting.DARK_GRAY));
            g.renderComponentTooltip(font, lines, mouseX, mouseY);
        }
    }

    /** A blueprint's materials broken down to raw ones, worked out once per screen. */
    private Map<Item, Integer> rawMaterials(Blueprint b) {
        return rawCache.computeIfAbsent(b.id, id -> {
            if (minecraft == null || minecraft.level == null) return b.materials();
            Crafting recipes = Crafting.of(minecraft.level.getRecipeManager(), minecraft.level.registryAccess());
            return recipes.raw(b.materials(), true);
        });
    }

    private void renderStorage(GuiGraphics g, int mouseX, int mouseY) {
        List<TownSnapshot.StockRow> stock = snap.stock();
        int y0 = listTop();
        if (snap.containers() == 0) {
            g.drawWordWrap(font, Component.translatable("screen.township.no_storage"), left + 12, y0 + 4, W - 24, 0xFFB0A080);
            return;
        }
        g.drawString(font, Component.translatable("screen.township.storage_info", snap.containers()), left + 10, top + H - 24, 0xFF9A9080);
        ItemStack hoveredStack = null;
        int cols = stockColumns();
        for (int i = scroll * cols; i < stock.size(); i++) {
            int slot = i - scroll * cols;
            int row = slot / cols;
            if (row >= visibleRows()) break;
            int x = left + 12 + (slot % cols) * 20;
            int y = y0 + row * ROW + 2;
            ItemStack s = new ItemStack(stock.get(i).item());
            g.renderItem(s, x, y);
            int n = stock.get(i).count();
            g.renderItemDecorations(font, s, x, y, n >= 10000 ? n / 1000 + "k" : n >= 1000 ? String.format("%.1fk", n / 1000.0) : String.valueOf(n));
            if (mouseX >= x && mouseX < x + 16 && mouseY >= y && mouseY < y + 16) hoveredStack = s;
        }
        if (hoveredStack != null) g.renderTooltip(font, hoveredStack, mouseX, mouseY);
    }

    // ---- input -----------------------------------------------------------------------------

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        // An open job list takes the click: a job picked from it, or anywhere else, closes it.
        if (jobMenuFor != null) {
            int i = jobMenuIndex(mouseX, mouseY);
            UUID who = jobMenuFor;
            if (i >= 0) {
                send(TownActions.SET_JOB, who, i, "");
                jobMenuFor = null;
                minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                        net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1.0F));
                return true;
            }
            jobMenuFor = null;
            // A click on the button that opened it only closes it.
            if (mouseX >= jobMenuX && mouseX < jobMenuX + MENU_W && mouseY >= jobMenuButtonY && mouseY < jobMenuButtonY + 20) return true;
        }
        if (super.mouseClicked(mouseX, mouseY, button)) return true;
        // A group's heading opens or closes it.
        if (tab == 2 && button == 0 && query.isBlank() && mouseX >= left + 4 && mouseX < left + W - 4 && mouseY >= listTop()) {
            int i = (int) ((mouseY - listTop()) / ROW);
            List<ConstructionRow> rows = constructionRows();
            if (i < visibleRows() && scroll + i < rows.size() && rows.get(scroll + i).group != null) {
                String group = rows.get(scroll + i).group;
                if (!OPEN_GROUPS.remove(group)) OPEN_GROUPS.add(group);
                minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                        net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1.0F));
                rebuildWidgets();
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        jobMenuFor = null;
        int max = Math.max(0, rowCount() - visibleRows());
        int next = Math.max(0, Math.min(max, scroll - (int) Math.signum(scrollY)));
        if (next != scroll) {
            scroll = next;
            rebuildWidgets();
        }
        return true;
    }

    @Override
    public void tick() {
        if (++refreshTimer >= 40) {
            refreshTimer = 0;
            send(TownActions.REFRESH, 0);
        }
    }
}
