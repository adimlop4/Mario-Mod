package net.mario.mario_overworld.worldgen.wildwoods;

import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

/**
 * Génère un grand tronc creux tombé moussu traversé par un mince ruisseau turquoise,
 * une passerelle en bois et des lanternes suspendues (inspiré du raccourci final de Wild Woods MK8).
 */
public class WildWoodsHollowLogFeature extends Feature<NoneFeatureConfiguration> {

    public WildWoodsHollowLogFeature(Codec<NoneFeatureConfiguration> codec) {
        super(codec);
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context) {
        WorldGenLevel level = context.level();
        RandomSource random = context.random();
        if (random.nextInt(12) != 0) {
            return false;
        }

        BlockPos origin = context.origin();
        int cx = (origin.getX() & ~15) + 8;
        int cz = (origin.getZ() & ~15) + 8;
        int y = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, cx, cz);
        if (y < level.getMinBuildHeight() + 4) {
            return false;
        }

        BlockPos groundPos = new BlockPos(cx, y, cz);
        if (!(level.getLevel().getChunkSource().getGenerator() instanceof FlatLevelSource)
                && WildWoodsBlockHelper.countWildWoodsNeighbors(level, groundPos, 10) < 4) {
            return false;
        }
        BlockState below = level.getBlockState(groundPos.below());
        if (below.liquid() || WildWoodsBlockHelper.isProtectedStructureBlock(below)) {
            return false;
        }
        if (WildWoodsBlockHelper.hasProtectedStructureNearby(level, groundPos, 11, -3, 8)) {
            return false;
        }

        WildWoodsBlockHelper.BlockPlacer placer = WildWoodsBlockHelper.featurePlacer(level, origin);
        boolean alongX = random.nextBoolean();
        WildWoodsBlockHelper.buildHollowLogTunnel(level, placer, groundPos.above(1), alongX, 9, 3.8D);
        return true;
    }
}
