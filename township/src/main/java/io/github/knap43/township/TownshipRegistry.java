package io.github.knap43.township;

import io.github.knap43.township.appearance.PlayerLook;
import io.github.knap43.township.item.RetiredItem;
import io.github.knap43.township.town.TownHallBlock;
import io.github.knap43.township.town.TownHallBlockEntity;
import io.github.knap43.township.worker.WorkerData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import com.mojang.serialization.Codec;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.util.function.Supplier;

public final class TownshipRegistry {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Township.MOD_ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Township.MOD_ID);
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, Township.MOD_ID);
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, Township.MOD_ID);
    private static final DeferredRegister.DataComponents COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, Township.MOD_ID);

    public static final DeferredBlock<TownHallBlock> TOWN_HALL = BLOCKS.register("town_hall",
            () -> new TownHallBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.WOOD).strength(2.5F).sound(SoundType.WOOD)));
    public static final DeferredItem<BlockItem> TOWN_HALL_ITEM = ITEMS.registerSimpleBlockItem(TOWN_HALL);

    /** Retired: sites and buildings are laid out on the town hall's map now. Kept for old worlds. */
    public static final DeferredItem<RetiredItem> SURVEY_ROD = ITEMS.register("survey_rod",
            () -> new RetiredItem(new Item.Properties().stacksTo(1)));
    public static final DeferredItem<RetiredItem> CONSTRUCTION_PLAN = ITEMS.register("construction_plan",
            () -> new RetiredItem(new Item.Properties().stacksTo(16)));

    public static final DeferredItem<io.github.knap43.township.item.CommandBatonItem> COMMAND_BATON = ITEMS.register("command_baton",
            () -> new io.github.knap43.township.item.CommandBatonItem(new Item.Properties().stacksTo(1)));

    public static final Supplier<BlockEntityType<TownHallBlockEntity>> TOWN_HALL_BE = BLOCK_ENTITIES.register("town_hall",
            () -> BlockEntityType.Builder.of(TownHallBlockEntity::new, TOWN_HALL.get()).build(null));

    public static final Supplier<AttachmentType<WorkerData>> WORKER = ATTACHMENTS.register("worker",
            () -> AttachmentType.serializable(WorkerData::new).build());
    public static final Supplier<AttachmentType<PlayerLook>> PLAYER_LOOK = ATTACHMENTS.register("player_look",
            () -> AttachmentType.serializable(PlayerLook::new).copyOnDeath().build());

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<BlockPos>> CORNER_A =
            COMPONENTS.registerComponentType("corner_a", b -> b.persistent(BlockPos.CODEC).networkSynchronized(BlockPos.STREAM_CODEC));
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<BlockPos>> CORNER_B =
            COMPONENTS.registerComponentType("corner_b", b -> b.persistent(BlockPos.CODEC).networkSynchronized(BlockPos.STREAM_CODEC));
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<String>> BLUEPRINT =
            COMPONENTS.registerComponentType("blueprint", b -> b.persistent(Codec.STRING).networkSynchronized(ByteBufCodecs.STRING_UTF8));
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<BlockPos>> TOWN =
            COMPONENTS.registerComponentType("town", b -> b.persistent(BlockPos.CODEC).networkSynchronized(BlockPos.STREAM_CODEC));

    private TownshipRegistry() {
    }

    static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        BLOCK_ENTITIES.register(bus);
        ATTACHMENTS.register(bus);
        COMPONENTS.register(bus);
        bus.addListener(TownshipRegistry::creativeTabs);
    }

    private static void creativeTabs(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS) {
            event.accept(TOWN_HALL_ITEM);
        }
        if (event.getTabKey() == CreativeModeTabs.COMBAT) event.accept(COMMAND_BATON);
    }
}
