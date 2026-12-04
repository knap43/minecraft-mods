package io.github.knap43.ironhorse;

import io.github.knap43.ironhorse.block.StationBlock;
import io.github.knap43.ironhorse.block.SwitchStandBlock;
import io.github.knap43.ironhorse.entity.CarKind;
import io.github.knap43.ironhorse.entity.CarMenu;
import io.github.knap43.ironhorse.entity.TrainCar;
import io.github.knap43.ironhorse.item.TrackToolItem;
import io.github.knap43.ironhorse.item.TrainCarItem;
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
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.EnumMap;
import java.util.Map;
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
                    .sound(SoundType.LANTERN).noOcclusion()));
    public static final DeferredBlock<SwitchStandBlock> SWITCH_STAND = BLOCKS.register("switch_stand",
            () -> new SwitchStandBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(1.5F)
                    .sound(SoundType.METAL).noOcclusion()));
    public static final DeferredItem<?> STATION_ITEM = ITEMS.registerSimpleBlockItem(STATION);
    public static final DeferredItem<?> SWITCH_STAND_ITEM = ITEMS.registerSimpleBlockItem(SWITCH_STAND);

    public static final DeferredItem<Item> TRACK = ITEMS.registerSimpleItem("railway_track");
    public static final DeferredItem<Item> WHEELSET = ITEMS.registerSimpleItem("wheelset");
    public static final DeferredItem<TrackToolItem> TRACK_LAYER = ITEMS.register("track_layer",
            () -> new TrackToolItem(new Item.Properties().stacksTo(1)));

    public static final Supplier<EntityType<TrainCar>> LOCOMOTIVE = car(CarKind.LOCOMOTIVE);
    public static final Supplier<EntityType<TrainCar>> TENDER = car(CarKind.TENDER);
    public static final Supplier<EntityType<TrainCar>> PASSENGER_CAR = car(CarKind.PASSENGER);
    public static final Supplier<EntityType<TrainCar>> FREIGHT_CAR = car(CarKind.FREIGHT);

    private static final Map<CarKind, DeferredItem<TrainCarItem>> CAR_ITEMS = new EnumMap<>(CarKind.class);

    static {
        CAR_ITEMS.put(CarKind.LOCOMOTIVE, carItem(CarKind.LOCOMOTIVE, LOCOMOTIVE));
        CAR_ITEMS.put(CarKind.TENDER, carItem(CarKind.TENDER, TENDER));
        CAR_ITEMS.put(CarKind.PASSENGER, carItem(CarKind.PASSENGER, PASSENGER_CAR));
        CAR_ITEMS.put(CarKind.FREIGHT, carItem(CarKind.FREIGHT, FREIGHT_CAR));
    }

    public static final Supplier<MenuType<CarMenu>> CAR_MENU = MENUS.register("car", () -> IMenuTypeExtension.create(CarMenu::client));

    public static final Supplier<SoundEvent> CHUFF = sound("chuff");
    public static final Supplier<SoundEvent> WHISTLE = sound("whistle");
    public static final Supplier<SoundEvent> CLACK = sound("clack");

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<TrackToolItem.TrackStart>> TRACK_START =
            COMPONENTS.registerComponentType("track_start", b -> b.persistent(TrackToolItem.TrackStart.CODEC)
                    .networkSynchronized(TrackToolItem.TrackStart.STREAM_CODEC));

    public static final Supplier<CreativeModeTab> TAB = TABS.register("main", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.ironhorse"))
            .icon(() -> new ItemStack(CAR_ITEMS.get(CarKind.LOCOMOTIVE).get()))
            .displayItems((params, out) -> {
                out.accept(TRACK_LAYER.get());
                out.accept(TRACK.get());
                out.accept(WHEELSET.get());
                for (CarKind k : CarKind.values()) out.accept(CAR_ITEMS.get(k).get());
                out.accept(STATION_ITEM.get());
                out.accept(SWITCH_STAND_ITEM.get());
            })
            .build());

    private IHRegistry() {
    }

    private static Supplier<EntityType<TrainCar>> car(CarKind kind) {
        return ENTITIES.register(kind.id, () -> EntityType.Builder.<TrainCar>of((type, level) -> new TrainCar(type, level, kind), MobCategory.MISC)
                .sized((float) kind.width, (float) kind.height)
                .clientTrackingRange(12)
                .updateInterval(1)
                .fireImmune()
                .build(kind.id));
    }

    private static DeferredItem<TrainCarItem> carItem(CarKind kind, Supplier<EntityType<TrainCar>> type) {
        return ITEMS.register(kind.id, () -> new TrainCarItem(kind, type, new Item.Properties().stacksTo(1)));
    }

    public static Item carItem(CarKind kind) {
        return CAR_ITEMS.get(kind).get();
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
