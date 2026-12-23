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
 * Bloc ? (Question Block) :
 * - Contenu tiré au sort UNE SEULE FOIS à la génération / à la pose (stocké dans la propriété "content") :
 *     - 68 % : 1 à 3 pièces
 *     - 32 % : power-up équilibré (Super Champi, Mini Champi, 1-Up, Super Étoile, Champi Doré, Bloc POW)
 * - Coup de tête par en dessous : le contenu sort par le dessus, le bloc devient un Bloc Vide.
 * - Charge au sol par au-dessus : le bloc se casse et le contenu sort par le dessous.
 * - Le clic droit ne fait rien.
 */
public class QuestionBlock extends Block implements MarioBumpableBlock {
    public static final EnumProperty<MarioBlockContent> CONTENT = EnumProperty.create(
            "content",
            MarioBlockContent.class,
            MarioBlockContent.COIN,
            MarioBlockContent.COINS_2,
            MarioBlockContent.COINS_3,
            MarioBlockContent.SUPER_MUSHROOM,
            MarioBlockContent.FIRE_FLOWER,
            MarioBlockContent.ICE_FLOWER,
            MarioBlockContent.ONE_UP,
            MarioBlockContent.BLUE_MUSHROOM,
            MarioBlockContent.GOLDEN_MUSHROOM,
            MarioBlockContent.STAR,
            MarioBlockContent.POW
    );

    public QuestionBlock() {
        super(BlockBehaviour.Properties.of()
                .strength(1.2F, 4.0F)
                .sound(SoundType.WOOD));
        this.registerDefaultState(this.stateDefinition.any().setValue(CONTENT, MarioBlockContent.SUPER_MUSHROOM));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(CONTENT);
    }

    /**
     * État avec un contenu tiré au sort (utilisé par la génération du monde).
     */
    public BlockState randomState(RandomSource random) {
        return this.defaultBlockState().setValue(CONTENT, MarioBlockContent.rollQuestion(random));
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        return this.randomState(context.getLevel().getRandom());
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
        MarioBlockHelper.playBumpSound(level, pos);
        MarioBlockHelper.releaseContent(level, pos, state.getValue(CONTENT), false, player);
        level.setBlock(pos, ModBlocks.EMPTY_BLOCK.get().defaultBlockState(), Block.UPDATE_ALL);
        MarioBlockHelper.triggerPowBlockAboveIfPresent(level, pos, player);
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
        // Le Bloc ? se casse sous la Charge au sol, son contenu sort par le dessous, et le joueur s'arrête là.
        MarioBlockContent content = state.getValue(CONTENT);
        level.destroyBlock(pos, false, player);
        MarioBlockHelper.releaseContent(level, pos, content, true, player);
        return false;
    }
}
