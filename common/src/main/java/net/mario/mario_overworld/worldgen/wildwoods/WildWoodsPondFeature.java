package net.mario.mario_overworld.worldgen.wildwoods;

import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

/**
 * Génère les étangs turquoise peu profonds bordés de mousse et garnis de nénuphars géants
 * caractéristiques des clairières de Wild Woods (MK8).
 */
public class WildWoodsPondFeature extends Feature<NoneFeatureConfiguration> {

    public WildWoodsPondFeature(Codec<NoneFeatureConfiguration> codec) {
        super(codec);
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context) {
        WorldGenLevel level = context.level();
        RandomSource random = context.random();
        if (random.nextInt(5) != 0) {
            return false;
        }

        BlockPos origin = context.origin();
        int cx = (origin.getX() & ~15) + 6 + random.nextInt(4);
        int cz = (origin.getZ() & ~15) + 6 + random.nextInt(4);
        int centerY = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, cx, cz);
        if (centerY < level.getMinBuildHeight() + 3) {
            return false;
        }

        int radius = 6 + random.nextInt(3);
        int minH = Integer.MAX_VALUE;
        int maxH = Integer.MIN_VALUE;
        for (int dx = -radius; dx <= radius; dx += 2) {
            for (int dz = -radius; dz <= radius; dz += 2) {
                if (dx * dx + dz * dz > radius * radius) continue;
                int h = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, cx + dx, cz + dz);
                minH = Math.min(minH, h);
                maxH = Math.max(maxH, h);
                BlockState top = level.getBlockState(new BlockPos(cx + dx, h - 1, cz + dz));
                if (top.liquid() || WildWoodsBlockHelper.isProtectedStructureBlock(top)) {
                    return false;
                }
            }
        }
        if (maxH - minH > 3) {
            return false;
        }

        BlockPos pondCenter = new BlockPos(cx, minH, cz);
        if (!(level.getLevel().getChunkSource().getGenerator() instanceof FlatLevelSource)
                && WildWoodsBlockHelper.countWildWoodsNeighbors(level, pondCenter, 10) < 4) {
            return false;
        }
        if (WildWoodsBlockHelper.hasProtectedStructureNearby(level, pondCenter, radius + 3, -2, 8)) {
            return false;
        }

        WildWoodsBlockHelper.BlockPlacer placer = WildWoodsBlockHelper.featurePlacer(level, origin);
        int waterY = minH - 1;
        double rx = radius;
        double rz = radius - 0.5D + random.nextDouble();

        for (int dx = -radius - 2; dx <= radius + 2; dx++) {
            for (int dz = -radius - 2; dz <= radius + 2; dz++) {
                double norm = (dx * dx) / (rx * rx) + (dz * dz) / (rz * rz);
                double wobble = (WildWoodsBlockHelper.unitNoise(cx + dx, waterY, cz + dz) - 0.5D) * 0.22D;
                double dist = norm + wobble;
                if (dist <= 0.95D) {
                    int depth = dist < 0.45D ? 3 : 2;
                    for (int dy = 0; dy <= 4; dy++) {
                        placer.place(new BlockPos(cx + dx, minH + dy, cz + dz), Blocks.AIR.defaultBlockState());
                    }
                    for (int d = 0; d < depth; d++) {
                        placer.place(new BlockPos(cx + dx, waterY - d, cz + dz), Blocks.WATER.defaultBlockState());
                    }
                    Block bed = ((dx + dz) & 1) == 0 ? Blocks.CLAY : Blocks.MOSS_BLOCK;
                    BlockPos bedPos = new BlockPos(cx + dx, waterY - depth, cz + dz);
                    placer.place(bedPos, bed.defaultBlockState());
                    WildWoodsBlockHelper.fillSupportDown(level, placer, bedPos.below(), 6, Blocks.DIRT, Blocks.DIRT);
                } else if (dist <= 1.25D) {
                    BlockPos bank = new BlockPos(cx + dx, waterY, cz + dz);
                    BlockState cur = level.getBlockState(bank);
                    if (cur.is(Blocks.GRASS_BLOCK) || cur.is(BlockTags.DIRT) || cur.isAir() || cur.canBeReplaced()) {
                        placer.place(bank, (random.nextInt(3) == 0 ? Blocks.MOSS_BLOCK : Blocks.GRASS_BLOCK).defaultBlockState());
                        WildWoodsBlockHelper.fillSupportDown(level, placer, bank.below(), 6, Blocks.DIRT, Blocks.DIRT);
                        if (random.nextInt(6) == 0) {
                            placer.place(bank.above(), WildWoodsBlockHelper.flowerState(cx + dx, cz + dz));
                        }
                    }
                }
            }
        }

        // 2 à 3 nénuphars géants multi-blocs + nénuphars vanilla
        int padCount = 2 + random.nextInt(2);
        for (int i = 0; i < padCount; i++) {
            double ang = i * (Math.PI * 2.0D / padCount) + random.nextDouble() * 0.6D;
            int px = cx + (int) Math.round(Math.cos(ang) * (radius * 0.42D));
            int pz = cz + (int) Math.round(Math.sin(ang) * (radius * 0.42D));
            WildWoodsBlockHelper.buildGiantLilyPad(placer, px, waterY, pz, 1.9D + random.nextDouble() * 0.6D, i % 4);
        }
        for (int i = 0; i < 6; i++) {
            int lx = cx + random.nextInt(radius) - radius / 2;
            int lz = cz + random.nextInt(radius) - radius / 2;
            BlockPos lp = new BlockPos(lx, waterY + 1, lz);
            if (level.getBlockState(lp.below()).is(Blocks.WATER) && level.getBlockState(lp).isAir()) {
                placer.place(lp, Blocks.LILY_PAD.defaultBlockState());
            }
        }

        return true;
    }
}
