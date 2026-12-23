package net.mario.mario_overworld.worldgen.structure;

import net.mario.mario_overworld.entity.custom.DataDrivenMarioEntity;
import net.mario.mario_overworld.entity.custom.ToadEntity;
import net.mario.mario_overworld.registry.ModBlocks;
import net.mario.mario_overworld.registry.ModEntities;
import net.mario.mario_overworld.registry.ModStructures;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;

import java.util.ArrayList;
import java.util.List;

/**
 * Grand Village Toad inspiré du Royaume Champignon (film Super Mario Bros.) :
 * - Grande Place Royale Champignon avec fontaine à eau, parterres fleuris, lampadaires et 4 étals de marché animés
 * - 4 Portes d'entrée cardinales avec arches de Briques / Blocs "?" et Tuyaux Verts
 * - 2 anneaux concentriques de 15 maisons champignon (cottages, grandes tours champignon à 2 étages, et maisons spéciales)
 * - Larges avenues pavées + boulevard périphérique + jardins de champignons géants
 * - Ville vivante peuplée d'une vingtaine de Toads variés, 2 à 3 Toads Marchands (_backpack) et des Golems gardiens
 */
public class ToadVillagePiece extends StructurePiece {
    private static final int VILLAGE_RADIUS = 56;

    // Probabilités des maisons spéciales par village (1 max de chaque type spécial par village)
    private static final float CHANCE_RED_ITEM_HOUSE = 0.55F;
    private static final float CHANCE_BLUE_TRADER_HOUSE = 0.75F;
    private static final float CHANCE_GREEN_BONUS_HOUSE = 0.45F;
    private static final float CHANCE_YELLOW_STAR_HOUSE = 0.35F;

    private final BlockPos center;
    private final long villageSeed;

    private enum HouseKind {
        STANDARD_RED,
        STANDARD_BLUE,
        STANDARD_GREEN,
        STANDARD_PURPLE,
        STANDARD_ORANGE,
        TALL_RED,
        TALL_BLUE,
        TALL_PURPLE,
        SPECIAL_RED_ITEMS,
        SPECIAL_BLUE_TRADER,
        SPECIAL_GREEN_BONUS,
        SPECIAL_YELLOW_STAR
    }

    private record HousePlan(int offsetX, int offsetZ, Direction doorFacing, HouseKind kind, boolean innerRing) {
    }

    public ToadVillagePiece(BlockPos center, long villageSeed) {
        super(
                ModStructures.TOAD_VILLAGE_PIECE.get(),
                0,
                new BoundingBox(
                        center.getX() - VILLAGE_RADIUS,
                        center.getY() - 20,
                        center.getZ() - VILLAGE_RADIUS,
                        center.getX() + VILLAGE_RADIUS,
                        center.getY() + 36,
                        center.getZ() + VILLAGE_RADIUS
                )
        );
        this.center = center.immutable();
        this.villageSeed = villageSeed;
    }

    public ToadVillagePiece(CompoundTag tag) {
        super(ModStructures.TOAD_VILLAGE_PIECE.get(), tag);
        this.center = new BlockPos(tag.getInt("CenterX"), tag.getInt("CenterY"), tag.getInt("CenterZ"));
        this.villageSeed = tag.getLong("VillageSeed");
    }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
        tag.putInt("CenterX", this.center.getX());
        tag.putInt("CenterY", this.center.getY());
        tag.putInt("CenterZ", this.center.getZ());
        tag.putLong("VillageSeed", this.villageSeed);
    }

    @Override
    public void postProcess(
            WorldGenLevel level,
            StructureManager structureManager,
            ChunkGenerator generator,
            RandomSource random,
            BoundingBox chunkBox,
            ChunkPos chunkPos,
            BlockPos pivot
    ) {
        RandomSource villageRand = RandomSource.create(this.villageSeed);
        List<HousePlan> houses = planMushroomTownHouses(villageRand);

        int plazaY = findSurfaceY(level, this.center.getX(), this.center.getZ(), this.center.getY());
        BlockPos plazaCenter = new BlockPos(this.center.getX(), plazaY, this.center.getZ());

        // 1. Boulevard circulaire intermédiaire + 4 grandes avenues cardinales
        this.buildCircularBoulevard(level, plazaCenter, 29, chunkBox);
        this.buildCardinalAvenuesAndGates(level, plazaCenter, chunkBox);

        // 2. Grande Place Royale Champignon (fontaine à eau + 4 étals de marché + Toads & Marchands)
        this.buildGrandMushroomPlaza(level, plazaCenter, chunkBox);

        // 3. Maisons champignon sur les 2 anneaux + allées de raccordement
        for (HousePlan plan : houses) {
            int hx = this.center.getX() + plan.offsetX();
            int hz = this.center.getZ() + plan.offsetZ();
            int hy = findSurfaceY(level, hx, hz, plazaY);
            BlockPos houseCenter = new BlockPos(hx, hy, hz);

            this.buildRoad(level, plazaCenter, houseCenter, chunkBox);
            this.buildMushroomHouse(level, houseCenter, plan, chunkBox);
        }

        // 4. Jardins de champignons géants décoratifs en périphérie
        this.buildDecorativeGiantMushrooms(level, plazaCenter, villageRand, chunkBox);
    }

    private static List<HousePlan> planMushroomTownHouses(RandomSource rand) {
        List<HouseKind> innerKinds = new ArrayList<>();
        if (rand.nextFloat() < CHANCE_RED_ITEM_HOUSE) {
            innerKinds.add(HouseKind.SPECIAL_RED_ITEMS);
        }
        if (rand.nextFloat() < CHANCE_BLUE_TRADER_HOUSE) {
            innerKinds.add(HouseKind.SPECIAL_BLUE_TRADER);
        }
        if (rand.nextFloat() < CHANCE_GREEN_BONUS_HOUSE) {
            innerKinds.add(HouseKind.SPECIAL_GREEN_BONUS);
        }
        if (rand.nextFloat() < CHANCE_YELLOW_STAR_HOUSE) {
            innerKinds.add(HouseKind.SPECIAL_YELLOW_STAR);
        }

        HouseKind[] standardPool = {
                HouseKind.STANDARD_RED,
                HouseKind.STANDARD_BLUE,
                HouseKind.STANDARD_GREEN,
                HouseKind.STANDARD_PURPLE,
                HouseKind.STANDARD_ORANGE
        };
        HouseKind[] tallPool = {
                HouseKind.TALL_RED,
                HouseKind.TALL_BLUE,
                HouseKind.TALL_PURPLE
        };

        int innerCount = 6;
        while (innerKinds.size() < innerCount) {
            innerKinds.add(standardPool[rand.nextInt(standardPool.length)]);
        }
        shuffle(innerKinds, rand);

        int outerCount = 9;
        List<HouseKind> outerKinds = new ArrayList<>(outerCount);
        for (int i = 0; i < outerCount; i++) {
            if (i < 4) {
                outerKinds.add(tallPool[rand.nextInt(tallPool.length)]);
            } else {
                outerKinds.add(standardPool[rand.nextInt(standardPool.length)]);
            }
        }
        shuffle(outerKinds, rand);

        List<HousePlan> plans = new ArrayList<>(innerCount + outerCount);

        // Anneau intérieur (6 maisons entre les avenues, rayon ~20-23)
        double innerOffset = Math.PI / 6.0D;
        for (int i = 0; i < innerCount; i++) {
            double angle = innerOffset + i * (Math.PI * 2.0D / innerCount) + (rand.nextDouble() - 0.5D) * 0.12D;
            double dist = 20.5D + rand.nextDouble() * 2.5D;
            int ox = (int) Math.round(Math.cos(angle) * dist);
            int oz = (int) Math.round(Math.sin(angle) * dist);
            Direction door = facingTowardCenter(ox, oz);
            plans.add(new HousePlan(ox, oz, door, innerKinds.get(i), true));
        }

        // Anneau extérieur (9 maisons dont des tours champignon à 2 étages, rayon ~38-43)
        double outerOffset = 0.25D;
        for (int i = 0; i < outerCount; i++) {
            double angle = outerOffset + i * (Math.PI * 2.0D / outerCount) + (rand.nextDouble() - 0.5D) * 0.14D;
            double dist = 38.5D + rand.nextDouble() * 4.5D;
            int ox = (int) Math.round(Math.cos(angle) * dist);
            int oz = (int) Math.round(Math.sin(angle) * dist);
            // Évite de bloquer exactement les 4 avenues cardinales (|x| < 5 ou |z| < 5)
            if (Math.abs(ox) < 6) ox += (ox >= 0 ? 7 : -7);
            if (Math.abs(oz) < 6) oz += (oz >= 0 ? 7 : -7);
            Direction door = facingTowardCenter(ox, oz);
            plans.add(new HousePlan(ox, oz, door, outerKinds.get(i), false));
        }

        return plans;
    }

    private static Direction facingTowardCenter(int ox, int oz) {
        return Math.abs(ox) > Math.abs(oz)
                ? (ox > 0 ? Direction.WEST : Direction.EAST)
                : (oz > 0 ? Direction.NORTH : Direction.SOUTH);
    }

    private static <T> void shuffle(List<T> list, RandomSource rand) {
        for (int i = list.size() - 1; i > 0; i--) {
            int j = rand.nextInt(i + 1);
            T tmp = list.get(i);
            list.set(i, list.get(j));
            list.set(j, tmp);
        }
    }

    private static int findSurfaceY(WorldGenLevel level, int x, int z, int fallbackY) {
        int y = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z);
        if (y <= level.getMinBuildHeight() + 4) {
            return fallbackY;
        }
        return y;
    }

    private void setBlockInBox(WorldGenLevel level, BlockPos pos, BlockState state, BoundingBox box) {
        if (box.isInside(pos)) {
            level.setBlock(pos, state, 2);
        }
    }

    private void buildGrandMushroomPlaza(WorldGenLevel level, BlockPos center, BoundingBox box) {
        // 1. Grande place circulaire pavée (rayon 10)
        for (int dx = -10; dx <= 10; dx++) {
            for (int dz = -10; dz <= 10; dz++) {
                double dist = Math.sqrt(dx * dx + dz * dz);
                if (dist <= 10.2D) {
                    Block floor;
                    if (dist <= 3.3D) {
                        floor = Blocks.SMOOTH_QUARTZ;
                    } else if (dist <= 4.3D) {
                        floor = Blocks.GOLD_BLOCK;
                    } else if (dist <= 7.8D) {
                        floor = ((dx + dz) & 1) == 0 ? Blocks.SMOOTH_SANDSTONE : Blocks.OAK_PLANKS;
                    } else {
                        floor = Blocks.STONE_BRICKS;
                    }
                    this.setBlockInBox(level, center.offset(dx, -1, dz), floor.defaultBlockState(), box);
                    for (int fy = -2; fy >= -8; fy--) {
                        BlockPos below = center.offset(dx, fy, dz);
                        if (!box.isInside(below)) break;
                        BlockState st = level.getBlockState(below);
                        if (st.isAir() || !st.getFluidState().isEmpty()) {
                            level.setBlock(below, Blocks.STONE_BRICKS.defaultBlockState(), 2);
                        } else {
                            break;
                        }
                    }
                    for (int ay = 0; ay <= 9; ay++) {
                        this.setBlockInBox(level, center.offset(dx, ay, dz), Blocks.AIR.defaultBlockState(), box);
                    }
                }
            }
        }

        // 2. Grande Fontaine Champignon Royale au centre (bassin d'eau + chapeau champignon géant + cascade)
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                double dist = Math.sqrt(dx * dx + dz * dz);
                if (dist >= 2.2D && dist <= 3.2D) {
                    this.setBlockInBox(level, center.offset(dx, 0, dz), Blocks.QUARTZ_SLAB.defaultBlockState(), box);
                } else if (dist < 2.2D) {
                    this.setBlockInBox(level, center.offset(dx, 0, dz), Blocks.WATER.defaultBlockState(), box);
                }
            }
        }
        // Pilier + chapeau champignon de la fontaine
        for (int dy = 0; dy <= 4; dy++) {
            this.setBlockInBox(level, center.offset(0, dy, 0), Blocks.QUARTZ_PILLAR.defaultBlockState(), box);
        }
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                double d = Math.sqrt(dx * dx + dz * dz);
                if (d <= 2.3D) {
                    boolean spot = (dx == 0 && dz == 0) || (Math.abs(dx) == 2 && dz == 0) || (Math.abs(dz) == 2 && dx == 0);
                    this.setBlockInBox(level, center.offset(dx, 4, dz), (spot ? Blocks.WHITE_CONCRETE : Blocks.RED_CONCRETE).defaultBlockState(), box);
                }
                if (d <= 1.3D) {
                    this.setBlockInBox(level, center.offset(dx, 5, dz), (dx == 0 && dz == 0 ? Blocks.WHITE_CONCRETE : Blocks.RED_CONCRETE).defaultBlockState(), box);
                }
            }
        }
        this.setBlockInBox(level, center.offset(0, 6, 0), Blocks.SEA_LANTERN.defaultBlockState(), box);
        this.setBlockInBox(level, center.offset(0, 3, 1), Blocks.WATER.defaultBlockState(), box);
        this.setBlockInBox(level, center.offset(0, 3, -1), Blocks.WATER.defaultBlockState(), box);
        this.setBlockInBox(level, center.offset(1, 3, 0), Blocks.WATER.defaultBlockState(), box);
        this.setBlockInBox(level, center.offset(-1, 3, 0), Blocks.WATER.defaultBlockState(), box);

        // 3. 4 Étals de Marché Champignon colorés aux diagonales de la place (façon marché du film Mario !)
        this.buildMarketStall(level, center.offset(-7, 0, -7), Blocks.RED_WOOL, Blocks.WHITE_WOOL, ToadEntity.ToadVariant.RED, true, box);
        this.buildMarketStall(level, center.offset(7, 0, -7), Blocks.BLUE_WOOL, Blocks.WHITE_WOOL, ToadEntity.ToadVariant.BLUE, true, box);
        this.buildMarketStall(level, center.offset(-7, 0, 7), Blocks.YELLOW_WOOL, Blocks.WHITE_WOOL, ToadEntity.ToadVariant.CLASSIC, false, box);
        this.buildMarketStall(level, center.offset(7, 0, 7), Blocks.LIME_WOOL, Blocks.WHITE_WOOL, ToadEntity.ToadVariant.GREEN, false, box);

        // 4. Lampadaires & Parterres fleuris autour de la place
        int[][] lamps = {{-9, -3}, {-9, 3}, {9, -3}, {9, 3}, {-3, -9}, {3, -9}, {-3, 9}, {3, 9}};
        for (int[] l : lamps) {
            this.buildStreetLamp(level, center.offset(l[0], 0, l[1]), box);
        }

        // 5. Habitants animant la Grande Place (6 Toads variés + 1 Golem gardien)
        this.spawnToadIfInBox(level, center.offset(-5, 0, 0), ToadEntity.ToadVariant.CLASSIC, false, box);
        this.spawnToadIfInBox(level, center.offset(5, 0, 0), ToadEntity.ToadVariant.RED, false, box);
        this.spawnToadIfInBox(level, center.offset(0, 0, -5), ToadEntity.ToadVariant.BLUE, false, box);
        this.spawnToadIfInBox(level, center.offset(0, 0, 5), ToadEntity.ToadVariant.GREEN, false, box);
        this.spawnToadIfInBox(level, center.offset(-4, 0, 4), ToadEntity.ToadVariant.PURPLE, false, box);
        this.spawnToadIfInBox(level, center.offset(4, 0, -4), ToadEntity.ToadVariant.CLASSIC, false, box);
        this.spawnIronGolemIfInBox(level, center.offset(0, 0, -7), box);
    }

    private void buildMarketStall(
            WorldGenLevel level,
            BlockPos pos,
            Block colorWool,
            Block stripeWool,
            ToadEntity.ToadVariant keeperVariant,
            boolean isTrader,
            BoundingBox box
    ) {
        // Poteaux d'angle
        for (int dy = 0; dy <= 2; dy++) {
            this.setBlockInBox(level, pos.offset(-1, dy, -1), Blocks.OAK_FENCE.defaultBlockState(), box);
            this.setBlockInBox(level, pos.offset(1, dy, -1), Blocks.OAK_FENCE.defaultBlockState(), box);
            this.setBlockInBox(level, pos.offset(-1, dy, 1), Blocks.OAK_FENCE.defaultBlockState(), box);
            this.setBlockInBox(level, pos.offset(1, dy, 1), Blocks.OAK_FENCE.defaultBlockState(), box);
        }
        // Auvent rayé coloré
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                Block wool = ((dx + dz) & 1) == 0 ? colorWool : stripeWool;
                this.setBlockInBox(level, pos.offset(dx, 3, dz), wool.defaultBlockState(), box);
            }
        }
        // Comptoir + tonneaux + lanterne
        this.setBlockInBox(level, pos.offset(0, 0, -1), Blocks.OAK_SLAB.defaultBlockState(), box);
        this.setBlockInBox(level, pos.offset(0, 0, 1), Blocks.BARREL.defaultBlockState(), box);
        this.setBlockInBox(level, pos.offset(0, 2, 0), Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true), box);

        this.spawnToadIfInBox(level, pos, keeperVariant, isTrader, box);
    }

    private void buildStreetLamp(WorldGenLevel level, BlockPos pos, BoundingBox box) {
        this.setBlockInBox(level, pos, Blocks.STONE_BRICK_WALL.defaultBlockState(), box);
        this.setBlockInBox(level, pos.above(1), Blocks.OAK_FENCE.defaultBlockState(), box);
        this.setBlockInBox(level, pos.above(2), Blocks.OAK_FENCE.defaultBlockState(), box);
        this.setBlockInBox(level, pos.above(3), Blocks.LANTERN.defaultBlockState(), box);
    }

    private void buildCardinalAvenuesAndGates(WorldGenLevel level, BlockPos plazaCenter, BoundingBox box) {
        Direction[] dirs = {Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST};
        for (Direction dir : dirs) {
            Direction side = dir.getClockWise();
            // Grande avenue de 3 blocs de large jusqu'au bord du village (rayon 46)
            for (int dist = 10; dist <= 46; dist++) {
                for (int w = -1; w <= 1; w++) {
                    int px = plazaCenter.getX() + dir.getStepX() * dist + side.getStepX() * w;
                    int pz = plazaCenter.getZ() + dir.getStepZ() * dist + side.getStepZ() * w;
                    if (!box.isInside(px, plazaCenter.getY(), pz)) continue;
                    int py = findSurfaceY(level, px, pz, plazaCenter.getY()) - 1;
                    BlockPos p = new BlockPos(px, py, pz);
                    BlockState existing = level.getBlockState(p);
                    if (existing.is(Blocks.GRASS_BLOCK) || existing.is(Blocks.DIRT) || existing.is(Blocks.SAND) || existing.is(Blocks.PODZOL)) {
                        Block roadBlock = (w == 0) ? Blocks.DIRT_PATH : (((dist & 1) == 0) ? Blocks.COBBLESTONE : Blocks.GRAVEL);
                        level.setBlock(p, roadBlock.defaultBlockState(), 2);
                    }
                }
                // Lampadaires tous les 12 blocs le long de l'avenue
                if (dist == 18 || dist == 34) {
                    int lx = plazaCenter.getX() + dir.getStepX() * dist + side.getStepX() * 2;
                    int lz = plazaCenter.getZ() + dir.getStepZ() * dist + side.getStepZ() * 2;
                    if (box.isInside(lx, plazaCenter.getY(), lz)) {
                        int ly = findSurfaceY(level, lx, lz, plazaCenter.getY());
                        this.buildStreetLamp(level, new BlockPos(lx, ly, lz), box);
                    }
                }
            }

            // Porte d'entrée Mario à 44 blocs : arche en Briques + Blocs "?" + 2 Tuyaux Verts
            int gx = plazaCenter.getX() + dir.getStepX() * 44;
            int gz = plazaCenter.getZ() + dir.getStepZ() * 44;
            int gy = findSurfaceY(level, gx, gz, plazaCenter.getY());
            BlockPos gateBase = new BlockPos(gx, gy, gz);

            // 2 piliers + tuyaux verts
            for (int s : new int[]{-2, 2}) {
                BlockPos pillar = gateBase.relative(side, s);
                for (int h = 0; h <= 4; h++) {
                    this.setBlockInBox(level, pillar.above(h), ModBlocks.BRICK_BLOCK.get().defaultBlockState(), box);
                }
                this.setBlockInBox(level, pillar.relative(side, s > 0 ? 1 : -1), ModBlocks.WARP_PIPE.get().defaultBlockState(), box);
            }
            // Linteau d'arche avec Blocs "?" au centre
            for (int s = -2; s <= 2; s++) {
                Block archBlock = (Math.abs(s) == 1) ? ModBlocks.QUESTION_BLOCK.get() : ModBlocks.BRICK_BLOCK.get();
                this.setBlockInBox(level, gateBase.relative(side, s).above(5), archBlock.defaultBlockState(), box);
            }
        }
    }

    private void buildCircularBoulevard(WorldGenLevel level, BlockPos center, int radius, BoundingBox box) {
        for (int dx = -(radius + 2); dx <= (radius + 2); dx++) {
            for (int dz = -(radius + 2); dz <= (radius + 2); dz++) {
                double dist = Math.sqrt(dx * dx + dz * dz);
                if (dist >= radius - 1.2D && dist <= radius + 1.2D) {
                    int px = center.getX() + dx;
                    int pz = center.getZ() + dz;
                    if (!box.isInside(px, center.getY(), pz)) continue;
                    int py = findSurfaceY(level, px, pz, center.getY()) - 1;
                    BlockPos p = new BlockPos(px, py, pz);
                    BlockState st = level.getBlockState(p);
                    if (st.is(Blocks.GRASS_BLOCK) || st.is(Blocks.DIRT) || st.is(Blocks.SAND)) {
                        level.setBlock(p, Blocks.DIRT_PATH.defaultBlockState(), 2);
                    }
                }
            }
        }
    }

    private void buildRoad(WorldGenLevel level, BlockPos from, BlockPos to, BoundingBox box) {
        int steps = Math.max(Math.abs(to.getX() - from.getX()), Math.abs(to.getZ() - from.getZ()));
        if (steps <= 0) {
            return;
        }
        for (int i = 10; i < steps - 4; i++) {
            double t = i / (double) steps;
            int rx = (int) Math.round(from.getX() + (to.getX() - from.getX()) * t);
            int rz = (int) Math.round(from.getZ() + (to.getZ() - from.getZ()) * t);
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (Math.abs(dx) + Math.abs(dz) > 1) continue;
                    int px = rx + dx;
                    int pz = rz + dz;
                    if (!box.isInside(px, from.getY(), pz)) continue;
                    int py = findSurfaceY(level, px, pz, from.getY()) - 1;
                    BlockPos p = new BlockPos(px, py, pz);
                    BlockState existing = level.getBlockState(p);
                    if (existing.is(Blocks.GRASS_BLOCK) || existing.is(Blocks.DIRT) || existing.is(Blocks.SAND)) {
                        level.setBlock(p, Blocks.DIRT_PATH.defaultBlockState(), 2);
                    }
                }
            }
        }
    }

    private void buildMushroomHouse(WorldGenLevel level, BlockPos center, HousePlan plan, BoundingBox box) {
        Block capBlock;
        Block carpetBlock;
        ToadEntity.ToadVariant variant;
        boolean isTrader = false;
        int itemBoxes = 0;
        boolean yellowStarDecor = false;
        boolean isTall = false;

        switch (plan.kind()) {
            case SPECIAL_RED_ITEMS -> {
                capBlock = Blocks.RED_CONCRETE;
                carpetBlock = Blocks.RED_CARPET;
                variant = ToadEntity.ToadVariant.RED;
                itemBoxes = 3;
            }
            case SPECIAL_BLUE_TRADER -> {
                capBlock = Blocks.BLUE_CONCRETE;
                carpetBlock = Blocks.BLUE_CARPET;
                variant = ToadEntity.ToadVariant.BLUE;
                isTrader = true;
            }
            case SPECIAL_GREEN_BONUS -> {
                capBlock = Blocks.LIME_CONCRETE;
                carpetBlock = Blocks.LIME_CARPET;
                variant = ToadEntity.ToadVariant.GREEN;
                itemBoxes = 2;
            }
            case SPECIAL_YELLOW_STAR -> {
                capBlock = Blocks.YELLOW_CONCRETE;
                carpetBlock = Blocks.YELLOW_CARPET;
                variant = ToadEntity.ToadVariant.CLASSIC;
                itemBoxes = 1;
                yellowStarDecor = true;
            }
            case TALL_RED -> {
                capBlock = Blocks.RED_CONCRETE;
                carpetBlock = Blocks.RED_CARPET;
                variant = ToadEntity.ToadVariant.RED;
                isTall = true;
            }
            case TALL_BLUE -> {
                capBlock = Blocks.BLUE_CONCRETE;
                carpetBlock = Blocks.BLUE_CARPET;
                variant = ToadEntity.ToadVariant.BLUE;
                isTall = true;
            }
            case TALL_PURPLE -> {
                capBlock = Blocks.PURPLE_CONCRETE;
                carpetBlock = Blocks.PURPLE_CARPET;
                variant = ToadEntity.ToadVariant.PURPLE;
                isTall = true;
            }
            case STANDARD_BLUE -> {
                capBlock = Blocks.LIGHT_BLUE_CONCRETE;
                carpetBlock = Blocks.LIGHT_BLUE_CARPET;
                variant = ToadEntity.ToadVariant.BLUE;
            }
            case STANDARD_GREEN -> {
                capBlock = Blocks.GREEN_CONCRETE;
                carpetBlock = Blocks.GREEN_CARPET;
                variant = ToadEntity.ToadVariant.GREEN;
            }
            case STANDARD_PURPLE -> {
                capBlock = Blocks.PURPLE_CONCRETE;
                carpetBlock = Blocks.PURPLE_CARPET;
                variant = ToadEntity.ToadVariant.PURPLE;
            }
            case STANDARD_ORANGE -> {
                capBlock = Blocks.ORANGE_CONCRETE;
                carpetBlock = Blocks.ORANGE_CARPET;
                variant = ToadEntity.ToadVariant.CLASSIC;
            }
            default -> {
                capBlock = Blocks.RED_CONCRETE;
                carpetBlock = Blocks.RED_CARPET;
                variant = ToadEntity.ToadVariant.CLASSIC;
            }
        }

        int wallHeight = isTall ? 7 : 4;
        int capStartY = wallHeight;
        int capTopY = wallHeight + 5;

        // 1. Fondation + nivellement
        for (int dx = -6; dx <= 6; dx++) {
            for (int dz = -6; dz <= 6; dz++) {
                double dist = Math.sqrt(dx * dx + dz * dz);
                if (dist <= 6.2D) {
                    for (int dy = 0; dy <= capTopY + 1; dy++) {
                        this.setBlockInBox(level, center.offset(dx, dy, dz), Blocks.AIR.defaultBlockState(), box);
                    }
                }
                if (dist <= 4.4D) {
                    Block floor = dist <= 3.1D ? Blocks.OAK_PLANKS : Blocks.SMOOTH_QUARTZ;
                    this.setBlockInBox(level, center.offset(dx, -1, dz), floor.defaultBlockState(), box);
                    for (int fy = -2; fy >= -10; fy--) {
                        BlockPos below = center.offset(dx, fy, dz);
                        if (!box.isInside(below)) break;
                        BlockState st = level.getBlockState(below);
                        if (st.isAir() || !st.getFluidState().isEmpty()) {
                            level.setBlock(below, Blocks.COBBLESTONE.defaultBlockState(), 2);
                        } else {
                            break;
                        }
                    }
                }
            }
        }

        // 2. Pied blanc cylindrique (1 ou 2 étages façon film Mario !)
        Direction doorDir = plan.doorFacing();
        int doorX = doorDir.getStepX() * 4;
        int doorZ = doorDir.getStepZ() * 4;

        for (int dy = 0; dy < wallHeight; dy++) {
            for (int dx = -4; dx <= 4; dx++) {
                for (int dz = -4; dz <= 4; dz++) {
                    double dist = Math.sqrt(dx * dx + dz * dz);
                    if (dist >= 3.3D && dist <= 4.4D) {
                        boolean isDoorway = dx == doorX && dz == doorZ && (dy == 0 || dy == 1);
                        if (isDoorway) {
                            continue;
                        }
                        boolean isWindow = (dy == 1 || (isTall && dy == 4))
                                && ((Math.abs(dx) >= 3 && dz == 0) || (Math.abs(dz) >= 3 && dx == 0));
                        BlockState wall = isWindow ? Blocks.GLASS_PANE.defaultBlockState() : Blocks.WHITE_CONCRETE.defaultBlockState();
                        this.setBlockInBox(level, center.offset(dx, dy, dz), wall, box);
                    }
                }
            }
        }

        // Plancher intermédiaire pour les tours champignon à 2 étages
        if (isTall) {
            for (int dx = -3; dx <= 3; dx++) {
                for (int dz = -3; dz <= 3; dz++) {
                    double dist = Math.sqrt(dx * dx + dz * dz);
                    if (dist <= 3.2D && !(dx == 0 && dz == 0)) {
                        this.setBlockInBox(level, center.offset(dx, 3, dz), Blocks.OAK_SLAB.defaultBlockState(), box);
                    }
                }
            }
        }

        // Porte d'entrée
        BlockPos doorPos = center.offset(doorX, 0, doorZ);
        BlockState lowerDoor = Blocks.OAK_DOOR.defaultBlockState()
                .setValue(DoorBlock.FACING, doorDir.getOpposite())
                .setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER);
        BlockState upperDoor = lowerDoor.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER);
        this.setBlockInBox(level, doorPos, lowerDoor, box);
        this.setBlockInBox(level, doorPos.above(), upperDoor, box);

        // 3. Chapeau champignon coloré à pois blancs
        for (int dy = capStartY; dy <= capTopY; dy++) {
            int rel = dy - capStartY;
            double r = switch (rel) {
                case 0 -> 5.6D;
                case 1 -> 5.8D;
                case 2 -> 5.3D;
                case 3 -> 4.3D;
                case 4 -> 3.0D;
                default -> 1.7D;
            };
            for (int dx = -6; dx <= 6; dx++) {
                for (int dz = -6; dz <= 6; dz++) {
                    double dist = Math.sqrt(dx * dx + dz * dz);
                    boolean shell = rel == 0
                            ? (dist >= 3.1D && dist <= r)
                            : (rel == 5 ? dist <= r : (dist >= r - 1.35D && dist <= r));
                    if (shell) {
                        boolean spot = (rel == 5 && Math.abs(dx) <= 1 && Math.abs(dz) <= 1)
                                || (rel >= 1 && rel <= 3 && ((Math.abs(dx) <= 1 && Math.abs(dz) >= 4) || (Math.abs(dz) <= 1 && Math.abs(dx) >= 4)));
                        this.setBlockInBox(level, center.offset(dx, dy, dz), (spot ? Blocks.WHITE_CONCRETE : capBlock).defaultBlockState(), box);
                    }
                }
            }
        }

        // 4. Intérieur : tapis + lanternes
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                if (Math.abs(dx) + Math.abs(dz) <= 3) {
                    this.setBlockInBox(level, center.offset(dx, 0, dz), carpetBlock.defaultBlockState(), box);
                }
            }
        }
        this.setBlockInBox(level, center.offset(0, capStartY + 3, 0), Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true), box);

        // 5. Aménagement spécifique
        Direction backDir = doorDir.getOpposite();
        Direction sideDir = doorDir.getClockWise();
        BlockPos backCenter = center.relative(backDir, 2);

        if (itemBoxes == 3) {
            for (int s = -2; s <= 2; s += 2) {
                BlockPos ped = backCenter.relative(sideDir, s);
                this.setBlockInBox(level, ped, Blocks.QUARTZ_SLAB.defaultBlockState(), box);
                this.setBlockInBox(level, ped.above(), ModBlocks.MARIO_KART_ITEM_BOX.get().defaultBlockState(), box);
            }
        } else if (itemBoxes == 2) {
            for (int s : new int[]{-2, 2}) {
                BlockPos ped = backCenter.relative(sideDir, s);
                this.setBlockInBox(level, ped, Blocks.QUARTZ_SLAB.defaultBlockState(), box);
                this.setBlockInBox(level, ped.above(), ModBlocks.MARIO_KART_ITEM_BOX.get().defaultBlockState(), box);
            }
        } else if (yellowStarDecor) {
            this.setBlockInBox(level, backCenter, Blocks.GOLD_BLOCK.defaultBlockState(), box);
            this.setBlockInBox(level, backCenter.above(), ModBlocks.MARIO_KART_ITEM_BOX.get().defaultBlockState(), box);
            this.setBlockInBox(level, backCenter.relative(sideDir, -2).above(2), ModBlocks.QUESTION_BLOCK.get().defaultBlockState(), box);
            this.setBlockInBox(level, backCenter.relative(sideDir, 2).above(2), ModBlocks.QUESTION_BLOCK.get().defaultBlockState(), box);
        } else if (isTrader) {
            BlockPos counterCenter = center.relative(backDir, 1);
            for (int s = -2; s <= 2; s++) {
                this.setBlockInBox(level, counterCenter.relative(sideDir, s), Blocks.OAK_SLAB.defaultBlockState(), box);
            }
            this.setBlockInBox(level, backCenter.relative(sideDir, -2), Blocks.BARREL.defaultBlockState(), box);
            this.setBlockInBox(level, backCenter.relative(sideDir, 2), Blocks.BARREL.defaultBlockState(), box);
        } else {
            this.setBlockInBox(level, backCenter.relative(sideDir, -2), Blocks.BOOKSHELF.defaultBlockState(), box);
            this.setBlockInBox(level, backCenter.relative(sideDir, 2), Blocks.CRAFTING_TABLE.defaultBlockState(), box);
            this.setBlockInBox(level, backCenter, Blocks.BARREL.defaultBlockState(), box);
        }

        // 6. Toad résident (+ un second Toad devant les grandes tours champignon pour une ville bien peuplée !)
        BlockPos toadPos = isTrader ? backCenter : center;
        this.spawnToadIfInBox(level, toadPos, variant, isTrader, box);
        if (isTall && !isTrader) {
            BlockPos frontYard = center.relative(doorDir, 5);
            this.spawnToadIfInBox(level, frontYard, ToadEntity.ToadVariant.CLASSIC, false, box);
        }
    }

    private void buildDecorativeGiantMushrooms(WorldGenLevel level, BlockPos center, RandomSource rand, BoundingBox box) {
        Block[] caps = {Blocks.RED_MUSHROOM_BLOCK, Blocks.BROWN_MUSHROOM_BLOCK, Blocks.RED_CONCRETE, Blocks.YELLOW_CONCRETE};
        for (int i = 0; i < 10; i++) {
            double angle = i * (Math.PI * 2.0D / 10.0D) + 0.15D;
            double dist = 48.0D + rand.nextDouble() * 4.0D;
            int mx = center.getX() + (int) Math.round(Math.cos(angle) * dist);
            int mz = center.getZ() + (int) Math.round(Math.sin(angle) * dist);
            if (!box.isInside(mx, center.getY(), mz)) continue;
            int my = findSurfaceY(level, mx, mz, center.getY());
            BlockPos base = new BlockPos(mx, my, mz);
            int height = 4 + rand.nextInt(3);
            Block cap = caps[i % caps.length];

            for (int h = 0; h < height; h++) {
                this.setBlockInBox(level, base.above(h), Blocks.MUSHROOM_STEM.defaultBlockState(), box);
            }
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    if (Math.abs(dx) + Math.abs(dz) <= 3) {
                        this.setBlockInBox(level, base.offset(dx, height, dz), cap.defaultBlockState(), box);
                    }
                    if (Math.abs(dx) <= 1 && Math.abs(dz) <= 1) {
                        this.setBlockInBox(level, base.offset(dx, height + 1, dz), cap.defaultBlockState(), box);
                    }
                }
            }
        }
    }

    private void spawnToadIfInBox(
            WorldGenLevel level,
            BlockPos pos,
            ToadEntity.ToadVariant variant,
            boolean trader,
            BoundingBox box
    ) {
        if (!box.isInside(pos)) {
            return;
        }
        var toadSupplier = ModEntities.getDataDrivenEntities().get("toad");
        if (toadSupplier == null) {
            return;
        }
        EntityType<DataDrivenMarioEntity> toadType = toadSupplier.get();
        DataDrivenMarioEntity created = toadType.create(level.getLevel());
        if (created instanceof ToadEntity toad) {
            toad.moveTo(pos.getX() + 0.5D, pos.getY() + 0.1D, pos.getZ() + 0.5D, 0.0F, 0.0F);
            toad.setVariant(variant);
            toad.setTrader(trader);
            toad.setHomePos(pos);
            toad.setPersistenceRequired();
            level.addFreshEntityWithPassengers(toad);
        }
    }

    private void spawnIronGolemIfInBox(WorldGenLevel level, BlockPos pos, BoundingBox box) {
        if (!box.isInside(pos)) {
            return;
        }
        IronGolem golem = EntityType.IRON_GOLEM.create(level.getLevel());
        if (golem != null) {
            golem.setPlayerCreated(false);
            golem.moveTo(pos.getX() + 0.5D, pos.getY() + 0.1D, pos.getZ() + 0.5D, 0.0F, 0.0F);
            golem.setPersistenceRequired();
            level.addFreshEntityWithPassengers(golem);
        }
    }
}
