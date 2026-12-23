package net.mario.mario_overworld.block;

import net.mario.mario_overworld.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import org.jetbrains.annotations.Nullable;

/**
 * Bloc de Briques (Brick Block) :
 * - Contenu tiré au sort UNE SEULE FOIS à la génération / à la pose (propriété "content") :
 *     78 % rien, 18 % 1 pièce, 2 % 10 pièces, 2 % power-up.
 * - Brique VIDE : se casse et disparaît quand on la frappe (tête) ou qu'on fonce dessus (Charge au sol).
 * - Brique AVEC contenu : libère son contenu (dessus = tête, dessous = Charge au sol) et devient un Bloc Vide.
 * - Le clic droit ne fait rien.
 */
public class MarioBrickBlock extends Block implements MarioBumpableBlock {
    public static final EnumProperty<MarioBlockContent> CONTENT = EnumProperty.create(
            "content",
            MarioBlockContent.class,
            MarioBlockContent.NONE,
            MarioBlockContent.COIN,
            MarioBlockContent.COINS_10,
            MarioBlockContent.SUPER_MUSHROOM,
            MarioBlockContent.FIRE_FLOWER,
            MarioBlockContent.ICE_FLOWER,
            MarioBlockContent.ONE_UP,
            MarioBlockContent.BLUE_MUSHROOM,
            MarioBlockContent.GOLDEN_MUSHROOM,
            MarioBlockContent.STAR,
            MarioBlockContent.POW
    );

    public MarioBrickBlock() {
        super(BlockBehaviour.Properties.of()
                .strength(1.5F, 5.0F)
                .sound(SoundType.STONE));
        this.registerDefaultState(this.stateDefinition.any().setValue(CONTENT, MarioBlockContent.NONE));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(CONTENT);
    }

    /**
     * État avec un contenu tiré au sort (utilisé par la génération du monde).
     */
    public BlockState randomState(RandomSource random) {
        return this.defaultBlockState().setValue(CONTENT, MarioBlockContent.rollBrick(random));
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        return this.randomState(context.getLevel().getRandom());
    }

    public static boolean isEmptyBrick(BlockState state) {
        return state.getBlock() instanceof MarioBrickBlock && state.getValue(CONTENT) == MarioBlockContent.NONE;
    }

    @Override
    public void onBumpedFromBelow(Level level, BlockPos pos, @Nullable Player player) {
        if (level.isClientSide()) {
            return;
        }
        BlockState state = level.getBlockState(pos);
        if (!state.is(this)) {
            return;
        }
        MarioBlockContent content = state.getValue(CONTENT);
        if (content == MarioBlockContent.NONE) {
            // Brique vide : elle se casse et disparaît (et casse en cascade les briques vides empilées au-dessus !)
            level.destroyBlock(pos, false, player);
            MarioBlockHelper.triggerPowBlockAboveIfPresent(level, pos, player);
            destroyEmptyBricksAbove(level, pos, player);
            return;
        }
        MarioBlockHelper.playBumpSound(level, pos);
        MarioBlockHelper.releaseContent(level, pos, content, false, player);
        level.setBlock(pos, ModBlocks.EMPTY_BLOCK.get().defaultBlockState(), Block.UPDATE_ALL);
        MarioBlockHelper.triggerPowBlockAboveIfPresent(level, pos, player);
    }

    @Override
    public void playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        super.playerWillDestroy(level, pos, state, player);
        if (!level.isClientSide() && isEmptyBrick(state)) {
            destroyEmptyBricksAbove(level, pos, player);
        }
    }

    /**
     * Si l'on casse une brique vide, toutes les briques vides empilées directement au-dessus se cassent aussi en cascade.
     */
    public static void destroyEmptyBricksAbove(Level level, BlockPos startPos, @Nullable Player player) {
        if (level.isClientSide()) {
            return;
        }
        BlockPos current = startPos.above();
        int safety = 0;
        while (safety++ < 16 && isEmptyBrick(level.getBlockState(current))) {
            level.destroyBlock(current, false, player);
            MarioBlockHelper.triggerPowBlockAboveIfPresent(level, current, player);
            current = current.above();
        }
    }

    @Override
    public boolean onGroundPounded(Level level, BlockPos pos, Player player) {
        if (level.isClientSide()) {
            return false;
        }
        BlockState state = level.getBlockState(pos);
        if (!state.is(this)) {
            return false;
        }
        MarioBlockContent content = state.getValue(CONTENT);
        if (content == MarioBlockContent.NONE) {
            // Brique vide : on la pulvérise (ainsi que les éventuelles briques vides au-dessus) et on continue de descendre !
            level.destroyBlock(pos, false, player);
            destroyEmptyBricksAbove(level, pos, player);
            return true;
        }
        // Brique avec contenu : le contenu sort par le dessous, la brique devient un Bloc Vide et le joueur s'arrête dessus.
        MarioBlockHelper.playBumpSound(level, pos);
        MarioBlockHelper.releaseContent(level, pos, content, true, player);
        level.setBlock(pos, ModBlocks.EMPTY_BLOCK.get().defaultBlockState(), Block.UPDATE_ALL);
        return false;
    }
}
