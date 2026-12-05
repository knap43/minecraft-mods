package io.github.knap43.township.settlement;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureType;

import java.util.List;
import java.util.Optional;

/** A free settlement of Township's own, from a wooden hamlet to a walled stone city. */
public class SettlementStructure extends Structure {
    public static final MapCodec<SettlementStructure> CODEC = simpleCodec(SettlementStructure::new);

    public SettlementStructure(StructureSettings settings) {
        super(settings);
    }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
        SettlementPlanner planner = new SettlementPlanner(context);
        List<StructurePiece> pieces = planner.plan();
        if (pieces.isEmpty()) return Optional.empty();
        BlockPos centre = planner.centre();
        return Optional.of(new GenerationStub(centre, builder -> pieces.forEach(builder::addPiece)));
    }

    @Override
    public StructureType<?> type() {
        return SettlementRegistry.SETTLEMENT.get();
    }
}
