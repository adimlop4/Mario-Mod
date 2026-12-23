package net.mario.mario_overworld.worldgen.structure;

import com.mojang.serialization.Codec;
import net.mario.mario_overworld.registry.ModBiomes;
import net.mario.mario_overworld.registry.ModStructures;
import net.minecraft.core.BlockPos;
import net.minecraft.core.QuartPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePiecesBuilder;

import java.util.Optional;

/**
 * Sanctuaire-Village de Wild Woods (Mario Kart 8) :
 * vérifie l'appartenance complète au biome Wild Woods ainsi que la douceur du relief,
 * et échantillonne les hauteurs naturelles réelles du terrain (OCEAN_FLOOR_WG) pour
 * ancrer arbres, cabanes, bassin et tunnel directement dans la terre.
 */
public class WildWoodsVillageStructure extends Structure {
    public static final Codec<WildWoodsVillageStructure> CODEC = simpleCodec(WildWoodsVillageStructure::new);
    private static final double[] COTTAGE_ANGLES = {0.42D, 2.25D, 3.85D, 5.45D};

    public WildWoodsVillageStructure(StructureSettings settings) {
        super(settings);
    }

    @Override
    public Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
        int centerX = context.chunkPos().getMiddleBlockX();
        int centerZ = context.chunkPos().getMiddleBlockZ();
        int surfaceY = sampleFloor(context, centerX, centerZ);
        if (surfaceY < 62) {
            return Optional.empty();
        }

        // Vérifie que toute l'emprise du sanctuaire reste à l'intérieur de Wild Woods
        int[][] biomeChecks = {
                {centerX, centerZ},
                {centerX + 36, centerZ}, {centerX - 36, centerZ},
                {centerX, centerZ + 36}, {centerX, centerZ - 36},
                {centerX + 26, centerZ + 26}, {centerX + 26, centerZ - 26},
                {centerX - 26, centerZ + 26}, {centerX - 26, centerZ - 26}
        };
        for (int[] pt : biomeChecks) {
            var biome = context.biomeSource().getNoiseBiome(
                    QuartPos.fromBlock(pt[0]),
                    QuartPos.fromBlock(surfaceY),
                    QuartPos.fromBlock(pt[1]),
                    context.randomState().sampler()
            );
            if (!biome.is(ModBiomes.WILD_WOODS)) {
                return Optional.empty();
            }
        }

        // Vérifie que le relief dans la clairière (rayon 22) est doux et au-dessus du niveau de la mer
        int minY = surfaceY;
        int maxY = surfaceY;
        for (int i = 0; i < 8; i++) {
            double ang = i * (Math.PI * 0.25D);
            int sx = centerX + (int) Math.round(Math.cos(ang) * 22.0D);
            int sz = centerZ + (int) Math.round(Math.sin(ang) * 22.0D);
            int sy = sampleFloor(context, sx, sz);
            minY = Math.min(minY, sy);
            maxY = Math.max(maxY, sy);
        }
        if (minY < 62 || (maxY - minY) > 10) {
            return Optional.empty();
        }

        // Hauteur naturelle du bassin central = minimum autour du centre pour que l'étang reste encaissé
        int baseY = surfaceY;
        baseY = Math.min(baseY, sampleFloor(context, centerX + 10, centerZ));
        baseY = Math.min(baseY, sampleFloor(context, centerX - 10, centerZ));
        baseY = Math.min(baseY, sampleFloor(context, centerX, centerZ + 10));
        baseY = Math.min(baseY, sampleFloor(context, centerX, centerZ - 10));
        if (baseY < 62) {
            return Optional.empty();
        }

        int finalBaseY = baseY;
        return Optional.of(new GenerationStub(new BlockPos(centerX, finalBaseY, centerZ),
                builder -> generatePieces(builder, context, centerX, finalBaseY, centerZ)));
    }

    private static void generatePieces(
            StructurePiecesBuilder builder,
            GenerationContext context,
            int centerX,
            int baseY,
            int centerZ
    ) {
        int[] treeYs = new int[5];
        for (int i = 0; i < 5; i++) {
            double angle = -Math.PI * 0.5D + i * (Math.PI * 2.0D / 5.0D);
            double dist = (i == 0) ? 28.0D : (26.0D + (i % 2) * 4.0D);
            int tx = centerX + (int) Math.round(Math.cos(angle) * dist);
            int tz = centerZ + (int) Math.round(Math.sin(angle) * dist);
            treeYs[i] = sampleFloor(context, tx, tz);
        }

        int[] cottageYs = new int[COTTAGE_ANGLES.length];
        for (int c = 0; c < COTTAGE_ANGLES.length; c++) {
            double ca = COTTAGE_ANGLES[c];
            int cx = centerX + (int) Math.round(Math.cos(ca) * 20.5D);
            int cz = centerZ + (int) Math.round(Math.sin(ca) * 20.5D);
            cottageYs[c] = sampleFloor(context, cx, cz);
        }

        int hollowLogY = sampleFloor(context, centerX, centerZ + 22);
        BlockPos center = new BlockPos(centerX, baseY, centerZ);
        long villageSeed = context.random().nextLong();
        builder.addPiece(new WildWoodsVillagePiece(center, villageSeed, treeYs, cottageYs, hollowLogY));
    }

    private static int sampleFloor(GenerationContext context, int x, int z) {
        return context.chunkGenerator().getFirstOccupiedHeight(
                x,
                z,
                Heightmap.Types.OCEAN_FLOOR_WG,
                context.heightAccessor(),
                context.randomState()
        );
    }

    @Override
    public StructureType<?> type() {
        return ModStructures.WILD_WOODS_VILLAGE_TYPE.get();
    }
}
