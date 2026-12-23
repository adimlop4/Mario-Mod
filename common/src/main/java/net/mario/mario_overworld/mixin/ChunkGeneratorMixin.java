package net.mario.mario_overworld.mixin;

import net.mario.mario_overworld.worldgen.MarioBlockFormationFeature;
import net.mario.mario_overworld.worldgen.MarioFormationManager;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.RandomSupport;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/**
 * Permet aux formations de Blocs Mario (Blocs ?, Briques, Blocs POW) d'apparaître également
 * en monde Plat (Superflat), où les décorations de biome vanilla sont ignorées par défaut !
 */
@Mixin(ChunkGenerator.class)
public abstract class ChunkGeneratorMixin {

    @Inject(method = "applyBiomeDecoration", at = @At("HEAD"))
    private void mario_overworld$generateMarioStructuresInSuperflat(
            WorldGenLevel level,
            ChunkAccess chunk,
            StructureManager structureManager,
            CallbackInfo ci
    ) {
        if (!((Object) this instanceof FlatLevelSource)) {
            return;
        }

        ChunkPos chunkPos = chunk.getPos();
        WorldgenRandom random = new WorldgenRandom(new LegacyRandomSource(RandomSupport.generateUniqueSeed()));
        random.setDecorationSeed(level.getSeed(), chunkPos.getMinBlockX(), chunkPos.getMinBlockZ());

        // 1 chance sur 7 par chunk (même fréquence que le filtre de rareté dans les biomes normaux)
        if (random.nextInt(7) == 0) {
            int localX = random.nextInt(16);
            int localZ = random.nextInt(16);
            int blockX = chunkPos.getMinBlockX() + localX;
            int blockZ = chunkPos.getMinBlockZ() + localZ;

            BlockPos origin = new BlockPos(blockX, 0, blockZ);
            BlockPos groundPos = MarioBlockFormationFeature.findGround(level, origin);
            if (groundPos != null && MarioBlockFormationFeature.canPlaceAt(level, groundPos)) {
                List<BlockPos> placed = MarioBlockFormationFeature.placeAt(level, groundPos, random, 2);
                if (!placed.isEmpty()) {
                    MarioFormationManager.queueFromWorldgen(level.getLevel().dimension(), groundPos, placed);
                }
            }
        }
    }
}
