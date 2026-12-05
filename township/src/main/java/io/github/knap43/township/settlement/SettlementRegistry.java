package io.github.knap43.township.settlement;

import io.github.knap43.township.Township;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** The settlement structure that takes the place of vanilla villages, and its pieces. */
public final class SettlementRegistry {
    private static final DeferredRegister<StructureType<?>> TYPES = DeferredRegister.create(Registries.STRUCTURE_TYPE, Township.MOD_ID);
    private static final DeferredRegister<StructurePieceType> PIECES = DeferredRegister.create(Registries.STRUCTURE_PIECE, Township.MOD_ID);

    public static final DeferredHolder<StructureType<?>, StructureType<SettlementStructure>> SETTLEMENT =
            TYPES.register("settlement", () -> () -> SettlementStructure.CODEC);
    public static final DeferredHolder<StructurePieceType, StructurePieceType> BUILDING =
            PIECES.register("building", () -> (StructurePieceType.ContextlessType) BuildingPiece::new);
    public static final DeferredHolder<StructurePieceType, StructurePieceType> GROUND =
            PIECES.register("ground", () -> (StructurePieceType.ContextlessType) GroundPiece::new);
    public static final DeferredHolder<StructurePieceType, StructurePieceType> MARKER =
            PIECES.register("marker", () -> (StructurePieceType.ContextlessType) MarkerPiece::new);

    private SettlementRegistry() {
    }

    public static void register(IEventBus bus) {
        TYPES.register(bus);
        PIECES.register(bus);
    }
}
