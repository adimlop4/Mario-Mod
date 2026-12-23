package net.mario.mario_overworld.worldgen.wildwoods;

import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

/**
 * Génère les arbres colossaux de Wild Woods (~38 à 52 blocs de haut), régulièrement espacés
 * pour ménager des clairières ensoleillées entre les troncs. Certains troncs portent un balcon
 * en bois à auvent rouge avec maisonnette perchée ou une cascade turquoise vers un bassin.
 */
public class WildWoodsGiantTreeFeature extends Feature<NoneFeatureConfiguration> {

    public WildWoodsGiantTreeFeature(Codec<NoneFeatureConfiguration> codec) {
        super(codec);
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context) {
        WorldGenLevel level = context.level();
        BlockPos origin = context.origin();
        RandomSource random = context.random();

        int chunkX = origin.getX() >> 4;
        int chunkZ = origin.getZ() >> 4;

        // Sélection déterministe par cellule 2x2 de chunks pour garantir l'espacement entre géants
        int cellX = Math.floorDiv(chunkX, 2);
        int cellZ = Math.floorDiv(chunkZ, 2);
        int cellHash = WildWoodsBlockHelper.hash(cellX, (int) level.getSeed(), cellZ);
        int targetLocalX = Math.abs(cellHash) & 1;
        int targetLocalZ = Math.abs(cellHash >> 1) & 1;
        int localX = Math.floorMod(chunkX, 2);
        int localZ = Math.floorMod(chunkZ, 2);

        boolean primarySlot = (localX == targetLocalX && localZ == targetLocalZ);
        boolean bonusOppositeSlot = (localX != targetLocalX && localZ != targetLocalZ && random.nextInt(4) == 0);
        if (!primarySlot && !bonusOppositeSlot) {
            return false;
        }

        // Centré dans [5..10] pour toujours rester loin des bordures de la fenêtre 3x3 chunks
        int tx = (chunkX << 4) + 5 + random.nextInt(6);
        int tz = (chunkZ << 4) + 5 + random.nextInt(6);
        int surfaceY = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, tx, tz);
        if (surfaceY < level.getMinBuildHeight() + 3) {
            return false;
        }

        BlockPos basePos = new BlockPos(tx, surfaceY, tz);
        BlockState ground = level.getBlockState(basePos.below());
        if (ground.liquid() || WildWoodsBlockHelper.isProtectedStructureBlock(ground)) {
            return false;
        }
        if (WildWoodsBlockHelper.hasProtectedStructureNearby(level, basePos, 11, -3, 18)) {
            return false;
        }

        int insideCount = (level.getLevel().getChunkSource().getGenerator() instanceof FlatLevelSource)
                ? 4
                : WildWoodsBlockHelper.countWildWoodsNeighbors(level, basePos, 10);
        if (insideCount < 2) {
            return false;
        }

        WildWoodsBlockHelper.BlockPlacer placer = WildWoodsBlockHelper.featurePlacer(level, origin);
        long treeSeed = random.nextLong();

        if (insideCount < 4) {
            // Zone de lisière : arbre ancien intermédiaire pour une silhouette progressive vers les biomes voisins
            int transHeight = 18 + random.nextInt(9);
            double transRadius = 2.2D + random.nextDouble() * 0.6D;
            WildWoodsBlockHelper.buildColossalTree(level, placer, basePos, transHeight, transRadius, treeSeed, false);
            return true;
        }

        int height = 38 + random.nextInt(15);
        double baseRadius = 3.9D + random.nextDouble() * 1.4D;
        WildWoodsBlockHelper.buildColossalTree(level, placer, basePos, height, baseRadius, treeSeed, true);

        Direction[] dirs = {Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST};
        Direction mainSide = dirs[random.nextInt(dirs.length)];

        // ~30 % de chance d'avoir un balcon suspendu avec auvent rouge & cabane perchée
        if (random.nextFloat() < 0.30F) {
            int balconyDy = 13 + random.nextInt(4);
            double trunkRAtBalcony = baseRadius * (1.0D - ((double) balconyDy / height) * 0.45D);
            WildWoodsBlockHelper.HutTheme[] themes = WildWoodsBlockHelper.HutTheme.values();
            WildWoodsBlockHelper.HutTheme theme = themes[random.nextInt(themes.length)];
            WildWoodsBlockHelper.buildTrunkBalconyWithAwning(
                    level,
                    placer,
                    basePos.above(balconyDy),
                    trunkRAtBalcony,
                    mainSide,
                    true,
                    theme
            );
        }

        // ~25 % de chance d'avoir une cascade turquoise jaillissant du tronc géant
        if (random.nextFloat() < 0.25F) {
            Direction waterDir = mainSide.getClockWise();
            WildWoodsBlockHelper.buildTreeSideWaterfall(
                    level,
                    placer,
                    basePos,
                    baseRadius,
                    waterDir,
                    20 + random.nextInt(6)
            );
        }

        return true;
    }
}
