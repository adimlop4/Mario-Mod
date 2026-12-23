package net.mario.mario_overworld.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import org.jetbrains.annotations.Nullable;

/**
 * Bloc vide (bloc usagé / bloc métallique marron avec rivets) :
 * Devient inerte une fois que le Bloc ? ou le Bloc de Briques a donné son contenu.
 * Il arrête la Charge au sol du joueur.
 */
public class EmptyBlock extends Block implements MarioBumpableBlock {

    public EmptyBlock() {
        super(BlockBehaviour.Properties.of()
                .strength(1.5F, 6.0F)
                .sound(SoundType.METAL));
    }

    @Override
    public void onBumpedFromBelow(Level level, BlockPos pos, @Nullable Player player) {
        // Le bloc vide résonne d'un coup sourd sans rien donner
        MarioBlockHelper.playBumpSound(level, pos);
        MarioBlockHelper.triggerPowBlockAboveIfPresent(level, pos, player);
    }
}
