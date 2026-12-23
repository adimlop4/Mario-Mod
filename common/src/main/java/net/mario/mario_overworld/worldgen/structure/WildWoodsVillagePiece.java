package net.mario.mario_overworld.worldgen.structure;

import net.mario.mario_overworld.entity.custom.DataDrivenMarioEntity;
import net.mario.mario_overworld.entity.custom.ToadEntity;
import net.mario.mario_overworld.registry.ModEntities;
import net.mario.mario_overworld.registry.ModStructures;
import net.mario.mario_overworld.worldgen.wildwoods.WildWoodsBlockHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;

import java.util.Arrays;

/**
 * Pièce maîtresse du Sanctuaire Wild Woods (Mario Kart 8).
 * S'adapte naturellement au relief réel échantillonné tout en gardant des jonctions
 * parfaitement déterministes entre tous les chunks traversés.
 */
public class WildWoodsVillagePiece extends StructurePiece {
    private static final int RADIUS = 56;
    private static final int LOOKOUT_DY = 15;
    private static final int TREE_COUNT = 5;
    private static final double[] COTTAGE_ANGLES = {0.42D, 2.25D, 3.85D, 5.45D};

    private final BlockPos center;
    private final long villageSeed;
    private final int[] treeYs;
    private final int[] cottageYs;
    private final int hollowLogY;

    public WildWoodsVillagePiece(BlockPos center, long villageSeed) {
        this(
                center,
                villageSeed,
                filledArray(TREE_COUNT, center.getY()),
                filledArray(COTTAGE_ANGLES.length, center.getY()),
                center.getY()
        );
    }

    public WildWoodsVillagePiece(
            BlockPos center,
            long villageSeed,
            int[] treeYs,
            int[] cottageYs,
            int hollowLogY
    ) {
        super(
                ModStructures.WILD_WOODS_VILLAGE_PIECE.get(),
                0,
                createBoundingBox(center, treeYs, cottageYs, hollowLogY)
        );
        this.center = center.immutable();
        this.villageSeed = villageSeed;
        this.treeYs = normalizeArray(treeYs, TREE_COUNT, center.getY());
        this.cottageYs = normalizeArray(cottageYs, COTTAGE_ANGLES.length, center.getY());
        this.hollowLogY = hollowLogY;
    }

    public WildWoodsVillagePiece(CompoundTag tag) {
        super(ModStructures.WILD_WOODS_VILLAGE_PIECE.get(), tag);
        this.center = new BlockPos(tag.getInt("CenterX"), tag.getInt("CenterY"), tag.getInt("CenterZ"));
        this.villageSeed = tag.getLong("VillageSeed");
        this.treeYs = normalizeArray(tag.getIntArray("TreeYs"), TREE_COUNT, this.center.getY());
        this.cottageYs = normalizeArray(tag.getIntArray("CottageYs"), COTTAGE_ANGLES.length, this.center.getY());
        this.hollowLogY = tag.contains("HollowLogY") ? tag.getInt("HollowLogY") : this.center.getY();
    }

    private static BoundingBox createBoundingBox(BlockPos center, int[] treeYs, int[] cottageYs, int hollowLogY) {
        int minY = Math.min(center.getY(), hollowLogY);
        int maxY = center.getY();
        if (treeYs != null) {
            for (int y : treeYs) {
                minY = Math.min(minY, y);
                maxY = Math.max(maxY, y);
            }
        }
        if (cottageYs != null) {
            for (int y : cottageYs) {
                minY = Math.min(minY, y);
                maxY = Math.max(maxY, y);
            }
        }
        return new BoundingBox(
                center.getX() - RADIUS,
                minY - 18,
                center.getZ() - RADIUS,
                center.getX() + RADIUS,
                maxY + 74,
                center.getZ() + RADIUS
        );
    }

    private static int[] filledArray(int len, int val) {
        int[] arr = new int[len];
        Arrays.fill(arr, val);
        return arr;
    }

    private static int[] normalizeArray(int[] src, int len, int fallback) {
        int[] out = new int[len];
        Arrays.fill(out, fallback);
        if (src != null) {
            System.arraycopy(src, 0, out, 0, Math.min(src.length, len));
        }
        return out;
    }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
        tag.putInt("CenterX", this.center.getX());
        tag.putInt("CenterY", this.center.getY());
        tag.putInt("CenterZ", this.center.getZ());
        tag.putLong("VillageSeed", this.villageSeed);
        tag.putIntArray("TreeYs", this.treeYs);
        tag.putIntArray("CottageYs", this.cottageYs);
        tag.putInt("HollowLogY", this.hollowLogY);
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
        WildWoodsBlockHelper.BlockPlacer placer = WildWoodsBlockHelper.structurePlacer(level, chunkBox);
        WildWoodsBlockHelper.HutTheme[] themes = WildWoodsBlockHelper.HutTheme.values();

        // 1. Bassin turquoise central & clairière en fondu progressif sur le sol réel (zéro herbe enfouie)
        this.buildCentralPondAndClearing(level, placer, chunkBox);

        // 2. Plateforme panoramique centrale sculptée en feuille (baseY + 15) + Toad Marchand
        this.buildCentralLeafLookout(level, placer, chunkBox);

        // 3. 5 arbres sanctuaires colossaux posés sur leur sol réel + plateformes multi-niveaux
        BlockPos[] treeBases = new BlockPos[TREE_COUNT];
        double[] treeRadii = new double[TREE_COUNT];
        int[] midTierYs = new int[TREE_COUNT];
        int[] highTierYs = new int[TREE_COUNT];
        double[] treeAngles = new double[TREE_COUNT];

        for (int i = 0; i < TREE_COUNT; i++) {
            double angle = -Math.PI * 0.5D + i * (Math.PI * 2.0D / TREE_COUNT);
            treeAngles[i] = angle;
            double dist = (i == 0) ? 28.0D : (26.0D + (i % 2) * 4.0D);
            int tx = this.center.getX() + (int) Math.round(Math.cos(angle) * dist);
            int tz = this.center.getZ() + (int) Math.round(Math.sin(angle) * dist);
            treeBases[i] = new BlockPos(tx, this.treeYs[i], tz);
            treeRadii[i] = (i == 0) ? 5.6D : (4.8D + (i % 2) * 0.4D);
            int height = (i == 0) ? 58 : (48 + (i % 3) * 4);
            midTierYs[i] = Math.max(this.center.getY() + LOOKOUT_DY + (i % 2), this.treeYs[i] + 12);
            highTierYs[i] = midTierYs[i] + 11;

            if (intersectsHoriz(chunkBox, tx, tz, 17)) {
                WildWoodsBlockHelper.buildColossalTree(
                        level,
                        placer,
                        treeBases[i],
                        height,
                        treeRadii[i],
                        this.villageSeed + i * 997L,
                        true
                );

                Direction inwardDir = directionToward(tx, tz, this.center.getX(), this.center.getZ());
                double midTrunkR = treeRadii[i] * 0.85D;
                WildWoodsBlockHelper.buildTrunkBalconyWithAwning(
                        level,
                        placer,
                        new BlockPos(tx, midTierYs[i], tz),
                        midTrunkR,
                        inwardDir,
                        true,
                        themes[i % themes.length]
                );

                double highTrunkR = treeRadii[i] * 0.72D;
                WildWoodsBlockHelper.buildTrunkBalconyWithAwning(
                        level,
                        placer,
                        new BlockPos(tx, highTierYs[i], tz),
                        highTrunkR,
                        inwardDir.getClockWise(),
                        i == 2 || i == 4,
                        themes[(i + 2) % themes.length]
                );
                if (i == 2) {
                    Direction podDir = inwardDir.getClockWise().getOpposite();
                    BlockPos podPos = new BlockPos(tx, highTierYs[i] + 1, tz)
                            .relative(podDir, (int) Math.ceil(highTrunkR + 4.2D));
                    WildWoodsBlockHelper.buildForestHut(level, placer, podPos, podDir, themes[0], true, true);
                }

                this.buildTreeAccessStaircase(level, placer, treeBases[i], midTrunkR + 2.4D, midTierYs[i], angle + Math.PI * 0.35D);
            }

            if (i == 1 || i == 3) {
                Direction inward = directionToward(tx, tz, this.center.getX(), this.center.getZ());
                BlockPos toadPos = new BlockPos(tx, midTierYs[i] + 1, tz)
                        .relative(inward, (int) Math.ceil(treeRadii[i] + 1.5D));
                this.spawnToadIfInBox(level, toadPos, themes[i % themes.length].toadVariant, false, chunkBox);
            }
        }

        // 4. Ponts suspendus caténaires avec fleurs & lanternes
        BlockPos lookoutPos = this.center.above(LOOKOUT_DY);
        for (int i = 0; i < TREE_COUNT; i++) {
            double ang = treeAngles[i];
            BlockPos start = new BlockPos(
                    lookoutPos.getX() + (int) Math.round(Math.cos(ang) * 6.0D),
                    lookoutPos.getY(),
                    lookoutPos.getZ() + (int) Math.round(Math.sin(ang) * 6.0D)
            );
            BlockPos end = new BlockPos(
                    treeBases[i].getX() - (int) Math.round(Math.cos(ang) * (treeRadii[i] + 2.2D)),
                    midTierYs[i],
                    treeBases[i].getZ() - (int) Math.round(Math.sin(ang) * (treeRadii[i] + 2.2D))
            );
            this.buildHangingRopeBridge(placer, start, end, 2.2D, true);

            int next = (i + 1) % TREE_COUNT;
            double midAngleA = Math.atan2(
                    treeBases[next].getZ() - treeBases[i].getZ(),
                    treeBases[next].getX() - treeBases[i].getX()
            );
            BlockPos hiStart = new BlockPos(
                    treeBases[i].getX() + (int) Math.round(Math.cos(midAngleA) * (treeRadii[i] + 2.0D)),
                    highTierYs[i],
                    treeBases[i].getZ() + (int) Math.round(Math.sin(midAngleA) * (treeRadii[i] + 2.0D))
            );
            BlockPos hiEnd = new BlockPos(
                    treeBases[next].getX() - (int) Math.round(Math.cos(midAngleA) * (treeRadii[next] + 2.0D)),
                    highTierYs[next],
                    treeBases[next].getZ() - (int) Math.round(Math.sin(midAngleA) * (treeRadii[next] + 2.0D))
            );
            this.buildHangingRopeBridge(placer, hiStart, hiEnd, 2.8D, true);
        }

        // 5. Cascade verticale fluide sur l'arbre Nord + rampe en bois ancrée au sol
        this.buildNorthTreeWaterfallAndRamp(level, placer, treeBases[0], treeRadii[0], midTierYs[0]);

        // 6. Grand tunnel dans un tronc creux géant au Sud ancré à sa hauteur réelle
        BlockPos hollowCenter = new BlockPos(this.center.getX(), this.hollowLogY + 1, this.center.getZ() + 22);
        if (intersectsHoriz(chunkBox, hollowCenter.getX(), hollowCenter.getZ(), 16)) {
            WildWoodsBlockHelper.buildHollowLogTunnel(level, placer, hollowCenter, false, 11, 4.2D);
        }

        // 7. 4 cottages forestiers posés sur le sol réel autour de la clairière + jardins adaptés au relief
        for (int c = 0; c < COTTAGE_ANGLES.length; c++) {
            double ca = COTTAGE_ANGLES[c];
            int cx = this.center.getX() + (int) Math.round(Math.cos(ca) * 20.5D);
            int cz = this.center.getZ() + (int) Math.round(Math.sin(ca) * 20.5D);
            BlockPos cottageCenter = new BlockPos(cx, this.cottageYs[c], cz);
            if (intersectsHoriz(chunkBox, cx, cz, 8)) {
                Direction doorDir = directionToward(cx, cz, this.center.getX(), this.center.getZ());
                WildWoodsBlockHelper.buildForestHut(
                        level,
                        placer,
                        cottageCenter,
                        doorDir,
                        themes[(c + 1) % themes.length],
                        false,
                        c == 0
                );
                this.buildFencedMiniGarden(level, placer, cottageCenter.relative(doorDir.getClockWise(), 6), chunkBox);
            }
            BlockPos yardToadPos = cottageCenter.relative(directionToward(cx, cz, this.center.getX(), this.center.getZ()), 4);
            this.spawnToadIfInBox(level, yardToadPos, themes[(c + 1) % themes.length].toadVariant, false, chunkBox);
        }
    }

    private void buildCentralPondAndClearing(
            WorldGenLevel level,
            WildWoodsBlockHelper.BlockPlacer placer,
            BoundingBox chunkBox
    ) {
        if (!intersectsHoriz(chunkBox, this.center.getX(), this.center.getZ(), 30)) {
            return;
        }
        int baseY = this.center.getY();
        for (int dx = -28; dx <= 28; dx++) {
            for (int dz = -28; dz <= 28; dz++) {
                double dist = Math.sqrt(dx * dx + dz * dz);
                if (dist > 28.0D) {
                    continue;
                }
                int wx = this.center.getX() + dx;
                int wz = this.center.getZ() + dz;
                if (!chunkBox.isInside(wx, baseY, wz)) {
                    continue;
                }

                int naturalY = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, wx, wz);
                double wobble = (WildWoodsBlockHelper.unitNoise(wx, baseY, wz) - 0.5D) * 1.4D;

                if (dist + wobble <= 12.5D) {
                    int clearTop = Math.max(baseY + 7, naturalY + 4);
                    for (int y = baseY; y <= clearTop; y++) {
                        placer.place(new BlockPos(wx, y, wz), Blocks.AIR.defaultBlockState());
                    }
                    int depth = dist < 8.0D ? 3 : 2;
                    for (int d = 1; d <= depth; d++) {
                        placer.place(new BlockPos(wx, baseY - d, wz), Blocks.WATER.defaultBlockState());
                    }
                    Block bed = ((wx + wz) & 1) == 0 ? Blocks.CLAY : Blocks.MOSS_BLOCK;
                    BlockPos bedPos = new BlockPos(wx, baseY - depth - 1, wz);
                    placer.place(bedPos, bed.defaultBlockState());
                    WildWoodsBlockHelper.fillSupportDown(level, placer, bedPos.below(), 8, Blocks.DIRT, Blocks.DIRT);
                } else {
                    double t = Mth.clamp((dist - 12.5D) / 15.5D, 0.0D, 1.0D);
                    double blend = t * t * (3.0D - 2.0D * t);
                    int targetY = (int) Math.round(baseY * (1.0D - blend) + naturalY * blend);

                    int clearTop = Math.max(targetY + 5, naturalY + 3);
                    for (int y = targetY; y <= clearTop; y++) {
                        placer.place(new BlockPos(wx, y, wz), Blocks.AIR.defaultBlockState());
                    }

                    boolean pathRing = dist >= 14.5D && dist <= 16.8D;
                    Block ground = pathRing
                            ? (((wx + wz) % 3 == 0) ? Blocks.GRAVEL : Blocks.DIRT_PATH)
                            : ((WildWoodsBlockHelper.unitNoise(wx, 3, wz) < 0.35D) ? Blocks.MOSS_BLOCK : Blocks.GRASS_BLOCK);
                    BlockPos surfacePos = new BlockPos(wx, targetY - 1, wz);
                    placer.place(surfacePos, ground.defaultBlockState());

                    // Remplace toute strate d'herbe d'origine sous targetY - 1 et comble solidement la terre
                    int dirtFloorY = Math.min(targetY - 2, naturalY - 1);
                    for (int y = targetY - 2; y >= dirtFloorY; y--) {
                        placer.place(new BlockPos(wx, y, wz), Blocks.DIRT.defaultBlockState());
                    }
                    WildWoodsBlockHelper.buryGrassBelow(level, placer, new BlockPos(wx, dirtFloorY, wz), Blocks.DIRT);

                    if (!pathRing && dist > 13.8D && Math.abs(WildWoodsBlockHelper.hash(wx, 11, wz)) % 14 == 0) {
                        placer.place(surfacePos.above(), WildWoodsBlockHelper.flowerState(wx, wz));
                    }
                }
            }
        }

        // 5 nénuphars géants flottant sur le bassin central
        for (int i = 0; i < 5; i++) {
            double ang = i * (Math.PI * 2.0D / 5.0D) + 0.3D;
            int lx = this.center.getX() + (int) Math.round(Math.cos(ang) * 7.2D);
            int lz = this.center.getZ() + (int) Math.round(Math.sin(ang) * 7.2D);
            WildWoodsBlockHelper.buildGiantLilyPad(placer, lx, baseY - 1, lz, 2.2D + (i % 2) * 0.4D, i % 4);
        }
    }

    private void buildCentralLeafLookout(WorldGenLevel level, WildWoodsBlockHelper.BlockPlacer placer, BoundingBox chunkBox) {
        BlockPos lookout = this.center.above(LOOKOUT_DY);
        if (!intersectsHoriz(chunkBox, lookout.getX(), lookout.getZ(), 13)) {
            return;
        }

        for (int p = 0; p < 4; p++) {
            double ang = p * (Math.PI * 0.5D) + Math.PI * 0.25D;
            int px = lookout.getX() + (int) Math.round(Math.cos(ang) * 4.0D);
            int pz = lookout.getZ() + (int) Math.round(Math.sin(ang) * 4.0D);
            for (int dy = -3; dy < LOOKOUT_DY; dy++) {
                int rx = px + (int) Math.round(Math.sin(dy * 0.35D + p) * 0.7D);
                int rz = pz + (int) Math.round(Math.cos(dy * 0.35D + p) * 0.7D);
                placer.place(new BlockPos(rx, this.center.getY() + dy, rz),
                        WildWoodsBlockHelper.barkState(rx, this.center.getY() + dy, rz, true));
                placer.place(new BlockPos(rx + 1, this.center.getY() + dy, rz),
                        WildWoodsBlockHelper.barkState(rx + 1, this.center.getY() + dy, rz, true));
            }
        }

        for (int dx = -6; dx <= 6; dx++) {
            for (int dz = -6; dz <= 6; dz++) {
                double dist = Math.sqrt(dx * dx + dz * dz);
                if (dist <= 6.3D) {
                    BlockPos floor = lookout.offset(dx, 0, dz);
                    for (int clear = 1; clear <= 5; clear++) {
                        placer.place(floor.above(clear), Blocks.AIR.defaultBlockState());
                    }
                    Block deck;
                    if (dist >= 5.3D) {
                        deck = Blocks.DARK_OAK_WOOD;
                    } else if (dist <= 2.3D) {
                        deck = Blocks.YELLOW_TERRACOTTA;
                    } else {
                        deck = ((dx & 1) == 0) ? Blocks.OAK_PLANKS : Blocks.SPRUCE_PLANKS;
                    }
                    placer.place(floor, deck.defaultBlockState());
                    placer.place(floor.below(), Blocks.DARK_OAK_PLANKS.defaultBlockState());
                }
            }
        }

        for (int petal = 0; petal < 6; petal++) {
            double ang = petal * (Math.PI * 2.0D / 6.0D);
            for (int r = 6; r <= 10; r++) {
                int halfW = r <= 8 ? 2 : 1;
                for (int w = -halfW; w <= halfW; w++) {
                    int px = lookout.getX() + (int) Math.round(Math.cos(ang) * r - Math.sin(ang) * w);
                    int pz = lookout.getZ() + (int) Math.round(Math.sin(ang) * r + Math.cos(ang) * w);
                    Block b = (w == 0) ? Blocks.GREEN_TERRACOTTA : ((r >= 9) ? Blocks.LIME_TERRACOTTA : Blocks.MOSS_BLOCK);
                    placer.place(new BlockPos(px, lookout.getY() - 1, pz), b.defaultBlockState());
                    if (r == 9 && w == 0) {
                        placer.place(new BlockPos(px, lookout.getY(), pz), WildWoodsBlockHelper.flowerState(px, pz));
                    }
                }
            }

            int postX = lookout.getX() + (int) Math.round(Math.cos(ang) * 5.6D);
            int postZ = lookout.getZ() + (int) Math.round(Math.sin(ang) * 5.6D);
            BlockPos postBase = new BlockPos(postX, lookout.getY() + 1, postZ);
            for (int h = 0; h < 3; h++) {
                placer.place(postBase.above(h), Blocks.OAK_FENCE.defaultBlockState());
            }
            placer.place(postBase.above(3), Blocks.FLOWERING_AZALEA_LEAVES.defaultBlockState());
            if (petal % 2 == 0) {
                placer.place(postBase.above(2), Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, false));
            }
        }

        this.spawnToadIfInBox(level, lookout.above(), ToadEntity.ToadVariant.BLUE, true, chunkBox);
    }

    private void buildHangingRopeBridge(
            WildWoodsBlockHelper.BlockPlacer placer,
            BlockPos start,
            BlockPos end,
            double sag,
            boolean withLanterns
    ) {
        double dx = end.getX() - start.getX();
        double dy = end.getY() - start.getY();
        double dz = end.getZ() - start.getZ();
        double horizLen = Math.sqrt(dx * dx + dz * dz);
        int steps = Math.max(8, (int) Math.ceil(horizLen * 1.5D));
        double perpX = -dz / Math.max(1.0D, horizLen);
        double perpZ = dx / Math.max(1.0D, horizLen);

        for (int i = 0; i <= steps; i++) {
            double t = (double) i / steps;
            double curveSag = sag * 4.0D * t * (1.0D - t);
            double bx = start.getX() + dx * t;
            double by = start.getY() + dy * t - curveSag;
            double bz = start.getZ() + dz * t;
            int y = (int) Math.round(by);

            for (int w = -1; w <= 1; w++) {
                int wx = (int) Math.round(bx + perpX * w);
                int wz = (int) Math.round(bz + perpZ * w);
                BlockPos deckPos = new BlockPos(wx, y, wz);
                BlockState plank = ((i & 1) == 0 ? Blocks.SPRUCE_PLANKS : Blocks.OAK_SLAB)
                        .defaultBlockState();
                if (plank.getBlock() == Blocks.OAK_SLAB) {
                    plank = Blocks.OAK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP);
                }
                placer.place(deckPos, plank);
                for (int clear = 1; clear <= 3; clear++) {
                    placer.place(deckPos.above(clear), Blocks.AIR.defaultBlockState());
                }
            }

            for (int side : new int[]{-2, 2}) {
                int rx = (int) Math.round(bx + perpX * side);
                int rz = (int) Math.round(bz + perpZ * side);
                BlockPos railPos = new BlockPos(rx, y + 1, rz);
                if (i % 5 == 0) {
                    placer.place(new BlockPos(rx, y, rz), Blocks.DARK_OAK_WOOD.defaultBlockState());
                    placer.place(railPos, Blocks.OAK_FENCE.defaultBlockState());
                    placer.place(railPos.above(), Blocks.OAK_FENCE.defaultBlockState());
                    if (withLanterns && i % 10 == 5) {
                        placer.place(railPos.above(2), Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, false));
                    } else if (i % 5 == 0) {
                        placer.place(railPos.above(2), WildWoodsBlockHelper.flowerState(rx, rz));
                    }
                } else {
                    placer.place(railPos, Blocks.OAK_FENCE.defaultBlockState());
                    if (i % 4 == 2) {
                        placer.place(railPos.above(), Blocks.FLOWERING_AZALEA.defaultBlockState());
                    }
                }
            }
        }
    }

    private void buildTreeAccessStaircase(
            WorldGenLevel level,
            WildWoodsBlockHelper.BlockPlacer placer,
            BlockPos treeBase,
            double orbitRadius,
            int targetY,
            double startAngle
    ) {
        int heightDiff = Math.max(4, targetY - treeBase.getY());
        int steps = heightDiff * 2;
        for (int s = 0; s <= steps; s++) {
            double t = (double) s / steps;
            double ang = startAngle + t * Math.PI * 1.15D;
            int y = treeBase.getY() + (int) Math.floor(t * heightDiff);
            for (double r = orbitRadius - 0.8D; r <= orbitRadius + 0.9D; r += 0.8D) {
                int sx = treeBase.getX() + (int) Math.round(Math.cos(ang) * r);
                int sz = treeBase.getZ() + (int) Math.round(Math.sin(ang) * r);
                BlockPos pos = new BlockPos(sx, y, sz);
                placer.place(pos, ((s & 1) == 0 ? Blocks.SPRUCE_PLANKS : Blocks.SPRUCE_SLAB).defaultBlockState());
                placer.place(pos.above(), Blocks.AIR.defaultBlockState());
                placer.place(pos.above(2), Blocks.AIR.defaultBlockState());
                if (s <= 2) {
                    WildWoodsBlockHelper.fillSupportDown(level, placer, pos.below(), 8, Blocks.OAK_FENCE, Blocks.DARK_OAK_WOOD);
                }
            }
            if (s % 4 == 0) {
                int fx = treeBase.getX() + (int) Math.round(Math.cos(ang) * (orbitRadius + 1.2D));
                int fz = treeBase.getZ() + (int) Math.round(Math.sin(ang) * (orbitRadius + 1.2D));
                placer.place(new BlockPos(fx, y + 1, fz), Blocks.OAK_FENCE.defaultBlockState());
            }
        }
    }

    private void buildNorthTreeWaterfallAndRamp(
            WorldGenLevel level,
            WildWoodsBlockHelper.BlockPlacer placer,
            BlockPos northTreeBase,
            double baseRadius,
            int midTierY
    ) {
        int baseY = this.center.getY();
        int topY = Math.max(baseY + 34, northTreeBase.getY() + 30);
        int fallZ = northTreeBase.getZ() + (int) Math.round(baseRadius) + 1;
        int pondZ = this.center.getZ() - 10;

        BlockState sourceWater = Blocks.WATER.defaultBlockState();
        BlockState lipWater = Blocks.WATER.defaultBlockState().setValue(LiquidBlock.LEVEL, 1);
        BlockState fallingWater = Blocks.WATER.defaultBlockState().setValue(LiquidBlock.LEVEL, 8);

        // 1. Source encastrée + lèvre au sommet de l'arbre Nord
        for (int wx = -1; wx <= 2; wx++) {
            BlockPos spout = new BlockPos(northTreeBase.getX() + wx, topY, fallZ - 1);
            placer.place(spout, sourceWater);
            placer.place(spout.north(), Blocks.MOSSY_COBBLESTONE.defaultBlockState());
            placer.place(spout.below(), Blocks.MOSSY_COBBLESTONE.defaultBlockState());
            placer.place(new BlockPos(northTreeBase.getX() + wx, topY, fallZ), lipWater);
        }
        placer.place(new BlockPos(northTreeBase.getX() - 2, topY, fallZ - 1), Blocks.MOSS_BLOCK.defaultBlockState());
        placer.place(new BlockPos(northTreeBase.getX() + 3, topY, fallZ - 1), Blocks.MOSS_BLOCK.defaultBlockState());

        // 2. Chute d'eau verticale ininterrompue jusqu'au bassin encaissé (zéro escalier cassé)
        for (int y = topY - 1; y >= baseY; y--) {
            for (int wx = -1; wx <= 2; wx++) {
                BlockPos waterPos = new BlockPos(northTreeBase.getX() + wx, y, fallZ);
                placer.place(waterPos, fallingWater);
                placer.place(waterPos.north(),
                        ((y + wx) & 1) == 0 ? Blocks.MOSSY_COBBLESTONE.defaultBlockState() : Blocks.MOSS_BLOCK.defaultBlockState());
                placer.place(waterPos.south(), Blocks.AIR.defaultBlockState());
            }
            if (y >= topY - 4 || y <= baseY + 4) {
                placer.place(new BlockPos(northTreeBase.getX() - 2, y, fallZ), Blocks.MOSS_BLOCK.defaultBlockState());
                placer.place(new BlockPos(northTreeBase.getX() + 3, y, fallZ), Blocks.MOSS_BLOCK.defaultBlockState());
            }
        }

        // 3. Bassin d'impact & canal scellé jusqu'au grand bassin central
        for (int z = fallZ; z <= pondZ; z++) {
            for (int wx = -2; wx <= 3; wx++) {
                int x = northTreeBase.getX() + wx;
                if (wx == -2 || wx == 3) {
                    BlockPos bank = new BlockPos(x, baseY - 1, z);
                    placer.place(bank, Blocks.MOSS_BLOCK.defaultBlockState());
                    WildWoodsBlockHelper.fillSupportDown(level, placer, bank.below(), 10, Blocks.DIRT, Blocks.DIRT);
                } else {
                    if (z > fallZ) {
                        for (int cy = baseY; cy <= baseY + 4; cy++) {
                            placer.place(new BlockPos(x, cy, z), Blocks.AIR.defaultBlockState());
                        }
                    }
                    placer.place(new BlockPos(x, baseY - 1, z), sourceWater);
                    placer.place(new BlockPos(x, baseY - 2, z), sourceWater);
                    BlockPos bedPos = new BlockPos(x, baseY - 3, z);
                    placer.place(bedPos, Blocks.CLAY.defaultBlockState());
                    WildWoodsBlockHelper.fillSupportDown(level, placer, bedPos.below(), 10, Blocks.DIRT, Blocks.DIRT);
                }
            }
        }

        // 4. Rampe en bois inclinée longeant la cascade jusqu'au balcon de l'arbre Nord
        int rampX = northTreeBase.getX() + 5;
        int rampSteps = 22;
        int targetRampY = Math.max(baseY + 15, midTierY);
        for (int s = 0; s <= rampSteps; s++) {
            double t = (double) s / rampSteps;
            int ry = baseY + (int) Math.round(t * (targetRampY - baseY));
            int rz = (pondZ + 2) - (int) Math.round(t * (pondZ - fallZ + 4));
            for (int w = 0; w <= 2; w++) {
                BlockPos rPos = new BlockPos(rampX + w, ry, rz);
                placer.place(rPos, (s % 2 == 0 ? Blocks.OAK_PLANKS : Blocks.SPRUCE_PLANKS).defaultBlockState());
                placer.place(rPos.above(), Blocks.AIR.defaultBlockState());
                placer.place(rPos.above(2), Blocks.AIR.defaultBlockState());
                if (s % 4 == 0 && (w == 0 || w == 2)) {
                    WildWoodsBlockHelper.fillSupportDown(level, placer, rPos.below(), 14, Blocks.OAK_FENCE, Blocks.DARK_OAK_WOOD);
                }
            }
            if (s % 3 == 0) {
                placer.place(new BlockPos(rampX + 3, ry + 1, rz), Blocks.OAK_FENCE.defaultBlockState());
            }
        }
    }

    private void buildFencedMiniGarden(
            WorldGenLevel level,
            WildWoodsBlockHelper.BlockPlacer placer,
            BlockPos center,
            BoundingBox chunkBox
    ) {
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                int wx = center.getX() + dx;
                int wz = center.getZ() + dz;
                if (!chunkBox.isInside(wx, center.getY(), wz)) {
                    continue;
                }
                int gy = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, wx, wz) - 1;
                BlockPos p = new BlockPos(wx, gy, wz);
                boolean edge = Math.abs(dx) == 2 || Math.abs(dz) == 2;
                if (edge) {
                    placer.place(p, Blocks.GRASS_BLOCK.defaultBlockState());
                    WildWoodsBlockHelper.buryGrassBelow(level, placer, p, Blocks.DIRT);
                    if (!(dx == 0 && dz == -2)) {
                        placer.place(p.above(), Blocks.OAK_FENCE.defaultBlockState());
                    }
                } else if (dx == 0 && dz == 0) {
                    placer.place(p, Blocks.WATER.defaultBlockState());
                    WildWoodsBlockHelper.buryGrassBelow(level, placer, p, Blocks.DIRT);
                } else {
                    placer.place(p, Blocks.FARMLAND.defaultBlockState());
                    WildWoodsBlockHelper.buryGrassBelow(level, placer, p, Blocks.DIRT);
                    placer.place(p.above(), Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE, 6));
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

    private static boolean intersectsHoriz(BoundingBox box, int cx, int cz, int radius) {
        return box.maxX() >= cx - radius && box.minX() <= cx + radius
                && box.maxZ() >= cz - radius && box.minZ() <= cz + radius;
    }

    private static Direction directionToward(int fromX, int fromZ, int toX, int toZ) {
        int dx = toX - fromX;
        int dz = toZ - fromZ;
        if (Math.abs(dx) >= Math.abs(dz)) {
            return dx >= 0 ? Direction.EAST : Direction.WEST;
        }
        return dz >= 0 ? Direction.SOUTH : Direction.NORTH;
    }
}
