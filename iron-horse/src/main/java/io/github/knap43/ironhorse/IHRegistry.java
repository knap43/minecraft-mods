package io.github.knap43.ironhorse;

import io.github.knap43.ironhorse.block.AssemblerBlock;
import io.github.knap43.ironhorse.block.BogieBlock;
import io.github.knap43.ironhorse.block.FacingBlock;
import io.github.knap43.ironhorse.block.StationBlock;
import io.github.knap43.ironhorse.block.SwitchStandBlock;
import io.github.knap43.ironhorse.entity.CarMenu;
import io.github.knap43.ironhorse.entity.TrainCar;
import io.github.knap43.ironhorse.item.TrackToolItem;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.function.Supplier;

public final class IHRegistry {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(IronHorse.MOD_ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(IronHorse.MOD_ID);
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, IronHorse.MOD_ID);
    private static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, IronHorse.MOD_ID);
    private static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, IronHorse.MOD_ID);
    private static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, IronHorse.MOD_ID);
    private static final DeferredRegister.DataComponents COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, IronHorse.MOD_ID);

    public static final DeferredBlock<StationBlock> STATION = BLOCKS.register("station",
            () -> new StationBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLUE).strength(1.5F)
                    .sound(SoundType.LANTERN).noOcclusion().lightLevel(s -> 15)));
    public static final DeferredBlock<SwitchStandBlock> SWITCH_STAND = BLOCKS.register("switch_stand",
            () -> new SwitchStandBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(1.5F)
                    .sound(SoundType.METAL).noOcclusion()));
    public static final DeferredItem<?> STATION_ITEM = ITEMS.registerSimpleBlockItem(STATION);
    public static final DeferredItem<?> SWITCH_STAND_ITEM = ITEMS.registerSimpleBlockItem(SWITCH_STAND);

    public static final DeferredItem<Item> TRACK = ITEMS.registerSimpleItem("railway_track");
    public static final DeferredItem<Item> WHEELSET = ITEMS.registerSimpleItem("wheelset");
    public static final DeferredItem<TrackToolItem> TRACK_LAYER = ITEMS.register("track_layer",
            () -> new TrackToolItem(new Item.Properties().stacksTo(1)));

    // The blocks cars are built from.
    public static final DeferredBlock<BogieBlock> BOGIE = BLOCKS.register("bogie",
            () -> new BogieBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(3F, 6F)
                    .sound(SoundType.METAL).noOcclusion().requiresCorrectToolForDrops()));
    public static final DeferredBlock<AssemblerBlock> ASSEMBLER = BLOCKS.register("assembler",
            () -> new AssemblerBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(3F, 6F)
                    .sound(SoundType.METAL).requiresCorrectToolForDrops()));
    public static final DeferredBlock<FacingBlock> FIREBOX = BLOCKS.register("firebox",
            () -> new FacingBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK).strength(3.5F)
                    .sound(SoundType.METAL).requiresCorrectToolForDrops(), false, false));
    public static final DeferredBlock<Block> BOILER = BLOCKS.registerSimpleBlock("boiler",
            BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_ORANGE).strength(3F, 6F).sound(SoundType.COPPER).requiresCorrectToolForDrops());
    public static final DeferredBlock<Block> WATER_TANK = BLOCKS.registerSimpleBlock("water_tank",
            BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(3F, 6F).sound(SoundType.METAL).requiresCorrectToolForDrops());
    public static final DeferredBlock<FacingBlock> REGULATOR = BLOCKS.register("regulator",
            () -> new FacingBlock(BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(2F)
                    .sound(SoundType.WOOD).noOcclusion(), true, true));
    public static final DeferredItem<?> BOGIE_ITEM = ITEMS.registerSimpleBlockItem(BOGIE);
    public static final DeferredItem<?> ASSEMBLER_ITEM = ITEMS.registerSimpleBlockItem(ASSEMBLER);
    public static final DeferredItem<?> FIREBOX_ITEM = ITEMS.registerSimpleBlockItem(FIREBOX);
    public static final DeferredItem<?> BOILER_ITEM = ITEMS.registerSimpleBlockItem(BOILER);
    public static final DeferredItem<?> WATER_TANK_ITEM = ITEMS.registerSimpleBlockItem(WATER_TANK);
    public static final DeferredBlock<io.github.knap43.ironhorse.block.HeadlightBlock> HEADLIGHT = BLOCKS.register("headlight",
            () -> new io.github.knap43.ironhorse.block.HeadlightBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(2F)
                    .sound(SoundType.LANTERN).noOcclusion()));
    public static final DeferredItem<?> REGULATOR_ITEM = ITEMS.registerSimpleBlockItem(REGULATOR);
    public static final DeferredItem<?> HEADLIGHT_ITEM = ITEMS.registerSimpleBlockItem(HEADLIGHT);

    public static final Supplier<EntityType<TrainCar>> TRAIN_CAR = ENTITIES.register("train_car",
            () -> EntityType.Builder.<TrainCar>of(TrainCar::new, MobCategory.MISC)
                    .sized(1F, 1F)
                    .clientTrackingRange(12)
                    .updateInterval(1)
                    .fireImmune()
                    .build("train_car"));

    public static final Supplier<MenuType<CarMenu>> CAR_MENU = MENUS.register("car", () -> IMenuTypeExtension.create(CarMenu::client));

    public static final Supplier<SoundEvent> CHUFF = sound("chuff");
    public static final Supplier<SoundEvent> WHISTLE = sound("whistle");
    public static final Supplier<SoundEvent> CLACK = sound("clack");

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<TrackToolItem.TrackStart>> TRACK_START =
            COMPONENTS.registerComponentType("track_start", b -> b.persistent(TrackToolItem.TrackStart.CODEC)
                    .networkSynchronized(TrackToolItem.TrackStart.STREAM_CODEC));

    public static final Supplier<CreativeModeTab> TAB = TABS.register("main", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.ironhorse"))
            .icon(() -> new ItemStack(FIREBOX_ITEM.get()))
            .displayItems((params, out) -> {
                out.accept(TRACK_LAYER.get());
                out.accept(TRACK.get());
                out.accept(WHEELSET.get());
                out.accept(BOGIE_ITEM.get());
                out.accept(ASSEMBLER_ITEM.get());
                out.accept(FIREBOX_ITEM.get());
                out.accept(BOILER_ITEM.get());
                out.accept(WATER_TANK_ITEM.get());
                out.accept(REGULATOR_ITEM.get());
                out.accept(HEADLIGHT_ITEM.get());
                out.accept(STATION_ITEM.get());
                out.accept(SWITCH_STAND_ITEM.get());
            })
            .build());

    private IHRegistry() {
    }

    private static Supplier<SoundEvent> sound(String name) {
        return SOUNDS.register(name, () -> SoundEvent.createVariableRangeEvent(IronHorse.id(name)));
    }

    static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        ENTITIES.register(bus);
        MENUS.register(bus);
        SOUNDS.register(bus);
        TABS.register(bus);
        COMPONENTS.register(bus);
    }
}
