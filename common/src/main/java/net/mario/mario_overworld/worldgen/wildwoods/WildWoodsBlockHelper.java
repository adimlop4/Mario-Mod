package net.mario.mario_overworld.worldgen.wildwoods;

import net.mario.mario_overworld.entity.custom.ToadEntity;
import net.mario.mario_overworld.registry.ModBiomes;
import net.mario.mario_overworld.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CaveVines;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * Boîte à outils partagée pour construire fidèlement les éléments visuels de Wild Woods (Mario Kart 8) :
 * - Arbres colossaux moussus aux racines noueuses et frondaisons persistantes
 * - Maisons forestières arrondies aux toits colorés et fenêtres rondes lumineuses
 * - Nénuphars géants sur lagons turquoise
 * - Troncs creux géants tombés traversés par un ruisseau
 * - Balcons en bois à auvents rouges incurvés et cascades sur tronc
 */
public final class WildWoodsBlockHelper {

    @FunctionalInterface
    public interface BlockPlacer {
        void place(BlockPos pos, BlockState state);
    }

    public enum HutTheme {
        RED_ORANGE(Blocks.RED_TERRACOTTA, Blocks.ORANGE_TERRACOTTA, Blocks.RED_CARPET, ToadEntity.ToadVariant.RED),
        GOLDEN_YELLOW(Blocks.YELLOW_TERRACOTTA, Blocks.ORANGE_TERRACOTTA, Blocks.YELLOW_CARPET, ToadEntity.ToadVariant.CLASSIC),
        EMERALD_GREEN(Blocks.GREEN_TERRACOTTA, Blocks.LIME_TERRACOTTA, Blocks.LIME_CARPET, ToadEntity.ToadVariant.GREEN),
        AQUA_TEAL(Blocks.CYAN_TERRACOTTA, Blocks.LIGHT_BLUE_TERRACOTTA, Blocks.CYAN_CARPET, ToadEntity.ToadVariant.BLUE),
        FOREST_PURPLE(Blocks.PURPLE_TERRACOTTA, Blocks.MAGENTA_TERRACOTTA, Blocks.PURPLE_CARPET, ToadEntity.ToadVariant.PURPLE);

        public final Block primaryRoof;
        public final Block accentRoof;
        public final Block carpet;
        public final ToadEntity.ToadVariant toadVariant;

        HutTheme(Block primaryRoof, Block accentRoof, Block carpet, ToadEntity.ToadVariant toadVariant) {
            this.primaryRoof = primaryRoof;
            this.accentRoof = accentRoof;
            this.carpet = carpet;
            this.toadVariant = toadVariant;
        }
    }

    private static final Block[] FLOWER_POOL = {
            Blocks.DANDELION,
            Blocks.POPPY,
            Blocks.CORNFLOWER,
            Blocks.ALLIUM,
            Blocks.AZURE_BLUET,
            Blocks.OXEYE_DAISY,
            Blocks.BLUE_ORCHID
    };

    private WildWoodsBlockHelper() {
    }

    public static BlockPlacer featurePlacer(WorldGenLevel level, BlockPos origin) {
        final int originChunkX = origin.getX() >> 4;
        final int originChunkZ = origin.getZ() >> 4;
        final int minY = level.getMinBuildHeight();
        final int maxY = level.getMaxBuildHeight();
        return (pos, state) -> {
            if (pos.getY() < minY || pos.getY() >= maxY) {
                return;
            }
            if (Math.abs((pos.getX() >> 4) - originChunkX) <= 1 && Math.abs((pos.getZ() >> 4) - originChunkZ) <= 1) {
                level.setBlock(pos, state, 2);
            }
        };
    }

    public static BlockPlacer structurePlacer(WorldGenLevel level, BoundingBox box) {
        final int minY = level.getMinBuildHeight();
        final int maxY = level.getMaxBuildHeight();
        return (pos, state) -> {
            if (pos.getY() >= minY && pos.getY() < maxY && box.isInside(pos)) {
                level.setBlock(pos, state, 2);
            }
        };
    }

    public static int hash(int x, int y, int z) {
        int h = x * 374761393 + y * 668265263 + z * 2147483647;
        h = (h ^ (h >> 13)) * 1274126177;
        return h ^ (h >> 16);
    }

    public static double unitNoise(int x, int y, int z) {
        return ((hash(x, y, z) & 0x7FFFFFFF) % 1000) / 1000.0D;
    }

    public static BlockState barkState(int x, int y, int z, boolean nearRootOrWater) {
        int r = Math.abs(hash(x, y, z)) % 100;
        if (nearRootOrWater) {
            if (r < 20) return Blocks.MOSS_BLOCK.defaultBlockState();
            if (r < 32) return Blocks.MOSSY_COBBLESTONE.defaultBlockState();
            if (r < 54) return Blocks.DARK_OAK_WOOD.defaultBlockState();
            if (r < 80) return Blocks.SPRUCE_WOOD.defaultBlockState();
            if (r < 92) return Blocks.OAK_WOOD.defaultBlockState();
            return Blocks.MANGROVE_WOOD.defaultBlockState();
        }
        if (r < 8) return Blocks.MOSS_BLOCK.defaultBlockState();
        if (r < 42) return Blocks.SPRUCE_WOOD.defaultBlockState();
        if (r < 74) return Blocks.DARK_OAK_WOOD.defaultBlockState();
        if (r < 90) return Blocks.OAK_WOOD.defaultBlockState();
        return Blocks.MANGROVE_WOOD.defaultBlockState();
    }

    public static BlockState leafState(int x, int y, int z) {
        int r = Math.abs(hash(x, y, z)) % 100;
        Block leaf;
        if (r < 40) {
            leaf = Blocks.OAK_LEAVES;
        } else if (r < 72) {
            leaf = Blocks.DARK_OAK_LEAVES;
        } else if (r < 92) {
            leaf = Blocks.AZALEA_LEAVES;
        } else {
            leaf = Blocks.FLOWERING_AZALEA_LEAVES;
        }
        return leaf.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
    }

    public static BlockState flowerState(int x, int z) {
        int idx = Math.abs(hash(x, 19, z)) % FLOWER_POOL.length;
        return FLOWER_POOL[idx].defaultBlockState();
    }

    public static boolean isProtectedStructureBlock(BlockState state) {
        if (state.isAir()) return false;
        Block b = state.getBlock();
        return b == Blocks.SPRUCE_PLANKS || b == Blocks.OAK_PLANKS || b == Blocks.DARK_OAK_PLANKS
                || b == Blocks.SPRUCE_SLAB || b == Blocks.OAK_SLAB || b == Blocks.DARK_OAK_SLAB
                || b == Blocks.SPRUCE_FENCE || b == Blocks.OAK_FENCE || b == Blocks.DARK_OAK_FENCE
                || b == Blocks.LANTERN || b == Blocks.OCHRE_FROGLIGHT || b == Blocks.BARREL
                || b == Blocks.SPRUCE_DOOR || b == Blocks.OAK_DOOR || b == Blocks.DARK_OAK_TRAPDOOR
                || b == Blocks.STRIPPED_SPRUCE_WOOD || b == Blocks.STRIPPED_OAK_WOOD || b == Blocks.STRIPPED_DARK_OAK_WOOD
                || b == Blocks.RED_TERRACOTTA || b == Blocks.ORANGE_TERRACOTTA || b == Blocks.YELLOW_TERRACOTTA
                || b == Blocks.GREEN_TERRACOTTA || b == Blocks.CYAN_TERRACOTTA || b == Blocks.LIGHT_BLUE_TERRACOTTA
                || b == Blocks.PURPLE_TERRACOTTA || b == Blocks.MAGENTA_TERRACOTTA
                || b == Blocks.RED_CARPET || b == Blocks.YELLOW_CARPET || b == Blocks.LIME_CARPET
                || b == Blocks.CYAN_CARPET || b == Blocks.PURPLE_CARPET
                || b == ModBlocks.MARIO_KART_ITEM_BOX.get() || b == ModBlocks.QUESTION_BLOCK.get()
                || b == ModBlocks.BRICK_BLOCK.get() || b == ModBlocks.WARP_PIPE.get();
    }

    public static boolean hasProtectedStructureNearby(WorldGenLevel level, BlockPos center, int radius, int minDy, int maxDy) {
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int dx = -radius; dx <= radius; dx += 2) {
            for (int dz = -radius; dz <= radius; dz += 2) {
                for (int dy = minDy; dy <= maxDy; dy += 2) {
                    cursor.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
                    if (isProtectedStructureBlock(level.getBlockState(cursor))) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /**
     * Compte combien des 4 voisins cardinaux à distance {@code radius} appartiennent au biome Wild Woods (0..4).
     */
    public static int countWildWoodsNeighbors(WorldGenLevel level, BlockPos pos, int radius) {
        int count = 0;
        if (level.getBiome(pos.offset(radius, 0, 0)).is(ModBiomes.WILD_WOODS)) count++;
        if (level.getBiome(pos.offset(-radius, 0, 0)).is(ModBiomes.WILD_WOODS)) count++;
        if (level.getBiome(pos.offset(0, 0, radius)).is(ModBiomes.WILD_WOODS)) count++;
        if (level.getBiome(pos.offset(0, 0, -radius)).is(ModBiomes.WILD_WOODS)) count++;
        return count;
    }

    /**
     * Remplace un bloc d'herbe enfoui sous {@code solidPos} par de la terre afin d'éviter une strate verte enterrée.
     */
    public static void buryGrassBelow(WorldGenLevel level, BlockPlacer placer, BlockPos solidPos, Block replacement) {
        BlockPos below = solidPos.below();
        if (level.getBlockState(below).is(Blocks.GRASS_BLOCK)) {
            placer.place(below, replacement.defaultBlockState());
        }
    }

    /**
     * Prolonge solidement une fondation vers le bas jusqu'à la terre ferme et convertit toute herbe enfouie en terre.
     */
    public static void fillSupportDown(
            WorldGenLevel level,
            BlockPlacer placer,
            BlockPos startBelow,
            int maxDepth,
            Block topBlock,
            Block deepBlock
    ) {
        for (int d = 0; d < maxDepth; d++) {
            BlockPos p = startBelow.below(d);
            BlockState cur = level.getBlockState(p);
            if (cur.isAir() || cur.liquid() || cur.canBeReplaced()) {
                placer.place(p, (d == 0 ? topBlock : deepBlock).defaultBlockState());
            } else {
                if (cur.is(Blocks.GRASS_BLOCK)) {
                    placer.place(p, deepBlock.defaultBlockState());
                }
                break;
            }
        }
    }

    public static void placeLanternOnChain(BlockPlacer placer, BlockPos anchor, int chainLength) {
        for (int i = 1; i <= chainLength; i++) {
            placer.place(anchor.below(i), Blocks.CHAIN.defaultBlockState());
        }
        placer.place(anchor.below(chainLength + 1), Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
    }

    public static void placeVineColumn(WorldGenLevel level, BlockPlacer placer, BlockPos topAirPos, Direction attachDir, int maxLen) {
        var faceProp = VineBlock.getPropertyForFace(attachDir);
        BlockState vineState = Blocks.VINE.defaultBlockState().setValue(faceProp, true);
        for (int i = 0; i < maxLen; i++) {
            BlockPos p = topAirPos.below(i);
            if (!level.getBlockState(p).isAir()) {
                break;
            }
            placer.place(p, vineState);
        }
    }

    public static void placeGlowBerriesColumn(WorldGenLevel level, BlockPlacer placer, BlockPos startPos, int len, boolean litTip) {
        for (int i = 0; i < len; i++) {
            BlockPos p = startPos.below(i);
            if (!level.getBlockState(p).isAir()) {
                break;
            }
            boolean isTip = (i == len - 1);
            boolean berries = isTip ? litTip : ((Math.abs(hash(p.getX(), p.getY(), p.getZ())) % 4) == 0);
            BlockState state = (isTip ? Blocks.CAVE_VINES : Blocks.CAVE_VINES_PLANT)
                    .defaultBlockState()
                    .setValue(CaveVines.BERRIES, berries);
            placer.place(p, state);
        }
    }

    /**
     * Nénuphar géant multi-blocs avec encoche en V typique de Wild Woods.
     */
    public static void buildGiantLilyPad(BlockPlacer placer, int cx, int waterY, int cz, double radius, int notchDir) {
        double notchAngle = notchDir * (Math.PI * 0.5D);
        int ir = (int) Math.ceil(radius);
        for (int dx = -ir; dx <= ir; dx++) {
            for (int dz = -ir; dz <= ir; dz++) {
                double dist = Math.sqrt(dx * dx + dz * dz);
                if (dist > radius) {
                    continue;
                }
                double angle = Math.atan2(dz, dx);
                double delta = Math.atan2(Math.sin(angle - notchAngle), Math.cos(angle - notchAngle));
                if (dist > 0.8D && Math.abs(delta) < 0.34D) {
                    continue;
                }
                BlockPos padPos = new BlockPos(cx + dx, waterY, cz + dz);
                boolean rim = dist >= radius - 1.05D;
                placer.place(padPos, (rim ? Blocks.GREEN_TERRACOTTA : Blocks.LIME_TERRACOTTA).defaultBlockState());
                if ((Math.abs(hash(cx + dx, waterY, cz + dz)) % 5) != 0) {
                    placer.place(padPos.above(), Blocks.MOSS_CARPET.defaultBlockState());
                } else if (!rim && dist < radius * 0.5D && (Math.abs(hash(cx + dx, 7, cz + dz)) % 9) == 0) {
                    placer.place(padPos.above(), Blocks.FLOWERING_AZALEA.defaultBlockState());
                }
            }
        }
    }

    /**
     * Cabane forestière arrondie (en forme de gland/goutte) à toit coloré et fenêtres rondes lumineuses.
     */
    public static void buildForestHut(
            WorldGenLevel level,
            BlockPlacer placer,
            BlockPos center,
            Direction doorFacing,
            HutTheme theme,
            boolean elevated,
            boolean withMarioLoot
    ) {
        Direction backDir = doorFacing.getOpposite();
        Direction sideDir = doorFacing.getClockWise();

        // 1. Fondation/plateforme sous le sol + dégagement intérieur
        for (int dx = -4; dx <= 4; dx++) {
            for (int dz = -4; dz <= 4; dz++) {
                double dist = Math.sqrt(dx * dx + dz * dz);
                if (dist <= 4.3D) {
                    for (int dy = 0; dy <= 6; dy++) {
                        placer.place(center.offset(dx, dy, dz), Blocks.AIR.defaultBlockState());
                    }
                    placer.place(center.offset(dx, -1, dz), Blocks.SPRUCE_PLANKS.defaultBlockState());
                    if (!elevated && dist <= 4.3D) {
                        fillSupportDown(level, placer, center.offset(dx, -2, dz), 14, Blocks.MOSSY_COBBLESTONE, Blocks.DIRT);
                    }
                }
            }
        }

        // 2. Murs inférieurs arrondis + toit coloré en dôme effilé
        for (int dy = 0; dy <= 5; dy++) {
            double outerR = switch (dy) {
                case 0 -> 3.85D;
                case 1 -> 3.95D;
                case 2 -> 3.70D;
                case 3 -> 3.10D;
                case 4 -> 2.15D;
                default -> 1.10D;
            };
            double innerR = Math.max(0.0D, outerR - 1.25D);
            for (int dx = -4; dx <= 4; dx++) {
                for (int dz = -4; dz <= 4; dz++) {
                    double dist = Math.sqrt(dx * dx + dz * dz);
                    boolean shell = dy == 5 ? dist <= outerR : (dist >= innerR && dist <= outerR);
                    if (!shell) {
                        continue;
                    }
                    BlockPos pos = center.offset(dx, dy, dz);
                    boolean isDoorOpening = (dx * doorFacing.getStepX() + dz * doorFacing.getStepZ()) >= 3
                            && Math.abs(dx * sideDir.getStepX() + dz * sideDir.getStepZ()) == 0
                            && (dy == 0 || dy == 1);
                    if (isDoorOpening) {
                        continue;
                    }

                    // Fenêtres rondes lumineuses sur les côtés (OCHRE_FROGLIGHT + bordure)
                    int alongSide = Math.abs(dx * sideDir.getStepX() + dz * sideDir.getStepZ());
                    int alongFront = dx * doorFacing.getStepX() + dz * doorFacing.getStepZ();
                    boolean sideWindow = (alongSide >= 3 && Math.abs(alongFront) <= 1 && dy == 1);
                    boolean backWindow = (alongFront <= -3 && alongSide == 0 && dy == 1);
                    if (sideWindow || backWindow) {
                        placer.place(pos, Blocks.OCHRE_FROGLIGHT.defaultBlockState());
                        continue;
                    }

                    if (dy == 0) {
                        placer.place(pos, Blocks.DARK_OAK_WOOD.defaultBlockState());
                    } else if (dy == 1 && dist >= outerR - 0.85D && (Math.abs(dx) + Math.abs(dz)) % 2 == 0) {
                        placer.place(pos, Blocks.STRIPPED_SPRUCE_WOOD.defaultBlockState());
                    } else {
                        boolean accent = ((dx + dz + dy) % 3 == 0);
                        placer.place(pos, (accent ? theme.accentRoof : theme.primaryRoof).defaultBlockState());
                    }
                }
            }
        }

        // Petit épi de faîtage en bois + cheminée miniature
        placer.place(center.offset(0, 6, 0), Blocks.DARK_OAK_FENCE.defaultBlockState());
        BlockPos chimneyBase = center.relative(backDir, 2).relative(sideDir, 1).above(4);
        placer.place(chimneyBase, Blocks.COBBLESTONE.defaultBlockState());
        placer.place(chimneyBase.above(), Blocks.COBBLESTONE_WALL.defaultBlockState());

        // 3. Porte & auvent rustique devant l'entrée
        BlockPos doorPos = center.relative(doorFacing, 3);
        BlockState lowerDoor = Blocks.SPRUCE_DOOR.defaultBlockState()
                .setValue(DoorBlock.FACING, doorFacing.getOpposite())
                .setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER);
        placer.place(doorPos, lowerDoor);
        placer.place(doorPos.above(), lowerDoor.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));

        BlockPos porch = doorPos.relative(doorFacing, 1);
        placer.place(porch.below(), Blocks.SPRUCE_PLANKS.defaultBlockState());
        placer.place(porch.relative(sideDir, 1).below(), Blocks.SPRUCE_SLAB.defaultBlockState());
        placer.place(porch.relative(sideDir, -1).below(), Blocks.SPRUCE_SLAB.defaultBlockState());
        if (!elevated) {
            fillSupportDown(level, placer, porch.below(2), 10, Blocks.MOSSY_COBBLESTONE, Blocks.DIRT);
            fillSupportDown(level, placer, porch.relative(sideDir, 1).below(2), 10, Blocks.MOSSY_COBBLESTONE, Blocks.DIRT);
            fillSupportDown(level, placer, porch.relative(sideDir, -1).below(2), 10, Blocks.MOSSY_COBBLESTONE, Blocks.DIRT);
        }
        BlockPos porchRoof = porch.above(2);
        placer.place(porchRoof, theme.primaryRoof.defaultBlockState());
        placer.place(porchRoof.relative(sideDir, 1), Blocks.SPRUCE_TRAPDOOR.defaultBlockState()
                .setValue(TrapDoorBlock.HALF, Half.TOP));
        placer.place(porchRoof.relative(sideDir, -1), Blocks.SPRUCE_TRAPDOOR.defaultBlockState()
                .setValue(TrapDoorBlock.HALF, Half.TOP));
        placer.place(porchRoof.below(), Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));

        // 4. Intérieur cosy : tapis, tonneau, lanterne & bonus Mario optionnel
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                placer.place(center.offset(dx, 0, dz), theme.carpet.defaultBlockState());
            }
        }
        placer.place(center.above(4), Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
        BlockPos backInterior = center.relative(backDir, 2);
        placer.place(backInterior.relative(sideDir, -1), Blocks.BARREL.defaultBlockState());
        if (withMarioLoot) {
            placer.place(backInterior, ModBlocks.MARIO_KART_ITEM_BOX.get().defaultBlockState());
            placer.place(backInterior.relative(sideDir, 1).above(1), ModBlocks.QUESTION_BLOCK.get().defaultBlockState());
        } else {
            placer.place(backInterior.relative(sideDir, 1), Blocks.CRAFTING_TABLE.defaultBlockState());
        }
    }

    /**
     * Grand tronc creux tombé moussu avec ruisseau turquoise, passerelle et lanternes suspendues.
     */
    public static void buildHollowLogTunnel(
            WorldGenLevel level,
            BlockPlacer placer,
            BlockPos center,
            boolean alongX,
            int halfLength,
            double outerRadius
    ) {
        double innerRadius = outerRadius - 1.35D;
        int maxR = (int) Math.ceil(outerRadius);
        for (int along = -halfLength; along <= halfLength; along++) {
            for (int across = -maxR; across <= maxR; across++) {
                for (int dy = -2; dy <= maxR + 1; dy++) {
                    int wx = center.getX() + (alongX ? along : across);
                    int wy = center.getY() + dy;
                    int wz = center.getZ() + (alongX ? across : along);
                    BlockPos pos = new BlockPos(wx, wy, wz);

                    double radialDist = Math.sqrt(across * across + (dy - 1.2D) * (dy - 1.2D));
                    if (dy == -2) {
                        if (Math.abs(across) <= 1) {
                            Block bed = ((wx + wz) & 1) == 0 ? Blocks.CLAY : Blocks.MOSS_BLOCK;
                            placer.place(pos, bed.defaultBlockState());
                            fillSupportDown(level, placer, pos.below(), 10, Blocks.DIRT, Blocks.DIRT);
                        } else if (Math.abs(across) <= maxR) {
                            placer.place(pos, barkState(wx, wy, wz, true));
                            fillSupportDown(level, placer, pos.below(), 10, Blocks.ROOTED_DIRT, Blocks.DIRT);
                        }
                    } else if (dy == -1) {
                        if (Math.abs(across) <= 1) {
                            placer.place(pos, Blocks.WATER.defaultBlockState());
                        } else if (Math.abs(across) == 2) {
                            placer.place(pos, Blocks.SPRUCE_PLANKS.defaultBlockState());
                        } else if (radialDist <= outerRadius) {
                            placer.place(pos, barkState(wx, wy, wz, true));
                        }
                    } else if (radialDist <= innerRadius) {
                        if (dy == 0 && Math.abs(across) == 2) {
                            placer.place(pos, Blocks.SPRUCE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM));
                        } else {
                            placer.place(pos, Blocks.AIR.defaultBlockState());
                        }
                    } else if (radialDist <= outerRadius) {
                        // Ouvertures latérales ovales tous les 6 blocs comme dans MK8 Wild Woods
                        boolean sideSkylight = (Math.abs(along) % 6 == 0) && (Math.abs(along) < halfLength - 2)
                                && across >= 2 && dy >= 1 && dy <= 2;
                        if (sideSkylight) {
                            placer.place(pos, Blocks.AIR.defaultBlockState());
                        } else {
                            boolean topMoss = dy >= maxR - 1 && unitNoise(wx, wy, wz) < 0.45D;
                            placer.place(pos, topMoss ? Blocks.MOSS_BLOCK.defaultBlockState() : barkState(wx, wy, wz, dy <= 1));
                        }
                    }
                }
            }

            // Végétation sur le dos moussu du tronc & lanternes suspendues à l'intérieur
            int wx = center.getX() + (alongX ? along : 0);
            int wz = center.getZ() + (alongX ? 0 : along);
            int topY = center.getY() + maxR + 1;
            if (Math.abs(along) % 3 == 0) {
                placer.place(new BlockPos(wx, topY, wz),
                        (Math.abs(along) % 6 == 0 ? Blocks.FLOWERING_AZALEA : Blocks.FERN).defaultBlockState());
            } else if (unitNoise(wx, topY, wz) < 0.55D) {
                placer.place(new BlockPos(wx, topY, wz), Blocks.MOSS_CARPET.defaultBlockState());
            }

            if (Math.abs(along) % 5 == 0 && Math.abs(along) < halfLength) {
                int lanternY = center.getY() + (int) Math.floor(innerRadius + 0.5D);
                placer.place(new BlockPos(wx, lanternY, wz),
                        Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
            }
        }

        // Prolongement naturel du ruisseau aux deux extrémités du tronc creux
        for (int endSign : new int[]{-1, 1}) {
            for (int ext = 1; ext <= 2; ext++) {
                int along = endSign * (halfLength + ext);
                for (int across = -2; across <= 2; across++) {
                    int wx = center.getX() + (alongX ? along : across);
                    int wz = center.getZ() + (alongX ? across : along);
                    BlockPos waterPos = new BlockPos(wx, center.getY() - 1, wz);
                    if (Math.abs(across) <= 1) {
                        placer.place(waterPos, Blocks.WATER.defaultBlockState());
                        placer.place(waterPos.below(), Blocks.CLAY.defaultBlockState());
                        fillSupportDown(level, placer, waterPos.below(2), 10, Blocks.DIRT, Blocks.DIRT);
                    } else {
                        placer.place(waterPos, Blocks.MOSS_BLOCK.defaultBlockState());
                        fillSupportDown(level, placer, waterPos.below(), 10, Blocks.ROOTED_DIRT, Blocks.DIRT);
                    }
                }
            }
        }
    }

    /**
     * Arbre colossal ancien de Wild Woods : racines évasées ancrées dans le sol, tronc sinueux moussu,
     * grandes branches courbes et dômes de feuillage persistant garnis de baies luisantes et de lanternes.
     */
    public static void buildColossalTree(
            WorldGenLevel level,
            BlockPlacer placer,
            BlockPos basePos,
            int height,
            double baseRadius,
            long seed,
            boolean addCanopyLanterns
    ) {
        int minRootDown = 16;
        int bx = basePos.getX();
        int by = basePos.getY();
        int bz = basePos.getZ();

        // 1. Racines évasées profondes + tronc principal organique
        int rootCount = 6;
        double rootPhase = ((seed & 0xFFL) / 255.0D) * Math.PI * 2.0D;
        for (int dy = -minRootDown; dy <= height; dy++) {
            double t = Math.max(0.0D, (double) dy / height);
            double swayX = Math.sin(t * Math.PI * 1.4D + rootPhase) * 1.35D;
            double swayZ = Math.cos(t * Math.PI * 1.2D + rootPhase) * 1.35D;

            double radius;
            if (dy < 0) {
                radius = baseRadius + (-dy) * 0.24D;
            } else if (dy < 8) {
                double flare = (8 - dy) / 8.0D;
                radius = baseRadius * (1.0D - t * 0.38D) + flare * flare * 2.2D;
            } else {
                radius = baseRadius * (1.0D - t * 0.45D);
            }

            int maxR = (int) Math.ceil(radius + 1.5D);
            for (int dx = -maxR; dx <= maxR; dx++) {
                for (int dz = -maxR; dz <= maxR; dz++) {
                    double ox = dx - swayX;
                    double oz = dz - swayZ;
                    double dist = Math.sqrt(ox * ox + oz * oz);
                    double angle = Math.atan2(oz, ox);
                    double ridge = 0.0D;
                    if (dy <= 10) {
                        double rootWeight = dy < 0 ? 1.0D : (10.0D - dy) / 10.0D;
                        ridge = Math.max(0.0D, Math.cos(angle * rootCount - rootPhase)) * 1.75D * rootWeight;
                    }
                    double effectiveR = radius + ridge + (unitNoise(bx + dx, by + dy, bz + dz) - 0.5D) * 0.45D;
                    if (dist <= effectiveR) {
                        BlockPos pos = new BlockPos(bx + dx, by + dy, bz + dz);
                        BlockState existing = level.getBlockState(pos);
                        if (dy < -3) {
                            if (existing.is(Blocks.GRASS_BLOCK)) {
                                placer.place(pos, Blocks.ROOTED_DIRT.defaultBlockState());
                                continue;
                            }
                            if (!existing.isAir() && !existing.liquid() && !existing.canBeReplaced()) {
                                continue;
                            }
                        }
                        placer.place(pos, barkState(pos.getX(), pos.getY(), pos.getZ(), dy <= 6));
                        if (dy <= 1) {
                            buryGrassBelow(level, placer, pos, Blocks.ROOTED_DIRT);
                        }
                    }
                }
            }
        }

        // 2. Grandes branches hautes + couronne de feuillage émeraude persistante
        int crownStart = (int) (height * 0.66D);
        int boughCount = 6;
        for (int i = 0; i < boughCount; i++) {
            double angle = rootPhase + i * (Math.PI * 2.0D / boughCount) + 0.25D;
            int startDy = crownStart + (i % 3) * 4;
            int boughLength = 9 + (Math.abs((int) (seed >> (i * 4))) % 5);
            double prevX = bx + Math.sin(((double) startDy / height) * Math.PI * 1.4D + rootPhase) * 1.35D;
            double prevZ = bz + Math.cos(((double) startDy / height) * Math.PI * 1.2D + rootPhase) * 1.35D;

            BlockPos boughTip = new BlockPos((int) prevX, by + startDy, (int) prevZ);
            for (int step = 1; step <= boughLength; step++) {
                double bt = (double) step / boughLength;
                int rx = (int) Math.round(prevX + Math.cos(angle) * step);
                int rz = (int) Math.round(prevZ + Math.sin(angle) * step);
                int ry = by + startDy + (int) Math.round(Math.sin(bt * Math.PI * 0.65D) * 5.0D);
                boughTip = new BlockPos(rx, ry, rz);

                int br = step < boughLength / 2 ? 2 : 1;
                for (int dx = -br; dx <= br; dx++) {
                    for (int dy = -1; dy <= 1; dy++) {
                        for (int dz = -br; dz <= br; dz++) {
                            if (dx * dx + dy * dy + dz * dz <= br * br + 1) {
                                placer.place(boughTip.offset(dx, dy, dz), barkState(rx + dx, ry + dy, rz + dz, false));
                            }
                        }
                    }
                }
            }

            // Nuage de feuillage au bout de chaque grande branche
            buildLeafCanopyCluster(level, placer, boughTip.above(1), 6.2D, 3.8D, seed + i * 31L);

            if (addCanopyLanterns && (i % 2 == 0)) {
                placeLanternOnChain(placer, boughTip.below(1), 2 + (i % 2));
            }
        }

        // Grande couronne sommitale centrale
        double topSwayX = Math.sin(Math.PI * 1.4D + rootPhase) * 1.35D;
        double topSwayZ = Math.cos(Math.PI * 1.2D + rootPhase) * 1.35D;
        BlockPos crownCenter = new BlockPos((int) Math.round(bx + topSwayX), by + height + 1, (int) Math.round(bz + topSwayZ));
        buildLeafCanopyCluster(level, placer, crownCenter, 8.5D, 5.2D, seed ^ 0x5A5A5A5AL);
    }

    public static void buildLeafCanopyCluster(
            WorldGenLevel level,
            BlockPlacer placer,
            BlockPos center,
            double horizRadius,
            double vertRadius,
            long seed
    ) {
        int hx = (int) Math.ceil(horizRadius);
        int vy = (int) Math.ceil(vertRadius);
        for (int dx = -hx; dx <= hx; dx++) {
            for (int dy = -vy; dy <= vy; dy++) {
                for (int dz = -hx; dz <= hx; dz++) {
                    double nx = dx / horizRadius;
                    double ny = dy / vertRadius;
                    double nz = dz / horizRadius;
                    double distSq = nx * nx + ny * ny + nz * nz;
                    int wx = center.getX() + dx;
                    int wy = center.getY() + dy;
                    int wz = center.getZ() + dz;
                    if (distSq <= 1.0D + (unitNoise(wx, wy, wz) - 0.5D) * 0.28D) {
                        BlockPos pos = new BlockPos(wx, wy, wz);
                        BlockState existing = level.getBlockState(pos);
                        if (existing.isAir() || existing.canBeReplaced()) {
                            placer.place(pos, leafState(wx, wy, wz));
                        }
                    }
                }
            }
        }

        // Baies luisantes & lianes pendantes sous la canopée
        for (int i = 0; i < 8; i++) {
            int ox = (hash(center.getX(), i, (int) seed) % Math.max(2, hx - 1));
            int oz = (hash(center.getZ(), i * 7, (int) (seed >> 8)) % Math.max(2, hx - 1));
            BlockPos under = center.offset(ox, -vy, oz);
            if (level.getBlockState(under.above()).getBlock() instanceof LeavesBlock && level.getBlockState(under).isAir()) {
                placeGlowBerriesColumn(level, placer, under, 2 + (i % 3), (i % 2) == 0);
            }
        }
    }

    /**
     * Balcon en bois ceinturant un tronc géant avec auvent en terre cuite rouge/orange et lanternes.
     */
    public static void buildTrunkBalconyWithAwning(
            WorldGenLevel level,
            BlockPlacer placer,
            BlockPos trunkCenterAtY,
            double trunkRadius,
            Direction awningSide,
            boolean withPodHut,
            HutTheme hutTheme
    ) {
        double innerR = trunkRadius - 0.2D;
        double outerR = trunkRadius + 3.6D;
        int maxR = (int) Math.ceil(outerR);

        for (int dx = -maxR; dx <= maxR; dx++) {
            for (int dz = -maxR; dz <= maxR; dz++) {
                double dist = Math.sqrt(dx * dx + dz * dz);
                if (dist < innerR || dist > outerR) {
                    continue;
                }
                BlockPos floorPos = trunkCenterAtY.offset(dx, 0, dz);
                boolean rim = dist >= outerR - 0.95D;
                placer.place(floorPos, (rim ? Blocks.DARK_OAK_WOOD : Blocks.SPRUCE_PLANKS).defaultBlockState());
                for (int clearY = 1; clearY <= 4; clearY++) {
                    placer.place(floorPos.above(clearY), Blocks.AIR.defaultBlockState());
                }
                if (rim && (Math.abs(dx) + Math.abs(dz)) % 2 == 0) {
                    placer.place(floorPos.above(), Blocks.OAK_FENCE.defaultBlockState());
                }

                // Auvent incurvé en terre cuite rouge/orange du côté choisi
                int dot = dx * awningSide.getStepX() + dz * awningSide.getStepZ();
                if (dot >= 1 && dist >= trunkRadius + 0.3D) {
                    int roofOffset = dist >= outerR - 1.3D ? 3 : 4;
                    Block roofBlock = ((dx + dz) & 1) == 0 ? Blocks.RED_TERRACOTTA : Blocks.ORANGE_TERRACOTTA;
                    placer.place(floorPos.above(roofOffset), roofBlock.defaultBlockState());
                    if (rim && Math.abs(dx * awningSide.getClockWise().getStepX() + dz * awningSide.getClockWise().getStepZ()) <= 1) {
                        placer.place(floorPos.above(1), Blocks.SPRUCE_FENCE.defaultBlockState());
                        placer.place(floorPos.above(2), Blocks.SPRUCE_FENCE.defaultBlockState());
                    }
                }
            }
        }

        // Tonneaux et potence à lanterne
        Direction side = awningSide.getClockWise();
        BlockPos jibBase = trunkCenterAtY.relative(awningSide, (int) Math.ceil(outerR - 0.5D));
        placer.place(jibBase.above(1), Blocks.BARREL.defaultBlockState());
        placer.place(jibBase.relative(side, 2).above(1), Blocks.OAK_FENCE.defaultBlockState());
        placer.place(jibBase.relative(side, 2).above(2), Blocks.OAK_FENCE.defaultBlockState());
        placer.place(jibBase.relative(side, 2).above(3), Blocks.OAK_FENCE.defaultBlockState());
        BlockPos jibTip = jibBase.relative(side, 2).relative(awningSide, 1).above(3);
        placer.place(jibTip, Blocks.SPRUCE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP));
        placer.place(jibTip.below(), Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));

        if (withPodHut) {
            Direction podDir = awningSide.getOpposite();
            BlockPos podCenter = trunkCenterAtY.relative(podDir, (int) Math.ceil(trunkRadius + 4.2D)).above(1);
            buildForestHut(level, placer, podCenter, podDir, hutTheme, true, false);
        }
    }

    /**
     * Trouve la hauteur réelle du sol naturel en ignorant troncs, branches, feuillages et fluides.
     */
    private static int findNaturalEarthY(WorldGenLevel level, int x, int z, int hintY) {
        int startY = Math.min(level.getMaxBuildHeight() - 2, hintY + 8);
        int minY = Math.max(level.getMinBuildHeight() + 1, hintY - 10);
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int y = startY; y >= minY; y--) {
            cursor.set(x, y, z);
            BlockState s = level.getBlockState(cursor);
            if (s.isAir() || s.liquid() || s.canBeReplaced()
                    || s.is(BlockTags.LOGS) || s.is(BlockTags.LEAVES)) {
                continue;
            }
            return y + 1;
        }
        return hintY;
    }

    /**
     * Cascade turquoise verticale et fluide coulant le long du tronc jusque dans un bassin encaissé dans le sol réel.
     */
    public static void buildTreeSideWaterfall(
            WorldGenLevel level,
            BlockPlacer placer,
            BlockPos basePos,
            double baseRadius,
            Direction flowDir,
            int topDy
    ) {
        Direction side = flowDir.getClockWise();
        Direction back = flowDir.getOpposite();
        int channelDist = Math.max(3, (int) Math.round(baseRadius) + 1);
        BlockPos poolCenter = basePos.relative(flowDir, channelDist + 5);

        // Échantillonne la hauteur réelle du sol autour du bassin en ignorant le tronc et les branches déjà posés
        int poolMinY = Integer.MAX_VALUE;
        int poolMaxY = Integer.MIN_VALUE;
        for (int f = -2; f <= 4; f += 2) {
            for (int w = -3; w <= 3; w += 2) {
                BlockPos sample = poolCenter.relative(flowDir, f).relative(side, w);
                int h = findNaturalEarthY(level, sample.getX(), sample.getZ(), basePos.getY());
                poolMinY = Math.min(poolMinY, h);
                poolMaxY = Math.max(poolMaxY, h);
            }
        }
        if (poolMinY < level.getMinBuildHeight() + 3 || (poolMaxY - poolMinY) > 5) {
            return;
        }

        int poolWaterY = poolMinY - 1;
        int topY = basePos.getY() + topDy;
        if (topY < poolWaterY + 7) {
            return;
        }

        // 1. Source encastrée en haut de la cascade + lèvre d'écoulement
        BlockPos spoutBack = basePos.relative(flowDir, channelDist - 1).atY(topY);
        BlockPos dropTop = basePos.relative(flowDir, channelDist).atY(topY);
        BlockState sourceWater = Blocks.WATER.defaultBlockState();
        BlockState lipWater = Blocks.WATER.defaultBlockState().setValue(LiquidBlock.LEVEL, 1);
        BlockState fallingWater = Blocks.WATER.defaultBlockState().setValue(LiquidBlock.LEVEL, 8);

        for (int w = 0; w <= 1; w++) {
            BlockPos sb = spoutBack.relative(side, w);
            placer.place(sb, sourceWater);
            placer.place(sb.below(), Blocks.MOSSY_COBBLESTONE.defaultBlockState());
            placer.place(sb.relative(back, 1), Blocks.MOSSY_COBBLESTONE.defaultBlockState());
            placer.place(dropTop.relative(side, w), lipWater);
        }
        placer.place(spoutBack.relative(side, -1), Blocks.MOSS_BLOCK.defaultBlockState());
        placer.place(spoutBack.relative(side, 2), Blocks.MOSS_BLOCK.defaultBlockState());

        // 2. Colonne d'eau verticale ininterrompue jusqu'au bassin + paroi moussue derrière
        for (int y = topY - 1; y >= poolWaterY + 1; y--) {
            BlockPos row = basePos.relative(flowDir, channelDist).atY(y);
            for (int w = 0; w <= 1; w++) {
                BlockPos waterPos = row.relative(side, w);
                placer.place(waterPos, fallingWater);
                placer.place(waterPos.relative(back, 1),
                        ((y + w) & 1) == 0 ? Blocks.MOSSY_COBBLESTONE.defaultBlockState() : Blocks.MOSS_BLOCK.defaultBlockState());
                if (!level.getBlockState(waterPos.relative(flowDir, 1)).isAir()) {
                    placer.place(waterPos.relative(flowDir, 1), Blocks.AIR.defaultBlockState());
                }
            }
            if (y >= topY - 3 || y <= poolWaterY + 3) {
                placer.place(row.relative(side, -1), Blocks.MOSS_BLOCK.defaultBlockState());
                placer.place(row.relative(side, 2), Blocks.MOSS_BLOCK.defaultBlockState());
            }
        }

        // 3. Bassin d'éclaboussures encaissé dans la terre réelle, scellé sur les bords et le fond
        for (int dx = -5; dx <= 5; dx++) {
            for (int dz = -5; dz <= 5; dz++) {
                double d = Math.sqrt(dx * dx + dz * dz);
                if (d <= 4.0D) {
                    int depth = d <= 2.3D ? 3 : 2;
                    for (int clear = 1; clear <= 4; clear++) {
                        placer.place(new BlockPos(poolCenter.getX() + dx, poolWaterY + clear, poolCenter.getZ() + dz),
                                Blocks.AIR.defaultBlockState());
                    }
                    for (int wd = 0; wd < depth; wd++) {
                        placer.place(new BlockPos(poolCenter.getX() + dx, poolWaterY - wd, poolCenter.getZ() + dz),
                                sourceWater);
                    }
                    BlockPos bedPos = new BlockPos(poolCenter.getX() + dx, poolWaterY - depth, poolCenter.getZ() + dz);
                    placer.place(bedPos, (((dx + dz) & 1) == 0 ? Blocks.CLAY : Blocks.MOSS_BLOCK).defaultBlockState());
                    fillSupportDown(level, placer, bedPos.below(), 8, Blocks.DIRT, Blocks.DIRT);
                } else if (d <= 5.2D) {
                    BlockPos rimPos = new BlockPos(poolCenter.getX() + dx, poolWaterY, poolCenter.getZ() + dz);
                    placer.place(rimPos, Blocks.MOSS_BLOCK.defaultBlockState());
                    fillSupportDown(level, placer, rimPos.below(), 8, Blocks.DIRT, Blocks.DIRT);
                }
            }
        }

        // Assure la jonction exacte du bas de la cascade dans l'eau du bassin
        for (int w = 0; w <= 1; w++) {
            BlockPos entry = basePos.relative(flowDir, channelDist).atY(poolWaterY).relative(side, w);
            placer.place(entry, sourceWater);
            placer.place(entry.below(), Blocks.MOSSY_COBBLESTONE.defaultBlockState());
            placer.place(entry.below(2), Blocks.DIRT.defaultBlockState());
        }

        buildGiantLilyPad(placer, poolCenter.getX() + 1, poolWaterY, poolCenter.getZ() + 1, 2.0D, 2);
    }
}
