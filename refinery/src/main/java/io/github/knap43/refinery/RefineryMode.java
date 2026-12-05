package io.github.knap43.refinery;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/** What the refinery makes, and how much cobblestone each one costs. */
public enum RefineryMode {
    COAL(Items.COAL, 4),
    IRON(Items.IRON_INGOT, 8);

    public final Item result;
    public final int cost;

    RefineryMode(Item result, int cost) {
        this.result = result;
        this.cost = cost;
    }

    public RefineryMode next() {
        return values()[(ordinal() + 1) % values().length];
    }

    public static RefineryMode byId(int id) {
        return id >= 0 && id < values().length ? values()[id] : COAL;
    }

    public String key() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }
}
