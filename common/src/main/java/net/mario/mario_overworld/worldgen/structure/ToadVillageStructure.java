package net.mario.mario_overworld.worldgen.structure;

import com.mojang.serialization.Codec;
import net.mario.mario_overworld.registry.ModStructures;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePiecesBuilder;

import java.util.Optional;

/**
 * Structure de Village Toad générée naturellement dans l'Overworld (comme un village Vanilla)
 * et localisable avec /locate structure mario_overworld:toad_village.
 */
public class ToadVillageStructure extends Structure {
    public static final Codec<ToadVillageStructure> CODEC = simpleCodec(ToadVillageStructure::new);

    public ToadVillageStructure(StructureSettings settings) {
        super(settings);
    }

    @Override
    public Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
        return onTopOfChunkCenter(context, Heightmap.Types.WORLD_SURFACE_WG, builder -> generatePieces(builder, context));
    }

    private static void generatePieces(StructurePiecesBuilder builder, GenerationContext context) {
        int centerX = context.chunkPos().getMiddleBlockX();
        int centerZ = context.chunkPos().getMiddleBlockZ();
        int surfaceY = context.chunkGenerator().getFirstOccupiedHeight(
                centerX,
                centerZ,
                Heightmap.Types.WORLD_SURFACE_WG,
                context.heightAccessor(),
                context.randomState()
        );
        BlockPos center = new BlockPos(centerX, surfaceY + 1, centerZ);
        long villageSeed = context.random().nextLong();
        builder.addPiece(new ToadVillagePiece(center, villageSeed));
    }

    @Override
    public StructureType<?> type() {
        return ModStructures.TOAD_VILLAGE_TYPE.get();
    }
}
