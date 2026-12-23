package net.mario.mario_overworld.worldgen;

import com.mojang.serialization.Codec;
import net.mario.mario_overworld.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Générateur de formations classiques de Blocs Mario dans le monde :
 * - Blocs ? et Blocs de briques flottant à hauteur de saut accessible (style Super Mario World 1-1)
 * - Trios [Brique] [?] [Brique], rangées de 5 blocs, escaliers et blocs isolés.
 * - Le contenu de chaque bloc est tiré au sort ICI, une seule fois, à la génération.
 * - Chaque formation est enregistrée pour être supprimée / régénérée quand plus aucun joueur n'est à proximité.
 */
public class MarioBlockFormationFeature extends Feature<NoneFeatureConfiguration> {

    public MarioBlockFormationFeature(Codec<NoneFeatureConfiguration> codec) {
        super(codec);
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context) {
        WorldGenLevel level = context.level();
        BlockPos groundPos = findGround(level, context.origin());
        if (groundPos == null || !canPlaceAt(level, groundPos)) {
            return false;
        }

        List<BlockPos> placed = placeAt(level, groundPos, context.random(), 2);
        if (placed.isEmpty()) {
            return false;
        }

        // Enregistre la formation (la génération tourne sur un thread de worldgen : file d'attente thread-safe)
        MarioFormationManager.queueFromWorldgen(level.getLevel().dimension(), groundPos, placed);
        return true;
    }

    /**
     * Trouve le vrai bloc de sol (sans feuilles ni hautes herbes).
     */
    public static @Nullable BlockPos findGround(WorldGenLevel level, BlockPos origin) {
        int surfaceY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, origin.getX(), origin.getZ());
        BlockPos groundPos = new BlockPos(origin.getX(), surfaceY - 1, origin.getZ());
        BlockState groundState = level.getBlockState(groundPos);

        // Si le bloc pointé est une plante/neige fine, descend d'un cran vers le vrai bloc de sol
        if ((groundState.canBeReplaced() || groundState.is(BlockTags.FLOWERS)) && groundPos.getY() > level.getMinBuildHeight() + 5) {
            groundPos = groundPos.below();
        }
        return groundPos;
    }

    /**
     * Vérifie que le sol est naturel, hors de l'eau, et que l'espace au-dessus est dégagé.
     */
    public static boolean canPlaceAt(WorldGenLevel level, BlockPos groundPos) {
        BlockState groundState = level.getBlockState(groundPos);
        if (!groundState.is(BlockTags.DIRT) && !groundState.is(BlockTags.BASE_STONE_OVERWORLD) && !groundState.is(BlockTags.SAND)) {
            return false;
        }
        if (!level.getFluidState(groundPos.above()).isEmpty()) {
            return false;
        }
        for (int dy = 1; dy <= 6; dy++) {
            BlockPos above = groundPos.above(dy);
            if (!isValidFormationAir(level, above)) {
                return false;
            }
        }
        return true;
    }

    private static boolean isValidFormationAir(WorldGenLevel level, BlockPos pos) {
        if (level.isOutsideBuildHeight(pos) || !level.getFluidState(pos).isEmpty()) {
            return false;
        }
        BlockState state = level.getBlockState(pos);
        return state.isAir() || state.canBeReplaced() || state.is(BlockTags.FLOWERS);
    }

    private enum BlockKind {
        QUESTION,
        BRICK,
        POW
    }

    private record PlannedBlock(BlockPos pos, BlockKind kind) {
    }

    /**
     * Place une formation aléatoire au-dessus du sol donné et retourne la position de chaque bloc posé.
     * Vérifie que l'intégralité de l'empreinte est libre et remplaçable avant de poser le moindre bloc.
     */
    public static List<BlockPos> placeAt(WorldGenLevel level, BlockPos groundPos, RandomSource random, int flags) {
        List<PlannedBlock> plan = new ArrayList<>();

        // Choisit l'orientation (axe X ou Z)
        Direction dir = random.nextBoolean() ? Direction.EAST : Direction.SOUTH;
        // 3 blocs au-dessus du bloc de sol = exactement 2 blocs d'air libre en dessous :
        // Le joueur (1.8 bloc de haut) passe librement en dessous et percute franchement le bloc en sautant !
        BlockPos baseAir = groundPos.above(3);

        int type = random.nextInt(5);

        switch (type) {
            case 0 -> {
                // 1. Bloc ? Isolé
                plan.add(new PlannedBlock(baseAir, BlockKind.QUESTION));
            }
            case 1 -> {
                // 2. Le Trio Classique : [Brique] [?] [Brique]
                plan.add(new PlannedBlock(baseAir.relative(dir, -1), BlockKind.BRICK));
                plan.add(new PlannedBlock(baseAir, BlockKind.QUESTION));
                plan.add(new PlannedBlock(baseAir.relative(dir, 1), BlockKind.BRICK));
            }
            case 2 -> {
                // 3. La Grande Rangée (5 blocs) : [Brique] [?] [Brique] [?] [Brique]
                plan.add(new PlannedBlock(baseAir.relative(dir, -2), BlockKind.BRICK));
                plan.add(new PlannedBlock(baseAir.relative(dir, -1), BlockKind.QUESTION));
                plan.add(new PlannedBlock(baseAir, BlockKind.BRICK));
                plan.add(new PlannedBlock(baseAir.relative(dir, 1), BlockKind.QUESTION));
                plan.add(new PlannedBlock(baseAir.relative(dir, 2), BlockKind.BRICK));
            }
            case 3 -> {
                // 4. Escalier Mario avec Bloc ? au-dessus
                plan.add(new PlannedBlock(groundPos.above(1), BlockKind.BRICK));
                BlockPos step2 = groundPos.relative(dir, 1).above(1);
                plan.add(new PlannedBlock(step2, BlockKind.BRICK));
                plan.add(new PlannedBlock(step2.above(1), BlockKind.BRICK));
                plan.add(new PlannedBlock(step2.above(4), BlockKind.QUESTION));
            }
            default -> {
                // 5. Trio avec Bloc ? surélevé
                plan.add(new PlannedBlock(baseAir.relative(dir, -1), BlockKind.BRICK));
                plan.add(new PlannedBlock(baseAir, BlockKind.BRICK));
                plan.add(new PlannedBlock(baseAir.relative(dir, 1), BlockKind.BRICK));
                plan.add(new PlannedBlock(baseAir.above(3), BlockKind.QUESTION));
            }
        }

        // Vérifie TOUTES les positions planifiées avant toute modification du monde
        for (PlannedBlock plannedBlock : plan) {
            if (!isValidFormationAir(level, plannedBlock.pos())) {
                return List.of();
            }
        }

        // Spawn très rare (7 %) d'un Bloc POW posé au sommet de la structure (ramassable au clic droit !)
        if (random.nextFloat() < 0.07F) {
            for (PlannedBlock candidate : plan) {
                BlockPos topPos = candidate.pos().above();
                boolean occupiedByPlan = plan.stream().anyMatch(p -> p.pos().equals(topPos));
                if (!occupiedByPlan && isValidFormationAir(level, topPos)) {
                    plan.add(new PlannedBlock(topPos, BlockKind.POW));
                    break;
                }
            }
        }

        List<BlockPos> placed = new ArrayList<>(plan.size());
        for (PlannedBlock entry : plan) {
            switch (entry.kind()) {
                case QUESTION -> setQuestion(level, entry.pos(), random, flags, placed);
                case BRICK -> setBrick(level, entry.pos(), random, flags, placed);
                case POW -> setPow(level, entry.pos(), flags, placed);
            }
        }

        return placed;
    }

    private static void setPow(WorldGenLevel level, BlockPos pos, int flags, List<BlockPos> placed) {
        if (level.setBlock(pos, ModBlocks.POW_BLOCK.get().defaultBlockState(), flags)) {
            placed.add(pos.immutable());
        }
    }

    private static void setQuestion(WorldGenLevel level, BlockPos pos, RandomSource random, int flags, List<BlockPos> placed) {
        if (level.setBlock(pos, ModBlocks.QUESTION_BLOCK.get().randomState(random), flags)) {
            placed.add(pos.immutable());
        }
    }

    private static void setBrick(WorldGenLevel level, BlockPos pos, RandomSource random, int flags, List<BlockPos> placed) {
        if (level.setBlock(pos, ModBlocks.BRICK_BLOCK.get().randomState(random), flags)) {
            placed.add(pos.immutable());
        }
    }
}
