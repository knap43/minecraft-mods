package io.github.knap43.township.worker;

import io.github.knap43.township.town.SiteType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

import java.util.function.Supplier;

public enum Job {
    NONE("Unassigned", "none", null, () -> null, ItemStack.EMPTY),
    BUILDER("Builder", "mason", null, BuilderJob::new, new ItemStack(Items.IRON_SHOVEL)),
    WOODCUTTER("Woodcutter", "fletcher", SiteType.FOREST, WoodcutterJob::new, new ItemStack(Items.IRON_AXE)),
    MINER("Miner", "toolsmith", SiteType.QUARRY, MinerJob::new, new ItemStack(Items.IRON_PICKAXE)),
    FARMER("Farmer", "farmer", SiteType.FARM, FarmerJob::new, new ItemStack(Items.IRON_HOE)),
    HERDER("Herder", "shepherd", SiteType.PASTURE, HerderJob::new, new ItemStack(Items.SHEARS)),
    FISHER("Fisher", "fisherman", SiteType.FISHERY, FisherJob::new, new ItemStack(Items.FISHING_ROD)),
    /** Arms itself from the stockpile; its weapon is its own, not a tool shown in hand. */
    GUARD("Guard", "weaponsmith", null, GuardJob::new, ItemStack.EMPTY),
    /** Guards the town while at home, and goes to war at its owner's side when called (see {@link Soldiers}). */
    SOLDIER("Soldier", "armorer", null, GuardJob::new, ItemStack.EMPTY);

    /** Jobs that bear arms: they keep at it through the night and stand their ground in danger. */
    public boolean armed() {
        return this == GUARD || this == SOLDIER;
    }

    public final String label;
    /** The vanilla profession whose working clothes the job wears. */
    public final String outfit;
    @Nullable
    public final SiteType site;
    private final Supplier<JobBehavior> factory;
    private final ItemStack tool;

    Job(String label, String outfit, @Nullable SiteType site, Supplier<JobBehavior> factory, ItemStack tool) {
        this.label = label;
        this.outfit = outfit;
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
