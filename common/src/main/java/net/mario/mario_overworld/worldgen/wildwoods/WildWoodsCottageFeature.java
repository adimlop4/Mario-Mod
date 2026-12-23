package net.mario.mario_overworld.worldgen.wildwoods;

import com.mojang.serialization.Codec;
import net.mario.mario_overworld.entity.custom.DataDrivenMarioEntity;
import net.mario.mario_overworld.entity.custom.ToadEntity;
import net.mario.mario_overworld.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

/**
 * Place de charmantes maisons forestières arrondies aux toits colorés dans les clairières
 * ensoleillées de Wild Woods, accompagnées de mini-potagers clôturés et parfois d'un Toad.
 */
public class WildWoodsCottageFeature extends Feature<NoneFeatureConfiguration> {

    public WildWoodsCottageFeature(Codec<NoneFeatureConfiguration> codec) {
        super(codec);
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context) {
        WorldGenLevel level = context.level();
        RandomSource random = context.random();
        if (random.nextInt(9) != 0) {
            return false;
        }

        BlockPos origin = context.origin();
        int cx = (origin.getX() & ~15) + 7 + random.nextInt(3);
        int cz = (origin.getZ() & ~15) + 7 + random.nextInt(3);
        int y = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, cx, cz);
        if (y < level.getMinBuildHeight() + 3) {
            return false;
        }

        BlockPos center = new BlockPos(cx, y, cz);
        if (!(level.getLevel().getChunkSource().getGenerator() instanceof FlatLevelSource)
                && WildWoodsBlockHelper.countWildWoodsNeighbors(level, center, 10) < 4) {
            return false;
        }
        for (int dx = -5; dx <= 5; dx += 2) {
            for (int dz = -5; dz <= 5; dz += 2) {
                int h = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, cx + dx, cz + dz);
                if (Math.abs(h - y) > 3) {
                    return false;
                }
                BlockState ground = level.getBlockState(new BlockPos(cx + dx, h - 1, cz + dz));
                if (ground.liquid() || WildWoodsBlockHelper.isProtectedStructureBlock(ground)) {
                    return false;
                }
            }
        }
        if (WildWoodsBlockHelper.hasProtectedStructureNearby(level, center, 9, -2, 8)) {
            return false;
        }

        WildWoodsBlockHelper.BlockPlacer placer = WildWoodsBlockHelper.featurePlacer(level, origin);
        Direction[] dirs = {Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST};
        Direction doorFacing = dirs[random.nextInt(dirs.length)];
        WildWoodsBlockHelper.HutTheme[] themes = WildWoodsBlockHelper.HutTheme.values();
        WildWoodsBlockHelper.HutTheme theme = themes[random.nextInt(themes.length)];

        boolean withLoot = random.nextInt(4) == 0;
        WildWoodsBlockHelper.buildForestHut(level, placer, center, doorFacing, theme, false, withLoot);

        // Petit chemin rustique devant la porte
        for (int step = 2; step <= 6; step++) {
            BlockPos pathPos = center.relative(doorFacing, 3 + step);
            int py = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, pathPos.getX(), pathPos.getZ()) - 1;
            BlockPos surface = new BlockPos(pathPos.getX(), py, pathPos.getZ());
            if (!level.getBlockState(surface).liquid()) {
                placer.place(surface, (step % 2 == 0 ? Blocks.COARSE_DIRT : Blocks.GRAVEL).defaultBlockState());
                WildWoodsBlockHelper.buryGrassBelow(level, placer, surface, Blocks.DIRT);
            }
        }

        // Mini-jardin clôturé sur le côté de la maison (clin d'œil à l'arrière-plan ensoleillé MK8)
        Direction sideDir = doorFacing.getClockWise();
        BlockPos gardenCenter = center.relative(sideDir, 7);
        int gy = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, gardenCenter.getX(), gardenCenter.getZ()) - 1;
        if (Math.abs(gy - (y - 1)) <= 2) {
            for (int gx = -2; gx <= 2; gx++) {
                for (int gz = -2; gz <= 2; gz++) {
                    int wx = gardenCenter.getX() + gx;
                    int wz = gardenCenter.getZ() + gz;
                    int colY = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, wx, wz) - 1;
                    BlockPos p = new BlockPos(wx, colY, wz);
                    boolean border = Math.abs(gx) == 2 || Math.abs(gz) == 2;
                    if (border) {
                        placer.place(p, Blocks.GRASS_BLOCK.defaultBlockState());
                        WildWoodsBlockHelper.buryGrassBelow(level, placer, p, Blocks.DIRT);
                        if (!(gx == 0 && gz == -2)) {
                            placer.place(p.above(), Blocks.OAK_FENCE.defaultBlockState());
                        }
                    } else if (gx == 0 && gz == 0) {
                        placer.place(p, Blocks.WATER.defaultBlockState());
                        WildWoodsBlockHelper.buryGrassBelow(level, placer, p, Blocks.DIRT);
                    } else {
                        placer.place(p, Blocks.FARMLAND.defaultBlockState());
                        WildWoodsBlockHelper.buryGrassBelow(level, placer, p, Blocks.DIRT);
                        placer.place(p.above(), Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE, 5 + ((gx + gz) & 1)));
                    }
                }
            }
        }

        // 45 % de chance d'accueillir un Toad résident
        if (random.nextFloat() < 0.45F) {
            var toadSupplier = ModEntities.getDataDrivenEntities().get("toad");
            if (toadSupplier != null) {
                EntityType<DataDrivenMarioEntity> toadType = toadSupplier.get();
                DataDrivenMarioEntity created = toadType.create(level.getLevel());
                if (created instanceof ToadEntity toad) {
                    BlockPos spawnPos = center.relative(doorFacing, 4);
                    toad.moveTo(spawnPos.getX() + 0.5D, spawnPos.getY() + 0.1D, spawnPos.getZ() + 0.5D, 0.0F, 0.0F);
                    toad.setVariant(theme.toadVariant);
                    toad.setTrader(false);
                    toad.setHomePos(spawnPos);
                    toad.setPersistenceRequired();
                    level.addFreshEntityWithPassengers(toad);
                }
            }
        }

        return true;
    }
}
