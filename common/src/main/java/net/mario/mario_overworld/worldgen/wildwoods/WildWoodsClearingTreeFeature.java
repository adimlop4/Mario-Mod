package net.mario.mario_overworld.worldgen.wildwoods;

import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

/**
 * Place de jolis arbres feuillus de taille moyenne (6 à 9 blocs) dans les clairières
 * entre les arbres colossaux, à l'écart de l'eau et des structures protégées.
 */
public class WildWoodsClearingTreeFeature extends Feature<NoneFeatureConfiguration> {

    public WildWoodsClearingTreeFeature(Codec<NoneFeatureConfiguration> codec) {
        super(codec);
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context) {
        WorldGenLevel level = context.level();
        BlockPos origin = context.origin();
        RandomSource random = context.random();
        WildWoodsBlockHelper.BlockPlacer placer = WildWoodsBlockHelper.featurePlacer(level, origin);

        int attempts = 2 + random.nextInt(3);
        boolean placedAny = false;
        for (int i = 0; i < attempts; i++) {
            int wx = (origin.getX() & ~15) + 3 + random.nextInt(10);
            int wz = (origin.getZ() & ~15) + 3 + random.nextInt(10);
            int y = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, wx, wz);
            if (y < level.getMinBuildHeight() + 4) {
                continue;
            }
            BlockPos base = new BlockPos(wx, y, wz);
            BlockState below = level.getBlockState(base.below());
            if (!below.is(Blocks.GRASS_BLOCK) && !below.is(BlockTags.DIRT) && !below.is(Blocks.MOSS_BLOCK)) {
                continue;
            }
            if (!level.getBlockState(base).isAir()) {
                continue;
            }
            if (WildWoodsBlockHelper.hasProtectedStructureNearby(level, base, 4, -1, 7)) {
                continue;
            }

            // Vérifie qu'on ne pousse pas directement contre le tronc d'un géant
            boolean tooCloseToTrunk = false;
            for (int dx = -2; dx <= 2 && !tooCloseToTrunk; dx += 2) {
                for (int dz = -2; dz <= 2 && !tooCloseToTrunk; dz += 2) {
                    if (level.getBlockState(base.offset(dx, 2, dz)).is(BlockTags.LOGS)) {
                        tooCloseToTrunk = true;
                    }
                }
            }
            if (tooCloseToTrunk) {
                continue;
            }

            int height = 6 + random.nextInt(3);
            for (int dy = 0; dy < height; dy++) {
                placer.place(base.above(dy), Blocks.OAK_LOG.defaultBlockState());
            }
            WildWoodsBlockHelper.buryGrassBelow(level, placer, base, Blocks.DIRT);
            WildWoodsBlockHelper.buildLeafCanopyCluster(
                    level,
                    placer,
                    base.above(height),
                    2.9D + random.nextDouble() * 0.6D,
                    2.3D,
                    random.nextLong()
            );
            placedAny = true;
        }
        return placedAny;
    }
}
