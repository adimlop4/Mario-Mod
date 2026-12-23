package net.mario.mario_overworld.block;

import net.mario.mario_overworld.block.entity.PowBlockEntity;
import net.mario.mario_overworld.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

/**
 * Bloc POW (3D GeckoLib) :
 * - Placé/généré statiquement au sommet d'une structure : il est inerte et ramassable au clic droit !
 * - Frappé par en dessous (coup de tête) ou écrasé par au-dessus (charge au sol) :
 *   il déclenche un séisme dévastateur sous 25m de rayon qui fait tout trembler !
 */
public class PowBlock extends BaseEntityBlock implements MarioBumpableBlock {

    public PowBlock() {
        super(BlockBehaviour.Properties.of()
                .strength(0.8F, 3.0F)
                .sound(SoundType.STONE)
                .noOcclusion());
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.ENTITYBLOCK_ANIMATED;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new PowBlockEntity(pos, state);
    }

    /**
     * Clic droit sur le Bloc POW posé sur une structure ou au sol :
     * Le joueur le ramasse et le range directement dans son inventaire !
     */
    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (!player.mayBuild() || !level.mayInteract(player, pos)) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide()) {
            ItemStack stack = new ItemStack(ModBlocks.POW_BLOCK.get());
            if (!player.getInventory().add(stack)) {
                player.drop(stack, false);
            }
            level.playSound(null, pos, SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.55F, 1.2F);
            level.removeBlock(pos, false);
        }
        return InteractionResult.sidedSuccess(level.isClientSide());
    }

    @Override
    public void onBumpedFromBelow(Level level, BlockPos pos, @Nullable Player player) {
        if (level.isClientSide()) {
            return;
        }
        level.removeBlock(pos, false);
        PowShockwave.trigger(level, pos, player);
    }

    @Override
    public boolean onGroundPounded(Level level, BlockPos pos, Player player) {
        if (level.isClientSide()) {
            return false;
        }
        level.removeBlock(pos, false);
        PowShockwave.trigger(level, pos, player);
        return false;
    }
}
