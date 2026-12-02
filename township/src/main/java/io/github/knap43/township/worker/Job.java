package io.github.knap43.township.worker;

import io.github.knap43.township.town.SiteType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

import java.util.function.Supplier;

public enum Job {
    NONE("Unassigned", null, () -> null, ItemStack.EMPTY),
    BUILDER("Builder", null, BuilderJob::new, new ItemStack(Items.IRON_SHOVEL)),
    WOODCUTTER("Woodcutter", SiteType.FOREST, WoodcutterJob::new, new ItemStack(Items.IRON_AXE)),
    MINER("Miner", SiteType.QUARRY, MinerJob::new, new ItemStack(Items.IRON_PICKAXE)),
    FARMER("Farmer", SiteType.FARM, FarmerJob::new, new ItemStack(Items.IRON_HOE)),
    HERDER("Herder", SiteType.PASTURE, HerderJob::new, new ItemStack(Items.SHEARS)),
    FISHER("Fisher", SiteType.FISHERY, FisherJob::new, new ItemStack(Items.FISHING_ROD));

    public final String label;
    @Nullable
    public final SiteType site;
    private final Supplier<JobBehavior> factory;
    private final ItemStack tool;

    Job(String label, @Nullable SiteType site, Supplier<JobBehavior> factory, ItemStack tool) {
        this.label = label;
        this.site = site;
        this.factory = factory;
        this.tool = tool;
    }

    @Nullable
    JobBehavior create() {
        return factory.get();
    }

    /** The tool shown in the worker's hand; it is never spent. */
    public ItemStack tool() {
        return tool.copy();
    }

    public static Job byIndex(int i) {
        Job[] v = values();
        return v[Math.floorMod(i, v.length)];
    }
}
