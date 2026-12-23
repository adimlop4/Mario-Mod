package net.mario.mario_overworld.worldgen.wildwoods;

import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

/**
 * Garnit le sol forestier de Wild Woods de mousse, terre enracinée, azalées,
 * fougères et petits rochers moussus.
 */
public class WildWoodsFloorPatchesFeature extends Feature<NoneFeatureConfiguration> {

    public WildWoodsFloorPatchesFeature(Codec<NoneFeatureConfiguration> codec) {
        super(codec);
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context) {
        WorldGenLevel level = context.level();
        BlockPos origin = context.origin();
        RandomSource random = context.random();
        WildWoodsBlockHelper.BlockPlacer placer = WildWoodsBlockHelper.featurePlacer(level, origin);
        boolean nearBorder = !(level.getLevel().getChunkSource().getGenerator() instanceof FlatLevelSource)
                && WildWoodsBlockHelper.countWildWoodsNeighbors(level, origin, 8) < 4;

        boolean placedAny = false;
        int attempts = nearBorder ? 10 : 28;
        for (int i = 0; i < attempts; i++) {
            int dx = random.nextInt(15) - 7;
            int dz = random.nextInt(15) - 7;
            int wx = origin.getX() + dx;
            int wz = origin.getZ() + dz;
            int topY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, wx, wz);
            if (topY <= level.getMinBuildHeight() + 2) {
                continue;
            }

            BlockPos ground = new BlockPos(wx, topY - 1, wz);
            BlockPos above = ground.above();
            BlockState groundState = level.getBlockState(ground);
            if (!groundState.is(Blocks.GRASS_BLOCK) && !groundState.is(BlockTags.DIRT)) {
                continue;
            }
            if (!level.getBlockState(above).isAir()) {
                continue;
            }

            int roll = random.nextInt(100);
            if (roll < 24) {
                placer.place(ground, Blocks.MOSS_BLOCK.defaultBlockState());
                WildWoodsBlockHelper.buryGrassBelow(level, placer, ground, Blocks.DIRT);
                if (random.nextInt(3) == 0) {
                    placer.place(above, Blocks.MOSS_CARPET.defaultBlockState());
                }
                placedAny = true;
            } else if (roll < 38) {
                placer.place(ground, Blocks.ROOTED_DIRT.defaultBlockState());
                WildWoodsBlockHelper.buryGrassBelow(level, placer, ground, Blocks.DIRT);
                placedAny = true;
            } else if (roll < 46) {
                placer.place(ground, Blocks.COARSE_DIRT.defaultBlockState());
                WildWoodsBlockHelper.buryGrassBelow(level, placer, ground, Blocks.DIRT);
                placedAny = true;
            } else if (roll < 56) {
                placer.place(above, (random.nextInt(3) == 0 ? Blocks.FLOWERING_AZALEA : Blocks.AZALEA).defaultBlockState());
                placedAny = true;
            } else if (roll < 72) {
                placer.place(above, Blocks.FERN.defaultBlockState());
                placedAny = true;
            } else if (roll < 76) {
                // Petit rocher moussu isolé
                placer.place(above, Blocks.MOSSY_COBBLESTONE.defaultBlockState());
                if (random.nextBoolean()) {
                    placer.place(above.above(), Blocks.MOSS_CARPET.defaultBlockState());
                }
                placedAny = true;
            }
        }
        return placedAny;
    }
}
